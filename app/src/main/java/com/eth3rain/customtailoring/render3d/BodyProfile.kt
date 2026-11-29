package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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

data class GarmentPiece(
    val loft: Loft,
    /** 前后厚度与宽度之比。 */
    val depth: Float,
    val capEnds: Boolean,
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

/** 由款式描述生成服装外壳的截面。 */
object GarmentShapes {

    private const val TORSO_DEPTH = 0.78f

    /** 成品比人体多出来的半宽，单位米。 */
    private fun easeHalf(spec: PatternSpec): Float {
        val extra = if (spec.category == GarmentCategory.COAT) 0.012f else 0f
        return spec.fit.easeCm.toFloat() / 200f + extra + 0.004f
    }

    fun from(body: BodyProfile, spec: PatternSpec, garmentLengthM: Float?): GarmentShape {
        val pieces = if (spec.category.lowerBody) {
            lowerPieces(body, spec)
        } else {
            upperPieces(body, spec, garmentLengthM)
        }
        return GarmentShape(pieces)
    }

    private fun upperPieces(body: BodyProfile, spec: PatternSpec, garmentLengthM: Float?): List<GarmentPiece> {
        val land = body.landmarks
        val ease = easeHalf(spec)
        val category = spec.category
        val height = body.heightM
        val defaultLength = height * when (category) {
            GarmentCategory.SHIRT -> 0.42f
            GarmentCategory.BLOUSE -> 0.38f
            GarmentCategory.JACKET -> 0.44f
            GarmentCategory.COAT -> 0.62f
            else -> 0.58f
        }
        val length = garmentLengthM ?: defaultLength
        val shoulderY = land.shoulderY
        val hemY = (shoulderY - length).coerceAtLeast(height * 0.2f)
        val isDress = category == GarmentCategory.DRESS

        val hemHalf = when {
            isDress -> land.hipHalf + ease + 0.09f
            category == GarmentCategory.COAT -> maxOf(land.hipHalf, land.chestHalf) + ease + 0.025f
            spec.fit == Fit.LOOSE -> maxOf(land.hipHalf, land.chestHalf) + ease + 0.015f
            else -> maxOf(land.hipHalf, land.chestHalf) + ease
        }
        val waistEase = if (isDress || spec.fit == Fit.SLIM) ease * 0.75f else ease

        val rings = mutableListOf<Ring>()
        rings += Ring(Vec3(0f, shoulderY + height * 0.012f, 0f), land.chestHalf * 0.66f + ease * 0.5f)
        rings += Ring(Vec3(0f, shoulderY - height * 0.02f, 0f), land.chestHalf * 1.02f + ease)
        rings += Ring(Vec3(0f, land.chestY, 0f), land.chestHalf + ease)
        rings += Ring(Vec3(0f, (land.chestY + land.waistY) / 2f, 0f), (land.chestHalf + land.waistHalf) / 2f + (ease + waistEase) / 2f)
        rings += Ring(Vec3(0f, land.waistY, 0f), land.waistHalf + waistEase)
        // 腰到下摆之间补几个环，下摆短于腰时直接收住
        if (hemY < land.waistY - 0.01f) {
            val steps = 3
            for (step in 1..steps) {
                val t = step.toFloat() / steps
                val y = land.waistY + (hemY - land.waistY) * t
                val widest = maxOf(land.hipHalf, land.chestHalf) + ease
                val radius = if (t < 0.5f) {
                    land.waistHalf + waistEase + (widest - land.waistHalf - waistEase) * (t / 0.5f)
                } else {
                    widest + (hemHalf - widest) * ((t - 0.5f) / 0.5f)
                }
                rings += Ring(Vec3(0f, y, 0f), radius)
            }
        } else {
            rings += Ring(Vec3(0f, hemY, 0f), (land.waistHalf + waistEase + land.hipHalf + ease) / 2f)
        }
        val pieces = mutableListOf(GarmentPiece(Loft(rings), TORSO_DEPTH, capEnds = false))

        // 袖子：沿手臂方向，从肩点到袖口
        if (!isDress) {
            val sleeveFraction = when (category) {
                GarmentCategory.SHIRT, GarmentCategory.BLOUSE -> 0.88f
                else -> 0.92f
            }
            for (arm in listOf(body.leftArm, body.rightArm)) {
                val shoulder = arm.rings.first()
                val elbow = arm.rings[2]
                val wrist = arm.rings.last()
                val cuffPoint = mixRing(elbow, wrist, (sleeveFraction - 0.52f) / 0.48f)
                val sleeveEase = ease * 0.8f + 0.003f
                val cuffRadius = wrist.radius * 1.45f + sleeveEase * 0.7f
                pieces += GarmentPiece(
                    Loft(
                        listOf(
                            Ring(shoulder.center, shoulder.radius + sleeveEase),
                            Ring(mixRing(shoulder, elbow, 0.5f).center, shoulder.radius + sleeveEase * 0.8f),
                            Ring(elbow.center, elbow.radius + sleeveEase * 0.7f),
                            Ring(mixRing(elbow, cuffPoint, 0.5f).center, (elbow.radius + cuffRadius) / 2f),
                            Ring(cuffPoint.center, cuffRadius),
                        ),
                    ),
                    depth = 1f,
                    capEnds = false,
                )
            }
        }
        return pieces
    }

    private fun lowerPieces(body: BodyProfile, spec: PatternSpec): List<GarmentPiece> {
        val land = body.landmarks
        val ease = easeHalf(spec)
        val height = body.heightM
        val pieces = mutableListOf<GarmentPiece>()

        if (spec.category == GarmentCategory.TROUSER) {
            // 裤腰到裆部的整圈
            pieces += GarmentPiece(
                Loft(
                    listOf(
                        Ring(Vec3(0f, land.waistY + height * 0.015f, 0f), land.waistHalf + ease * 0.5f),
                        Ring(Vec3(0f, land.hipY, 0f), land.hipHalf + ease),
                        Ring(Vec3(0f, land.crotchY - height * 0.01f, 0f), land.hipHalf + ease),
                    ),
                ),
                depth = TORSO_DEPTH,
                capEnds = false,
            )
            for (leg in listOf(body.leftLeg, body.rightLeg)) {
                val ankle = leg.rings.last()
                val knee = leg.rings[2]
                val legEase = ease * 0.8f + 0.004f
                pieces += GarmentPiece(
                    Loft(
                        listOf(
                            Ring(Vec3(leg.rings.first().center.x, land.crotchY, 0f), leg.rings.first().radius + legEase),
                            Ring(Vec3(knee.center.x, knee.center.y, 0f), knee.radius + legEase * 0.9f),
                            Ring(Vec3(ankle.center.x, ankle.center.y + height * 0.03f, 0f), ankle.radius + legEase + 0.008f),
                        ),
                    ),
                    depth = 1.06f,
                    capEnds = false,
                )
            }
        } else {
            val skirtLength = height * 0.36f + when (spec.fit) {
                Fit.SLIM -> -0.04f
                Fit.LOOSE -> 0.06f
                else -> 0f
            }
            val hemY = (land.waistY - skirtLength).coerceAtLeast(height * 0.25f)
            val flare = when (spec.fit) {
                Fit.SLIM -> 0.03f
                Fit.LOOSE -> 0.13f
                else -> 0.07f
            }
            val hipRadius = land.hipHalf + ease
            pieces += GarmentPiece(
                Loft(
                    listOf(
                        Ring(Vec3(0f, land.waistY + height * 0.015f, 0f), land.waistHalf + ease * 0.5f),
                        Ring(Vec3(0f, land.hipY, 0f), hipRadius),
                        Ring(Vec3(0f, (land.hipY + hemY) / 2f, 0f), hipRadius + flare * 0.5f),
                        Ring(Vec3(0f, hemY, 0f), hipRadius + flare),
                    ),
                ),
                depth = TORSO_DEPTH,
                capEnds = false,
            )
        }
        return pieces
    }

    private fun mixRing(a: Ring, b: Ring, t: Float): Ring {
        val clamped = t.coerceIn(0f, 1f)
        return Ring(
            Vec3(
                a.center.x + (b.center.x - a.center.x) * clamped,
                a.center.y + (b.center.y - a.center.y) * clamped,
                a.center.z + (b.center.z - a.center.z) * clamped,
            ),
            a.radius + (b.radius - a.radius) * clamped,
        )
    }
}
