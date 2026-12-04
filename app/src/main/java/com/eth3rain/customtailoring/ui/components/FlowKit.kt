package com.eth3rain.customtailoring.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.StageProgress
import java.io.File

/** 开始执行前对用户的提示：这次会用哪个引擎，为什么。 */
data class EngineExpectation(
    val kind: EngineKind? = null,
    val fallbackToDemo: Boolean = false,
    val unavailableReason: String? = null,
    val action: EngineAction? = null,
)

fun actionLabel(action: EngineAction): String = when (action) {
    EngineAction.CONFIGURE_CLOUD -> "去设置"
    EngineAction.CONFIGURE_AGENT -> "去设置"
    EngineAction.ENABLE_DEMO -> "去开启"
}

fun fixAction(action: EngineAction?, onOpenSettings: () -> Unit) {
    when (action) {
        EngineAction.CONFIGURE_CLOUD, EngineAction.ENABLE_DEMO, EngineAction.CONFIGURE_AGENT -> onOpenSettings()
        null -> Unit
    }
}

/** 告诉用户这次会用哪个引擎，以及为什么。 */
@Composable
fun ExpectationCard(
    expectation: EngineExpectation,
    onFixAction: (EngineAction?) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp)) {
            val kind = expectation.kind
            if (kind == null) {
                Text("暂时无法开始", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    expectation.unavailableReason ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                expectation.action?.let { action ->
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = { onFixAction(action) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    ) { Text(actionLabel(action)) }
                }
            } else {
                EngineBadge(kind)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (expectation.fallbackToDemo) {
                        "还没有填写量体服务地址，这次用演示数据走通流程，结果不代表真实效果。"
                    } else {
                        "照片和身体数据会上传到你在设置里填写的量体服务。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 固定在底部、避开导航栏的操作区，用深一档的底色和上方内容区分开。 */
@Composable
fun BottomActions(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) { content() }
    }
}

/**
 * 每行三张的方格照片；[onRemove] 为 null 时不显示删除按钮。
 * [problems] 是检查不通过的照片（路径 → 原因）：缩略图加红框，下面按张列出原因。
 */
@Composable
fun PhotoGrid(
    paths: List<String>,
    modifier: Modifier = Modifier,
    onRemove: ((String) -> Unit)? = null,
    problems: Map<String, String> = emptyMap(),
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        paths.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { path ->
                    val problem = path in problems
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(MaterialTheme.shapes.medium)
                            .let {
                                if (problem) {
                                    it.border(2.dp, MaterialTheme.colorScheme.error, MaterialTheme.shapes.medium)
                                } else {
                                    it
                                }
                            }
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        if (problem) {
                            Icon(
                                Icons.Outlined.ErrorOutline,
                                contentDescription = "不符合要求",
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                                    .size(20.dp)
                                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                    .padding(2.dp),
                            )
                        }
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(File(path)).build(),
                            contentDescription = "已选照片",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                        if (onRemove != null) {
                            IconButton(
                                onClick = { onRemove(path) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f)),
                            ) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "移除",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        paths.forEachIndexed { index, path ->
            problems[path]?.let { reason ->
                Text(
                    "第 ${index + 1} 张：$reason",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** 引擎执行中的页面：圆形进度、阶段说明和取消按钮。 */
@Composable
fun BusyStep(
    title: String,
    progress: StageProgress?,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        val fraction = progress?.fraction ?: -1f
        if (fraction < 0f) {
            CircularProgressIndicator(modifier = Modifier.size(88.dp), strokeWidth = 6.dp)
        } else {
            CircularProgressIndicator(
                progress = { fraction.coerceIn(0f, 1f) },
                modifier = Modifier.size(88.dp),
                strokeWidth = 6.dp,
            )
        }
        Spacer(Modifier.height(32.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        StageProgressPanel(progress, Modifier.fillMaxWidth())
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("取消") }
        Spacer(Modifier.height(16.dp))
    }
}

/** 流程内步骤切换的滑动时长（毫秒）。 */
const val STEP_SLIDE_MS = 280

/** 步骤切换时新步骤从哪边进来：往后走从右侧（1），回退时从左侧（-1）。 */
fun stepSlideSign(fromOrdinal: Int, toOrdinal: Int): Int = if (toOrdinal >= fromOrdinal) 1 else -1

/**
 * 流程里各步骤的容器，步骤变化时带滑动过渡：
 * 往后走时新步骤从右侧滑入，回退时反向。[ordinal] 给出步骤的先后次序。
 */
@Composable
fun <T> StepContainer(
    step: T,
    ordinal: (T) -> Int,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = step,
        modifier = modifier,
        transitionSpec = {
            val sign = stepSlideSign(ordinal(initialState), ordinal(targetState))
            (
                slideInHorizontally(tween(STEP_SLIDE_MS)) { sign * it / 4 } +
                    fadeIn(tween(STEP_SLIDE_MS))
                ) togetherWith (
                slideOutHorizontally(tween(STEP_SLIDE_MS)) { -sign * it / 4 } +
                    fadeOut(tween(STEP_SLIDE_MS))
                )
        },
        label = "step",
    ) { current ->
        Box(Modifier.fillMaxSize()) { content(current) }
    }
}
