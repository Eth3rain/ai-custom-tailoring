package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.components.Avatar
import java.io.File

/** 动态作者在卡片上的显示信息。 */
data class PostAuthor(
    val nickname: String,
    val avatarPath: String?,
    val isMe: Boolean,
)

/** 文字里的 `#话题`（包括微博式的 `#话题#`），用来上色。 */
private val topicSpan = Regex("#[^#\\s]+#?")

/**
 * 给动态文字上色：话题用主题色并加粗。
 * # 和后面的字之间加一个「禁止断行」符，换行时不会把 # 单独留在上一行。
 */
fun postText(text: String, topicColor: Color): AnnotatedString = buildAnnotatedString {
    var copied = 0
    for (match in topicSpan.findAll(text)) {
        val range = match.range
        // 话题前面的普通文字
        append(text, copied, range.first)
        val topic = text.substring(range).replaceFirst("#", "#\u2060")
        val start = length
        append(topic)
        addStyle(SpanStyle(color = topicColor, fontWeight = FontWeight.SemiBold), start, length)
        copied = range.last + 1
    }
    append(text, copied, text.length)
}

/**
 * 一条动态的卡片：作者行、文字、配图、话题。
 * [trailing] 放在作者行右边（关注按钮），[footer] 放在卡片底部（点赞和评论栏）。
 */
@Composable
fun PostCard(
    post: Post,
    author: PostAuthor,
    timeLabel: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .let { if (onOpen != null) it.clickable(onClick = onOpen) else it },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            AuthorRow(post, author, timeLabel, trailing)
            if (post.text.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = postText(post.text, MaterialTheme.colorScheme.primary),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (post.imagePaths.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                PostImages(post.imagePaths)
            }
            if (post.topics.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                TopicChips(post.topics)
            }
            if (footer != null) {
                Spacer(Modifier.height(10.dp))
                footer()
            }
        }
    }
}

@Composable
private fun AuthorRow(
    post: Post,
    author: PostAuthor,
    timeLabel: String,
    trailing: (@Composable () -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(author.avatarPath, author.nickname, size = 40.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    author.nickname,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (author.isMe) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "我",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                buildString {
                    append(timeLabel)
                    if (post.isExample) append(" · 已授权用作拍摄示例")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** 话题标签。 */
@Composable
fun TopicChips(topics: List<String>, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        topics.forEach { topic ->
            Text(
                "#$topic",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/** 配图：一张放大显示，两张或四张两列，其余三列。 */
@Composable
fun PostImages(paths: List<String>, modifier: Modifier = Modifier) {
    val columns = when (paths.size) {
        1 -> 1
        2, 4 -> 2
        else -> 3
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        paths.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEachIndexed { index, path ->
                    val ratio = if (columns == 1) 1.34f else 1f
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(File(path)).build(),
                        contentDescription = "配图",
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(ratio)
                            .clip(
                                MaterialTheme.shapes.medium.copy(
                                    topStart = if (index == 0) CornerSize(12.dp) else CornerSize(3.dp),
                                    bottomStart = if (index == 0) CornerSize(12.dp) else CornerSize(3.dp),
                                    topEnd = if (index == row.lastIndex) CornerSize(12.dp) else CornerSize(3.dp),
                                    bottomEnd = if (index == row.lastIndex) CornerSize(12.dp) else CornerSize(3.dp),
                                ),
                            )
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentScale = ContentScale.Crop,
                    )
                }
                // 最后一行不满时留出空位，图片才不会一张张变宽
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 列表里的小缩略图行。 */
@Composable
fun PostThumbs(paths: List<String>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        paths.take(3).forEach { path ->
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(path)).build(),
                contentDescription = null,
                modifier = Modifier
                    .size(64.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentScale = ContentScale.Crop,
            )
        }
    }
}
