package com.protocolcoffi.anuario

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.data.ApiException
import com.protocolcoffi.anuario.data.ApiHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

class AnuarioApiTest {
    @get:Rule val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val client = OkHttpClient()
    private val api = AnuarioApi(client)
    private lateinit var baseUrl: String

    @Before fun setUp() {
        server.start()
        baseUrl = "http://127.0.0.1:${server.port}/api/v1"
        ApiHttp.configureSession(baseUrl, TOKEN)
    }

    @After fun tearDown() {
        ApiHttp.configureSession("", "")
        server.shutdown()
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }

    @Test fun listAndDetailUseBearerAndPreservePagination() = runTest {
        respond("""{"page":2,"size":25,"total":47,"items":[{"slug":"luna","nombre":"Luna Lovegood"}]}""")
        respond("""{"slug":"luna","nombre":"Luna Lovegood","descripcion":"Una ficha completa"}""")

        val page = api.listCharacters(baseUrl, " Luna & alias ", "Ravenclaw", 2, 25)
        assertEquals(2, page.page)
        assertEquals(25, page.size)
        assertEquals(47, page.total)
        assertEquals("luna", page.items.single().slug)
        val list = request()
        assertEquals("GET", list.method)
        assertEquals("/api/v1/characters", list.requestUrl!!.encodedPath)
        assertEquals("Luna & alias", list.requestUrl!!.queryParameter("q"))
        assertEquals("Ravenclaw", list.requestUrl!!.queryParameter("house"))
        assertEquals("2", list.requestUrl!!.queryParameter("page"))
        assertEquals("25", list.requestUrl!!.queryParameter("size"))

        assertEquals("Una ficha completa", api.getCharacter(baseUrl, "luna").descripcion)
        assertEquals("/api/v1/characters/luna", request().path)
    }

    @Test fun healthUsesRootWithoutBearer() = runTest {
        respond("""{"estado":"ok","version":"3.5"}""")
        assertEquals("3.5", AnuarioApi().health(baseUrl).version)
        val request = request(expectBearer = false)
        assertEquals("/health", request.path)
        assertNull(request.getHeader("Authorization"))
    }

    @Test fun decodesContractErrorsWithoutLeakingBearer() = runTest {
        val codes = mapOf(401 to "UNAUTHORIZED", 413 to "PAYLOAD_TOO_LARGE",
            415 to "UNSUPPORTED_MEDIA_TYPE", 422 to "VALIDATION_ERROR")
        for ((status, code) in codes) {
            respond("""{"code":"$code","message":"Error con Bearer $TOKEN","request_id":"trace-$status"}""", status)
            val error = try {
                api.getCharacter(baseUrl, "luna")
                fail("Expected API error $status")
                throw AssertionError()
            } catch (e: ApiException) {
                e
            }
            assertEquals(status, error.httpStatus)
            assertEquals(code, error.code)
            assertEquals("trace-$status", error.requestId)
            assertEquals("Error con Bearer [redactado]", error.message)
            assertFalse(error.stackTraceToString().contains(TOKEN))
            request()
        }
    }

    @Test fun sanitizesUnexpectedServerMetadataAndNonJsonBodies() = runTest {
        respond("""{"code":"ERROR_$TOKEN","request_id":"trace-$TOKEN","message":"$TOKEN"}""", 422)
        val error = runCatching { api.getCharacter(baseUrl, "luna") }.exceptionOrNull() as ApiException
        assertEquals("ERROR_[redactado]", error.code)
        assertEquals("trace-[redactado]", error.requestId)
        assertEquals("[redactado]", error.message)
        request()

        respond("Not a JSON body. Authorization: Bearer $TOKEN")
        val malformed = runCatching { api.getCharacter(baseUrl, "luna") }.exceptionOrNull() as ApiException
        assertFalse(malformed.stackTraceToString().contains(TOKEN))
        request()
    }

    @Test fun malformedTokenDoesNotLeakThroughApiOrSharedMediaClient() = runTest {
        ApiHttp.token = "$TOKEN\u0000invalid"
        val apiError = runCatching { api.getCharacter(baseUrl, "luna") }.exceptionOrNull()
        assertTrue(apiError is ApiException && apiError.httpStatus == 401)
        assertFalse(apiError!!.stackTraceToString().contains(TOKEN))

        val mediaRequest = Request.Builder().url("$baseUrl/characters/luna/media/retrato").build()
        val mediaError = runCatching { ApiHttp.client.newCall(mediaRequest).execute().close() }.exceptionOrNull()
        assertTrue(mediaError is IOException)
        assertFalse(mediaError!!.stackTraceToString().contains(TOKEN))
        assertEquals(0, server.requestCount)
    }

    @Test fun sendsFiveMebibyteChunksThenPublishes() = runTest {
        openSession()
        respond("{}")
        respond("{}")
        respond("""{"duracion_s":59,"sha256":"abc"}""")
        val file = video(CHUNK_BYTES + 19L)
        val progress = mutableListOf<Float>()
        val video = api.uploadVideo(baseUrl, "luna", file) { progress += it }
        assertEquals(59, video.duracionS)
        assertEquals("abc", video.sha256)
        assertEquals(2, progress.size)
        assertTrue(progress.first() in 0f..<1f)
        assertEquals(1f, progress.last())

        val open = request()
        assertEquals("POST", open.method)
        assertEquals("/api/v1/uploads", open.path)
        with(JSONObject(open.body.readUtf8())) {
            assertEquals("luna", getString("slug"))
            assertEquals("video", getString("tipo"))
            assertEquals(file.length(), getLong("bytes_total"))
        }
        checkChunk(request(), 0, CHUNK_BYTES)
        checkChunk(request(), CHUNK_BYTES, 19)
        val publish = request()
        assertEquals("PUT", publish.method)
        assertEquals("/api/v1/characters/luna/video", publish.path)
        assertEquals("session-1", JSONObject(publish.body.readUtf8()).getString("subida_id"))
        assertEquals(4, server.requestCount)
    }

    @Test fun discardsSessionOnChunkFailureAndPreservesOriginalError() = runTest {
        openSession()
        respond("""{"code":"CONFLICT","message":"Invalid offset","request_id":"chunk-trace"}""", 409)
        respond("""{"code":"INTERNAL_ERROR"}""", 500)
        val error = runCatching { api.uploadVideo(baseUrl, "luna", video(17)) }.exceptionOrNull() as ApiException
        assertEquals(409, error.httpStatus)
        assertEquals("chunk-trace", error.requestId)
        assertEquals("POST", request().method)
        checkChunk(request(), 0, 17)
        checkDelete(request())
        assertEquals(3, server.requestCount)
    }

    @Test fun cancelsInFlightChunkAndDiscardsSession() = runBlocking {
        openSession()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        respond("", 204)
        val file = video(17)
        val upload = async { api.uploadVideo(baseUrl, "luna", file) }
        kotlinx.coroutines.yield()
        assertEquals("POST", request().method)
        checkChunk(request(), 0, 17)
        upload.cancel()
        val failure = withTimeout(5_000) { runCatching { upload.await() }.exceptionOrNull() }
        assertTrue(failure is CancellationException)
        checkDelete(request())
        assertEquals(3, server.requestCount)
    }

    @Test fun discardsSessionIfCancelledWhileOpening() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"subida_id":"session-1"}""")
            .setBodyDelay(300, TimeUnit.MILLISECONDS))
        respond("", 204)
        val file = video(17)
        val upload = async { api.uploadVideo(baseUrl, "luna", file) }
        kotlinx.coroutines.yield()
        assertEquals("POST", request().method)
        upload.cancel()
        val failure = withTimeout(5_000) { runCatching { upload.await() }.exceptionOrNull() }
        assertTrue(failure is CancellationException)
        checkDelete(request())
        assertEquals(2, server.requestCount)
    }

    @Test fun rejectsOutOfRangeLocationBeforeSendingHttp() = runTest {
        val error = runCatching { api.putLocation(baseUrl, "luna", 95.0, -2.6, "Vitoria") }
            .exceptionOrNull() as ApiException
        assertEquals("VALIDATION_ERROR", error.code)
        assertEquals(0, server.requestCount)
    }

    @Test fun mapsUnreachableServerToNetworkUnavailableWithoutTokenLeak() = runTest {
        server.shutdown()
        val error = runCatching { api.getCharacter(baseUrl, "luna") }
            .exceptionOrNull() as ApiException
        assertEquals("NETWORK_UNAVAILABLE", error.code)
        assertEquals(0, error.httpStatus)
        assertFalse(error.stackTraceToString().contains(TOKEN))
    }

    @Test fun rejectsPathTraversalSlugsBeforeSendingHttp() = runTest {
        listOf("../admin", "harry/../../secret", "luna?x=1", "luna#frag", "..", ".", " ")
            .forEach { badSlug ->
                val error = runCatching { api.getCharacter(baseUrl, badSlug) }
                    .exceptionOrNull() as ApiException
                assertEquals("VALIDATION_ERROR", error.code)
            }
        assertEquals(0, server.requestCount)
    }

    @Test fun pinsAuthorizationHeaderStrictlyToConfiguredOrigin() = runTest {
        val foreignServer = MockWebServer()
        foreignServer.start()
        try {
            foreignServer.enqueue(MockResponse().setBody("ok"))
            val foreignUrl = "http://127.0.0.1:${foreignServer.port}/characters/luna/media/video"
            assertTrue(ApiHttp.authHeadersFor(foreignUrl).isEmpty())
            assertEquals("Bearer $TOKEN", ApiHttp.authHeadersFor("$baseUrl/characters/luna/media/video")["Authorization"])

            val req = Request.Builder().url(foreignUrl).build()
            ApiHttp.client.newCall(req).execute().close()
            val recorded = checkNotNull(foreignServer.takeRequest(5, TimeUnit.SECONDS))
            assertNull("Bearer token must NEVER be sent to another origin", recorded.getHeader("Authorization"))
        } finally {
            foreignServer.shutdown()
        }
    }

    @Test fun parsesRateLimit429WithClampedRetryAfter() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setHeader("Retry-After", "12")
                .setBody("""{"code":"RATE_LIMITED","message":"Slow down"}""")
        )
        val error = runCatching { api.getCharacter(baseUrl, "luna") }
            .exceptionOrNull() as ApiException
        assertEquals(429, error.httpStatus)
        assertEquals("RATE_LIMITED", error.code)
        assertEquals(12, error.retryAfterSeconds)
        request()
    }

    @Test fun ignoresTinyMaliciousChunkSizeFromServer() = runTest {
        respond("""{"subida_id":"session-1","chunk_size":1}""", 201)
        respond("{}")
        respond("""{"duracion_s":10,"sha256":"xyz"}""")
        val file = video(200)
        val result = api.uploadVideo(baseUrl, "luna", file)
        assertEquals(10, result.duracionS)
        assertEquals("POST", request().method)
        checkChunk(request(), 0, 200)
        assertEquals("PUT", request().method)
        assertEquals(3, server.requestCount)
    }

    @Test fun rejectsOversizedJsonResponseWithoutOom() = runTest {
        val hugeBody = "x".repeat((AnuarioApi.MAX_JSON_RESPONSE_BYTES + 1024L).toInt())
        respond(hugeBody, 200)
        val error = runCatching { api.getCharacter(baseUrl, "luna") }
            .exceptionOrNull() as ApiException
        assertEquals("INTERNAL_ERROR", error.code)
        request()
    }

    @Test fun unsetOriginAndInjectedClientCannotSendCredential() = runTest {
        ApiHttp.configureSession("", TOKEN)
        assertTrue(ApiHttp.authHeadersFor("$baseUrl/characters/luna/media/video").isEmpty())
        val error = runCatching { api.getCharacter(baseUrl, "luna") }.exceptionOrNull() as ApiException
        assertEquals(401, error.httpStatus)
        assertEquals(0, server.requestCount)
    }

    @Test fun authenticatedMediaDoesNotFollowRedirects() = runTest {
        MockWebServer().use { other ->
            other.start()
            server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", other.url("/video")))
            val request = Request.Builder().url("$baseUrl/characters/luna/media/video").build()
            ApiHttp.client.newCall(request).execute().use { assertEquals(307, it.code) }
            request()
            assertEquals(0, other.requestCount)
        }
    }

    @Test fun retryAfterAcceptsHttpDateAndWaitsBeyondOneMinute() {
        val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)
        assertEquals(120, AnuarioApi.parseRetryAfterSeconds("Thu, 01 Jan 2026 12:02:00 GMT", clock))
        assertEquals(900, AnuarioApi.parseRetryAfterSeconds("900", clock))
    }

    @Test fun checksNestingBeforeJsonParser() = runTest {
        val nested = "[".repeat(513) + "0" + "]".repeat(513)
        respond("""{"ignored":$nested}""")
        assertTrue(runCatching { api.getCharacter(baseUrl, "luna") }.exceptionOrNull() is ApiException)
        assertTrue(AnuarioApi.hasBoundedJsonNesting("""{"nombre":"[[[[{{{{"}"""))
    }

    private fun respond(body: String, status: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(status).setBody(body))
    }

    private fun openSession() = respond("""{"subida_id":"session-1","chunk_size":$CHUNK_BYTES}""", 201)

    private fun video(size: Long) = folder.newFile("video.mp4").also { file ->
        RandomAccessFile(file, "rw").use { it.setLength(size) }
    }

    private fun request(expectBearer: Boolean = true): RecordedRequest {
        val request = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)) { "No HTTP request received" }
        if (expectBearer) assertEquals("Bearer $TOKEN", request.getHeader("Authorization"))
        return request
    }

    private fun checkChunk(request: RecordedRequest, offset: Int, bytes: Int) {
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/uploads/session-1?offset=$offset", request.path)
        assertEquals("application/octet-stream", request.getHeader("Content-Type"))
        assertEquals(bytes.toLong(), request.bodySize)
    }

    private fun checkDelete(request: RecordedRequest) {
        assertEquals("DELETE", request.method)
        assertEquals("/api/v1/uploads/session-1", request.path)
    }

    companion object {
        const val TOKEN = "test-secret-12345"
        const val CHUNK_BYTES = 5 * 1024 * 1024
    }
}
