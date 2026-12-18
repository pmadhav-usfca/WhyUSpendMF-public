package com.whyuspendmf.app.data

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.whyuspendmf.app.core.OcrLine
import com.whyuspendmf.app.core.Offers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reads offers from a screenshot of a bank's offers page (Chase Offers, Capital One Offers…).
 * Text recognition runs on the phone with the model bundled in the app; the picture never leaves the device.
 */
object OfferScanner {
    suspend fun scan(ctx: Context, uri: Uri): List<Pair<String, String>> {
        val image = InputImage.fromFilePath(ctx, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            val lines = text.textBlocks.flatMap { b -> b.lines }.mapNotNull { l ->
                val r = l.boundingBox ?: return@mapNotNull null
                OcrLine(l.text, r.left, r.top, r.right, r.bottom)
            }
            return Offers.fromScreenshot(lines)
        } finally {
            recognizer.close()
        }
    }
}
