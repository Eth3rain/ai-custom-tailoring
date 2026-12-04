package com.eth3rain.customtailoring.ui.measure

import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.ExamplePhoto
import com.eth3rain.customtailoring.domain.MAX_MEASURE_PHOTOS
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.MeasurementHints
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.BoundNumberField
import com.eth3rain.customtailoring.ui.components.BottomActions
import com.eth3rain.customtailoring.ui.components.BusyStep
import com.eth3rain.customtailoring.ui.components.EngineBadge
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.ExpectationCard
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import com.eth3rain.customtailoring.ui.components.PhotoGrid
import com.eth3rain.customtailoring.ui.components.SectionHeader
import com.eth3rain.customtailoring.ui.components.actionLabel
import com.eth3rain.customtailoring.ui.components.fixAction
import com.eth3rain.customtailoring.ui.components.StepContainer
import com.eth3rain.customtailoring.util.Formats
import java.io.File

private const val MAX_PHOTOS = MAX_MEASURE_PHOTOS

@Composable
fun MeasureScreen(
    recordId: String?,
    onBack: () -> Unit,
    onDone: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm: MeasureViewModel = appViewModel(key = "measure") { MeasureViewModel(it, recordId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val examples by vm.examples.collectAsStateWithLifecycle()

    var pendingCapture by remember { mutableStateOf<PhotoStore.CaptureTarget?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_PHOTOS),
    ) { uris -> vm.addFromUris(uris) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val target = pendingCapture
        pendingCapture = null
        if (target != null) {
            if (saved) vm.addFromCapture(target) else vm.discardCapture(target)
        }
    }

    fun takePhoto() {
        val target = vm.newCaptureTarget()
        pendingCapture = target
        camera.launch(target.uri)
    }

    fun pickPhotos() {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun fix(action: EngineAction?) = fixAction(action, onOpenSettings)

    // 「这张照片已经添加过了」这类只提示一次的消息走全局提示条
    val snackbar = LocalSnackbarHostState.current
    LaunchedEffect(vm) {
        vm.notices.collect { snackbar.showSnackbar(it) }
    }

    // 第一页不拦截返回，交给外层导航做整页滑动；后面的步骤在这里回退一步。
    // 用 PredictiveBackHandler 而不是 BackHandler：手势进行中系统不会播放默认的窗口缩放动画。
    PredictiveBackHandler(enabled = state.step != MeasureStep.PHOTOS) { progress ->
        progress.collect { }
        vm.back()
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(
            title = "AI 量体",
            onBack = { if (state.step == MeasureStep.PHOTOS) onBack() else vm.back() },
        )
        StepIndicator(state.step)

        StepContainer(
            step = state.step,
            ordinal = MeasureStep::ordinal,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { step ->
            when (step) {
                MeasureStep.PHOTOS -> CaptureStep(
                    state = state,
                    examples = examples,
                    onTakePhoto = ::takePhoto,
                    onPickPhotos = ::pickPhotos,
                    onRemove = vm::removePhoto,
                    onNext = vm::next,
                    onFixAction = ::fix,
                )
                MeasureStep.HINTS -> HintsStep(
                    state = state,
                    onHints = vm::setHints,
                    onChangePhotos = { vm.goTo(MeasureStep.PHOTOS) },
                    onStart = vm::analyze,
                    onFixAction = ::fix,
                )
                MeasureStep.ANALYZING -> BusyStep(
                    title = "正在分析照片",
                    progress = state.progress,
                    onCancel = vm::cancelAnalysis,
                )
                MeasureStep.RESULT -> ResultStep(
                    state = state,
                    onAdjust = vm::adjust,
                    onRetry = vm::analyze,
                    onSave = { vm.saveAndContinue(onDone) },
                )
            }
        }
    }
}

/** 顶栏下方的进度线，标明当前在第几步。 */
@Composable
private fun StepIndicator(step: MeasureStep) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        LinearProgressIndicator(
            progress = { (step.ordinal + 1) / MeasureStep.entries.size.toFloat() },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        val title = when (step) {
            MeasureStep.PHOTOS -> "拍摄并选择照片"
            MeasureStep.HINTS -> "确认信息"
            MeasureStep.ANALYZING -> "正在分析"
            MeasureStep.RESULT -> "量体结果"
        }
        Text(
            "第 ${step.ordinal + 1} 步 / 共 ${MeasureStep.entries.size} 步 · $title",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ─────────────────── 第一步：拍摄要点 + 选择照片 ───────────────────

/** 一条拍摄要点：标签上的短语和点开后的说明。 */
private data class ShootingTip(val icon: ImageVector, val label: String, val detail: String)

/** 示例卡片的高度。定死高度是为了首屏还能露出下面的「选择照片」。 */
private val EXAMPLE_CARD_HEIGHT = 320.dp

private val SHOOTING_TIPS = listOf(
    ShootingTip(Icons.Outlined.Checkroom, "贴身薄衣物", "穿贴身的薄衣物。宽松或厚重的衣服会把轮廓撑大，量出来会偏大"),
    ShootingTip(Icons.Outlined.Wallpaper, "纯色背景", "面向窗户或白墙，光线均匀，避免逆光和明显的阴影"),
    ShootingTip(Icons.Outlined.AccessibilityNew, "全身入镜", "自然站立，手臂微微张开离开身体，离镜头 2 到 3 米，脚也要拍进去"),
    ShootingTip(Icons.Outlined.PhotoLibrary, "加拍侧面", "至少一张正面全身照，再加一张侧面照，腰围和臀围会更准"),
)

/** 第一页：拍摄要点和选择照片在同一页里。 */
@Composable
private fun CaptureStep(
    state: MeasureUiState,
    examples: List<ExamplePhoto>,
    onTakePhoto: () -> Unit,
    onPickPhotos: () -> Unit,
    onRemove: (String) -> Unit,
    onNext: () -> Unit,
    onFixAction: (EngineAction?) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text("拍摄要点", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(2.dp))
            Text(
                if (examples.isEmpty()) {
                    "照着示意图拍，更容易量准"
                } else {
                    "左右滑动可以看示意图，以及其他用户授权分享的照片"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            ExamplePager(examples)
            Spacer(Modifier.height(16.dp))
            ShootingTips()

            Spacer(Modifier.height(28.dp))
            Text("选择照片", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "正面全身照必选，侧面照可选，最多 $MAX_PHOTOS 张",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            val canAdd = !state.importing && !state.reviewing && state.photoPaths.size < MAX_PHOTOS
            if (state.photoPaths.isEmpty()) {
                // 还没有照片时把两个入口放大，选完照片后缩成一行，把位置让给缩略图
                Button(
                    onClick = onTakePhoto,
                    enabled = canAdd,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("拍照")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onPickPhotos,
                    enabled = canAdd,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("从相册选择")
                }
            } else {
                Text("已选 ${state.photoPaths.size} 张", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(10.dp))
                PhotoGrid(state.photoPaths, onRemove = onRemove, problems = state.photoProblems)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onTakePhoto, enabled = canAdd, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("拍照", maxLines = 1)
                    }
                    OutlinedButton(onClick = onPickPhotos, enabled = canAdd, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("相册", maxLines = 1)
                    }
                }
            }

            // 导入照片需要一点时间，期间让用户知道正在处理，避免重复点击
            if (state.importing) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(
                    "正在处理照片…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.error?.let {
                Spacer(Modifier.height(12.dp))
                ErrorNotice(it)
            }
            Spacer(Modifier.height(24.dp))
        }

        BottomActions {
            // 检查照片、检查没完成、检查不通过，这三种情况都在按钮上方说明
            val problemCount = state.photoPaths.count { it in state.photoProblems }
            when {
                state.reviewing -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("正在检查照片是不是合格的全身照…", style = MaterialTheme.typography.bodyMedium)
                }

                state.reviewError != null -> ErrorNotice(
                    text = state.reviewError,
                    actionLabel = state.reviewErrorAction?.let(::actionLabel),
                    onAction = { onFixAction(state.reviewErrorAction) },
                )

                problemCount > 0 -> ErrorNotice(
                    text = "有 $problemCount 张照片不符合拍摄要求，暂时不能进入下一步。请按照片下的提示替换或移除。",
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onNext,
                enabled = state.photoPaths.isNotEmpty() && !state.importing && !state.reviewing,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("下一步") }
        }
    }
}

/**
 * 示例图，左右滑动切换：第一页固定是内置的人形示意图，
 * 后面是社区里作者同意用作拍摄示例的投稿照片，每张一页。
 */
@Composable
private fun ExamplePager(examples: List<ExamplePhoto>) {
    Column(Modifier.fillMaxWidth()) {
        val pagerState = rememberPagerState { examples.size + 1 }
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth()) { page ->
            Column {
                if (page == 0) {
                    PoseGuide(Modifier.fillMaxWidth())
                } else {
                    ExamplePhotoCard(examples[page - 1])
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (page == 0) {
                        "示意图：全身都在画面里，手臂自然分开"
                    } else {
                        examples[page - 1].let { photo ->
                            if (photo.authorId == CommunityUser.ME) "我授权用作拍摄示例的照片" else "来自「${photo.authorName}」的投稿，已授权用作拍摄示例"
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        // 只有一页（没有投稿）时不显示圆点
        if (examples.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            PagerDots(count = examples.size + 1, current = pagerState.currentPage, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun ExamplePhotoCard(photo: ExamplePhoto) {
    // 用户照片的胖瘦不一，完整显示比裁切稳妥：拍全身照时头和脚都不能少
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(EXAMPLE_CARD_HEIGHT)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(File(photo.path)).build(),
            contentDescription = "拍摄示例",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )
    }
}

/** 翻页圆点：当前页拉成长条。 */
@Composable
private fun PagerDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val selected = index == current
            Box(
                Modifier
                    .width(if (selected) 18.dp else 6.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
            )
        }
    }
}

/** 四条拍摄要点压成一行标签，点哪个看哪条的说明。 */
@Composable
private fun ShootingTips() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SHOOTING_TIPS.forEachIndexed { index, tip ->
                val active = index == selected
                val content = if (active) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(
                            if (active) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        )
                        .clickable { selected = index }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(tip.icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tip.label, style = MaterialTheme.typography.labelLarge, color = content)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            SHOOTING_TIPS[selected.coerceIn(0, SHOOTING_TIPS.lastIndex)].detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

/** 第一页的卡片：人形按原来的胖瘦比例画在正中，两侧留白。 */
@Composable
private fun PoseGuide(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(EXAMPLE_CARD_HEIGHT)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large),
    ) {
        PoseCanvas(
            Modifier
                .align(Alignment.Center)
                .fillMaxHeight()
                .aspectRatio(0.8f)
                .padding(12.dp),
        )
    }
}

/** 拍摄姿势示意：人体轮廓和三条围度参考线。 */
@Composable
private fun PoseCanvas(modifier: Modifier = Modifier) {
    val outline = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.secondary
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.028f, cap = StrokeCap.Round)

        fun limb(vararg points: Pair<Float, Float>) {
            val path = Path()
            points.forEachIndexed { index, (x, y) ->
                if (index == 0) path.moveTo(w * x, h * y) else path.lineTo(w * x, h * y)
            }
            drawPath(path, outline, style = stroke)
        }

        drawCircle(outline, radius = w * 0.07f, center = Offset(w * 0.5f, h * 0.09f), style = stroke)
        limb(0.5f to 0.16f, 0.5f to 0.19f)
        // 躯干
        limb(0.34f to 0.22f, 0.36f to 0.42f, 0.41f to 0.55f, 0.5f to 0.57f, 0.59f to 0.55f, 0.64f to 0.42f, 0.66f to 0.22f)
        limb(0.34f to 0.22f, 0.66f to 0.22f)
        // 手臂
        limb(0.34f to 0.225f, 0.25f to 0.37f, 0.2f to 0.52f)
        limb(0.66f to 0.225f, 0.75f to 0.37f, 0.8f to 0.52f)
        // 腿
        limb(0.43f to 0.56f, 0.42f to 0.75f, 0.41f to 0.94f)
        limb(0.57f to 0.56f, 0.58f to 0.75f, 0.59f to 0.94f)

        val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
        val labels = listOf(0.30f to "胸围", 0.42f to "腰围", 0.55f to "臀围")
        labels.forEach { (y, label) ->
            drawLine(guide, Offset(w * 0.1f, h * y), Offset(w * 0.9f, h * y), strokeWidth = 3f, pathEffect = dash)
            val measured = textMeasurer.measure(label, labelStyle)
            drawText(measured, topLeft = Offset(w - measured.size.width, h * y - measured.size.height - 4f))
        }
    }
}

// ─────────────────────────────── 第三步：确认信息 ───────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HintsStep(
    state: MeasureUiState,
    onHints: (MeasurementHints) -> Unit,
    onChangePhotos: () -> Unit,
    onStart: () -> Unit,
    onFixAction: (EngineAction?) -> Unit,
) {
    val hints = state.hints

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text("补充一点信息", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "都是选填项，填了能让量体结果更准确",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))

            Text("性别", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Sex.entries.forEachIndexed { index, sex ->
                    SegmentedButton(
                        selected = hints.sex == sex,
                        onClick = { onHints(hints.copy(sex = sex)) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = Sex.entries.size),
                        label = { Text(sex.label, maxLines = 1) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BoundNumberField(
                    label = "身高",
                    suffix = "cm",
                    value = hints.heightCm,
                    modifier = Modifier.weight(1f),
                    onValue = { onHints(hints.copy(heightCm = it)) },
                )
                BoundNumberField(
                    label = "体重",
                    suffix = "kg",
                    value = hints.weightKg,
                    modifier = Modifier.weight(1f),
                    onValue = { onHints(hints.copy(weightKg = it)) },
                )
            }
            Spacer(Modifier.height(12.dp))
            BoundNumberField(
                label = "年龄",
                suffix = "岁",
                value = hints.age?.toDouble(),
                integerOnly = true,
                modifier = Modifier.fillMaxWidth(0.48f),
                onValue = { onHints(hints.copy(age = it?.toInt())) },
            )
            Spacer(Modifier.height(24.dp))

            ExpectationCard(state.expectation, onFixAction)
            state.error?.let {
                Spacer(Modifier.height(12.dp))
                ErrorNotice(
                    text = it,
                    actionLabel = state.errorAction?.let(::actionLabel),
                    onAction = { onFixAction(state.errorAction) },
                )
            }
        }
        BottomActions {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onChangePhotos, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text("重新选图", maxLines = 1)
                }
                Button(
                    onClick = onStart,
                    enabled = state.expectation.unavailableReason == null,
                    modifier = Modifier.weight(1.6f).height(52.dp),
                ) { Text("开始分析") }
            }
        }
    }
}

// ─────────────────────────────── 第五步：结果 ───────────────────────────────

@Composable
private fun ResultStep(
    state: MeasureUiState,
    onAdjust: (MeasureId, Double?) -> Unit,
    onRetry: () -> Unit,
    onSave: () -> Unit,
) {
    val measurements = state.measurements ?: return
    var editing by remember { mutableStateOf<MeasureId?>(null) }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
        ) {
            item {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.engineKind?.let { EngineBadge(it) }
                    Text(
                        "耗时 ${Formats.duration(state.durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.usedDemo) {
                    Spacer(Modifier.height(12.dp))
                    ErrorNotice("这次用的是演示数据，只用于体验流程，不代表真实身材。")
                }
                Spacer(Modifier.height(16.dp))
                KeyMetrics(measurements)
            }
            item {
                SectionHeader("身体数据")
                Text(
                    "点击任意一项可以微调，也可以把不准的删掉",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
            item { EditableMeasurementCard(measurements, onEdit = { editing = it }) }
        }
        BottomActions {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRetry, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text("重新分析", maxLines = 1)
                }
                Button(
                    onClick = onSave,
                    enabled = measurements.values.isNotEmpty(),
                    modifier = Modifier.weight(1.6f).height(52.dp),
                ) { Text("保存，去制版", maxLines = 1) }
            }
        }
    }

    editing?.let { id ->
        MeasureEditDialog(
            id = id,
            value = measurements[id],
            confidence = measurements.confidenceOf(id),
            onDismiss = { editing = null },
            onConfirm = { value ->
                onAdjust(id, value)
                editing = null
            },
            onClear = {
                onAdjust(id, null)
                editing = null
            },
        )
    }
}

/** 四个最常用的数字。 */
@Composable
private fun KeyMetrics(measurements: BodyMeasurements) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(MeasureId.HEIGHT, MeasureId.CHEST, MeasureId.WAIST, MeasureId.HIP).forEach { id ->
            val value = measurements[id]
            val hasValue = value != null
            Surface(
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.medium,
                color = if (hasValue) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        value?.let { Formats.value(it, id.unit, 0) } ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (hasValue) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        id.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditableMeasurementCard(measurements: BodyMeasurements, onEdit: (MeasureId) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            val rows = MeasureId.entries.filter { measurements[it] != null }
            rows.forEachIndexed { index, id ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEdit(id) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(id.label, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            id.hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            Formats.value(measurements[id] ?: 0.0, id.unit),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        measurements.confidenceOf(id)?.let {
                            Text(
                                "置信度 ${Formats.percent(it)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 微调一项数值。 */
@Composable
private fun MeasureEditDialog(
    id: MeasureId,
    value: Double?,
    confidence: Double?,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit,
    onClear: () -> Unit,
) {
    var text by rememberSaveable(id) { mutableStateOf(value?.let { Formats.trim(it) } ?: "") }
    val parsed = text.trim().replace(',', '.').toDoubleOrNull()
    val current = parsed ?: value ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("微调${id.label}") },
        text = {
            Column {
                Text(id.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(id.label) },
                    suffix = { Text(id.unit) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = parsed == null && text.isNotBlank(),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(-1.0, -0.5, 0.5, 1.0).forEach { delta ->
                        OutlinedButton(
                            onClick = { text = Formats.trim((current + delta).coerceAtLeast(0.0)) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(0.dp),
                        ) { Text(if (delta > 0) "+${Formats.trim(delta)}" else Formats.trim(delta)) }
                    }
                }
                if (confidence != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "模型给出的置信度 ${Formats.percent(confidence)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (parsed != null) onConfirm(parsed) }, enabled = parsed != null) { Text("确定") }
        },
        dismissButton = {
            Row {
                if (value != null) {
                    TextButton(onClick = onClear) { Text("删除这项", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}
