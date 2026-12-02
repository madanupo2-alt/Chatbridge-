package com.example.data.repository

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

private const val TAG = "TranslationRepo"

/**
 * Translates chat messages between Bangla (Bengali) and English using Firebase AI Logic (Gemini).
 * Uses gemini-3.8-flash lazily via App Check attestation (no API key required).
 */
class TranslationRepository {
    private val model by lazy {
        Firebase.ai.generativeModel("gemini-3.8-flash")
    }

    suspend fun translateBanglaEnglish(messageText: String): Result<String> {
        if (messageText.isBlank()) {
            return Result.failure(IllegalArgumentException("Nothing to translate."))
        }
        return try {
            val prompt = buildString {
                appendLine("You are an accurate bilingual translator between Bangla (Bengali) and English.")
                appendLine("Detect the language of the chat message below:")
                appendLine("- If it is in Bangla (or Bengali script), translate it naturally into English.")
                appendLine("- If it is in English, translate it naturally into Bangla (using Bengali script).")
                appendLine("- If it is Banglish (Bengali written in Latin script), translate it clearly into English.")
                appendLine("Respond ONLY with the translated text, with no quotes, labels, or explanation.")
                appendLine()
                append("Message: ")
                append(messageText)
            }

            val response = withTimeout(60_000L) {
                model.generateContent(prompt)
            }
            val translated = response.text?.trim()
            if (!translated.isNullOrBlank()) {
                Result.success(translated)
            } else {
                Result.failure(IllegalStateException("Gemini returned an empty translation."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Translation timed out", e)
            Result.failure(IllegalStateException("Translation timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI translation failed", e)
            Result.failure(e)
        }
    }
}
