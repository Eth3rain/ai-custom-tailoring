package com.eth3rain.customtailoring.ui.flow

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowRules
import com.eth3rain.customtailoring.domain.MeasureEdits
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.TailoringGateway
import com.eth3rain.customtailoring.domain.UserProfile
import com.eth3rain.customtailoring.export.ExportData
import com.eth3rain.customtailoring.export.ExportFiles
import com.eth3rain.customtailoring.export.ExportFormat
import com.eth3rain.customtailoring.export.FlowExporter
import com.eth3rain.customtailoring.flow.TailoringRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 量体数据卡上的改动同步给大模型的进度。 */
enum class MeasureSync {
    /** 没有要同步的改动。 */
    NONE,

    /** 刚改过。停手片刻后合并成一句话发给模型。 */
    PENDING,

    /** 已经发给模型，等它回复。 */
    SYNCING,

    /** 模型已经按新的数据回复。 */
    SYNCED,

    /** 这一轮出错或没有模型可用，改动还没有告诉模型。 */
    FAILED,
}

data class FlowUiState(
    val loaded: Boolean = false,
    /** 这条记录已经不存在。 */
    val missing: Boolean = false,
    val stage: FlowStage = FlowStage.INFO,
    val profile: FlowProfile = FlowProfile(),
    val measurements: BodyMeasurements? = null,
    val pattern: FlowPattern? = null,
    val exports: List<String> = emptyList(),
    val messages: List<FlowMessage> = emptyList(),
    val input: String = "",
    val busy: Boolean = false,
    /** 这次对话用的是云端的大模型，还是演示实现。 */
    val gatewayKind: EngineKind? = null,
    val usedDemo: Boolean = false,
    val unavailableReason: String? = null,
    val unavailableAction: EngineAction? = null,
    /** 「我的 → 个人资料」里现在的内容，用来判断对话里确认的资料存没存进去。 */
    val userProfile: UserProfile = UserProfile(),
    val measureSync: MeasureSync = MeasureSync.NONE,
    /** 记录的名字和创建时间，导出文件时写进去。 */
    val recordName: String = "",
    val createdAt: Long = 0,
    /** 正在导出的格式；没有在导出时是 null。 */
    val exporting: ExportFormat? = null,
    /** 最近一次导出的结果：成功了是存下来的文件名，失败了是原因。 */
    val exportNotice: String? = null,
    val exportFailed: Boolean = false,
) {
    /** 存进记录、发给模型的状态：不带出错的提示，也不带还在输出中的那一条。 */
    fun toFlowState(): FlowState = FlowState(
        stage = stage,
        profile = profile,
        measurements = measurements,
        pattern = pattern,
        exports = exports,
        messages = messages.filterNot { it.error || it.streaming },
    )
}

/**
 * 对话流程页的状态机。选完照片、通过检查之后进来，和大模型一问一答地完成
 * 资料 → 量体 → 制版 → 试穿 → 保存。每一轮的把关规则在 [FlowRules]，这里只负责调度和存盘。
 */
class FlowViewModel(
    private val container: AppContainer,
    private val recordId: String,
) : ViewModel() {

    private val _state = MutableStateFlow(FlowUiState())
    val state: StateFlow<FlowUiState> = _state.asStateFlow()

    private var photos: List<String> = emptyList()

    private var nextId = 1L

    private var job: Job? = null

    /** 上一轮模型想进入下一阶段、被拦下的原因，随下一次请求告诉模型。 */
    private var blocked: String? = null

    /** 最近一次发出去的用户消息，出错时用它重试。 */
    private var lastUser: FlowMessage? = null

    /** 带了参考图或勾勒图、模型还没有给出制版数据的那一轮：来源 → 图片。 */
    private var pendingOrigin: Pair<PatternSource, List<String>>? = null

    /** 量体卡上改过、还没告诉模型的项：项 → 用户改成的值。按改动的先后排列。 */
    private val unsent = LinkedHashMap<MeasureId, Double>()

    /** 已经告诉模型、还没得到回复的那几项。模型回数据时以它们为准，直到这一轮成功结束。 */
    private val told = LinkedHashMap<MeasureId, Double>()

    /** 停手片刻后再把改动告诉模型；连着按几下只算一轮。 */
    private var syncJob: Job? = null

    /** 这条记录的对话里有没有演示实现给出的量体或制版数据。演示过一次就一直记着，存盘时写进记录，导出的文件里要标明。 */
    private var demoData = false

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        container.profile.ensureLoaded()
        val record = container.records.get(recordId)
        if (record == null) {
            _state.update { it.copy(loaded = true, missing = true) }
            return
        }
        photos = record.photoPaths
        demoData = record.demoData
        val saved = record.flow
        if (saved == null || saved.messages.isEmpty()) {
            // 新开始一次对话：资料先带上这条记录的辅助信息（旧版本量体时填的），缺的项再用「我的 → 个人资料」里填过的
            val profile = saved?.profile?.takeIf { it != FlowProfile() } ?: FlowProfile.from(record.hints, container.profile.current())
            _state.value = FlowUiState(
                loaded = true,
                recordName = record.name,
                createdAt = record.createdAt,
                stage = saved?.stage ?: FlowStage.INFO,
                profile = profile,
                measurements = saved?.measurements,
                pattern = saved?.pattern,
                exports = saved?.exports.orEmpty(),
                userProfile = container.profile.current(),
            )
            deliver(FlowMessage(nextId++, FlowRole.USER, FlowRequest.OPENING))
        } else {
            nextId = saved.messages.maxOf { it.id } + 1
            // 上次没等到回复的那一句还能重试
            lastUser = saved.messages.lastOrNull { it.role == FlowRole.USER }
            _state.value = FlowUiState(
                loaded = true,
                recordName = record.name,
                createdAt = record.createdAt,
                stage = saved.stage,
                profile = saved.profile,
                measurements = saved.measurements,
                pattern = saved.pattern,
                exports = saved.exports,
                messages = saved.messages,
                userProfile = container.profile.current(),
            )
        }
    }

    fun setInput(value: String) = _state.update { it.copy(input = value) }

    /** 固定的「下一步」按钮。 */
    fun advance() = send(ADVANCE_TEXT)

    fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || _state.value.busy) return
        deliver(FlowMessage(nextId++, FlowRole.USER, text))
    }

    /** 把上一句再发一遍。 */
    fun retry() {
        val again = lastUser ?: return
        if (_state.value.busy) return
        _state.update { it.copy(messages = it.messages.filterNot { message -> message.error }) }
        deliver(again.copy(id = nextId++))
    }

    // ───────────────────────── 保存 ─────────────────────────

    /** 导出用的那份数据。量体和制版的数据都出来了才有东西可存。 */
    private fun exportData(now: Long = System.currentTimeMillis()): ExportData? {
        val state = _state.value
        val measurements = state.measurements ?: return null
        val pattern = state.pattern ?: return null
        return ExportData(
            recordName = state.recordName,
            createdAt = state.createdAt,
            exportedAt = now,
            profile = state.profile,
            measurements = measurements,
            pattern = pattern,
            // 演示实现给出的数据导出后要标明，免得被当成真实的量体结果
            demo = demoData,
        )
    }

    /** 系统的「保存到」对话框里预先填好的文件名。没有可存的数据时返回 null，页面就不弹对话框。 */
    fun suggestedFileName(format: ExportFormat): String? = exportData()?.let { FlowExporter.suggestedFileName(it, format) }

    /**
     * 用户在系统「保存到」里选好了位置：把数据按 [format] 写到 [uri]。
     * 结果提示里说的是实际存下来的文件名：对话框里可以改名，所以写完后问一下存到的位置，
     * 问不到才是 [fileName]（页面在弹对话框前用 [suggestedFileName] 算好的那个）。
     * 画图和写文件在 IO 线程上做，结果写进 [FlowUiState.exportNotice]。
     */
    fun export(format: ExportFormat, uri: Uri, fileName: String) {
        val data = exportData() ?: return
        if (_state.value.exporting != null) return
        _state.update { it.copy(exporting = format, exportNotice = null, exportFailed = false) }
        viewModelScope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    ExportFiles.write(container.appContext, data, format, uri)
                    ExportFiles.displayName(container.appContext, uri, fileName)
                }
            }
            _state.update {
                it.copy(
                    exporting = null,
                    exportFailed = outcome.isFailure,
                    exportNotice = outcome.fold(
                        onSuccess = { name -> "已保存：$name" },
                        onFailure = { "保存失败：${it.message ?: "请换一个位置再试"}" },
                    ),
                )
            }
        }
    }

    // ───────────────────────── 量体数据卡上的加减 ─────────────────────────

    /**
     * 在量体数据卡上加减一项。改动立刻生效，三维人体跟着变；停手片刻后合并成一句话告诉模型。
     * 只在量体阶段有效，之后的量体数据是定下来的结果。
     */
    fun adjust(id: MeasureId, delta: Double) {
        val state = _state.value
        val measurements = state.measurements ?: return
        if (state.stage != FlowStage.MEASURE) return
        val next = MeasureEdits.adjust(measurements, id, delta)
        if (next == measurements) return
        unsent[id] = requireNotNull(next[id])
        _state.update { it.copy(measurements = next, measureSync = MeasureSync.PENDING) }
        viewModelScope.launch { persist(_state.value.toFlowState()) }
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            delay(SYNC_DELAY_MS)
            tellModel()
        }
    }

    /** 把量体卡上的改动告诉模型。模型正忙时先攒着，等这一轮结束再发。 */
    private fun tellModel() {
        if (unsent.isEmpty() || _state.value.busy) return
        val edits = LinkedHashMap(unsent)
        unsent.clear()
        told.putAll(edits)
        deliver(FlowMessage(nextId++, FlowRole.USER, MeasureEdits.message(edits), viaModule = true))
    }

    /**
     * 一轮结束，更新量体卡上的同步进度。
     * 同步的那一轮失败了就等用户点重试，不自动重发；这一轮进行时用户又改了的话，接着告诉模型。
     */
    private fun afterRound(reply: FlowMessage) {
        val syncing = _state.value.measureSync == MeasureSync.SYNCING
        when {
            syncing && reply.error -> _state.update { it.copy(measureSync = MeasureSync.FAILED) }
            unsent.isNotEmpty() && syncJob?.isActive != true -> tellModel()
            syncing -> _state.update { it.copy(measureSync = MeasureSync.SYNCED) }
        }
    }

    // ───────────────────────── 个人资料 ─────────────────────────

    /** 把对话里确认的性别、身高、体重存进「我的 → 个人资料」，下次量体可以直接采用。 */
    fun saveProfile() {
        val flow = _state.value.profile
        if (!flow.confirmed) return
        viewModelScope.launch {
            container.profile.update {
                it.copy(sex = flow.sex, heightCm = flow.heightCm, weightKg = flow.weightKg, age = flow.age ?: it.age)
            }
            _state.update { it.copy(userProfile = container.profile.current()) }
        }
    }

    // ───────────────────────── 附件：相册、拍照和勾勒 ─────────────────────────

    fun newCaptureTarget(): PhotoStore.CaptureTarget = container.photos.newCaptureTarget()

    fun discardCapture(target: PhotoStore.CaptureTarget) = container.photos.discardCapture(target)

    /** 带着图片发一句；输入框里有文字就一起发。 */
    fun addFromUris(uris: List<Uri>) {
        if (uris.isEmpty() || _state.value.busy) return
        viewModelScope.launch {
            val paths = uris.take(MAX_ATTACHMENTS).mapNotNull { container.photos.import(it) }
            if (paths.isNotEmpty()) {
                deliver(FlowMessage(nextId++, FlowRole.USER, _state.value.input.trim(), imagePaths = paths), PatternSource.REFERENCE)
            }
        }
    }

    fun addFromCapture(target: PhotoStore.CaptureTarget) {
        if (_state.value.busy) return
        viewModelScope.launch {
            val imported = container.photos.importFile(target.file.path)
            container.photos.discardCapture(target)
            if (imported != null) {
                deliver(FlowMessage(nextId++, FlowRole.USER, _state.value.input.trim(), imagePaths = listOf(imported)), PatternSource.REFERENCE)
            }
        }
    }

    /**
     * 勾勒页画完了：线条已经存成图片，连同品类和要求一起发给模型。
     * 模型还在回上一句时先等着，回完了再发，勾勒不会丢。
     */
    fun addSketch(bitmap: Bitmap, text: String) {
        viewModelScope.launch {
            // 存盘不在半路被打断：存了一半又拿不到路径，会留下没人引用的文件
            val path = withContext(Dispatchers.IO + NonCancellable) { container.photos.savePng(bitmap, "sketch") }
            try {
                _state.first { !it.busy }
            } catch (e: CancellationException) {
                // 没等到模型回完就离开了对话页：这张图没人引用了
                container.photos.delete(path)
                throw e
            }
            deliver(FlowMessage(nextId++, FlowRole.USER, text, imagePaths = listOf(path)), PatternSource.SKETCH)
        }
    }

    // ───────────────────────── 一轮对话 ─────────────────────────

    /**
     * 发出用户的一句话并等模型回复。[source] 是这一句带了参考图（[PatternSource.REFERENCE]）
     * 还是勾勒图（[PatternSource.SKETCH]），没有带图时为 null。
     */
    private fun deliver(user: FlowMessage, source: PatternSource? = null) {
        if (_state.value.busy) return
        lastUser = user
        // 用户自己发了话，之前在量体卡上改的那几项就不用再替他守着了
        if (!user.viaModule) told.clear()
        if (user.viaModule) _state.update { it.copy(measureSync = MeasureSync.SYNCING) }
        val pending = FlowMessage(nextId++, FlowRole.ASSISTANT, viaModule = user.viaModule, streaming = true)
        _state.update {
            it.copy(
                messages = it.messages + user + pending,
                input = "",
                busy = true,
                unavailableReason = null,
                unavailableAction = null,
            )
        }
        // 带了图片的这一句先存盘：图片文件从此有记录引用着，这一轮中途中断也不会留下没人管的文件
        if (user.imagePaths.isNotEmpty()) viewModelScope.launch { persist(_state.value.toFlowState()) }
        job = viewModelScope.launch {
            when (val resolved = container.tailoring.resolve()) {
                is TailoringRouter.Resolved.Unavailable -> {
                    // 这一问一答都收不回来时，刚为它导入的图片也删掉
                    user.imagePaths.forEach { container.photos.delete(it) }
                    _state.update {
                        it.copy(
                            // 没有模型可用时把这一问一答都收回来，输入框里的字留着
                            messages = it.messages.filterNot { message -> message.id == pending.id || message.id == user.id },
                            busy = false,
                            input = if (user.text == FlowRequest.OPENING || user.imagePaths.isNotEmpty() || user.viaModule) "" else user.text,
                            unavailableReason = resolved.reason,
                            unavailableAction = resolved.action,
                            measureSync = if (user.viaModule) MeasureSync.FAILED else it.measureSync,
                        )
                    }
                }

                is TailoringRouter.Resolved.Ready -> stream(resolved.gateway, pending, user, source, usedDemo = false)
                is TailoringRouter.Resolved.DemoFallback -> stream(resolved.gateway, pending, user, source, usedDemo = true)
            }
        }
    }

    private suspend fun stream(gateway: TailoringGateway, pending: FlowMessage, user: FlowMessage, source: PatternSource?, usedDemo: Boolean) {
        val before = _state.value
        val history = before.messages.filter {
            it.id != pending.id && it.id != user.id && !it.error && it.role != FlowRole.NOTICE
        }
        val request = FlowRequest(
            state = before.toFlowState().copy(messages = emptyList()),
            photos = photos,
            history = history,
            message = user,
            blocked = blocked.also { blocked = null },
        )
        var block: FlowBlock? = null

        fun patch(change: (FlowMessage) -> FlowMessage) {
            _state.update { s -> s.copy(messages = s.messages.map { if (it.id == pending.id) change(it) else it }) }
        }

        try {
            gateway.chat(request).collect { event ->
                when (event) {
                    is FlowEvent.Token -> patch { it.copy(text = it.text + event.text) }
                    is FlowEvent.Block -> block = event.block
                    FlowEvent.Done -> patch { it.copy(streaming = false) }
                    is FlowEvent.Error -> patch { it.copy(streaming = false, error = true, text = event.message) }
                }
            }
        } catch (e: CancellationException) {
            patch { it.copy(streaming = false) }
            throw e
        } catch (e: Exception) {
            patch { it.copy(streaming = false, error = true, text = e.message ?: "连接失败，请稍后再试") }
        } finally {
            _state.update { it.copy(busy = false, gatewayKind = gateway.kind, usedDemo = usedDemo) }
        }

        val reply = _state.value.messages.firstOrNull { it.id == pending.id } ?: return
        // 演示实现给出的量体或制版数据马上并进状态：从这一刻起这条记录里就有了演示数据
        if (usedDemo && !reply.error && (block?.measurements != null || block?.pattern != null)) demoData = true
        settle(before.toFlowState().copy(messages = emptyList()), block, reply, user, source)
        afterRound(reply)
    }

    /**
     * 一轮结束：把数据块并入状态，再决定放不放行模型声明的阶段，最后存盘。
     * 回复出错时对话原样存下来，下次进来还能重试；被拦下时插一条提示，并把原因留给下一次请求。
     * [block] 为空表示这一轮模型只说了话，没有附带数据。
     * [user] 是用户这一轮发的那句；带了参考图或勾勒图（[source]）时，款式来源和图片由应用记在制版数据上。
     */
    private suspend fun settle(base: FlowState, block: FlowBlock?, reply: FlowMessage, user: FlowMessage, source: PatternSource?) {
        // 出错的这一轮不算数：数据不并入，阶段不前进
        val data = block?.takeIf { !reply.error } ?: FlowBlock()
        // 量体卡上的改动优先：模型回的量体数据里，用户改过的几项写回用户改的值
        val withData = MeasureEdits.keep(FlowRules.apply(base, data), told + unsent)
        if (!reply.error) told.clear()
        var next = withData
        var notice: String? = null
        val requested = data.stage
        if (requested != null && requested != withData.stage) {
            when (val verdict = FlowRules.check(withData.stage, requested, withData, user.text)) {
                is FlowRules.Advance.Allowed -> next = next.copy(stage = verdict.stage)
                is FlowRules.Advance.Blocked -> {
                    notice = verdict.userReason
                    blocked = verdict.reason
                }

                FlowRules.Advance.Unchanged -> Unit
            }
        }
        // 图片是应用带进对话的，这一版款式照着哪张图做由应用说了算，不靠模型转述。
        // 带图的那一轮模型没有给出制版数据时先记着，等它给出来再标上去。
        val origin = source?.let { it to user.imagePaths } ?: pendingOrigin
        val produced = if (!reply.error) next.pattern.takeIf { data.pattern != null } else null
        if (origin != null && produced != null) {
            next = next.copy(pattern = produced.copy(spec = produced.spec.copy(source = origin.first, referencePhotoPaths = origin.second)))
            pendingOrigin = null
        } else if (origin != null && source != null && !reply.error) {
            pendingOrigin = origin
        }
        val answered = if (reply.error) {
            reply
        } else {
            reply.copy(
                streaming = false,
                card = FlowCard(
                    profile = data.profile?.let { next.profile },
                    measurements = data.measurements?.let { next.measurements },
                    pattern = data.pattern?.let { next.pattern },
                    exports = data.exports.orEmpty(),
                ).takeUnless { it.isEmpty },
                suggestions = data.suggestions.filter { it.isNotBlank() }.distinct().take(MAX_SUGGESTIONS),
            )
        }
        val messages = _state.value.messages.map { if (it.id == reply.id) answered else it } +
            (notice?.let { listOf(FlowMessage(nextId++, FlowRole.NOTICE, it)) } ?: emptyList())
        val finalState = next.copy(messages = messages)
        _state.update {
            it.copy(
                stage = finalState.stage,
                profile = finalState.profile,
                measurements = finalState.measurements,
                pattern = finalState.pattern,
                exports = finalState.exports,
                messages = messages,
            )
        }
        persist(finalState)
    }

    /** 对话状态存进记录；量体和制版的结果同时写进记录原有的字段，详情页照常能看。 */
    private suspend fun persist(flow: FlowState) {
        val record = container.records.get(recordId) ?: return
        container.records.save(
            record.copy(
                flow = flow,
                hints = if (flow.profile != FlowProfile()) flow.profile.toHints() else record.hints,
                measurements = flow.measurements ?: record.measurements,
                pattern = flow.pattern?.toPatternResult() ?: record.pattern,
                demoData = demoData,
            ),
        )
    }

    private companion object {
        const val ADVANCE_TEXT = "下一步"

        /** 一次最多带几张图。 */
        const val MAX_ATTACHMENTS = 4

        /** 最多显示几条快捷回复。 */
        const val MAX_SUGGESTIONS = 4

        /** 在量体卡上停手多久之后，把改动发给模型。 */
        const val SYNC_DELAY_MS = 700L
    }
}
