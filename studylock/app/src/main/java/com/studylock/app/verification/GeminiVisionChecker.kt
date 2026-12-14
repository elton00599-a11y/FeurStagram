package com.studylock.app.verification

import android.util.Base64
import android.util.Log
import com.studylock.app.data.repo.ApiKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * Asks Gemini (free tier) whether the photo proves the task. Fails closed: no internet,
 * API errors, quota limits or no answer within [TIMEOUT_MS] all return [VisionResult.Failed].
 */
class GeminiVisionChecker(private val keyStore: ApiKeyStore) : HomeworkVisionChecker {

    override suspend fun check(jpeg: ByteArray, taskText: String, source: ImageSource): VisionResult {
        val key = keyStore.get()
            ?: return VisionResult.Failed("Gemini API anahtarı girilmemiş. Ayarlar'dan anahtarınızı ekleyin.")
        val body = GeminiProtocol.buildRequest(Base64.encodeToString(jpeg, Base64.NO_WRAP), taskText, source)
        return withTimeoutOrNull(TIMEOUT_MS) {
            var result = post(key, body)
            // One retry for a momentary "busy" answer, still inside the 30 s budget.
            if (result is Attempt.Retryable) {
                delay(2_000)
                result = post(key, body)
            }
            result.toVisionResult()
        } ?: VisionResult.Failed("Gemini 30 saniye içinde cevap vermedi. Tekrar deneyin.")
    }

    private sealed interface Attempt {
        data class Done(val result: VisionResult) : Attempt
        data class Retryable(val reason: String) : Attempt
        fun toVisionResult() = when (this) {
            is Done -> result
            is Retryable -> VisionResult.Failed(reason)
        }
    }

    private suspend fun post(key: String, body: String): Attempt = withContext(Dispatchers.IO) {
        try {
            runInterruptible {
                val conn = URL(GeminiProtocol.ENDPOINT).openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 10_000
                    conn.readTimeout = TIMEOUT_MS.toInt()
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.setRequestProperty("x-goog-api-key", key) // header, never in the URL
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader()?.use { it.readText() }
                    when {
                        code == 200 && text != null -> Attempt.Done(GeminiProtocol.parseSuccess(text))
                        code == 503 || code == 500 -> Attempt.Retryable(GeminiProtocol.errorReason(code, text))
                        else -> Attempt.Done(VisionResult.Failed(GeminiProtocol.errorReason(code, text)))
                    }
                } finally {
                    conn.disconnect()
                }
            }
        } catch (e: UnknownHostException) {
            Attempt.Done(VisionResult.Failed("İnternet bağlantısı yok. Bağlanıp tekrar deneyin."))
        } catch (e: SocketTimeoutException) {
            Attempt.Done(VisionResult.Failed("Gemini 30 saniye içinde cevap vermedi. Tekrar deneyin."))
        } catch (e: IOException) {
            Log.w(TAG, "Network error", e)
            Attempt.Done(VisionResult.Failed("Bağlantı hatası: Gemini'ye ulaşılamadı. İnterneti kontrol edip tekrar deneyin."))
        }
    }

    companion object {
        private const val TAG = "GeminiVisionChecker"
        const val TIMEOUT_MS = 30_000L
        /** Longest side of the image sent to Gemini. */
        const val MAX_IMAGE_SIDE = 1024
    }
}
