package com.eth3rain.customtailoring.ui.flow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.engine.GarmentMeasures
import com.eth3rain.customtailoring.render3d.BodyProfile
import com.eth3rain.customtailoring.render3d.BodyProfiles
import com.eth3rain.customtailoring.render3d.GarmentShape
import com.eth3rain.customtailoring.render3d.GarmentShapes
import com.eth3rain.customtailoring.render3d.TryOnScene
import com.eth3rain.customtailoring.render3d.ViewPreset

/** 试穿卡里的模型：人体和穿在外面的衣服。 */
private data class TryOnFigure(val body: BodyProfile, val garment: GarmentShape?)

/** 按制版数据摆出试穿的模型。制版数据不合常理时画不出衣服，就只放人体。 */
private fun tryOnFigure(pattern: FlowPattern, body: BodyMeasurements, sex: Sex): TryOnFigure {
    val profile = BodyProfiles.from(body, sex)
    val garment = runCatching { GarmentShapes.from(profile, GarmentMeasures(pattern, body, sex)) }.getOrNull()
    return TryOnFigure(profile, garment)
}

/**
 * 三维试穿卡：用户穿着这件衣服的三维模型，可以转动、缩放。
 * 衣服按制版数据画（[GarmentShapes]），在对话里改了袖长、衣长、袖型、领型、版型或颜色，它跟着更新。
 */
@Composable
internal fun TryOnCard(pattern: FlowPattern, body: BodyMeasurements, context: CardContext) {
    val sex = context.profile.sex.takeIf { it != Sex.UNSPECIFIED } ?: Sex.MALE
    val figure = remember(pattern, body, sex) { tryOnFigure(pattern, body, sex) }
    var zoomed by remember { mutableStateOf(false) }

    DataCard(padding = 8.dp) {
        Text("三维试穿", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp))
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            // 卡片里不切换视角，所以不重新对相机（viewNonce 一直是 0）
            TryOnView(pattern, figure, ViewPreset.FRONT, viewNonce = 0, viewDistance = CARD_VIEW_DISTANCE, modifier = Modifier.fillMaxSize())
            RotateHint(Modifier.align(Alignment.BottomStart).padding(8.dp))
            IconButton(
                onClick = { zoomed = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(40.dp),
            ) {
                Icon(Icons.Outlined.Fullscreen, contentDescription = "放大查看三维试穿")
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.padding(horizontal = 8.dp)) {
            GarmentHeadline(pattern)
            DesignAdjustments(pattern)
            Spacer(Modifier.height(8.dp))
            Text(
                "想改哪里直接说，比如「${pattern.exampleEdit()}」「换个颜色」，模型会跟着更新。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (zoomed) {
        TryOnDialog(pattern, figure, onDismiss = { zoomed = false })
    }
}

@Composable
private fun TryOnView(
    pattern: FlowPattern,
    figure: TryOnFigure,
    preset: ViewPreset,
    viewNonce: Int,
    viewDistance: Float,
    modifier: Modifier = Modifier,
) {
    TryOnScene(
        body = figure.body,
        garment = figure.garment,
        colorArgb = pattern.spec.colorArgb,
        preset = preset,
        viewNonce = viewNonce,
        viewDistance = viewDistance,
        modifier = modifier,
    )
}

/** 全屏看三维试穿：模型更大，可以切换正面 / 侧面 / 背面，下面是这件衣服的款式和尺寸。 */
@Composable
private fun TryOnDialog(pattern: FlowPattern, figure: TryOnFigure, onDismiss: () -> Unit) {
    var preset by remember { mutableStateOf(ViewPreset.FRONT) }
    // 换一个视角就重新对一次相机
    var viewNonce by remember { mutableIntStateOf(0) }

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
                    Text("三维试穿", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "关闭") }
                }
                Box(
                    Modifier
                        .weight(1.3f)
                        .fillMaxWidth(),
                ) {
                    TryOnView(pattern, figure, preset, viewNonce, FULL_VIEW_DISTANCE, Modifier.fillMaxSize())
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
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                ) {
                    GarmentHeadline(pattern)
                    DesignAdjustments(pattern)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "在对话里说想怎么改，比如「${pattern.exampleEdit()}」「换个颜色」，模型会跟着更新。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
