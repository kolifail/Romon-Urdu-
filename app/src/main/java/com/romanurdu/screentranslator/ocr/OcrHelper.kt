package com.romanurdu.screentranslator.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class OcrTextBlock(
    val id: Int,
    val text: String,
    val boundingBox: Rect
)

class OcrHelper {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun detectTextBlocks(bitmap: Bitmap): List<OcrTextBlock> = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val visionText = recognizer.process(image).await()

        visionText.textBlocks
            .asSequence()
            .mapNotNull { block ->
                val cleaned = block.text.trim().replace(Regex("\\s+"), " ")
                val box = block.boundingBox
                if (cleaned.length < 2 || box == null || box.width() <= 0 || box.height() <= 0) {
                    null
                } else {
                    cleaned to Rect(box)
                }
            }
            .sortedWith(compareBy<Pair<String, Rect>> { it.second.top }.thenBy { it.second.left })
            .take(MAX_BLOCKS_PER_CAPTURE)
            .mapIndexed { index, (text, box) ->
                OcrTextBlock(
                    id = index,
                    text = text,
                    boundingBox = box
                )
            }
            .toList()
    }

    fun close() {
        try {
            recognizer.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val MAX_BLOCKS_PER_CAPTURE = 18
    }
}
