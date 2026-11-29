package com.eth3rain.customtailoring.ui.tryon

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.Window
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.PatternResult
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.engine.PatternMath
import com.eth3rain.customtailoring.render3d.BodyProfile
import com.eth3rain.customtailoring.render3d.BodyProfiles
import com.eth3rain.customtailoring.render3d.GarmentShape
import com.eth3rain.customtailoring.render3d.GarmentShapes
import com.eth3rain.customtailoring.render3d.ViewPreset
import com.eth3rain.customtailoring.ui.components.displayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TryOnUiState(
    val loaded: Boolean = false,
    val recordMissing: Boolean = false,
    val recordName: String = "",
    val hasPattern: Boolean = false,
    val hasMeasurements: Boolean = false,
    val measurements: BodyMeasurements? = null,
    val body: BodyProfile? = null,
    val spec: PatternSpec = PatternSpec(),
    val garment: GarmentShape? = null,
    val garmentModelPath: String? = null,
    val showGarment: Boolean = true,
    val showMarks: Boolean = true,
    val preset: ViewPreset = ViewPreset.FRONT,

    /** 每次点预设视角时加一，让相机回到初始位置。 */
    val viewNonce: Int = 0,

    val capturing: Boolean = false,
    val captureResult: String? = null,
)

class TryOnViewModel(
    private val container: AppContainer,
    private val recordId: String,
) : ViewModel() {

    private val _state = MutableStateFlow(TryOnUiState())
    val state: StateFlow<TryOnUiState> = _state.asStateFlow()

    /** 记录里填的性别，推算衣长时要用。 */
    private var sex: Sex = Sex.UNSPECIFIED

    init {
        viewModelScope.launch {
            val record = container.records.get(recordId)
            if (record == null) {
                _state.update { it.copy(loaded = true, recordMissing = true) }
                return@launch
            }
            sex = record.hints.sex
            val measurements = record.measurements
            val pattern: PatternResult? = record.pattern
            _state.update {
                it.copy(
                    loaded = true,
                    recordName = record.displayName(),
                    hasPattern = pattern != null,
                    hasMeasurements = measurements?.isEmpty == false,
                    measurements = measurements,
                    body = BodyProfiles.from(measurements ?: BodyMeasurements(), sex),
                    spec = pattern?.spec ?: PatternSpec(),
                    garmentModelPath = pattern?.garmentModelPath,
                )
            }
            rebuildGarment()
        }
    }

    /** 按当前的款式和身体重新生成服装外壳。 */
    private fun rebuildGarment() {
        val current = _state.value
        val body = current.body ?: return
        val spec = current.spec
        val length = PatternMath.sizeSpec(current.measurements ?: BodyMeasurements(), sex, spec)
            .firstOrNull { it.name == "衣长" || it.name == "裙长" || it.name == "裤长" }
            ?.valueCm
            ?.div(100.0)
            ?.toFloat()
        _state.update { it.copy(garment = GarmentShapes.from(body, spec, length)) }
    }

    fun setColor(argb: Long) {
        _state.update { it.copy(spec = it.spec.copy(colorArgb = argb)) }
    }

    fun toggleGarment() = _state.update { it.copy(showGarment = !it.showGarment) }

    fun toggleMarks() = _state.update { it.copy(showMarks = !it.showMarks) }

    fun lookFrom(preset: ViewPreset) = _state.update { it.copy(preset = preset, viewNonce = it.viewNonce + 1) }

    /** 把当前画面（含三维画布）保存到相册。 */
    fun capture(window: Window) {
        if (_state.value.capturing) return
        _state.update { it.copy(capturing = true, captureResult = null) }
        viewModelScope.launch {
            val message = try {
                val bitmap = copyWindow(window)
                val saved = withContext(Dispatchers.IO) { saveImage(container.appContext, bitmap) }
                bitmap.recycle()
                "已保存：$saved"
            } catch (e: Exception) {
                "截图失败：${e.message ?: "未知原因"}"
            }
            _state.update { it.copy(capturing = false, captureResult = message) }
        }
    }

    fun clearCaptureResult() = _state.update { it.copy(captureResult = null) }

    private suspend fun copyWindow(window: Window): Bitmap = suspendCancellableCoroutine { continuation ->
        val view = window.decorView
        val bitmap = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        PixelCopy.request(window, bitmap, { result ->
            if (result == PixelCopy.SUCCESS) {
                continuation.resume(bitmap)
            } else {
                bitmap.recycle()
                continuation.resumeWithException(IllegalStateException("系统无法读取当前画面（代码 $result）"))
            }
        }, Handler(Looper.getMainLooper()))
    }

    /** Android 10 及以上写进系统相册；更早的系统写进应用专属目录，不需要额外权限。 */
    private fun saveImage(context: Context, bitmap: Bitmap): String {
        val name = "tryon_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/量体成衣")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("无法创建相册条目")
            resolver.openOutputStream(uri)?.use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            }
            return "Pictures/量体成衣/$name"
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "量体成衣").apply { mkdirs() }
        File(dir, name).outputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) }
        return dir.path
    }
}
