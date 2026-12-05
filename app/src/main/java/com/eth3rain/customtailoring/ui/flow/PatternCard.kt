package com.eth3rain.customtailoring.ui.flow

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.render.DraftPalette
import com.eth3rain.customtailoring.render.PatternDraft
import com.eth3rain.customtailoring.render.PatternDraftPainter
import com.eth3rain.customtailoring.render.PatternDrafts
import com.eth3rain.customtailoring.render.PatternSheet
import com.eth3rain.customtailoring.render.PRINT_INK
import com.eth3rain.customtailoring.render.PRINT_PAPER
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.util.Formats
import java.io.File
import kotlin.math.min

/** 画图用的纸和墨：浅色主题是米黄的纸配深墨，深色主题是深色的纸配浅墨。展开图和勾勒页共用。 */
@Composable
internal fun paperAndInk(): Pair<Color, Color> {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return (if (dark) Color(0xFF1B1A17) else PRINT_PAPER) to (if (dark) Color(0xFFEFE8D8) else PRINT_INK)
}

/** 展开图的配色跟着主题走；裁片用这件衣服自己的颜色。 */
@Composable
internal fun draftPalette(clothArgb: Long): DraftPalette {
    val (paper, ink) = paperAndInk()
    val cloth = Color(clothArgb)
    return DraftPalette(
        paper = paper,
        grid = ink.copy(alpha = 0.1f),
        ink = ink,
        // 布色太深或太浅时往墨色靠一靠，缝份线才看得见
        seam = lerp(cloth, ink, 0.4f),
        cloth = cloth.copy(alpha = 0.28f),
        guide = ink.copy(alpha = 0.6f),
    )
}

/**
 * 制版数据卡：款式、展开图、成品规格表，以及对话里提过的调整。
 * [showWays] 为 true 时在卡片上给出定款式的两种方式（发参考图、自己勾勒），只在制版阶段的最后一条回复上显示。
 * [measurements] 是当前的量体数据，展开图按它来画。
 */
@Composable
internal fun PatternCard(
    pattern: FlowPattern,
    measurements: BodyMeasurements?,
    context: CardContext,
    showWays: Boolean,
) {
    val spec = pattern.spec
    val sex = context.profile.sex.takeIf { it != Sex.UNSPECIFIED } ?: Sex.MALE
    val built = remember(pattern, measurements, sex) {
        // 模型给的制版数据不合常理时画不出来，卡片上就不放展开图
        measurements?.let { body ->
            runCatching {
                val draft = PatternDrafts.build(pattern, body, sex)
                draft to PatternDrafts.layout(draft)
            }.getOrNull()
        }
    }
    var zoomed by remember { mutableStateOf(false) }

    DataCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("制版数据", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            sourceLabel(spec.source)?.let {
                InfoChip(
                    it,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            if (built != null) {
                IconButton(onClick = { zoomed = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Fullscreen, contentDescription = "放大查看展开图")
                }
            }
        }
        // 定款式的入口只出现在制版阶段的最后一条回复上
        if (showWays) {
            Spacer(Modifier.height(12.dp))
            PatternWays(onPickImage = context.onPickImage, onSketch = context.onSketch)
        }
        if (spec.referencePhotoPaths.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            ReferenceRow(spec.source, spec.referencePhotoPaths)
        }
        Spacer(Modifier.height(12.dp))
        GarmentHeadline(pattern)
        if (pattern.suggestedSize.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("推荐尺码", style = MaterialTheme.typography.bodyMedium)
                Text(
                    pattern.suggestedSize,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (built != null) {
            Spacer(Modifier.height(12.dp))
            DraftView(built.first, built.second, spec.colorArgb, Modifier.fillMaxWidth().clickable { zoomed = true })
        }
        if (pattern.sizeSpec.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SpecGrid(pattern)
        }
        DesignAdjustments(pattern)
        if (pattern.notes.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            pattern.notes.forEach { note ->
                Text(
                    "· $note",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (zoomed && built != null) {
        DraftDialog(built.first, built.second, spec.colorArgb, onDismiss = { zoomed = false })
    }
}

/** 款式来源里值得标出来的两种；文字要求的和旧记录的「AI 自主设计」不标。 */
private fun sourceLabel(source: PatternSource): String? = when (source) {
    PatternSource.REFERENCE -> PatternSource.REFERENCE.label
    PatternSource.SKETCH -> PatternSource.SKETCH.label
    else -> null
}

/**
 * 定款式的两种方式：发一张参考图，或者自己勾勒。
 * 按钮只是把图片带进对话，后面的事还是大模型来做。
 */
@Composable
internal fun PatternWays(modifier: Modifier = Modifier, onPickImage: () -> Unit, onSketch: () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPickImage, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("参考款式样例", maxLines = 1)
            }
            OutlinedButton(onClick = onSketch, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("自己勾勒", maxLines = 1)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "发一张参考图，说「就照图片上的效果来」；或者自己勾个大概，再说要什么。直接打字告诉我也可以。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 还没有制版数据时的制版方式卡：只有两种方式的入口。 */
@Composable
internal fun PatternWaysCard(onPickImage: () -> Unit, onSketch: () -> Unit) {
    DataCard {
        Text("制版方式", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(12.dp))
        PatternWays(onPickImage = onPickImage, onSketch = onSketch)
    }
}

/** 这一版款式照着哪张图做的：参考图或勾勒图的缩略图。 */
@Composable
private fun ReferenceRow(source: PatternSource, paths: List<String>) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (source == PatternSource.SKETCH) "勾勒图" else "参考图",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        paths.take(4).forEach { path ->
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(path)).build(),
                contentDescription = if (source == PatternSource.SKETCH) "我的勾勒" else "参考图",
                modifier = Modifier
                    .size(56.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** 成品规格表：两列排开的「名称 数值」。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpecGrid(pattern: FlowPattern) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        maxItemsInEachRow = 2,
    ) {
        pattern.sizeSpec.forEach { item ->
            Row(Modifier.weight(1f).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(item.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(
                    Formats.cm(item.valueCm),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

/** 一行说清是什么衣服：颜色圆点，后面是品类 · 风格 · 面料 · 版型（模型给了袖型、领型时一并显示）。 */
@Composable
internal fun GarmentHeadline(pattern: FlowPattern, modifier: Modifier = Modifier) {
    val spec = pattern.spec
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color(spec.colorArgb)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            listOf(spec.category.label, spec.style.label, spec.fabric.label, spec.fit.label)
                .plus(listOfNotNull(pattern.design.sleeveType?.label, pattern.design.collarType?.label))
                .joinToString(" · "),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/** 模型给过的设计参数（衣长、袖长等），一行标签。长度的叫法按品类来：裤装是裤长、裙装是裙长。模型没给的项不显示。 */
@Composable
internal fun DesignAdjustments(pattern: FlowPattern, modifier: Modifier = Modifier) {
    val design = pattern.design
    val items = listOf(
        pattern.spec.category.lengthLabel to design.lengthCm,
        "袖长" to design.sleeveLengthCm,
        "领围" to design.collarCm,
        "下摆" to design.hemCm,
        "松量" to design.easeCm,
    ).mapNotNull { (label, value) -> value?.let { "$label ${Formats.trim(it)} cm" } }
    if (items.isEmpty()) return

    Spacer(Modifier.height(8.dp))
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach {
            InfoChip(
                it,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

/** 展开图。按画布宽度等比缩放，矢量绘制，放大不糊。 */
@Composable
private fun DraftView(
    draft: PatternDraft,
    sheet: PatternSheet,
    colorArgb: Long,
    modifier: Modifier = Modifier,
    largerText: Boolean = false,
) {
    val palette = draftPalette(colorArgb)
    val painter = remember(draft, sheet) { PatternDraftPainter(draft, sheet) }
    Box(
        modifier
            .aspectRatio((sheet.widthCm / sheet.heightCm).toFloat())
            .clip(MaterialTheme.shapes.medium)
            .drawBehind { painter.draw(this, palette, largerText) },
    )
}

/** 全屏看展开图：双指缩放、拖动，双击在放大和还原之间切换。 */
@Composable
private fun DraftDialog(draft: PatternDraft, sheet: PatternSheet, colorArgb: Long, onDismiss: () -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // 把拖动的范围限制在图片放大后多出来的那部分里，图片不会拖出框
    fun clamp(next: Float, pan: Offset, boxWidth: Float, boxHeight: Float): Offset {
        val ratio = (sheet.widthCm / sheet.heightCm).toFloat()
        val viewWidth = min(boxWidth, boxHeight * ratio)
        val viewHeight = viewWidth / ratio
        val maxX = (next - 1f) * viewWidth / 2f
        val maxY = (next - 1f) * viewHeight / 2f
        return Offset(
            (offset.x + pan.x).coerceIn(-maxX, maxX),
            (offset.y + pan.y).coerceIn(-maxY, maxY),
        )
    }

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
                    Text("制版展开图", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "关闭") }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, gesture, _ ->
                                val next = (zoom * gesture).coerceIn(1f, 6f)
                                offset = clamp(next, pan, size.width.toFloat(), size.height.toFloat())
                                zoom = next
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { tap ->
                                val target = if (zoom > 1.5f) 1f else 2.5f
                                val boxWidth = size.width.toFloat()
                                val boxHeight = size.height.toFloat()
                                // 以点到的位置为中心放大
                                val toward = Offset(boxWidth / 2f - tap.x, boxHeight / 2f - tap.y) * (target - 1f)
                                zoom = target
                                offset = clamp(target, toward - offset, boxWidth, boxHeight)
                            })
                        },
                ) {
                    // 基础版型示意，不是可以直接下料的裁剪图
                    DraftView(
                        draft,
                        sheet,
                        colorArgb,
                        largerText = true,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = offset.x
                                translationY = offset.y
                            },
                    )
                }
                Text(
                    "双指或双击缩放 · 虚线为缝份 · 箭头为布纹方向",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
    }
}
