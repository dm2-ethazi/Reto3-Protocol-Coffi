import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Properties
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// La URL y el token de desarrollo NO viven en el repositorio: se leen de local.properties,
// ignorado por git. Solo debug incluye un arranque de desarrollo ofuscado.
// Release necesita una credencial introducida en el dispositivo.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun String.asBuildConfigString(): String =
    "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val appId = "com.protocolcoffi.anuario"
val rawDevToken = localProperties.getProperty("anuario.token", "").trim()
val vaultOutputDir = layout.buildDirectory.dir("generated/source/anuarioVault")

val generateBootstrapVault by tasks.registering {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("$appId:$rawDevToken".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    inputs.property("tokenDigest", digest)
    outputs.dir(vaultOutputDir)

    doLast {
        val outFile = vaultOutputDir.get().asFile
            .resolve("com/protocolcoffi/anuario/data/BootstrapVault.kt")
        outFile.parentFile.mkdirs()

        if (rawDevToken.isEmpty()) {
            outFile.writeText(
                """
                package com.protocolcoffi.anuario.data

                internal object BootstrapVault {
                    fun unseal(packageName: String): String = ""
                }
                """.trimIndent()
            )
            return@doLast
        }

        val rng = SecureRandom()
        val key = ByteArray(32).also { rng.nextBytes(it) }
        val mask = ByteArray(32).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val aad = "$appId:vault:v2".toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD(aad)
        }
        val plaintext = rawDevToken.toByteArray(Charsets.UTF_8)
        val payload = try {
            cipher.doFinal(plaintext)
        } finally {
            plaintext.fill(0)
        }

        val maskedKey = IntArray(key.size) { i ->
            ((key[i].toInt() and 0xFF) xor (mask[i].toInt() and 0xFF) xor ((i * 37 + 19) and 0xFF))
        }
        val maskInts = IntArray(mask.size) { i -> (mask[i].toInt() and 0xFF) xor ((i * 13 + 7) and 0xFF) }
        val ivInts = IntArray(iv.size) { i -> (iv[i].toInt() and 0xFF) xor ((i * 29 + 3) and 0xFF) }
        val payloadInts = IntArray(payload.size) { i ->
            (payload[i].toInt() and 0xFF) xor (mask[i % mask.size].toInt() and 0xFF)
        }

        key.fill(0)
        mask.fill(0)
        iv.fill(0)
        payload.fill(0)
        outFile.writeText(
            """
            package com.protocolcoffi.anuario.data

            import java.util.Arrays
            import javax.crypto.Cipher
            import javax.crypto.spec.GCMParameterSpec
            import javax.crypto.spec.SecretKeySpec

            internal object BootstrapVault {
                private val s0 = intArrayOf(${maskInts.joinToString(",")})
                private val s1 = intArrayOf(${maskedKey.joinToString(",")})
                private val s2 = intArrayOf(${ivInts.joinToString(",")})
                private val s3 = intArrayOf(${payloadInts.joinToString(",")})

                fun unseal(packageName: String): String {
                    val m = ByteArray(s0.size)
                    val k = ByteArray(s1.size)
                    val iv = ByteArray(s2.size)
                    val ct = ByteArray(s3.size)
                    var pt: ByteArray? = null
                    return try {
                        for (i in s0.indices) m[i] = (s0[i] xor ((i * 13 + 7) and 0xFF)).toByte()
                        for (i in s1.indices) {
                            k[i] = (s1[i] xor (m[i].toInt() and 0xFF) xor ((i * 37 + 19) and 0xFF)).toByte()
                        }
                        for (i in s2.indices) iv[i] = (s2[i] xor ((i * 29 + 3) and 0xFF)).toByte()
                        for (i in s3.indices) ct[i] = (s3[i] xor (m[i % m.size].toInt() and 0xFF)).toByte()

                        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                            init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, iv))
                            updateAAD("${'$'}packageName:vault:v2".toByteArray(Charsets.UTF_8))
                        }
                        pt = cipher.doFinal(ct)
                        String(pt, Charsets.UTF_8)
                    } catch (_: Exception) {
                        ""
                    } finally {
                        Arrays.fill(m, 0)
                        Arrays.fill(k, 0)
                        Arrays.fill(iv, 0)
                        Arrays.fill(ct, 0)
                        pt?.let { Arrays.fill(it, 0) }
                    }
                }
            }
            """.trimIndent()
        )
    }
}

android {
    namespace = appId
    compileSdk = 35

    defaultConfig {
        applicationId = appId
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        resourceConfigurations += listOf(
            "es", "en", "eu", "ca", "gl", "fr", "de", "it", "pt", "ja", "ru", "zh"
        )

        buildConfigField(
            "String",
            "DEFAULT_API_URL",
            localProperties.getProperty(
                "anuario.apiUrl",
                "https://coffi-relay.coffi-anuario.workers.dev/api/v1"
            ).trim().asBuildConfigString()
        )
    }

    sourceSets["debug"].java.srcDir(vaultOutputDir)

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            buildConfigField(
                "String", "DEFAULT_API_URL",
                "https://coffi-relay.coffi-anuario.workers.dev/api/v1".asBuildConfigString()
            )
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

tasks.configureEach {
    if (name.startsWith("compileDebug") && name.endsWith("Kotlin")) {
        dependsOn(generateBootstrapVault)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.camera:camera-core:1.4.0")
    implementation("androidx.camera:camera-camera2:1.4.0")
    implementation("androidx.camera:camera-lifecycle:1.4.0")
    implementation("androidx.camera:camera-view:1.4.0")
    implementation("androidx.camera:camera-video:1.4.0")

    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.json:json:20240303")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
