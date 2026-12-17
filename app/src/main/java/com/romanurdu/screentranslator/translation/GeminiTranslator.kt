package com.romanurdu.screentranslator.translation

import android.content.Context
import android.graphics.Rect
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.generationConfig
import com.romanurdu.screentranslator.data.AppPreferences
import com.romanurdu.screentranslator.ocr.OcrTextBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class TranslatedBlock(
    val id: Int,
    val romanUrduText: String,
    val boundingBox: Rect
)

sealed class TranslationOutcome {
    data class Success(val blocks: List<TranslatedBlock>) : TranslationOutcome()
    data object MissingConfiguration : TranslationOutcome()
    data class Error(val message: String) : TranslationOutcome()
}

class GeminiTranslator(
    private val context: Context,
    private val preferences: AppPreferences
) {

    fun isFirebaseConfigured(): Boolean {
        return try {
            FirebaseApp.getApps(context).isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    fun isConfigured(): Boolean {
        return isFirebaseConfigured() || preferences.fallbackGeminiApiKey.isNotBlank()
    }

    suspend fun translateBlocks(blocks: List<OcrTextBlock>): TranslationOutcome = withContext(Dispatchers.IO) {
        if (blocks.isEmpty()) {
            return@withContext TranslationOutcome.Success(emptyList())
        }

        val useFirebase = isFirebaseConfigured()
        val apiKey = preferences.fallbackGeminiApiKey

        if (!useFirebase && apiKey.isBlank()) {
            return@withContext TranslationOutcome.MissingConfiguration
        }

        val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS)
        var firstError: String? = null

        val translated = coroutineScope {
            blocks.map { block ->
                async {
                    semaphore.withPermit {
                        val prompt = buildExactPrompt(block.text)
                        val result = if (useFirebase) {
                            translateWithFirebaseAi(prompt)
                        } else {
                            translateWithRestApi(prompt, apiKey)
                        }

                        result.fold(
                            onSuccess = { output ->
                                val cleaned = sanitizeRomanUrdu(output)
                                if (cleaned.isBlank()) null
                                else TranslatedBlock(
                                    id = block.id,
                                    romanUrduText = cleaned,
                                    boundingBox = block.boundingBox
                                )
                            },
                            onFailure = { error ->
                                if (firstError == null) {
                                    firstError = error.localizedMessage ?: "Translation failed"
                                }
                                null
                            }
                        )
                    }
                }
            }.awaitAll().filterNotNull()
        }

        if (translated.isEmpty() && firstError != null) {
            TranslationOutcome.Error(firstError ?: "Translation failed")
        } else {
            TranslationOutcome.Success(translated)
        }
    }

    private suspend fun translateWithFirebaseAi(prompt: String): Result<String> {
        return try {
            val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = MODEL_NAME,
                generationConfig = generationConfig {
                    temperature = 0.2f
                    topP = 0.9f
                }
            )
            val response = model.generateContent(prompt)
            val text = response.text?.trim().orEmpty()
            if (text.isBlank()) {
                Result.failure(IllegalStateException("Empty response from Gemini"))
            } else {
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun translateWithRestApi(prompt: String, apiKey: String): Result<String> {
        var connection: HttpURLConnection? = null
        return try {
            val endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent"
            val url = URL(endpoint)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }

            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", 0.2)
                        put("topP", 0.9)
                    }
                )
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader ->
                    reader.readText()
                }
            }.orEmpty()

            if (statusCode !in 200..299) {
                val errorMessage = try {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                        ?.takeIf { it.isNotBlank() }
                        ?: "Gemini API error ($statusCode)"
                } catch (_: Exception) {
                    "Gemini API error ($statusCode)"
                }
                return Result.failure(IllegalStateException(errorMessage))
            }

            val json = JSONObject(body)
            val candidates = json.optJSONArray("candidates")
            val text = candidates
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                ?.trim()
                .orEmpty()

            if (text.isBlank()) {
                Result.failure(IllegalStateException("Empty translation response"))
            } else {
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun buildExactPrompt(input: String): String {
        return "Translate the following text into Roman Urdu. Detect the source language automatically. Output only the Roman Urdu translation, no explanation, no source text, no notes. Text: $input"
    }

    private fun sanitizeRomanUrdu(raw: String): String {
        return raw
            .trim()
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
            .removeSurrounding("\"")
            .trim()
    }

    companion object {
        private const val MODEL_NAME = "gemini-2.5-flash"
        private const val MAX_CONCURRENT_REQUESTS = 5
        private const val TIMEOUT_MS = 12_000
    }
}
