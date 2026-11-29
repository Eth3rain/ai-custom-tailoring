package com.eth3rain.customtailoring.ui.pattern

import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.Fabric
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.InferenceMode
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternResult
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Style
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.BottomActions
import com.eth3rain.customtailoring.ui.components.BusyStep
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.EngineBadge
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.ExpectationCard
import com.eth3rain.customtailoring.ui.components.GarmentColorRow
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.components.PatternOverviewCard
import com.eth3rain.customtailoring.ui.components.StepContainer
import com.eth3rain.customtailoring.ui.components.PhotoGrid
import com.eth3rain.customtailoring.ui.components.actionLabel
import com.eth3rain.customtailoring.ui.components.fixAction
import com.eth3rain.customtailoring.util.Formats
import java.io.File

private const val MAX_REFERENCES = 4

@Composable
fun PatternScreen(
    recordId: String,
    onBack: () -> Unit,
    onTryOn: (String) -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm: PatternViewModel = appViewModel(key = "pattern") { PatternViewModel(it, recordId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val inferenceMode by vm.inferenceMode.collectAsStateWithLifecycle()

    var pendingCapture by remember { mutableStateOf<PhotoStore.CaptureTarget?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_REFERENCES),
    ) { uris -> vm.addReferences(uris) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val target = pendingCapture
        pendingCapture = null
        if (target != null) {
            if (saved) vm.addCapturedReference(target) else vm.discardCapture(target)
        }
    }

    fun takePhoto() {
        val target = vm.newCaptureTarget()
        pendingCapture = target
        camera.launch(target.uri)
    }

    fun fix(action: EngineAction?) = fixAction(action, onOpenModels, onOpenSettings)

    // 设计页不拦截返回，交给外层导航做整页滑动。用 PredictiveBackHandler 而不是 BackHandler，
    // 手势进行中系统才不会播放默认的窗口缩放动画。
    PredictiveBackHandler(enabled = state.step != PatternStep.DESIGN) { progress ->
        progress.collect { }
        if (state.step == PatternStep.GENERATING) vm.cancel() else vm.backToDesign()
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(
            title = "智能制版",
            onBack = {
                when (state.step) {
                    PatternStep.DESIGN -> onBack()
                    PatternStep.GENERATING -> vm.cancel()
                    PatternStep.RESULT -> vm.backToDesign()
                }
            },
        )

        when {
            !state.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            state.recordMissing -> Box(Modifier.fillMaxSize()) {
                EmptyState(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    title = "记录不存在",
                    subtitle = "它可能已经被删除",
                    modifier = Modifier.align(Alignment.Center),
                    actionLabel = "返回",
                    onAction = onBack,
                )
            }

            else -> StepContainer(
                step = state.step,
                ordinal = PatternStep::ordinal,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { step ->
                when (step) {
                    PatternStep.GENERATING -> BusyStep(
                        title = "正在制版",
                        progress = state.progress,
                        onCancel = vm::cancel,
                    )

                    PatternStep.RESULT -> ResultStep(
                        state = state,
                        onAdjust = vm::backToDesign,
                        onRegenerate = vm::generate,
                        onTryOn = { onTryOn(recordId) },
                    )

                    PatternStep.DESIGN -> DesignStep(
                        state = state,
                        inferenceMode = inferenceMode,
                        onSpec = vm::updateSpec,
                        onTakePhoto = ::takePhoto,
                        onPickPhotos = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onRemoveReference = vm::removeReference,
                        onGenerate = vm::generate,
                        onFixAction = ::fix,
                    )
                }
            }
        }
    }
}

// ─────────────────────────────── 设计 ───────────────────────────────

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DesignStep(
    state: PatternUiState,
    inferenceMode: InferenceMode,
    onSpec: ((PatternSpec) -> PatternSpec) -> Unit,
    onTakePhoto: () -> Unit,
    onPickPhotos: () -> Unit,
    onRemoveReference: (String) -> Unit,
    onGenerate: () -> Unit,
    onFixAction: (EngineAction?) -> Unit,
) {
    val spec = state.spec
    val needsReferences = spec.source == PatternSource.REFERENCE
    val canGenerate = state.expectation.unavailableReason == null && !state.importing &&
        (!needsReferences || spec.referencePhotoPaths.isNotEmpty())

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text("想要一件什么样的衣服？", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            BodySummary(state)

            Spacer(Modifier.height(20.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                PatternSource.entries.forEachIndexed { index, source ->
                    SegmentedButton(
                        selected = spec.source == source,
                        onClick = { onSpec { it.copy(source = source) } },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = PatternSource.entries.size),
                        label = { Text(source.label, maxLines = 1) },
                    )
                }
            }

            if (needsReferences) {
                Spacer(Modifier.height(20.dp))
                Text(
                    if (spec.referencePhotoPaths.isEmpty()) "添加 1 到 $MAX_REFERENCES 张你喜欢的衣服照片" else "已添加 ${spec.referencePhotoPaths.size} 张参考图",
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(8.dp))
                if (state.importing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                }
                PhotoGrid(spec.referencePhotoPaths, onRemove = onRemoveReference)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onTakePhoto, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("拍照", maxLines = 1)
                    }
                    OutlinedButton(onClick = onPickPhotos, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("相册", maxLines = 1)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "下面的要求会连同参考图一起交给 AI",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(16.dp))
            ChipGroup("品类", GarmentCategory.entries, spec.category, { it.label }) { category ->
                onSpec { it.copy(category = category) }
            }
            ChipGroup("风格", Style.entries, spec.style, { it.label }) { style ->
                onSpec { it.copy(style = style) }
            }
            ChipGroup("面料", Fabric.entries, spec.fabric, { it.label }) { fabric ->
                onSpec { it.copy(fabric = fabric) }
            }

            Text("版型", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Fit.entries.forEachIndexed { index, fit ->
                    SegmentedButton(
                        selected = spec.fit == fit,
                        onClick = { onSpec { it.copy(fit = fit) } },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = Fit.entries.size),
                        label = { Text(fit.label, maxLines = 1) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            Text("颜色", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            GarmentColorRow(
                selectedArgb = spec.colorArgb,
                onSelect = { color -> onSpec { it.copy(colorArgb = color) } },
            )
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = spec.description,
                onValueChange = { description -> onSpec { it.copy(description = description) } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("其他要求（选填）") },
                placeholder = { Text("例如：泡泡袖、过膝长度、双排扣") },
                minLines = 2,
                maxLines = 4,
                shape = MaterialTheme.shapes.medium,
            )
            Spacer(Modifier.height(16.dp))

            ExpectationCard(state.expectation, inferenceMode, onFixAction)
            state.error?.let {
                Spacer(Modifier.height(12.dp))
                ErrorNotice(
                    text = it,
                    actionLabel = state.errorAction?.let(::actionLabel),
                    onAction = { onFixAction(state.errorAction) },
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        BottomActions {
            Button(onClick = onGenerate, enabled = canGenerate, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("开始制版")
            }
        }
    }
}

/** 这条记录的身体数据摘要；没有数据时给出提示。 */
@Composable
private fun BodySummary(state: PatternUiState) {
    val measurements = state.measurements
    if (measurements.isEmpty) {
        ErrorNotice("这条记录还没有量体数据，制版时会按经验值估算。建议先完成量体。")
        return
    }
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(MeasureId.HEIGHT, MeasureId.CHEST, MeasureId.WAIST, MeasureId.HIP).forEach { id ->
            measurements[id]?.let { InfoChip("${id.label} ${Formats.value(it, id.unit, 0)}") }
        }
    }
}

@Composable
private fun <T> ChipGroup(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
            )
        }
    }
    Spacer(Modifier.height(16.dp))
}

// ─────────────────────────────── 结果 ───────────────────────────────

@Composable
private fun ResultStep(
    state: PatternUiState,
    onAdjust: () -> Unit,
    onRegenerate: () -> Unit,
    onTryOn: () -> Unit,
) {
    val pattern = state.pattern ?: return
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
        ) {
            item {
                Spacer(Modifier.height(12.dp))
                PreviewCard(pattern.previewImagePath)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EngineBadge(pattern.engine)
                    Text(
                        "耗时 ${Formats.duration(pattern.durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.usedDemo) {
                    Spacer(Modifier.height(8.dp))
                    ErrorNotice("这是演示引擎按公式算出的结果，只用于体验流程。")
                }
                Spacer(Modifier.height(16.dp))
                PatternOverviewCard(pattern, showEngine = false)
                TextButton(onClick = onRegenerate, contentPadding = PaddingValues(0.dp)) {
                    Text("用同样的要求重新生成")
                }
            }
        }
        BottomActions {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAdjust, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text("调整设计", maxLines = 1)
                }
                Button(onClick = onTryOn, modifier = Modifier.weight(1.6f).height(52.dp)) {
                    Text("去三维试穿", maxLines = 1)
                }
            }
        }
    }
}

/** 版型预览图；引擎没有给图时显示占位。 */
@Composable
private fun PreviewCard(previewImagePath: String?) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.75f)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        contentAlignment = Alignment.Center,
    ) {
        if (previewImagePath != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(previewImagePath)).build(),
                contentDescription = "版型预览图",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Outlined.ContentCut,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "引擎没有返回版型图",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
