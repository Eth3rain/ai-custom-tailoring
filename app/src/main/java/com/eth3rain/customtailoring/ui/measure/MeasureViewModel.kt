package com.eth3rain.customtailoring.ui.measure

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.ExamplePhoto
import com.eth3rain.customtailoring.domain.MAX_MEASURE_PHOTOS
import com.eth3rain.customtailoring.domain.PhotoDeduper
import com.eth3rain.customtailoring.domain.PhotoReviewException
import com.eth3rain.customtailoring.domain.PhotoReviewer
import com.eth3rain.customtailoring.engine.PhotoReviewRouter
import com.eth3rain.customtailoring.util.FileHashes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class MeasureUiState(
    val recordId: String? = null,
    val photoPaths: List<String> = emptyList(),
    val error: String? = null,

    /** 正在导入照片。 */
    val importing: Boolean = false,

    /** 正在检查照片是否合格。 */
    val reviewing: Boolean = false,

    /** 检查不通过的照片：路径 → 原因。 */
    val photoProblems: Map<String, String> = emptyMap(),

    /** 照片检查没能完成的原因，例如服务没有响应。 */
    val reviewError: String? = null,
    val reviewErrorAction: EngineAction? = null,
)

/**
 * 量体的第一步，也是唯一的一步：选照片，点「下一步」交给合规检查。
 * 检查通过之后，后面的量体、制版、试穿都在对话页里完成（见 [com.eth3rain.customtailoring.ui.flow.FlowViewModel]）。
 */
class MeasureViewModel(
    private val container: AppContainer,
    private val initialRecordId: String?,
) : ViewModel() {

    private val _state = MutableStateFlow(MeasureUiState(recordId = initialRecordId))
    val state: StateFlow<MeasureUiState> = _state.asStateFlow()

    private val _examples = MutableStateFlow<List<ExamplePhoto>>(emptyList())

    /** 拍摄示例：社区里作者同意用作示例的投稿照片，按动态从新到旧。 */
    val examples: StateFlow<List<ExamplePhoto>> = _examples.asStateFlow()

    private val _notices = Channel<String>(Channel.BUFFERED)

    /** 只显示一次的提示，例如「这张照片已经添加过了」。 */
    val notices: Flow<String> = _notices.receiveAsFlow()

    init {
        viewModelScope.launch {
            // 从记录进来时沿用已经选好的照片
            val photos = initialRecordId?.let { container.records.get(it) }?.photoPaths.orEmpty()
            _state.update { it.copy(photoPaths = photos) }
            // 示例照片来自社区，读一次就够：进入这一页时社区数据已经定下来了
            container.community.ensureLoaded()
            _examples.value = CommunityQueries.examplePhotos(
                container.community.posts.value,
                container.community.users.value,
            )
        }
    }

    /** 从系统相机拍照用的临时文件。 */
    fun newCaptureTarget(): PhotoStore.CaptureTarget = container.photos.newCaptureTarget()

    fun discardCapture(target: PhotoStore.CaptureTarget) = container.photos.discardCapture(target)

    fun addFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = uris.mapNotNull { container.photos.import(it) }
            acceptImported(imported, failureMessage = "没能读取这些照片，请换一张试试")
        }
    }

    fun addFromCapture(target: PhotoStore.CaptureTarget) {
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = container.photos.importFile(target.file.path)
            container.photos.discardCapture(target)
            acceptImported(listOfNotNull(imported), failureMessage = "没能读取刚拍的照片")
        }
    }

    /**
     * 把导入好的照片并入记录。和已有照片重复的不要，并用提示条告诉用户；一张都没有加进去时给出提示。
     */
    private suspend fun acceptImported(imported: List<String>, failureMessage: String) {
        if (imported.isEmpty()) {
            _state.update { it.copy(importing = false, error = failureMessage) }
            return
        }
        // 同一张照片每导入一次都会另存为新文件，路径不同，要按内容判断是否重复
        val picked = withContext(Dispatchers.IO) {
            val existing = _state.value.photoPaths.map { FileHashes.sha256(File(it)) ?: it }
            val candidates = imported.mapNotNull { path ->
                FileHashes.sha256(File(path))?.let { PhotoDeduper.Candidate(path = path, digest = it) }
            }
            PhotoDeduper.pickNew(existingDigests = existing, candidates = candidates)
        }
        // 重复的和读不出来的都不留在磁盘上
        (imported - picked.added).forEach(container.photos::delete)
        val skipped = picked.duplicates.size
        if (skipped > 0) {
            _notices.send(
                when {
                    picked.added.isEmpty() && skipped == 1 -> "这张照片已经添加过了"
                    picked.added.isEmpty() -> "这几张照片都已经添加过了"
                    else -> "已跳过 $skipped 张重复的照片"
                },
            )
        }
        if (picked.added.isEmpty()) {
            _state.update { it.copy(importing = false, error = if (skipped > 0) null else failureMessage) }
            return
        }
        val merged = (_state.value.photoPaths + picked.added).distinct()
        // 超出上限的照片不进记录，文件也随手删掉
        val photos = merged.take(MAX_MEASURE_PHOTOS)
        merged.drop(MAX_MEASURE_PHOTOS).forEach(container.photos::delete)
        if (merged.size > photos.size) {
            _notices.send("最多用 $MAX_MEASURE_PHOTOS 张照片，多出的 ${merged.size - photos.size} 张没有加入")
        }
        _state.update { it.copy(photoPaths = photos, importing = false) }
        persistDraft()
    }

    fun removePhoto(path: String) {
        _state.update { it.copy(photoPaths = it.photoPaths - path, photoProblems = it.photoProblems - path) }
        container.photos.delete(path)
        viewModelScope.launch { persistDraft() }
    }

    /** 点「下一步」：先把照片交给合规检查，通过了才进入对话；不通过留在本页并标出有问题的照片。 */
    fun next(onPassed: (String) -> Unit) {
        val current = _state.value
        if (current.reviewing || current.photoPaths.isEmpty()) return
        _state.value = current.copy(
            reviewing = true,
            photoProblems = emptyMap(),
            reviewError = null,
            reviewErrorAction = null,
        )
        viewModelScope.launch {
            when (val resolved = container.photoReviews.resolve()) {
                is PhotoReviewRouter.Resolved.Unavailable -> _state.update {
                    it.copy(
                        reviewing = false,
                        reviewError = "${resolved.reason}，暂时不能检查照片",
                        reviewErrorAction = resolved.action,
                    )
                }

                is PhotoReviewRouter.Resolved.Ready -> review(resolved.reviewer, onPassed)
                is PhotoReviewRouter.Resolved.DemoFallback -> review(resolved.reviewer, onPassed)
            }
        }
    }

    private suspend fun review(reviewer: PhotoReviewer, onPassed: (String) -> Unit) {
        try {
            val result = reviewer.review(_state.value.photoPaths)
            if (result.passed) {
                // 对话页要靠记录 id 找到照片，所以先把记录存下来
                persistDraft()
                val recordId = _state.value.recordId ?: return
                _state.update { it.copy(reviewing = false) }
                onPassed(recordId)
            } else {
                _state.update {
                    it.copy(
                        reviewing = false,
                        photoProblems = result.failures
                            .mapNotNull { failure -> failure.reason?.let { failure.path to it } }
                            .toMap(),
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PhotoReviewException) {
            _state.update { it.copy(reviewing = false, reviewError = e.message ?: "照片检查没有完成，请稍后重试") }
        } catch (e: Exception) {
            _state.update { it.copy(reviewing = false, reviewError = "照片检查没有完成：${e.message ?: "请稍后重试"}") }
        }
    }

    /** 照片存进记录，中途退出也不丢。 */
    private suspend fun persistDraft() {
        val current = _state.value
        val base = current.recordId?.let { container.records.get(it) } ?: container.records.create()
        val saved = container.records.save(base.copy(photoPaths = current.photoPaths))
        _state.update { it.copy(recordId = saved.id) }
    }
}
