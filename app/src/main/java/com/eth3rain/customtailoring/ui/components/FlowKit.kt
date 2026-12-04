package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import java.io.File

fun actionLabel(action: EngineAction): String = when (action) {
    EngineAction.CONFIGURE_CLOUD -> "去设置"
    EngineAction.CONFIGURE_AGENT -> "去设置"
    EngineAction.ENABLE_DEMO -> "去开启"
}

/** 服务不可用时，按建议的动作把用户带去设置页。 */
fun fixAction(action: EngineAction?, onOpenSettings: () -> Unit) {
    when (action) {
        EngineAction.CONFIGURE_CLOUD, EngineAction.ENABLE_DEMO, EngineAction.CONFIGURE_AGENT -> onOpenSettings()
        null -> Unit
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
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(File(path)).build(),
                            contentDescription = if (problem) "不符合要求的照片" else "已选照片",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                        if (problem) {
                            Icon(
                                Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                                    .size(20.dp)
                                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                    .padding(2.dp),
                            )
                        }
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
