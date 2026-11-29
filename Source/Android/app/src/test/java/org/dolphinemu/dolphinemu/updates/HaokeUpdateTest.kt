// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.updates

import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.util.encoders.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class HaokeUpdateTest {
    private val softwareId = "bb2c161d7f24a99c"
    private val appId = "org.dolphinemu.dolphinemu.haoke"
    private val certSha = "00b08cf5d8ee48b38113b0f2a6bf24bee83fb262ec0286a2d0fa8fe3c2e19dcc"
    private val artifactSha = "b16ea995b6f1fcfb60f0f626c8b59a880cddc03056ebdd42c404600db1542c9b"
    private val keyId = "haoke-test-key-01"
    private val nowMs = 1_795_910_000_000L // 2026-11-29T00:00:00Z approx

    private fun newKeyPair(): Pair<Ed25519PrivateKeyParameters, String> {
        val priv = Ed25519PrivateKeyParameters(SecureRandom())
        val pubB64 = Base64.toBase64String(priv.generatePublicKey().encoded)
        return priv to pubB64
    }

    private fun iso(ms: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(ms))
    }

    private fun signEnvelope(
        payloadJson: JSONObject,
        priv: Ed25519PrivateKeyParameters,
        envelopeKeyId: String = keyId
    ): ByteArray {
        val payloadBytes = payloadJson.toString().toByteArray(StandardCharsets.UTF_8)
        val signer = Ed25519Signer()
        signer.init(true, priv)
        signer.update(payloadBytes, 0, payloadBytes.size)
        val sig = signer.generateSignature()
        val env = JSONObject()
            .put("algorithm", "Ed25519")
            .put("keyId", envelopeKeyId)
            .put("payload", Base64.toBase64String(payloadBytes))
            .put("signature", Base64.toBase64String(sig))
        return env.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun publishedPayload(
        swId: String = softwareId,
        pkg: String = appId,
        channel: String = "stable",
        cert: String = certSha,
        revision: Long = 1L,
        versionCode: Long = 4313405L,
        versionName: String = "2609b-Haoke.5",
        releaseId: String = "rel-2609b-5",
        issuedMs: Long = nowMs - 60_000L,
        expiresMs: Long = nowMs + 3_600_000L,
        publishedMs: Long = nowMs - 60_000L,
        minOs: String = "24",
        abis: List<String> = listOf("arm64-v8a", "x86_64"),
        notesZh: String = "优化体验与修复问题",
        notesEn: String = "Improvements and fixes",
        pageUrl: String? = null,
        actionUrl: String? = null
    ): JSONObject {
        val actualPage = pageUrl ?: "https://haoke.org/software/$swId/releases/v2/Android/$channel/$releaseId"
        val actualAction = actionUrl ?: "https://haoke.org/api/client-updates/v2/releases/$swId/Android/$channel/$releaseId/download"
        return JSONObject()
            .put("schemaVersion", 2)
            .put("platform", "Android")
            .put("softwareId", swId)
            .put("applicationId", pkg)
            .put("channel", channel)
            .put("identity", JSONObject().put("kind", "android").put("certificateSha256", cert))
            .put("revision", revision)
            .put("issuedAt", iso(issuedMs))
            .put("expiresAt", iso(expiresMs))
            .put("status", "published")
            .put(
                "release", JSONObject()
                    .put("releaseId", releaseId)
                    .put("softwareId", swId)
                    .put("versionCode", versionCode)
                    .put("versionName", versionName)
                    .put("publishedAt", iso(publishedMs))
                    .put("notes", JSONObject().put("zh", notesZh).put("en", notesEn))
                    .put("pageUrl", actualPage)
                    .put(
                        "artifact", JSONObject()
                            .put("distribution", "direct")
                            .put("sha256", artifactSha)
                            .put("sizeBytes", 33_459_711L)
                            .put("minOS", minOs)
                            .put("architectures", JSONArray(abis))
                            .put("actionUrl", actualAction)
                    )
            )
    }

    private fun statusPayload(status: String, revision: Long): JSONObject =
        JSONObject()
            .put("schemaVersion", 2)
            .put("platform", "Android")
            .put("softwareId", softwareId)
            .put("applicationId", appId)
            .put("channel", "stable")
            .put("identity", JSONObject().put("kind", "android").put("certificateSha256", certSha))
            .put("revision", revision)
            .put("issuedAt", iso(nowMs - 60_000L))
            .put("expiresAt", iso(nowMs + 3_600_000L))
            .put("status", status)
            .put("release", JSONObject.NULL)

    private fun config(pubB64: String, channel: String = "stable") =
        HaokeUpdateVerifier.Config(softwareId, appId, channel, certSha, mapOf(keyId to pubB64))

    private fun device(versionCode: Long = 4313404L, sdk: Int = 34, abi: String = "arm64-v8a") =
        HaokeUpdateVerifier.Device(versionCode, sdk, abi)

    private fun expectFailure(expectedCode: String, block: () -> Unit) {
        try {
            block()
            fail("Expected failure $expectedCode")
        } catch (ex: HaokeUpdateVerifier.Failure) {
            assertEquals(expectedCode, ex.code)
        }
    }

    @Test
    fun verifiesValidPublishedNoneAndWithdrawnEnvelopes() {
        val (priv, pub) = newKeyPair()
        val cfg = config(pub)

        val noneReceipt = HaokeUpdateVerifier.verify(
            signEnvelope(statusPayload("none", 0), priv), cfg, device(), null, nowMs
        )
        assertEquals("none", noneReceipt.availability)
        assertNull(noneReceipt.release)

        val pubReceipt = HaokeUpdateVerifier.verify(
            signEnvelope(publishedPayload(revision = 1, versionCode = 4313405L), priv),
            cfg, device(), noneReceipt.checkpoint, nowMs
        )
        assertEquals("available", pubReceipt.availability)
        assertNotNull(pubReceipt.release)
        assertEquals("2609b-Haoke.5", pubReceipt.release.versionName)

        val withdrawnReceipt = HaokeUpdateVerifier.verify(
            signEnvelope(statusPayload("withdrawn", 2), priv),
            cfg, device(), pubReceipt.checkpoint, nowMs
        )
        assertEquals("withdrawn", withdrawnReceipt.availability)
        assertNull(withdrawnReceipt.release)
        assertEquals(4313405L, withdrawnReceipt.checkpoint.maxVersionCode)
    }

    @Test
    fun rejectsTamperedPayloadWrongIdentityChannelCertificateAndUntrustedUrl() {
        val (priv, pub) = newKeyPair()
        val cfg = config(pub)

        // Tamper payload bytes after signing
        val validEnv = JSONObject(String(signEnvelope(publishedPayload(), priv), StandardCharsets.UTF_8))
        val tamperedPayload = Base64.toBase64String(
            publishedPayload(versionName = "2609b-Haoke.99").toString().toByteArray(StandardCharsets.UTF_8)
        )
        validEnv.put("payload", tamperedPayload)
        expectFailure("INVALID_SIGNATURE") {
            HaokeUpdateVerifier.verify(validEnv.toString().toByteArray(StandardCharsets.UTF_8), cfg, device(), null, nowMs)
        }

        // Wrong softwareId (product A cannot accept product B)
        expectFailure("IDENTITY_MISMATCH") {
            HaokeUpdateVerifier.verify(
                signEnvelope(publishedPayload(swId = "d000c19470bc74b6"), priv), cfg, device(), null, nowMs
            )
        }

        // Wrong channel (stable cannot accept qa)
        expectFailure("IDENTITY_MISMATCH") {
            HaokeUpdateVerifier.verify(
                signEnvelope(publishedPayload(channel = "qa"), priv), cfg, device(), null, nowMs
            )
        }

        // Wrong signing certificate SHA-256
        expectFailure("IDENTITY_MISMATCH") {
            HaokeUpdateVerifier.verify(
                signEnvelope(publishedPayload(cert = "a".repeat(64)), priv), cfg, device(), null, nowMs
            )
        }

        // Untrusted page URL
        expectFailure("UNTRUSTED_URL") {
            HaokeUpdateVerifier.verify(
                signEnvelope(publishedPayload(pageUrl = "https://evil.example/download"), priv), cfg, device(), null, nowMs
            )
        }
    }

    @Test
    fun enforcesExpiryRollbackAndCompatibility() {
        val (priv, pub) = newKeyPair()
        val cfg = config(pub)

        // Expired envelope
        expectFailure("EXPIRED_OR_FUTURE") {
            HaokeUpdateVerifier.verify(
                signEnvelope(publishedPayload(issuedMs = nowMs - 7_200_000L, expiresMs = nowMs - 1_000L), priv),
                cfg, device(), null, nowMs
            )
        }

        // Lifetime > 48h
        expectFailure("EXPIRED_OR_FUTURE") {
            HaokeUpdateVerifier.verify(
                signEnvelope(publishedPayload(issuedMs = nowMs, expiresMs = nowMs + 3 * HaokeUpdateVerifier.DAY_MS), priv),
                cfg, device(), null, nowMs
            )
        }

        // Revision rollback & same-revision content mutation & version rollback
        val r2 = HaokeUpdateVerifier.verify(
            signEnvelope(publishedPayload(revision = 2, versionCode = 4313406L, notesZh = "新版"), priv),
            cfg, device(), null, nowMs
        )
        expectFailure("REVISION_ROLLBACK") {
            HaokeUpdateVerifier.verify(
                signEnvelope(publishedPayload(revision = 1, versionCode = 4313406L), priv),
                cfg, device(), r2.checkpoint, nowMs
            )
        }
        expectFailure("REVISION_CONTENT_CHANGED") {
            HaokeUpdateVerifier.verify(
                signEnvelope(publishedPayload(revision = 2, versionCode = 4313406L, notesZh = "被改过的文案"), priv),
                cfg, device(), r2.checkpoint, nowMs
            )
        }
        expectFailure("VERSION_ROLLBACK") {
            HaokeUpdateVerifier.verify(
                signEnvelope(publishedPayload(revision = 3, versionCode = 4313405L), priv),
                cfg, device(), r2.checkpoint, nowMs
            )
        }

        // Incompatible ABI / SDK
        val abiMismatch = HaokeUpdateVerifier.verify(
            signEnvelope(publishedPayload(abis = listOf("x86_64")), priv),
            cfg, device(abi = "arm64-v8a"), null, nowMs
        )
        assertEquals("incompatible", abiMismatch.availability)

        val sdkMismatch = HaokeUpdateVerifier.verify(
            signEnvelope(publishedPayload(minOs = "35"), priv),
            cfg, device(sdk = 34), null, nowMs
        )
        assertEquals("incompatible", sdkMismatch.availability)

        // Already current
        val current = HaokeUpdateVerifier.verify(
            signEnvelope(publishedPayload(versionCode = 4313404L), priv),
            cfg, device(versionCode = 4313404L), null, nowMs
        )
        assertEquals("current", current.availability)
    }

    @Test
    fun clientDebouncePresentLaterIgnoreManualBypassAndStorageFailClosed() {
        val (priv, pub) = newKeyPair()
        val cfg = config(pub)
        val clock = AtomicLong(nowMs)
        var savedJson: String? = null
        val failWrite = AtomicBoolean(false)
        val fetchCount = AtomicInteger(0)

        val store = object : HaokeUpdateClient.Store {
            override fun read(): String? = savedJson
            override fun write(json: String): Boolean {
                if (failWrite.get()) return false
                savedJson = json
                return true
            }
        }
        val fetcher = object : HaokeUpdateClient.Fetcher {
            override fun fetch(generation: Long): ByteArray {
                fetchCount.incrementAndGet()
                return signEnvelope(
                    publishedPayload(
                        revision = 1,
                        versionCode = 4313405L,
                        issuedMs = clock.get() - 10_000L,
                        expiresMs = clock.get() + 3_600_000L
                    ),
                    priv
                )
            }
            override fun cancel() {}
        }

        val client = HaokeUpdateClient(cfg, device(), store, fetcher, HaokeUpdateClient.TimeSource { clock.get() })
        client.setAllowed(true)

        // First automatic check discovers update
        val first = client.check(false)
        assertEquals("available", first.kind)
        assertEquals(1, fetchCount.get())

        // Present at modal boundary acknowledges version
        var dialogShown = 0
        assertTrue(client.present({ dialogShown++ }, false))
        assertEquals(1, dialogShown)

        // Immediate automatic re-check is throttled (60s debounce)
        val throttled = client.check(false)
        assertEquals("throttled", throttled.kind)
        assertEquals(1, fetchCount.get())

        // After 61s, automatic check succeeds but same version is suppressed (already acknowledged)
        clock.addAndGet(61_000L)
        val suppressed = client.check(false)
        assertEquals("suppressed", suppressed.kind)
        assertEquals(2, fetchCount.get())

        // Manual check bypasses suppression; user chooses Later (24h snooze)
        val manual = client.check(true)
        assertEquals("available", manual.kind)
        assertTrue(client.present({ dialogShown++ }, true))
        assertTrue(client.later())

        // 12 hours later: still snoozed
        clock.addAndGet(12 * 3_600_000L)
        assertEquals("suppressed", client.check(false).kind)

        // After 24h+1m: snooze expired, re-arms!
        clock.addAndGet(13 * 3_600_000L)
        val rearmed = client.check(false)
        assertEquals("available", rearmed.kind)
        assertTrue(client.present({ dialogShown++ }, false))
        assertTrue(client.ignore())

        // Even 72h later: ignored version stays suppressed automatically, but manual still shows it
        clock.addAndGet(72 * 3_600_000L)
        assertEquals("suppressed", client.check(false).kind)
        assertEquals("available", client.check(true).kind)

        // Storage write failure fails closed
        failWrite.set(true)
        assertFalse(client.present({ dialogShown++ }, true))
    }
}
