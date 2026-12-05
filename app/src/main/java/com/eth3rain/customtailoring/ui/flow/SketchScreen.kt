package com.eth3rain.customtailoring.ui.flow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.sketchMessage
import com.eth3rain.customtailoring.ui.InstanceFactory
import com.eth3rain.customtailoring.ui.appContainer
import com.eth3rain.customtailoring.ui.components.BackTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

/** 一笔。[points] 是画布上的像素位置，[pen] 是用的哪一档笔粗。 */
internal data class SketchStroke(val points: List<Offset>, val pen: Int)

/** 笔粗三档，各占画布宽度的多少：细、中、粗。 */
internal val PEN_FRACTIONS = floatArrayOf(0.008f, 0.016f, 0.028f)

/** 存成图片时纸和线条的颜色。白底深线，大模型好认。 */
private val EXPORT_PAPER = android.graphics.Color.WHITE
private val EXPORT_INK = 0xFF1B1B1F.toInt()

/** 画布的高是宽的多少倍。 */
private const val CANVAS_RATIO = 4f / 5f

/** 存成图片时最长边的上限（像素）。 */
private const val MAX_EDGE = 1600

/**
 * 自己勾勒：用户在手机上画个大概的线条，再说说要什么品类和要求。
 * 点「完成」后线条存成一张图片，连同那几句话发给量体制版大模型，回到对话里看结果。
 *
 * 和对话页共用同一个状态机（[FlowViewModel]），画完了由它存图、发消息。
 * [owner] 是对话页在返回栈里的条目：导航库给每个页面各建一个 ViewModel 仓库，
 * 要拿到对话页那个实例，就得去它的仓库里取；用本页面自己的仓库会得到另一个实例。
 */
@Composable
fun SketchScreen(recordId: String, onBack: () -> Unit, owner: ViewModelStoreOwner) {
    val container = appContainer()
    val vm: FlowViewModel = viewModel(
        viewModelStoreOwner = owner,
        key = "flow/$recordId",
        factory = InstanceFactory { FlowViewModel(container, recordId) },
    )
    val scope = rememberCoroutineScope()
    val strokes = remember { mutableStateListOf<SketchStroke>() }
    var current by remember { mutableStateOf<SketchStroke?>(null) }
    var pen by remember { mutableIntStateOf(1) }
    var category by remember { mutableStateOf<GarmentCategory?>(null) }
    var words by remember { mutableStateOf("") }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var sending by remember { mutableStateOf(false) }
    val (paper, ink) = paperAndInk()

    fun finish() {
        if (strokes.isEmpty() || sending || canvasSize == IntSize.Zero) return
        sending = true
        val drawn = strokes.toList()
        val size = canvasSize
        scope.launch {
            val bitmap = withContext(Dispatchers.Default) { sketchBitmap(drawn, size.width, size.height) }
            vm.addSketch(bitmap, sketchMessage(category, words))
            onBack()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 顶栏固定，只有下面的内容滚动；键盘弹出来时「完成」按钮还能滚到看得见的地方
        BackTopBar(title = "自己勾勒", onBack = onBack, actions = {
            IconButton(onClick = { strokes.removeLastOrNull() }, enabled = strokes.isNotEmpty()) {
                Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "撤销")
            }
            IconButton(onClick = { strokes.clear() }, enabled = strokes.isNotEmpty()) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "清空")
            }
        })
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                "画个大概的轮廓就行：领口、衣身、袖子，或者一条裤型。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(CANVAS_RATIO)
                    .onSizeChanged { canvasSize = it }
                    .clip(MaterialTheme.shapes.medium)
                    .background(paper)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { position -> current = SketchStroke(listOf(position), pen) },
                            onDrag = { change, _ ->
                                change.consume()
                                current = current?.let { it.copy(points = it.points + change.position) }
                            },
                            onDragEnd = {
                                current?.let { if (it.points.size > 1) strokes += it }
                                current = null
                            },
                            onDragCancel = { current = null },
                        )
                    }
                    // 点阵底纹像一张坐标纸；正在画的这一笔也画出来
                    .drawBehind {
                        val step = 24.dp.toPx()
                        var x = step
                        while (x < size.width) {
                            var y = step
                            while (y < size.height) {
                                drawCircle(ink.copy(alpha = 0.14f), 1.5.dp.toPx(), Offset(x, y))
                                y += step
                            }
                            x += step
                        }
                        (strokes + listOfNotNull(current)).forEach { stroke ->
                            val width = PEN_FRACTIONS[stroke.pen.coerceIn(PEN_FRACTIONS.indices)] * size.width
                            drawPath(
                                strokePath(stroke.points).asComposePath(),
                                ink,
                                style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    },
            ) {
                if (strokes.isEmpty() && current == null) {
                    Text(
                        "在这里画",
                        style = MaterialTheme.typography.titleMedium,
                        color = ink.copy(alpha = 0.4f),
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            PenPicker(selected = pen, onSelect = { pen = it })
            Spacer(Modifier.height(16.dp))
            Text("要做什么品类？", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            CategoryPicker(selected = category, onSelect = { category = it })
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = words,
                onValueChange = { words = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("其他要求（可选）") },
                placeholder = { Text("例如：宽松一点、短袖、亚麻") },
                minLines = 2,
                maxLines = 3,
                shape = MaterialTheme.shapes.medium,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = ::finish,
                enabled = strokes.isNotEmpty() && !sending,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) { Text("完成，发给大模型") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 笔粗三档：细、中、粗。 */
@Composable
private fun PenPicker(selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("细", "中", "粗").forEachIndexed { index, label ->
            FilterChip(
                selected = selected == index,
                onClick = { onSelect(index) },
                leadingIcon = {
                    Box(
                        Modifier
                            .size(listOf(6.dp, 11.dp, 17.dp)[index])
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface),
                    )
                },
                label = { Text(label) },
            )
        }
    }
}

/** 可点的品类，再点一次取消。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryPicker(selected: GarmentCategory?, onSelect: (GarmentCategory?) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        GarmentCategory.entries.forEach { item ->
            FilterChip(
                selected = selected == item,
                onClick = { onSelect(if (selected == item) null else item) },
                label = { Text(item.label) },
            )
        }
    }
}

/** 把一笔连成圆滑的线：相邻两点的中点之间用二次曲线连过去，经过中间的点。 */
internal fun strokePath(points: List<Offset>): android.graphics.Path {
    val path = android.graphics.Path()
    if (points.isEmpty()) return path
    path.moveTo(points[0].x, points[0].y)
    for (index in 1 until points.size - 1) {
        val from = points[index]
        val to = points[index + 1]
        path.quadTo(from.x, from.y, (from.x + to.x) / 2f, (from.y + to.y) / 2f)
    }
    points.last().let { path.lineTo(it.x, it.y) }
    return path
}

/** 把画布上的内容存成图片：白底、深色线条，大小和画布上看到的一样（最长边不超过 [MAX_EDGE]）。 */
internal fun sketchBitmap(strokes: List<SketchStroke>, width: Int, height: Int): Bitmap {
    val ratio = min(1f, MAX_EDGE.toFloat() / maxOf(width, height))
    val bitmap = Bitmap.createBitmap((width * ratio).toInt().coerceAtLeast(1), (height * ratio).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(EXPORT_PAPER)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = EXPORT_INK
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    strokes.forEach { stroke ->
        paint.strokeWidth = PEN_FRACTIONS[stroke.pen.coerceIn(PEN_FRACTIONS.indices)] * bitmap.width
        canvas.save()
        canvas.scale(ratio, ratio)
        canvas.drawPath(strokePath(stroke.points), paint)
        canvas.restore()
    }
    return bitmap
}
