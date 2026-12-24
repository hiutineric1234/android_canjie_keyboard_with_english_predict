package com.cangjievoice.ime.handwriting

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink

/**
 * Offline handwriting recognizer backed by Google ML Kit Digital Ink Recognition.
 * Uses Traditional Chinese (Hong Kong / Taiwan) model with zero API key required.
 */
class HandwritingRecognizer {

    private var model: DigitalInkRecognitionModel? = null
    private var recognizer: DigitalInkRecognizer? = null
    private var isDownloading = false
    private var isReady = false

    fun ensureModelReady(
        onStatus: (String) -> Unit,
        onReady: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (isReady && recognizer != null) {
            onReady()
            return
        }
        if (isDownloading) {
            onStatus("正在下載手寫模型…")
            return
        }

        val resolvedModel = model ?: resolveModel()?.also { model = it }
        if (resolvedModel == null) {
            onError("找不到中文手寫模型")
            return
        }

        val modelManager = RemoteModelManager.getInstance()
        modelManager.isModelDownloaded(resolvedModel)
            .addOnSuccessListener { downloaded ->
                if (downloaded) {
                    initClient(resolvedModel)
                    onReady()
                } else {
                    isDownloading = true
                    onStatus("首次下載手寫模型（約 20MB）…")
                    val conditions = DownloadConditions.Builder().build()
                    modelManager.download(resolvedModel, conditions)
                        .addOnSuccessListener {
                            isDownloading = false
                            initClient(resolvedModel)
                            onReady()
                        }
                        .addOnFailureListener {
                            isDownloading = false
                            onError("下載失敗，請確認網絡連線後重試")
                        }
                }
            }
            .addOnFailureListener {
                onError("無法檢查手寫模型狀態")
            }
    }

    fun recognize(ink: Ink, onResult: (List<String>) -> Unit) {
        val client = recognizer ?: run {
            onResult(emptyList())
            return
        }
        client.recognize(ink)
            .addOnSuccessListener { result ->
                val list = result.candidates
                    .mapNotNull { it.text.trim().takeIf { s -> s.isNotEmpty() } }
                    .distinct()
                    .take(12)
                onResult(list)
            }
            .addOnFailureListener {
                onResult(emptyList())
            }
    }

    private fun initClient(m: DigitalInkRecognitionModel) {
        if (recognizer == null) {
            recognizer = DigitalInkRecognition.getClient(
                DigitalInkRecognizerOptions.builder(m).build()
            )
        }
        isReady = true
    }

    private fun resolveModel(): DigitalInkRecognitionModel? {
        val tags = listOf("zh-Hani-HK", "zh-Hani-TW", "zh-Hani")
        for (tag in tags) {
            val id = try {
                DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag)
            } catch (_: Exception) {
                null
            }
            if (id != null) {
                return DigitalInkRecognitionModel.builder(id).build()
            }
        }
        return null
    }

    fun close() {
        try {
            recognizer?.close()
        } catch (_: Exception) {
        }
        recognizer = null
        isReady = false
        isDownloading = false
    }
}
