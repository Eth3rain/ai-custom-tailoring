package com.eth3rain.customtailoring.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.UUID

/**
 * 把用户选中的照片转存为应用私有的、已校正方向的 JPEG。
 * 这样记录里的路径在原照片被删除后仍然有效，上传前也无需再次压缩。
 */
class PhotoStore(
    context: Context,
    photosDir: File,
) {
    private val appContext = context.applicationContext

    private val dir = photosDir.apply { mkdirs() }

    private val captureDir = File(appContext.cacheDir, "camera").apply { mkdirs() }

    private val authority = "${appContext.packageName}.fileprovider"

    /** 供系统相机写入的临时文件。 */
    class CaptureTarget(val file: File, val uri: Uri)

    /** 导入后的最长边（像素）。 */
    private val maxEdge = 1600

    /** 新建一个空的临时文件，供系统相机写入。 */
    fun newCaptureTarget(): CaptureTarget {
        val file = File(captureDir, "capture_${UUID.randomUUID()}.jpg")
        return CaptureTarget(file, FileProvider.getUriForFile(appContext, authority, file))
    }

    fun discardCapture(target: CaptureTarget) {
        target.file.delete()
    }

    /** 导入相册或相机返回的 Uri，失败返回 null。 */
    suspend fun import(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeSampled { appContext.contentResolver.openInputStream(uri) } ?: return@runCatching null
            val orientation = appContext.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            save(bitmap, orientation)
        }.getOrNull()
    }

    /** 导入一个本地文件（相机直接写出的照片），不会删除原文件。 */
    suspend fun importFile(path: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            val bitmap = decodeSampled { FileInputStream(file) } ?: return@runCatching null
            val orientation = ExifInterface(file.path)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            save(bitmap, orientation)
        }.getOrNull()
    }

    /** 把应用自己画出来的图（用户的勾勒）原样存成 PNG，线条清晰、没有压缩杂色。 */
    suspend fun savePng(bitmap: Bitmap, prefix: String): String = withContext(Dispatchers.IO) {
        val target = File(dir, "${prefix}_${UUID.randomUUID()}.png")
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        target.path
    }

    /** 删除应用照片目录下的文件，目录外的一律忽略。 */
    fun delete(path: String) {
        val file = File(path)
        if (file.canonicalPath.startsWith(dir.canonicalPath)) file.delete()
    }

    private fun save(bitmap: Bitmap, orientation: Int): String {
        val upright = rotate(bitmap, orientation)
        val scaled = capEdge(upright)
        val target = File(dir, "${UUID.randomUUID()}.jpg")
        target.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return target.path
    }

    private fun decodeSampled(open: () -> InputStream?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return open()?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun rotate(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.preScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.preScale(-1f, 1f) }
            else -> return src
        }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        if (out !== src) src.recycle()
        return out
    }

    private fun capEdge(src: Bitmap): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxEdge) return src
        val scale = maxEdge.toFloat() / longest
        val out = Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (out !== src) src.recycle()
        return out
    }
}
