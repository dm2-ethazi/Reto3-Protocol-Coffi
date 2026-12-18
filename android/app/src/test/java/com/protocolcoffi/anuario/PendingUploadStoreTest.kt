package com.protocolcoffi.anuario

import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.data.PendingUploadStore
import com.protocolcoffi.anuario.data.PendingVideoUpload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Pruebas de persistencia y limpieza de subidas de vídeo reanudables en [PendingUploadStore]. */
class PendingUploadStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun persistsPendingUploadAcrossRestartsAndUpdatesProgress() {
        val prefs = InMemorySharedPreferences()
        val pendingDir = folder.newFolder("pending_uploads")
        val source = folder.newFile("draft.mp4").apply { writeBytes(ByteArray(2048) { 7 }) }

        val store = PendingUploadStore(prefs, pendingDir)
        val managed = store.prepareManagedFile(source)
        assertTrue(managed.isFile)
        assertEquals(pendingDir.canonicalFile, managed.canonicalFile.parentFile)

        store.save(
            PendingVideoUpload(
                slug = "harry-potter",
                characterName = "Harry Potter",
                filePath = managed.absolutePath,
                fileSize = managed.length(),
                durationS = 12,
                subidaId = null,
                chunkSize = AnuarioApi.DEFAULT_CHUNK_BYTES,
                uploadedBytes = 0L,
                ownerAccount = "hermione"
            )
        )
        store.updateSession("subida-abc", AnuarioApi.DEFAULT_CHUNK_BYTES, 0L)
        store.updateProgress(1024L)

        // Simula reinicio con nueva instancia sobre el mismo almacén.
        val reloadedStore = PendingUploadStore(prefs, pendingDir)
        val pending = reloadedStore.load(expectedAccount = "hermione")
        assertNotNull(pending)
        assertEquals("harry-potter", pending!!.slug)
        assertEquals("subida-abc", pending.subidaId)
        assertEquals(1024L, pending.uploadedBytes)
        assertEquals(0.5f, pending.progress, 0.001f)

        // Otra cuenta no ve la subida pendiente ajena.
        assertNull(reloadedStore.load(expectedAccount = "draco"))

        // Al cancelar o finalizar se borra el fichero gestionado y la preferencia.
        reloadedStore.clear(deleteFile = true)
        assertFalse(managed.exists())
        assertNull(reloadedStore.load(expectedAccount = "hermione"))
    }

    @Test
    fun cleansMissingFilesAndOrphans() {
        val prefs = InMemorySharedPreferences()
        val pendingDir = folder.newFolder("pending_uploads_orphans")
        val orphan = File(pendingDir, "orphan.mp4").apply { writeBytes(ByteArray(32)) }
        val active = File(pendingDir, "active.mp4").apply { writeBytes(ByteArray(64)) }

        val store = PendingUploadStore(prefs, pendingDir)
        store.save(
            PendingVideoUpload(
                slug = "luna",
                characterName = "Luna",
                filePath = active.absolutePath,
                fileSize = active.length(),
                durationS = 5,
                subidaId = "s-1",
                chunkSize = AnuarioApi.MIN_CHUNK_BYTES,
                uploadedBytes = 16L,
                ownerAccount = "luna"
            )
        )
        store.cleanupOrphans()
        assertFalse(orphan.exists())
        assertTrue(active.exists())

        // Si el archivo desaparece externamente, load() limpia la referencia obsoleta.
        assertTrue(active.delete())
        assertNull(store.load(expectedAccount = "luna"))
    }
}
