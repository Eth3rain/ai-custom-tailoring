package com.eth3rain.customtailoring.ui.flow

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureEdits
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.UserProfile
import com.eth3rain.customtailoring.render3d.BodyProfiles
import com.eth3rain.customtailoring.render3d.BodyScene
import com.eth3rain.customtailoring.render3d.ViewPreset
import com.eth3rain.customtailoring.render3d.measurementMarks
import com.eth3rain.customtailoring.ui.components.BoundNumberField
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.components.PatternOverviewCard
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.first

/** 相机到人体的距离，用身高的倍数表示。卡片里地方小，拉得近一些人体才看得清。 */
private const val CARD_VIEW_DISTANCE = 1.45f
private const val FULL_VIEW_DISTANCE = 1.45f

/** 显示数据卡时用得到的上下文：现在能不能在卡片上操作，点了之后做什么。 */
internal class CardContext(
    val profile: FlowProfile,
    val userProfile: UserProfile,
    /** 资料阶段：可以直接填写、采用或者改。 */
    val profileEditable: Boolean,
    /** 量体阶段：数据能加减。之后是定下来的结果，只能看。 */
    val measureEditable: Boolean,
    /** 量体卡上的改动同步给模型的进度。 */
    val sync: MeasureSync,
    val onSuggestion: (String) -> Unit,
    val onAdjust: (MeasureId, Double) -> Unit,
    val onRetry: () -> Unit,
    val onSaveProfile: () -> Unit,
)

/**
 * 回复附带的结构化数据：有哪项显示哪项。
 * [profile] 和 [measurements] 是当前最新的资料和量体数据，只交给该完整显示的那条回复；
 * 其它回复里的同类数据收成一行。制版数据每轮回复都会带，[fullPattern] 为 false 的是旧结果。
 */
@Composable
internal fun FlowCardView(
    card: FlowCard,
    profile: FlowProfile?,
    measurements: BodyMeasurements?,
    fullPattern: Boolean,
    collapsed: Boolean,
    context: CardContext,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (profile != null) {
            ProfileCard(profile, context)
        } else if (collapsed && card.profile != null) {
            CollapsedCard("个人资料已更新，最新内容在下方")
        }
        if (measurements != null) {
            MeasureCard(measurements, context)
        } else if (collapsed && card.measurements != null) {
            CollapsedCard("量体数据已更新，最新结果在下方")
        }
        card.pattern?.let { pattern ->
            if (fullPattern) {
                PatternOverviewCard(pattern.toPatternResult())
                DesignCard(pattern.design)
            } else {
                CollapsedCard("制版数据已更新，最新结果在下方")
            }
        }
        if (card.exports.isNotEmpty()) ExportCard(card.exports)
    }
}

/** 对话里的数据卡：统一的圆角底板。[padding] 是内容离四边的距离。 */
@Composable
private fun DataCard(padding: Dp = 16.dp, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(padding), content = { content() })
    }
}

@Composable
private fun CollapsedCard(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** 对话里调整过的设计参数。模型没给的项不显示。 */
@Composable
private fun DesignCard(design: GarmentDesign) {
    val items = listOf(
        "衣长" to design.lengthCm,
        "袖长" to design.sleeveLengthCm,
        "领围" to design.collarCm,
        "下摆" to design.hemCm,
        "松量" to design.easeCm,
    ).mapNotNull { (label, value) -> value?.let { "$label ${Formats.trim(it)} cm" } }
    if (items.isEmpty()) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("设计调整", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items.forEach {
                    InfoChip(
                        it,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

// ───────────────────────── 资料卡 ─────────────────────────

/**
 * 资料卡：性别、身高、体重。资料阶段可以直接填写、采用，或者说「我来改」；
 * 确认之后能存进「我的 → 个人资料」，下次量体可以直接采用。
 */
@Composable
private fun ProfileCard(profile: FlowProfile, context: CardContext) {
    var editing by remember { mutableStateOf(false) }

    DataCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("个人资料", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            ProfileBadge(profile)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            ProfileStat("性别", if (profile.sex == Sex.UNSPECIFIED) "—" else profile.sex.label)
            ProfileStat("身高", profile.heightCm?.let { Formats.cm(it) } ?: "—")
            ProfileStat("体重", profile.weightKg?.let { Formats.kg(it) } ?: "—")
            profile.age?.let { ProfileStat("年龄", "$it 岁") }
        }
        if (context.profileEditable && !profile.confirmed && !editing) {
            Spacer(Modifier.height(12.dp))
            if (profile.complete) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { context.onSuggestion("采用这组数据") }, modifier = Modifier.weight(1f)) {
                        Text("采用这组数据", maxLines = 1)
                    }
                    OutlinedButton(onClick = { editing = true }, modifier = Modifier.weight(1f)) {
                        Text("我来改", maxLines = 1)
                    }
                }
            } else {
                OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("直接填写")
                }
            }
        }
        if (editing) {
            Spacer(Modifier.height(12.dp))
            ProfileEditor(
                initial = profile,
                onSend = {
                    editing = false
                    context.onSuggestion(it)
                },
                onCancel = { editing = false },
            )
        }
        if (profile.confirmed) {
            Spacer(Modifier.height(12.dp))
            if (profile.matchesBasics(context.userProfile)) {
                Row(
                    Modifier.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "已存入「我的 → 个人资料」",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                OutlinedButton(onClick = context.onSaveProfile, modifier = Modifier.fillMaxWidth()) {
                    Text("存入个人资料")
                }
            }
        }
    }
}

/** 右上角的状态：已确认、待确认，或者还缺哪几项。 */
@Composable
private fun ProfileBadge(profile: FlowProfile) {
    val (text, container) = when {
        profile.confirmed -> "已确认" to MaterialTheme.colorScheme.primaryContainer
        profile.complete -> "待确认" to MaterialTheme.colorScheme.surfaceContainerHigh
        else -> "还缺${profile.missing}" to MaterialTheme.colorScheme.surfaceContainerHigh
    }
    InfoChip(text, containerColor = container)
}

@Composable
private fun ProfileStat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** 直接填写性别、身高、体重。发送时按「男，175 厘米，70 公斤」的说法说给模型听，由它确认。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProfileEditor(initial: FlowProfile, onSend: (String) -> Unit, onCancel: () -> Unit) {
    var sex by remember { mutableStateOf(initial.sex.takeIf { it != Sex.UNSPECIFIED }) }
    var height by remember { mutableStateOf(initial.heightCm) }
    var weight by remember { mutableStateOf(initial.weightKg) }
    var typing by remember { mutableStateOf(false) }
    val enteredHeight = height
    val enteredWeight = weight
    val heightOk = enteredHeight != null && enteredHeight in 80.0..250.0
    val weightOk = enteredWeight != null && enteredWeight in 20.0..300.0
    // 填了但不在合理范围内才提示；还空着的交给「发送」按钮置灰来表达
    val outOfRange = (enteredHeight != null && !heightOk) || (enteredWeight != null && !weightOk)

    // 键盘会占掉小半屏：等它弹完，把「取消 / 发送」滚进看得见的地方。提示行出现或消失时表单高度变了，再滚一次
    val buttons = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val keyboardOpen = WindowInsets.isImeVisible
    LaunchedEffect(typing, keyboardOpen, outOfRange) {
        if (typing && keyboardOpen) {
            snapshotFlow { ime.getBottom(density) }.first { it >= imeTarget.getBottom(density) }
            buttons.bringIntoView()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(Sex.MALE, Sex.FEMALE).forEachIndexed { index, item ->
                SegmentedButton(
                    selected = sex == item,
                    onClick = { sex = item },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                    label = { Text(item.label) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoundNumberField(
                value = height,
                onValue = { height = it },
                label = "身高",
                suffix = "cm",
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { typing = it.isFocused },
            )
            BoundNumberField(
                value = weight,
                onValue = { weight = it },
                label = "体重",
                suffix = "kg",
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { typing = it.isFocused },
            )
        }
        // 超出范围的提示放在按钮上面：键盘弹出来时按钮会被滚进视野，提示跟着一起
        if (outOfRange) {
            Text(
                "身高请在 80–250 厘米之间，体重请在 20–300 公斤之间",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(buttons),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("取消") }
            Button(
                onClick = {
                    val sentHeight = enteredHeight
                    val sentWeight = enteredWeight
                    if (sex == null || sentHeight == null || sentWeight == null) return@Button
                    onSend("${sex?.label}，${Formats.trim(sentHeight)} 厘米，${Formats.trim(sentWeight)} 公斤")
                },
                enabled = sex != null && heightOk && weightOk,
                modifier = Modifier.weight(1f),
            ) { Text("发送") }
        }
    }
}

// ───────────────────────── 量体数据卡 ─────────────────────────

/**
 * 量体数据卡：上面是可以转动的三维人体，下面每一项都能加减，改了马上生效，人体跟着变。
 * 只在量体阶段能加减，之后是定下来的结果，只看。
 */
@Composable
private fun MeasureCard(measurements: BodyMeasurements, context: CardContext) {
    val sex = context.profile.sex.takeIf { it != Sex.UNSPECIFIED } ?: Sex.MALE
    val body = remember(measurements, sex) { BodyProfiles.from(measurements, sex) }
    val labels = remember(body, measurements) { measurementMarks(body, measurements) }
    var zoomed by remember { mutableStateOf(false) }

    DataCard(padding = 8.dp) {
        Row(
            Modifier.padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("量体结果", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (context.measureEditable) SyncStatus(context.sync, onRetry = context.onRetry)
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            // 卡片里不切换视角，所以不重新对相机（viewNonce 一直是 0）
            BodyScene(
                body,
                labels,
                preset = ViewPreset.FRONT,
                viewNonce = 0,
                viewDistance = CARD_VIEW_DISTANCE,
                modifier = Modifier.fillMaxSize(),
            )
            RotateHint(Modifier.align(Alignment.BottomStart).padding(8.dp))
            IconButton(
                onClick = { zoomed = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(40.dp),
            ) {
                Icon(Icons.Outlined.Fullscreen, contentDescription = "放大查看三维人体")
            }
        }
        Spacer(Modifier.height(4.dp))
        MeasureId.entries.filter { measurements[it] != null }.forEach { id ->
            StepperRow(
                id,
                measurements[id] ?: 0.0,
                context.measureEditable,
                onAdjust = context.onAdjust,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }

    if (zoomed) {
        BodyDialog(
            measurements = measurements,
            sex = sex,
            editable = context.measureEditable,
            onAdjust = context.onAdjust,
            onDismiss = { zoomed = false },
        )
    }
}

@Composable
private fun RotateHint(modifier: Modifier = Modifier) {
    Text(
        "拖动旋转 · 双指缩放",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** 量体卡上的改动同步给模型的进度。 */
@Composable
private fun SyncStatus(sync: MeasureSync, onRetry: () -> Unit) {
    when (sync) {
        MeasureSync.NONE -> Unit
        MeasureSync.PENDING -> SyncText("停手后同步给大模型", MaterialTheme.colorScheme.onSurfaceVariant)
        MeasureSync.SYNCING -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
            Spacer(Modifier.width(6.dp))
            SyncText("正在同步给大模型…", MaterialTheme.colorScheme.onSurfaceVariant)
        }

        MeasureSync.SYNCED -> SyncText("已同步给大模型", MaterialTheme.colorScheme.primary)
        MeasureSync.FAILED -> Row(verticalAlignment = Alignment.CenterVertically) {
            SyncText("同步失败", MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Text("重试", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun SyncText(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
}

/** 一行数据：名称，加减按钮，数值。数值占固定的宽度，加减的时候按钮不会左右跳。 */
@Composable
private fun StepperRow(
    id: MeasureId,
    value: Double,
    editable: Boolean,
    onAdjust: (MeasureId, Double) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
) {
    Row(modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
        Text(id.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (editable) StepButton(Icons.Outlined.Remove, "减小${id.label}") { onAdjust(id, -MeasureEdits.STEP) }
        Text(
            Formats.value(value, id.unit),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = if (editable) TextAlign.Center else TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(76.dp),
        )
        if (editable) StepButton(Icons.Outlined.Add, "增大${id.label}") { onAdjust(id, MeasureEdits.STEP) }
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(
            icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(24.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        )
    }
}

/**
 * 全屏看三维人体：人体更大，下面的数据和卡片上是同一份，量体阶段照样能加减。
 * 只读时也留着数据行（只是没有加减按钮）：三维区域的高度不随阶段变，人体和标注才不会被放大到出界。
 */
@Composable
private fun BodyDialog(
    measurements: BodyMeasurements,
    sex: Sex,
    editable: Boolean,
    onAdjust: (MeasureId, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val body = remember(measurements, sex) { BodyProfiles.from(measurements, sex) }
    val labels = remember(body, measurements) { measurementMarks(body, measurements) }
    var preset by remember { mutableStateOf(ViewPreset.FRONT) }
    // 换一个视角就重新对一次相机
    var viewNonce by remember { mutableIntStateOf(0) }
    val rows = MeasureId.entries.filter { measurements[it] != null }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            DialogSystemBars()
            Column(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("三维人体", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "关闭") }
                }
                Box(
                    Modifier
                        .weight(1.3f)
                        .fillMaxWidth(),
                ) {
                    BodyScene(
                        body,
                        labels,
                        preset,
                        viewNonce,
                        viewDistance = FULL_VIEW_DISTANCE,
                        modifier = Modifier.fillMaxSize(),
                    )
                    RotateHint(Modifier.align(Alignment.BottomStart).padding(12.dp))
                }
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ViewPreset.entries.forEach { item ->
                        FilterChip(
                            selected = preset == item,
                            onClick = {
                                preset = item
                                viewNonce++
                            },
                            label = { Text(item.label) },
                        )
                    }
                }
                LazyColumn(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 20.dp, end = 12.dp, bottom = 12.dp),
                ) {
                    items(rows, key = { it.name }) { id ->
                        StepperRow(id, measurements[id] ?: 0.0, editable, onAdjust = onAdjust, height = 42.dp)
                    }
                }
            }
        }
    }
}

/**
 * 对话框有自己的窗口，系统栏图标的深浅不会跟着主页面走，要在这里另外设一次：
 * 按当前主题背景的明暗决定，浅色背景上用深色图标。只能放在 [Dialog] 的内容里调用。
 */
@Composable
private fun DialogSystemBars() {
    val view = LocalView.current
    val darkBackground = MaterialTheme.colorScheme.background.luminance() < 0.5f
    LaunchedEffect(darkBackground) {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkBackground
                isAppearanceLightNavigationBars = !darkBackground
            }
        }
    }
}

// ───────────────────────── 保存卡 ─────────────────────────

/** 完成后可以保存的格式。 */
@Composable
private fun ExportCard(exports: List<String>) {
    DataCard {
        Text("可以保存为", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            exports.forEach { format ->
                InfoChip(formatLabel(format), containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

private fun formatLabel(format: String): String = when (format.lowercase()) {
    "json" -> "JSON 数据文件"
    "csv" -> "CSV 数据表格"
    "png" -> "PNG 效果图"
    "pdf" -> "PDF 汇总报告"
    else -> format.uppercase()
}
