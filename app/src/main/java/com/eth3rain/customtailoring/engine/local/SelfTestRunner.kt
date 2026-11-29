package com.eth3rain.customtailoring.engine.local

import ai.onnxruntime.OnnxTensor
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.eth3rain.customtailoring.domain.ModelInfo
import com.eth3rain.customtailoring.domain.ModelInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 对一个已下载的模型跑一次空输入推理，验证「加载 → 构建输入 → 推理」这条通路。 */
object SelfTestRunner {

    data class Report(val ok: Boolean, val message: String, val durationMs: Long)

    suspend fun run(file: File, info: ModelInfo): Report = withContext(Dispatchers.Default) {
        val startedAt = SystemClock.elapsedRealtime()
        try {
            val environment = OnnxSessions.environment
            val session = OnnxSessions.acquire(file.path)
            val inputName = session.inputNames.first()
            val tensor = when (info.input) {
                ModelInput.IMAGE -> {
                    val blank = Bitmap.createBitmap(
                        info.inputWidth.coerceAtLeast(1),
                        info.inputHeight.coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888,
                    ).apply { eraseColor(Color.rgb(128, 128, 128)) }
                    val created = OnnxTensors.image(environment, blank, info)
                    blank.recycle()
                    created
                }
                ModelInput.MEASUREMENTS -> OnnxTensors.vector(environment, List(11) { index -> 50.0 + index * 5.0 })
            }
            val outputs = session.run(mapOf(inputName to tensor))
            tensor.close()
            val described = outputs.use { result ->
                result.mapNotNull { (name, value) ->
                    (value as? OnnxTensor)?.let { "$name${it.info.shape.contentToString()}" }
                }
            }
            Report(
                ok = true,
                message = "推理成功，耗时 ${SystemClock.elapsedRealtime() - startedAt} ms，输出 ${described.joinToString()}",
                durationMs = SystemClock.elapsedRealtime() - startedAt,
            )
        } catch (e: Exception) {
            Report(
                ok = false,
                message = "推理失败：${e.message ?: e.javaClass.simpleName}",
                durationMs = SystemClock.elapsedRealtime() - startedAt,
            )
        }
    }
}
