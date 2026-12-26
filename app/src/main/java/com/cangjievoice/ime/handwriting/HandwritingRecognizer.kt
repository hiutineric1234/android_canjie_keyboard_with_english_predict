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
    private val preparation = HandwritingModelPreparation()
    private val pendingResults = mutableMapOf<Any, (List<String>) -> Unit>()

    fun ensureModelReady(
        onStatus: (String) -> Unit,
        onReady: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (recognizer != null) {
            onReady()
            return
        }
        if (!preparation.begin(onStatus, onReady, onError)) return

        val resolvedModel = model ?: resolveModel()?.also { model = it }
        if (resolvedModel == null) {
            preparation.fail("找不到中文手寫模型")
            return
        }

        val check = try {
            RemoteModelManager.getInstance().isModelDownloaded(resolvedModel)
        } catch (_: Exception) {
            preparation.fail("無法檢查手寫模型狀態")
            return
        }
        check.addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                preparation.fail("無法檢查手寫模型狀態")
            } else if (task.result == true) {
                initClient(resolvedModel)
            } else if (preparation.startDownload()) {
                downloadModel(resolvedModel)
            }
        }
    }

    private fun downloadModel(model: DigitalInkRecognitionModel) {
        val error = "下載失敗，請確認網絡連線後重試"
        val download = try {
            RemoteModelManager.getInstance().download(model, DownloadConditions.Builder().build())
        } catch (_: Exception) {
            preparation.fail(error)
            return
        }
        download.addOnCompleteListener { task ->
            if (task.isSuccessful) initClient(model) else preparation.fail(error)
        }
    }

    fun recognize(ink: Ink, onResult: (List<String>) -> Unit) {
        if (preparation.closed) return
        val client = recognizer ?: run {
            onResult(emptyList())
            return
        }
        val recognition = try {
            client.recognize(ink)
        } catch (_: Exception) {
            onResult(emptyList())
            return
        }
        // The task keeps only a token, so close() can release callbacks holding editor views.
        val token = Any()
        pendingResults[token] = onResult
        recognition.addOnCompleteListener { task ->
            val deliver = pendingResults.remove(token) ?: return@addOnCompleteListener
            val candidates = if (task.isSuccessful) task.result?.candidates.orEmpty() else emptyList()
            val list = candidates
                .mapNotNull { it.text.trim().takeIf { s -> s.isNotEmpty() } }
                .distinct()
                .take(12)
            deliver(list)
        }
    }

    private fun initClient(m: DigitalInkRecognitionModel) {
        preparation.finish {
            recognizer = DigitalInkRecognition.getClient(
                DigitalInkRecognizerOptions.builder(m).build()
            )
        }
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
        preparation.close()
        pendingResults.clear()
        val client = recognizer
        recognizer = null
        try {
            client?.close()
        } catch (_: Exception) {
        }
    }
}

/** The IME and ML Kit completion listeners run on the main thread. */
internal class HandwritingModelPreparation {
    private class Callbacks(val status: (String) -> Unit, val ready: () -> Unit, val error: (String) -> Unit)

    private var pending: Callbacks? = null
    var closed = false
        private set

    // A new handwriting panel takes over the existing model check or download.
    fun begin(status: (String) -> Unit, ready: () -> Unit, error: (String) -> Unit): Boolean {
        if (closed) return false
        val start = pending == null
        pending = Callbacks(status, ready, error)
        if (!start) status("正在準備手寫模型…")
        return start
    }

    fun startDownload(): Boolean {
        pending?.status?.invoke("首次下載手寫模型（約 20MB）…")
        return pending != null
    }

    fun finish(createClient: () -> Unit) {
        val callbacks = pending ?: return
        pending = null
        try {
            createClient()
        } catch (_: Exception) {
            callbacks.error("無法啟動手寫辨識，請重試")
            return
        }
        callbacks.ready()
    }

    fun fail(message: String) {
        val callbacks = pending ?: return
        pending = null
        callbacks.error(message)
    }

    fun close() {
        closed = true
        pending = null
    }
}
