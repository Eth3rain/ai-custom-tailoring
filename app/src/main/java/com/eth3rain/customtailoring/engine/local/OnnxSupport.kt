package com.eth3rain.customtailoring.engine.local

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.OrtSession.SessionOptions
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.ModelInfo
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "OnnxLocal"

/** ONNX Runtime 的环境和按模型路径缓存的会话。会话创建较慢，整个应用只创建一次。 */
internal object OnnxSessions {
    val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    private val sessions = ConcurrentHashMap<String, OrtSession>()

    private val lock = Any()

    fun acquire(modelPath: String): OrtSession = sessions[modelPath] ?: synchronized(lock) {
        sessions.getOrPut(modelPath) {
            val options = SessionOptions().apply { setIntraOpNumThreads(4) }
            environment.createSession(modelPath, options)
        }
    }

    /** 模型被删除或替换后调用。 */
    fun release(modelPath: String) {
        synchronized(lock) {
            sessions.remove(modelPath)?.close()
        }
    }
}

/**
 * 把张量的值按行主序展平成 FloatArray。
 * ORT 可能返回 FloatBuffer、float[] 或多维数组 float[][]，这里统一处理；不是 float 张量时返回 null。
 */
internal fun tensorFloats(tensor: OnnxTensor): FloatArray? = when (val value = tensor.getValue()) {
    is FloatBuffer -> FloatArray(value.remaining()).also { value.duplicate().get(it) }
    is FloatArray -> value
    is Array<*> -> flattenFloats(value).toFloatArray()
    else -> {
        Log.w(TAG, "模型输出的不是 float 张量，无法读取：${value?.javaClass?.name}")
        null
    }
}

/** 把任意嵌套层数的 float 数组按行主序展平。 */
internal fun flattenFloats(value: Any?): List<Float> {
    val out = ArrayList<Float>(32)
    flattenInto(out, value)
    return out
}

private fun flattenInto(out: MutableList<Float>, value: Any?) {
    when (value) {
        is FloatArray -> out.addAll(value.asIterable())
        is Array<*> -> value.forEach { flattenInto(out, it) }
    }
}

/** 读取张量里展平后第 [index] 个浮点数；越界或类型不符时返回 null。 */
internal fun floatAt(tensor: OnnxTensor, index: Int): Float? = tensorFloats(tensor)?.getOrNull(index)

/** 把照片读成已校正方向的位图，最长边不超过 [maxEdge]。 */
internal fun decodeUpright(path: String, maxEdge: Int = 2048): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
    val decoded = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    val degrees = when (
        ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    ) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    if (degrees == 0f) return decoded
    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true)
    if (rotated !== decoded) decoded.recycle()
    return rotated
}

/** 按模型约定把位图转成输入张量。 */
internal object OnnxTensors {

    fun image(env: OrtEnvironment, bitmap: Bitmap, info: ModelInfo): OnnxTensor {
        val width = info.inputWidth.coerceAtLeast(1)
        val height = info.inputHeight.coerceAtLeast(1)
        val channels = info.channels.coerceIn(1, 3)
        val scaled = if (bitmap.width == width && bitmap.height == height) bitmap else Bitmap.createScaledBitmap(bitmap, width, height, true)
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()

        val mean = info.mean
        val std = info.std
        val plane = width * height
        val data = FloatArray(channels * plane)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = pixels[y * width + x]
                for (channel in 0 until channels) {
                    val raw = when {
                        channels == 1 -> (0.299 * Color.red(pixel) + 0.587 * Color.green(pixel) + 0.114 * Color.blue(pixel)) / 255.0
                        channel == 0 -> Color.red(pixel) / 255.0
                        channel == 1 -> Color.green(pixel) / 255.0
                        else -> Color.blue(pixel) / 255.0
                    }
                    val m = mean.getOrElse(channel) { mean.lastOrNull() ?: 0.0 }
                    val s = std.getOrElse(channel) { std.lastOrNull() ?: 1.0 }.takeIf { it != 0.0 } ?: 1.0
                    val value = ((raw - m) / s).toFloat()
                    val index = if (info.layoutNCHW) channel * plane + y * width + x else (y * width + x) * channels + channel
                    data[index] = value
                }
            }
        }
        val shape = if (info.layoutNCHW) {
            longArrayOf(1, channels.toLong(), height.toLong(), width.toLong())
        } else {
            longArrayOf(1, height.toLong(), width.toLong(), channels.toLong())
        }
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape)
    }

    /** 身体数据组成的特征向量：按 [MeasureId] 的顺序，数值除以 100。 */
    fun vector(env: OrtEnvironment, values: List<Double>): OnnxTensor {
        val data = FloatArray(values.size) { (values[it] / 100.0).toFloat() }
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1, values.size.toLong()))
    }
}
