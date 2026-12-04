package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternResult
import com.eth3rain.customtailoring.util.Formats

/** 底部标签页的标题区：大标题加一行副标题，没有返回键。 */
@Composable
fun TabTitle(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(2.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 二级页面的标题区：带返回键的顶栏，下面一行副标题。 */
@Composable
fun ScreenTitle(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth()) {
        BackTopBar(title = title, onBack = onBack, actions = actions)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        )
    }
}

/** 一行身体数据：名称、测量说明、数值、置信度。 */
@Composable
fun MeasureValueRow(
    id: MeasureId,
    value: Double,
    confidence: Double?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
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
                Formats.value(value, id.unit),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (confidence != null) {
                Text(
                    "置信度 ${Formats.percent(confidence)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 全部身体数据的卡片，按 [MeasureId] 的顺序排列，只显示测出的项。 */
@Composable
fun MeasurementCard(measurements: BodyMeasurements, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        val rows = MeasureId.entries.filter { measurements[it] != null }
        rows.forEachIndexed { index, id ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            MeasureValueRow(id, measurements[id] ?: 0.0, measurements.confidenceOf(id))
        }
    }
}

/** 制版结果摘要：引擎、款式、推荐尺码、规格表。页面上已经显示过引擎时把 [showEngine] 关掉。 */
@Composable
fun PatternOverviewCard(
    pattern: PatternResult,
    modifier: Modifier = Modifier,
    showSpecTable: Boolean = true,
    showEngine: Boolean = true,
) {
    val spec = pattern.spec
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) {
            if (showEngine) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EngineBadge(pattern.engine)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "耗时 ${Formats.duration(pattern.durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(spec.colorArgb))
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "${spec.category.label} · ${spec.style.label} · ${spec.fabric.label} · ${spec.fit.label}",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (spec.description.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    spec.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (pattern.suggestedSize.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("推荐尺码", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        pattern.suggestedSize,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (showSpecTable && pattern.sizeSpec.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                pattern.sizeSpec.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(
                            Formats.cm(item.valueCm),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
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
    }
}
