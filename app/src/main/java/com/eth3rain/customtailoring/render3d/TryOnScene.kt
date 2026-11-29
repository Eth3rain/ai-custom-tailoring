package com.eth3rain.customtailoring.render3d

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.MeasureId
import com.google.android.filament.MaterialInstance
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneView
import io.github.sceneview.SceneScope
import io.github.sceneview.SurfaceType
import io.github.sceneview.geometries.Tube
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelLoadState
import java.util.Locale

/** 相机的预设视角。 */
enum class ViewPreset(val label: String) {
    FRONT("正面"),
    SIDE("侧面"),
    BACK("背面"),
}

/** 一条测量标注：在人体前方画一条横线，旁边写上数值。 */
data class MarkLabel(
    val y: Float,
    val halfWidth: Float,
    val depth: Float,
    val text: String,
)

/**
 * 三维试穿的画布：参数化人体、服装外壳（或后端给的 GLB 模型）、测量标注和展台。
 * 用户可以用手指旋转和缩放；[preset] 和 [viewNonce] 变化时相机回到预设视角。
 */
@Composable
fun TryOnScene(
    body: BodyProfile,
    garment: GarmentShape?,
    garmentModelPath: String?,
    colorArgb: Long,
    roughness: Float,
    showMarks: Boolean,
    labels: List<MarkLabel>,
    preset: ViewPreset,
    viewNonce: Int,
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    val skin = rememberMaterial(materialLoader, Color(0xFFE6D2C3), roughness = 0.72f)
    val cloth = rememberMaterial(materialLoader, Color(colorArgb), roughness = roughness)
    val mark = rememberMaterial(materialLoader, MaterialTheme.colorScheme.secondary, unlit = true)
    val pedestal = rememberMaterial(materialLoader, MaterialTheme.colorScheme.surfaceContainerHigh, roughness = 0.9f)

    val target = Position(x = 0f, y = body.midY, z = 0f)
    val distance = body.heightM * 1.7f
    val eye = when (preset) {
        ViewPreset.FRONT -> Position(x = 0f, y = body.midY, z = distance)
        ViewPreset.SIDE -> Position(x = distance, y = body.midY, z = 0f)
        ViewPreset.BACK -> Position(x = 0f, y = body.midY, z = -distance)
    }
    val manipulator = rememberCameraManipulator(
        orbitHomePosition = eye,
        targetPosition = target,
        key = viewNonce,
    )
    val cameraNode = rememberCameraNode(engine)

    SceneView(
        modifier = modifier,
        surfaceType = SurfaceType.TextureSurface,
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        isOpaque = false,
        autoCenterContent = false,
        autoFitContent = false,
        contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
        cameraNode = cameraNode,
        cameraManipulator = manipulator,
    ) {
        BodyNodes(body, skin)
        CylinderNode(
            radius = body.heightM * 0.27f,
            height = 0.012f,
            materialInstance = pedestal,
            position = Position(x = 0f, y = -0.006f, z = 0f),
        )
        when {
            garmentModelPath != null -> GarmentModel(garmentModelPath, modelLoader)
            garment != null -> GarmentNodes(garment, cloth)
        }
        if (showMarks) MarkNodes(labels, mark) { cameraNode.position }
    }
}

/** 创建一个纯色材质，并在离开组合时释放。 */
@Composable
private fun rememberMaterial(
    loader: MaterialLoader,
    color: Color,
    roughness: Float = 0.8f,
    unlit: Boolean = false,
): MaterialInstance {
    val instance = remember(loader, color, roughness, unlit) {
        if (unlit) loader.createUnlitColorInstance(color)
        else loader.createColorInstance(color, metallic = 0f, roughness = roughness)
    }
    DisposableEffect(instance) {
        onDispose { loader.destroyMaterialInstance(instance) }
    }
    return instance
}

private fun Loft.positions(): List<Position> = rings.map { Position(x = it.center.x, y = it.center.y, z = it.center.z) }

@Composable
private fun SceneScope.BodyNodes(body: BodyProfile, skin: MaterialInstance) {
    TubeNode(
        points = body.torso.positions(),
        radii = body.torso.radii(),
        radialSegments = 36,
        capStyle = Tube.CapStyle.None,
        materialInstance = skin,
        scale = Scale(1f, 1f, body.torsoDepth),
    )
    SphereNode(
        radius = body.headRadius,
        materialInstance = skin,
        position = Position(x = body.headCenter.x, y = body.headCenter.y, z = body.headCenter.z),
        scale = Scale(0.92f, 1.12f, 1f),
    )
    CylinderNode(
        radius = body.neckRadius,
        height = body.neckHeight,
        materialInstance = skin,
        position = Position(x = body.neckCenter.x, y = body.neckCenter.y, z = body.neckCenter.z),
    )
    for (arm in listOf(body.leftArm, body.rightArm)) {
        TubeNode(
            points = arm.positions(),
            radii = arm.radii(),
            radialSegments = 20,
            capStyle = Tube.CapStyle.Round,
            materialInstance = skin,
        )
    }
    for (leg in listOf(body.leftLeg, body.rightLeg)) {
        TubeNode(
            points = leg.positions(),
            radii = leg.radii(),
            radialSegments = 22,
            capStyle = Tube.CapStyle.Round,
            materialInstance = skin,
        )
    }
    for (hand in listOf(body.leftHand, body.rightHand)) {
        SphereNode(
            radius = hand.radius,
            materialInstance = skin,
            position = Position(x = hand.center.x, y = hand.center.y, z = hand.center.z),
            scale = Scale(1f, 1.4f, 0.75f),
        )
    }
    for (foot in listOf(body.leftFoot, body.rightFoot)) {
        SphereNode(
            radius = foot.radius,
            materialInstance = skin,
            position = Position(x = foot.center.x, y = foot.center.y, z = foot.center.z),
            scale = Scale(1f, 0.5f, 2.2f),
        )
    }
}

@Composable
private fun SceneScope.GarmentNodes(garment: GarmentShape, cloth: MaterialInstance) {
    garment.pieces.forEach { piece ->
        TubeNode(
            points = piece.loft.positions(),
            radii = piece.loft.radii(),
            radialSegments = 36,
            capStyle = if (piece.capEnds) Tube.CapStyle.Round else Tube.CapStyle.None,
            materialInstance = cloth,
            scale = Scale(1f, 1f, piece.depth),
        )
    }
}

/** 后端返回的服装模型，按米制、y 轴向上、原点在脚底来摆放。 */
@Composable
private fun SceneScope.GarmentModel(path: String, modelLoader: ModelLoader) {
    when (val state = rememberModelLoadState(modelLoader, path)) {
        is ModelLoadState.Ready -> ModelNode(modelInstance = state.instance)
        else -> Unit
    }
}

/** 标注文字始终朝向相机，从侧面看也不会变成一条线。 */
@Composable
private fun SceneScope.MarkNodes(labels: List<MarkLabel>, mark: MaterialInstance, cameraPosition: () -> Position) {
    labels.forEach { label ->
        val z = label.depth
        LineNode(
            start = Position(x = -label.halfWidth, y = label.y, z = z),
            end = Position(x = label.halfWidth, y = label.y, z = z),
            materialInstance = mark,
        )
        TextNode(
            text = label.text,
            fontSize = 44f,
            textColor = AndroidColor.WHITE,
            backgroundColor = 0xB3202430.toInt(),
            widthMeters = 0.48f,
            heightMeters = 0.11f,
            position = Position(x = label.halfWidth + 0.32f, y = label.y, z = z),
            cameraPositionProvider = cameraPosition,
        )
    }
}

/**
 * 给有实测值的部位生成标注；没有实测值的部位不标。
 * 横线画在身体前方、衣服外面的位置，这样穿着衣服也能看到整条线。
 */
fun measurementMarks(body: BodyProfile, measurements: BodyMeasurements?): List<MarkLabel> {
    if (measurements == null) return emptyList()
    val land = body.landmarks

    /** 衣服比身体宽出的量，再加上一点余量。 */
    fun frontOf(halfWidth: Float) = halfWidth * 0.8f + 0.05f

    val marks = mutableListOf<MarkLabel>()
    measurements[MeasureId.CHEST]?.let {
        marks += MarkLabel(land.chestY, land.chestHalf, frontOf(land.chestHalf), "胸围 ${trim(it)}")
    }
    measurements[MeasureId.WAIST]?.let {
        marks += MarkLabel(land.waistY, land.waistHalf, frontOf(land.hipHalf), "腰围 ${trim(it)}")
    }
    measurements[MeasureId.HIP]?.let {
        marks += MarkLabel(land.hipY, land.hipHalf, frontOf(land.hipHalf), "臀围 ${trim(it)}")
    }
    measurements[MeasureId.SHOULDER]?.let {
        marks += MarkLabel(land.shoulderY + 0.02f, land.shoulderHalf, frontOf(land.chestHalf), "肩宽 ${trim(it)}")
    }
    return marks
}

private fun trim(value: Double): String =
    if (value == value.toLong().toDouble()) "${value.toLong()}" else String.format(Locale.US, "%.1f", value)
