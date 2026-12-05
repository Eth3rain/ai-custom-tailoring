package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.engine.GarmentMeasures
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** 三维空间里的点。单位是米，y 轴向上，z 轴朝向观众，原点在两脚之间的地面上。 */
data class Vec3(val x: Float, val y: Float, val z: Float)

/** 管状截面的一个环：中心点和半径。 */
data class Ring(val center: Vec3, val radius: Float)

/** 一串首尾相连的环，构成一段管状体。 */
data class Loft(val rings: List<Ring>) {
    /** 每个环的半径，顺序与 [rings] 一致。 */
    fun radii(): List<Float> = rings.map { it.radius }
}

/** 人体关键位置的高度和半宽，单位米。 */
data class Landmarks(
    val ankleY: Float,
    val kneeY: Float,
    val crotchY: Float,
    val hipY: Float,
    val waistY: Float,
    val chestY: Float,
    val shoulderY: Float,
    val neckY: Float,
    val shoulderHalf: Float,
    val chestHalf: Float,
    val waistHalf: Float,
    val hipHalf: Float,
)

/** 由身体数据得到的参数化人体。各部位都是管状体或椭球，供三维试穿渲染。 */
data class BodyProfile(
    val heightM: Float,
    val headCenter: Vec3,
    val headRadius: Float,
    val neckCenter: Vec3,
    val neckRadius: Float,
    val neckHeight: Float,
    val torso: Loft,
    /** 躯干前后厚度与宽度之比。 */
    val torsoDepth: Float,
    val leftArm: Loft,
    val rightArm: Loft,
    val leftLeg: Loft,
    val rightLeg: Loft,
    val leftHand: Ring,
    val rightHand: Ring,
    val leftFoot: Ring,
    val rightFoot: Ring,
    val landmarks: Landmarks,
) {
    /** 身体中段的高度，相机对准这里。 */
    val midY: Float get() = heightM * 0.52f
}

/** 服装外壳：若干段管状体，套在人体外面。 */
data class GarmentShape(
    val pieces: List<GarmentPiece>,
)

/** 外壳的一段是衣服的哪个部位。 */
enum class GarmentPart { BODY, SEAT, COLLAR, SLEEVE, LEG }

data class GarmentPiece(
    val loft: Loft,
    /** 前后厚度与宽度之比。 */
    val depth: Float,
    val capEnds: Boolean,
    val part: GarmentPart,
)

object BodyProfiles {

    /** 围长换算成半宽：把截面看作宽厚比约 0.72 的椭圆。 */
    private const val CIRCUMFERENCE_TO_HALF_WIDTH = 1.0 / 5.38

    private const val TORSO_DEPTH = 0.72f

    private const val ARM_ABDUCTION_DEGREES = 14.0

    private fun halfWidth(circumferenceCm: Double) = (circumferenceCm * CIRCUMFERENCE_TO_HALF_WIDTH / 100.0).toFloat()

    private fun radius(circumferenceCm: Double) = (circumferenceCm / (2.0 * PI) / 100.0).toFloat()

    fun from(measurements: BodyMeasurements, sex: Sex): BodyProfile {
        fun m(id: MeasureId) = measurements.resolved(id, sex)

        val height = m(MeasureId.HEIGHT).toFloat() / 100f
        val shoulderHalf = (m(MeasureId.SHOULDER).toFloat() / 100f) * 0.5f * 0.93f
        val chestHalf = halfWidth(m(MeasureId.CHEST))
        val waistHalf = halfWidth(m(MeasureId.WAIST))
        val hipHalf = halfWidth(m(MeasureId.HIP)) * 1.03f
        val neckRadius = radius(m(MeasureId.NECK)) * 0.97f

        val ankleY = height * 0.045f
        val waistY = ankleY + m(MeasureId.LEG_LENGTH).toFloat() / 100f
        val hipY = waistY - height * 0.11f
        val crotchY = hipY - height * 0.035f
        val chestY = waistY + height * 0.09f
        val shoulderY = waistY + height * 0.205f
        val neckY = shoulderY + height * 0.025f
        val kneeY = height * 0.285f
        val landmarks = Landmarks(
            ankleY = ankleY, kneeY = kneeY, crotchY = crotchY, hipY = hipY, waistY = waistY,
            chestY = chestY, shoulderY = shoulderY, neckY = neckY, shoulderHalf = shoulderHalf,
            chestHalf = chestHalf, waistHalf = waistHalf, hipHalf = hipHalf,
        )

        val torso = Loft(
            listOf(
                Ring(Vec3(0f, hipY - height * 0.03f, 0f), hipHalf * 0.96f),
                Ring(Vec3(0f, hipY, 0f), hipHalf),
                Ring(Vec3(0f, (hipY + waistY) / 2f - height * 0.02f, 0f), (hipHalf + waistHalf) / 2f),
                Ring(Vec3(0f, waistY, 0f), waistHalf),
                Ring(Vec3(0f, (waistY + chestY) / 2f, 0f), (waistHalf + chestHalf) / 2f),
                Ring(Vec3(0f, chestY, 0f), chestHalf),
                Ring(Vec3(0f, shoulderY - height * 0.02f, 0f), chestHalf * 1.02f),
                Ring(Vec3(0f, shoulderY + height * 0.012f, 0f), chestHalf * 0.62f),
                Ring(Vec3(0f, neckY, 0f), neckRadius * 1.3f),
            ),
        )

        val headRadius = height * 0.062f
        val headCenter = Vec3(0f, neckY + height * 0.045f + headRadius, 0f)
        val neckHeight = (neckY - shoulderY) + height * 0.03f
        val neckCenter = Vec3(0f, shoulderY + neckHeight / 2f, 0f)

        val armLength = m(MeasureId.ARM_LENGTH).toFloat() / 100f
        val upperArmRadius = radius(m(MeasureId.UPPER_ARM))
        val (leftArm, rightArm) = mirroredArm(shoulderHalf, shoulderY, armLength, upperArmRadius)
        val thighRadius = radius(m(MeasureId.THIGH))
        val (leftLeg, rightLeg) = mirroredLeg(hipHalf, crotchY, kneeY, ankleY, thighRadius)

        fun hand(arm: Loft): Ring {
            val wrist = arm.rings.last()
            return Ring(Vec3(wrist.center.x, wrist.center.y - height * 0.04f, wrist.center.z), wrist.radius * 1.25f)
        }

        fun foot(leg: Loft): Ring {
            val ankle = leg.rings.last()
            return Ring(Vec3(ankle.center.x, ankleY * 0.5f, height * 0.03f), ankle.radius * 1.55f)
        }

        return BodyProfile(
            heightM = height,
            headCenter = headCenter,
            headRadius = headRadius,
            neckCenter = neckCenter,
            neckRadius = neckRadius,
            neckHeight = neckHeight,
            torso = torso,
            torsoDepth = TORSO_DEPTH,
            leftArm = leftArm,
            rightArm = rightArm,
            leftLeg = leftLeg,
            rightLeg = rightLeg,
            leftHand = hand(leftArm),
            rightHand = hand(rightArm),
            leftFoot = foot(leftLeg),
            rightFoot = foot(rightLeg),
            landmarks = landmarks,
        )
    }

    /** 手臂从肩点略向外张开自然下垂。返回（左，右），左手的 x 为负。 */
    private fun mirroredArm(
        shoulderHalf: Float,
        shoulderY: Float,
        armLength: Float,
        upperArmRadius: Float,
    ): Pair<Loft, Loft> {
        val upperLength = armLength * 0.52f
        val foreLength = armLength * 0.48f
        val upperAngle = Math.toRadians(ARM_ABDUCTION_DEGREES)
        val foreAngle = Math.toRadians((ARM_ABDUCTION_DEGREES + 4.0))

        fun arm(side: Float): Loft {
            val shoulder = Vec3(side * shoulderHalf, shoulderY - 0.005f, 0f)
            val elbowX = shoulder.x + side * (sin(upperAngle) * upperLength).toFloat()
            val elbowY = shoulder.y - (cos(upperAngle) * upperLength).toFloat()
            val elbow = Vec3(elbowX, elbowY, 0f)
            val wrist = Vec3(
                elbowX + side * (sin(foreAngle) * foreLength).toFloat(),
                elbowY - (cos(foreAngle) * foreLength).toFloat(),
                0f,
            )
            val elbowRadius = upperArmRadius * 0.78f
            val wristRadius = upperArmRadius * 0.52f
            return Loft(
                listOf(
                    Ring(shoulder, upperArmRadius * 1.06f),
                    Ring(mix(shoulder, elbow, 0.5f), upperArmRadius),
                    Ring(elbow, elbowRadius),
                    Ring(mix(elbow, wrist, 0.5f), (elbowRadius + wristRadius) / 2f * 1.05f),
                    Ring(wrist, wristRadius),
                ),
            )
        }

        return arm(-1f) to arm(1f)
    }

    /** 腿从髋关节向下，略微向内收。返回（左，右）。 */
    private fun mirroredLeg(
        hipHalf: Float,
        crotchY: Float,
        kneeY: Float,
        ankleY: Float,
        thighRadius: Float,
    ): Pair<Loft, Loft> {
        fun leg(side: Float): Loft {
            val kneeRadius = thighRadius * 0.70f
            val ankleRadius = thighRadius * 0.36f
            val hipX = side * hipHalf * 0.52f
            val kneeX = side * thighRadius * 0.95f
            val ankleX = kneeX
            return Loft(
                listOf(
                    Ring(Vec3(hipX, crotchY + thighRadius * 0.6f, 0f), thighRadius),
                    Ring(Vec3((hipX + kneeX) / 2f, (crotchY + kneeY) / 2f, 0f), (thighRadius + kneeRadius) / 2f * 1.02f),
                    Ring(Vec3(kneeX, kneeY, 0f), kneeRadius),
                    Ring(Vec3((kneeX + ankleX) / 2f, (kneeY + ankleY) / 2f + ankleRadius, 0f), kneeRadius * 0.95f),
                    Ring(Vec3(ankleX, ankleY, 0f), ankleRadius),
                ),
            )
        }

        return leg(-1f) to leg(1f)
    }

    private fun mix(a: Vec3, b: Vec3, t: Float) = Vec3(
        a.x + (b.x - a.x) * t,
        a.y + (b.y - a.y) * t,
        a.z + (b.z - a.z) * t,
    )
}

/**
 * 由制版数据生成服装外壳：套在人体外面的几段管状体。
 * 尺寸取自成品尺寸（[GarmentMeasures]），和展开图用的是同一组数值：规格表里有的按规格表，对话里调过的袖长、衣长、袖型、领型优先，
 * 所以在对话里说了「袖子剪短 2 厘米」，穿在身上的模型跟着变。都是纯函数。
 */
object GarmentShapes {

    /** 躯干一段的前后厚度与宽度之比。 */
    private const val TORSO_DEPTH = 0.78f

    /** 领子的前后厚度与宽度之比，比躯干圆一些。 */
    private const val COLLAR_DEPTH = 0.85f

    /** 衣服至少比身体宽出这么多（米），两块表面不贴在一起。 */
    private const val CLEARANCE = 0.004f

    /** 短袖的长度：袖长规格的四成多，落在上臂。 */
    private const val SHORT_SLEEVE_SHARE = 0.42

    /** 成品围长换算成服装外壳的半宽（米）：截面看作宽厚比 [TORSO_DEPTH] 的椭圆。 */
    private fun shellHalf(circumferenceCm: Double) = (circumferenceCm / 5.63 / 100.0).toFloat()

    /** 成品围长换算成圆截面的半径（米），袖口、领子、裤口这些接近圆的部位用。 */
    private fun radius(circumferenceCm: Double) = (circumferenceCm / (2.0 * PI) / 100.0).toFloat()

    fun from(body: BodyProfile, m: GarmentMeasures): GarmentShape =
        GarmentShape(if (m.category.lowerBody) lowerPieces(body, m) else upperPieces(body, m))

    /** 身体躯干在高度 y 处的半径（米）：在相邻的两个环之间按直线插值，躯干两端以外取端点的半径。 */
    private fun bodyRadiusAt(body: BodyProfile, y: Float): Float {
        val rings = body.torso.rings
        for (index in 0 until rings.lastIndex) {
            val upper = rings[index + 1]
            if (y <= upper.center.y) {
                val lower = rings[index]
                val span = upper.center.y - lower.center.y
                val t = if (span <= 0f) 0f else ((y - lower.center.y) / span).coerceIn(0f, 1f)
                return lower.radius + (upper.radius - lower.radius) * t
            }
        }
        return rings.last().radius
    }

    /** 身体（躯干或腿）在高度 y 处最外侧离中轴多远。 */
    internal fun bodyHalfAt(body: BodyProfile, y: Float): Float = max(bodyRadiusAt(body, y), legsHalfAt(body, y))

    /** 找腿最宽的地方时，每半段里采样几个点。 */
    private const val OUTSIDE_SAMPLES = 6

    /**
     * 把躯干上的一串环托到身体外面，按高度从下往上排好返回。
     * 躯干在两个环之间是直的，按环的高度留出空隙就够；大腿根是鼓出来的圆头，只在环上留空隙的话，两圈之间会被它穿出来，
     * 所以在圆头那一段补几圈，每一圈再按它前后半段里腿最宽的地方加宽。
     */
    private fun outsideBody(body: BodyProfile, rings: List<Ring>): List<Ring> {
        val thigh = body.leftLeg.rings.first()
        val ordered = rings.sortedBy { it.center.y }
        val extra = (0..4).map { thigh.center.y + thigh.radius * it / 4f }
            .filter { it > ordered.first().center.y + 0.01f && it < ordered.last().center.y - 0.01f }
            .map { y -> Ring(Vec3(0f, y, 0f), radiusAt(ordered, y)) }
        val merged = (ordered + extra).sortedBy { it.center.y }
        return merged.mapIndexed { index, ring ->
            val below = merged[max(index - 1, 0)].center.y
            val above = merged[min(index + 1, merged.lastIndex)].center.y
            val leg = (0..OUTSIDE_SAMPLES).maxOf { step -> legsHalfAt(body, below + (above - below) * step / OUTSIDE_SAMPLES) }
            ring.copy(radius = max(ring.radius, max(bodyRadiusAt(body, ring.center.y), leg) + CLEARANCE))
        }
    }

    /** 按高度从下往上排好的一串环在高度 y 处的半径：相邻两圈之间按直线插值。 */
    private fun radiusAt(rings: List<Ring>, y: Float): Float {
        for (index in 0 until rings.lastIndex) {
            val above = rings[index + 1]
            if (y <= above.center.y) {
                val below = rings[index]
                val t = ((y - below.center.y) / (above.center.y - below.center.y)).coerceIn(0f, 1f)
                return below.radius + (above.radius - below.radius) * t
            }
        }
        return rings.last().radius
    }

    /** 两条腿在高度 y 处最外侧离身体中轴多远（米）。大腿根是圆头，裆点以上按圆弧收窄；没有腿的高度上是 0。 */
    private fun legsHalfAt(body: BodyProfile, y: Float): Float {
        // 腿上的环从上往下排
        val rings = body.leftLeg.rings
        val top = rings.first()
        val rise = y - top.center.y
        if (rise > top.radius) return 0f
        if (rise >= 0f) return abs(top.center.x) + sqrt(top.radius * top.radius - rise * rise)
        for (index in 0 until rings.lastIndex) {
            val below = rings[index + 1]
            if (y >= below.center.y) {
                val above = rings[index]
                val t = ((y - below.center.y) / (above.center.y - below.center.y)).coerceIn(0f, 1f)
                return abs(below.center.x + (above.center.x - below.center.x) * t) + below.radius + (above.radius - below.radius) * t
            }
        }
        return abs(rings.last().center.x) + rings.last().radius
    }

    /** 让脖子能从领口里穿过去的最小半径：领口是椭圆，前后方向比左右窄。 */
    private fun neckOpening(body: BodyProfile) = body.neckRadius / TORSO_DEPTH + CLEARANCE

    private fun upperPieces(body: BodyProfile, m: GarmentMeasures): List<GarmentPiece> {
        val land = body.landmarks
        val height = body.heightM
        val collar = m.collarType
        val hasCollar = collar == CollarType.TURNDOWN || collar == CollarType.STAND

        // 衣长从肩颈点量到下摆；再短也得盖住胸口，再长也不能拖地
        val hemY = (land.shoulderY - m.lengthCm.toFloat() / 100f).coerceIn(height * 0.2f, land.chestY - 0.08f)
        val chestR = shellHalf(m.cm("胸围"))
        // 衬衫的规格表里没有中腰，就按胸围多出来的松量推
        val waistR = if (m.has("中腰")) shellHalf(m.cm("中腰")) else land.waistHalf + (chestR - land.chestHalf)
        val hemR = shellHalf(m.cm("下摆"))

        val raw = mutableListOf(Ring(Vec3(0f, hemY, 0f), hemR))
        if (hemY < land.waistY - 0.01f) {
            // 腰到下摆之间补两个环，下摆宽的款式才不会被拉成直筒（从下往上排）
            for (t in listOf(2f / 3f, 1f / 3f)) {
                raw += Ring(Vec3(0f, land.waistY + (hemY - land.waistY) * t, 0f), waistR + (hemR - waistR) * t)
            }
            raw += Ring(Vec3(0f, land.waistY, 0f), waistR)
        }
        raw += Ring(Vec3(0f, (land.chestY + land.waistY) / 2f, 0f), (chestR + waistR) / 2f)
        raw += Ring(Vec3(0f, land.chestY, 0f), chestR)
        // 肩线这一圈比胸略宽一点，肩头才是圆的
        raw += Ring(Vec3(0f, land.shoulderY - height * 0.02f, 0f), chestR + height * 0.004f)
        // 领口：有领子的收到脖子根，再接一段领座和领子；没领子的敞开一些
        val topY = land.shoulderY + height * 0.012f
        raw += Ring(Vec3(0f, topY, 0f), if (hasCollar) neckOpening(body) else max(neckOpening(body), land.chestHalf * 0.62f))
        val rings = outsideBody(body, raw)
        val top = rings.last()

        val pieces = mutableListOf(GarmentPiece(Loft(rings), TORSO_DEPTH, capEnds = false, part = GarmentPart.BODY))
        if (hasCollar) {
            // 领座：从领口收到脖子根
            val seat = Ring(Vec3(0f, land.neckY, 0f), neckOpening(body))
            pieces += GarmentPiece(
                Loft(listOf(top.copy(center = Vec3(0f, topY - 0.004f, 0f), radius = top.radius + 0.002f), seat)),
                TORSO_DEPTH,
                capEnds = false,
                part = GarmentPart.SEAT,
            )
            pieces += collarPiece(body, collar)
        }
        if (m.sleeveType != SleeveType.SLEEVELESS) pieces += sleeves(body, m)
        return pieces
    }

    /** 领子：脖子根上的一圈布。立领是直着往上的一圈；翻领到顶以后翻下来，外缘落在领座上。 */
    private fun collarPiece(body: BodyProfile, collar: CollarType): GarmentPiece {
        // 领座那一段的截面是扁的，领子要圆一些，底下的半径按前后方向的宽度换算过来才接得上
        val base = (neckOpening(body) * TORSO_DEPTH / COLLAR_DEPTH).coerceAtLeast(body.neckRadius + CLEARANCE)
        val y = body.landmarks.neckY - 0.006f
        val top = max(body.neckRadius + 0.010f, base - 0.006f)
        val rings = when (collar) {
            CollarType.STAND -> listOf(
                Ring(Vec3(0f, y, 0f), base),
                Ring(Vec3(0f, y + 0.034f, 0f), top),
            )

            else -> listOf(
                Ring(Vec3(0f, y, 0f), base),
                Ring(Vec3(0f, y + 0.024f, 0f), top),
                Ring(Vec3(0f, y + 0.032f, 0f), top + 0.002f),
                Ring(Vec3(0f, y + 0.016f, 0f), top + 0.016f),
            )
        }
        return GarmentPiece(Loft(rings), COLLAR_DEPTH, capEnds = false, part = GarmentPart.COLLAR)
    }

    /** 两只袖子：沿着手臂从肩点走到袖口。袖长是从肩端点量的，手臂长是从肩峰量的，两者相比就是袖口在手臂上的位置。 */
    private fun sleeves(body: BodyProfile, m: GarmentMeasures): List<GarmentPiece> {
        val short = m.sleeveType == SleeveType.SHORT
        val lengthCm = if (short) m.sleeveLengthCm * SHORT_SLEEVE_SHARE else m.sleeveLengthCm
        val reach = (lengthCm / m.measure(MeasureId.ARM_LENGTH)).coerceIn(0.3, 1.06).toFloat()
        // 松量是围长上多出来的量，袖子接近圆的，换算成半径
        val ease = radius(m.easeCm) + 0.004f
        val cuff = radius(m.cm("袖口"))

        return listOf(body.leftArm, body.rightArm).map { arm ->
            val shoulder = arm.rings.first()
            val top = shoulder.radius + ease
            val cuffRing = along(arm, reach)
            // 短袖的袖口落在手臂上，按手臂的粗细放宽；长袖的袖口在手腕附近，按袖口围
            val cuffRadius = if (short) max(cuff, cuffRing.radius * 1.22f) else max(cuff, cuffRing.radius + CLEARANCE)
            val stops = listOf(0f, reach * 0.45f, reach * 0.8f, reach)
            val rings = stops.mapIndexed { index, t ->
                val at = along(arm, t)
                val share = index.toFloat() / stops.lastIndex
                // 从肩头到袖口慢慢收窄，中间比直线略鼓一点
                val taper = top + (cuffRadius - top) * share + (top - cuffRadius).coerceAtLeast(0f) * 0.12f * sin(PI.toFloat() * share)
                Ring(at.center, max(taper, at.radius + 0.004f))
            }
            // 袖根的顶端收拢成一个圆头，盖住肩膀：沿手臂的反方向往上收两圈，袖口那头照旧敞着
            val axis = direction(arm.rings[0].center, arm.rings[1].center)
            val dome = listOf(1.12f to 0.12f, 0.75f to 0.66f).map { (height, width) ->
                Ring(shoulder.center - axis * (top * height), top * width)
            }
            GarmentPiece(Loft(dome + rings), depth = 1f, capEnds = false, part = GarmentPart.SLEEVE)
        }
    }

    private fun lowerPieces(body: BodyProfile, m: GarmentMeasures): List<GarmentPiece> {
        val land = body.landmarks
        val height = body.heightM
        val waistR = shellHalf(m.cm("腰围")).coerceAtLeast(land.waistHalf + CLEARANCE)
        val hipR = shellHalf(m.cm("臀围")).coerceAtLeast(land.hipHalf + CLEARANCE)
        val pieces = mutableListOf(
            GarmentPiece(
                // 从下往上排：裆、臀、腰
                Loft(
                    outsideBody(
                        body,
                        listOf(
                            Ring(Vec3(0f, land.crotchY - height * 0.01f, 0f), hipR),
                            Ring(Vec3(0f, land.hipY, 0f), hipR),
                            Ring(Vec3(0f, land.waistY + height * 0.015f, 0f), waistR),
                        ),
                    ),
                ),
                depth = TORSO_DEPTH,
                capEnds = false,
                part = GarmentPart.BODY,
            ),
        )

        if (m.category == GarmentCategory.TROUSER) {
            // 裤长从腰口量到裤口，再长也不能拖地
            val hemY = (land.waistY - m.lengthCm.toFloat() / 100f).coerceAtLeast(land.ankleY - 0.02f)
            // 中裆和裤口是一条腿平摊的宽度，围长是它的两倍
            val knee = radius(2 * m.cm("中裆"))
            val hem = radius(2 * m.cm("裤口"))
            for (leg in listOf(body.leftLeg, body.rightLeg)) {
                val thigh = leg.rings.first()
                val kneeRing = leg.rings[2]
                val ankle = leg.rings.last()
                val legEase = hipR - land.hipHalf
                pieces += GarmentPiece(
                    Loft(
                        listOf(
                            Ring(Vec3(thigh.center.x, land.crotchY, 0f), thigh.radius + legEase),
                            Ring(Vec3(kneeRing.center.x, kneeRing.center.y, 0f), max(knee, kneeRing.radius + legEase * 0.8f + CLEARANCE)),
                            Ring(Vec3(ankle.center.x, hemY, 0f), max(hem, ankle.radius + 0.025f)),
                        ),
                    ),
                    depth = 1.06f,
                    capEnds = false,
                    part = GarmentPart.LEG,
                )
            }
        } else {
            val length = m.lengthCm.toFloat() / 100f
            val hemY = (land.waistY - length).coerceAtLeast(height * 0.2f)
            val flare = when (m.fit) {
                Fit.SLIM -> 0.03f
                Fit.LOOSE -> 0.13f
                else -> 0.07f
            }
            pieces += GarmentPiece(
                // 从下往上排：下摆、中间、臀
                Loft(
                    outsideBody(
                        body,
                        listOf(
                            Ring(Vec3(0f, hemY, 0f), hipR + flare),
                            Ring(Vec3(0f, (land.hipY + hemY) / 2f, 0f), hipR + flare * 0.5f),
                            Ring(Vec3(0f, land.hipY, 0f), hipR),
                        ),
                    ),
                ),
                depth = TORSO_DEPTH,
                capEnds = false,
                part = GarmentPart.BODY,
            )
        }
        return pieces
    }

    /** 手臂上离肩点 [t]（占手臂全长的比例）的位置，沿各环中心连成的折线量。 */
    private fun along(arm: Loft, t: Float): Ring {
        val rings = arm.rings
        val lengths = (0 until rings.lastIndex).map { index ->
            val a = rings[index].center
            val b = rings[index + 1].center
            sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))
        }
        val total = lengths.sum()
        var wanted = t.coerceIn(0f, 1f) * total
        for (index in lengths.indices) {
            if (wanted <= lengths[index] || index == lengths.lastIndex) {
                val share = if (lengths[index] <= 0f) 0f else wanted / lengths[index]
                return mixRing(rings[index], rings[index + 1], share)
            }
            wanted -= lengths[index]
        }
        return rings.last()
    }

    private fun direction(from: Vec3, to: Vec3): Vec3 {
        val x = (to.x - from.x).toDouble()
        val y = (to.y - from.y).toDouble()
        val z = (to.z - from.z).toDouble()
        val length = sqrt(x * x + y * y + z * z).toFloat()
        return if (length <= 0f) Vec3(0f, -1f, 0f) else Vec3(x.toFloat() / length, y.toFloat() / length, z.toFloat() / length)
    }

    private operator fun Vec3.times(factor: Float) = Vec3(x * factor, y * factor, z * factor)

    private operator fun Vec3.minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)

    private fun mixRing(a: Ring, b: Ring, t: Float): Ring = Ring(
        Vec3(
            a.center.x + (b.center.x - a.center.x) * t,
            a.center.y + (b.center.y - a.center.y) * t,
            a.center.z + (b.center.z - a.center.z) * t,
        ),
        a.radius + (b.radius - a.radius) * t,
    )
}
