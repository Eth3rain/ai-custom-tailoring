package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SizeSpecItem
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.engine.GarmentMeasures
import com.eth3rain.customtailoring.engine.PatternMath
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyProfilesTest {

    private val man = BodyProfiles.from(Anthropometry.referenceSet(170.0, 65.0, Sex.MALE), Sex.MALE)

    @Test
    fun `heights are derived from the measured leg length and add up to the body height`() {
        val land = man.landmarks
        assertEquals(land.ankleY + man.heightM * 0.575f, land.waistY, 1e-6f)
        assertTrue(land.crotchY < land.hipY)
        assertTrue(land.hipY < land.waistY)
        assertTrue(land.waistY < land.chestY)
        assertTrue(land.chestY < land.shoulderY)
        assertTrue(land.shoulderY < land.neckY)

        val topOfHead = man.headCenter.y + man.headRadius * 1.12f
        assertTrue("头顶应在身高附近：$topOfHead", topOfHead in man.heightM * 0.96f..man.heightM * 1.04f)
    }

    @Test
    fun `a taller body has larger landmarks than a shorter one`() {
        val tall = BodyProfiles.from(Anthropometry.referenceSet(190.0, 80.0, Sex.MALE), Sex.MALE)
        val short = BodyProfiles.from(Anthropometry.referenceSet(150.0, 45.0, Sex.FEMALE), Sex.FEMALE)
        assertTrue(tall.landmarks.shoulderY > short.landmarks.shoulderY)
        assertTrue(tall.landmarks.chestHalf > short.landmarks.chestHalf)
    }

    @Test
    fun `left and right limbs mirror each other`() {
        fun mirrored(a: Loft, b: Loft) {
            assertEquals(a.rings.size, b.rings.size)
            a.rings.zip(b.rings).forEach { (l, r) ->
                assertEquals(-l.center.x, r.center.x, 1e-6f)
                assertEquals(l.center.y, r.center.y, 1e-6f)
                assertEquals(l.radius, r.radius, 1e-6f)
            }
        }
        mirrored(man.leftArm, man.rightArm)
        mirrored(man.leftLeg, man.rightLeg)
    }

    @Test
    fun `every ring has a positive radius and rings are listed bottom to top for the torso`() {
        val all = man.torso.rings + man.leftArm.rings + man.leftLeg.rings + listOf(man.leftHand, man.leftFoot)
        assertTrue(all.all { it.radius > 0f })
        assertTrue(man.torso.rings.zipWithNext().all { (a, b) -> a.center.y < b.center.y })
    }

    @Test
    fun `waist is narrower than chest and hips`() {
        val land = man.landmarks
        assertTrue(land.waistHalf < land.chestHalf)
        assertTrue(land.waistHalf < land.hipHalf)
    }

    @Test
    fun `a woman has wider hips and narrower shoulders than a man of the same height`() {
        val woman = BodyProfiles.from(Anthropometry.referenceSet(170.0, null, Sex.FEMALE), Sex.FEMALE)
        assertTrue(woman.landmarks.hipHalf > man.landmarks.hipHalf)
        assertTrue(woman.landmarks.shoulderHalf < man.landmarks.shoulderHalf)
    }
}

class MarkPlacementTest {

    // 一条胸围标注：半宽 17 厘米，横线离身体中轴 19 厘米
    private val label = MarkLabel(y = 1.3f, halfWidth = 0.17f, depth = 0.19f, text = "胸围 92.8")

    private fun near(expected: Float, actual: Float) = kotlin.math.abs(expected - actual) < 1e-5f

    private fun dot(a: Position, b: Position) = a.x * b.x + a.y * b.y + a.z * b.z

    @Test
    fun `seen from the front the line spans the body and the text sits to the right of it`() {
        val front = placeMark(label, 0f)

        assertTrue(near(-0.17f, front.start.x))
        assertTrue(near(0.17f, front.end.x))
        assertTrue(near(0.19f, front.text.z))
        assertTrue(near(0.17f + 0.32f, front.text.x))
        assertEquals(label.y, front.text.y, 0f)
    }

    @Test
    fun `seen from the side the marks move to the side of the body instead of lying on top of it`() {
        val side = placeMark(label, (Math.PI / 2).toFloat())

        assertTrue(near(0.19f, side.text.x))
        assertTrue(near(-(0.17f + 0.32f), side.text.z))
        assertTrue(near(0.17f, side.start.z))
        assertTrue(near(-0.17f, side.end.z))
    }

    @Test
    fun `from any angle the text is on the right of the view and the line lies across the line of sight`() {
        val angles = listOf(0f, 0.8f, (Math.PI / 2).toFloat(), 2.5f, Math.PI.toFloat(), -(Math.PI / 2).toFloat())
        angles.forEach { azimuth ->
            // 相机在单位圆上，朝身体中轴看
            val towardCamera = Position(x = kotlin.math.sin(azimuth), y = 0f, z = kotlin.math.cos(azimuth))
            val right = Position(x = kotlin.math.cos(azimuth), y = 0f, z = -kotlin.math.sin(azimuth))
            val placement = placeMark(label, azimuth)

            assertTrue("text on the right at $azimuth", dot(placement.text, right) > 0f)
            assertTrue("text nearer the camera at $azimuth", dot(placement.text, towardCamera) > 0f)
            val line = Position(
                x = placement.end.x - placement.start.x,
                y = placement.end.y - placement.start.y,
                z = placement.end.z - placement.start.z,
            )
            assertTrue("line across the view at $azimuth", near(0f, dot(line, towardCamera)))
            assertTrue(near(0.34f, kotlin.math.sqrt(dot(line, line))))
            assertEquals(label.y, placement.end.y, 0f)
        }
    }
}

class GarmentShapesTest {

    private val measurements: BodyMeasurements = Anthropometry.referenceSet(170.0, 65.0, Sex.MALE)

    private val body = BodyProfiles.from(measurements, Sex.MALE)

    private fun measures(
        category: GarmentCategory,
        design: GarmentDesign = GarmentDesign(),
        fit: Fit = Fit.REGULAR,
        rows: List<SizeSpecItem> = emptyList(),
    ): GarmentMeasures {
        val spec = PatternSpec(category = category, fit = fit)
        return GarmentMeasures(
            FlowPattern(spec = spec, design = design, sizeSpec = PatternMath.sizeSpec(measurements, Sex.MALE, spec) + rows),
            measurements,
            Sex.MALE,
        )
    }

    private fun shape(
        category: GarmentCategory,
        design: GarmentDesign = GarmentDesign(),
        fit: Fit = Fit.REGULAR,
        rows: List<SizeSpecItem> = emptyList(),
    ) = GarmentShapes.from(body, measures(category, design, fit, rows))

    private fun GarmentShape.parts(part: GarmentPart) = pieces.filter { it.part == part }

    private fun distance(a: Vec3, b: Vec3): Double {
        val x = (a.x - b.x).toDouble()
        val y = (a.y - b.y).toDouble()
        val z = (a.z - b.z).toDouble()
        return sqrt(x * x + y * y + z * z)
    }

    /** 身体躯干在高度 y 处的半径：相邻两个环之间按直线插值，两端以外取端点的。 */
    private fun torsoRadius(y: Float): Float {
        val rings = body.torso.rings
        for (index in 0 until rings.lastIndex) {
            val upper = rings[index + 1]
            if (y <= upper.center.y) {
                val lower = rings[index]
                val t = ((y - lower.center.y) / (upper.center.y - lower.center.y)).coerceIn(0f, 1f)
                return lower.radius + (upper.radius - lower.radius) * t
            }
        }
        return rings.last().radius
    }

    /** 肢体上离起点沿折线 [t] 的比例处的半径。 */
    private fun limbRadius(limb: Loft, t: Float): Float {
        val rings = limb.rings
        val lengths = (0 until rings.lastIndex).map { distance(rings[it].center, rings[it + 1].center) }
        var wanted = t.toDouble() * lengths.sum()
        for (index in lengths.indices) {
            if (wanted <= lengths[index] || index == lengths.lastIndex) {
                val share = (wanted / lengths[index]).toFloat()
                return rings[index].radius + (rings[index + 1].radius - rings[index].radius) * share
            }
            wanted -= lengths[index]
        }
        return rings.last().radius
    }

    /** 外壳在高度 y 处的半径：相邻两圈之间按直线插值。 */
    private fun radiusAt(piece: GarmentPiece, y: Float): Float {
        val rings = piece.loft.rings.sortedBy { it.center.y }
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

    /** 外壳的一圈和它所在那段肢体比：外壳要始终粗一点。袖根顶端在肩点以上，和手臂顶端的半球比。 */
    private fun assertOutsideLimb(piece: GarmentPiece, limb: Loft, name: String) {
        val first = limb.rings.first()
        val next = limb.rings[1].center
        val axisLength = distance(first.center, next)
        val axis = Vec3((next.x - first.center.x) / axisLength.toFloat(), (next.y - first.center.y) / axisLength.toFloat(), (next.z - first.center.z) / axisLength.toFloat())
        val total = (0 until limb.rings.lastIndex).sumOf { distance(limb.rings[it].center, limb.rings[it + 1].center) }
        piece.loft.rings.forEach { ring ->
            val offset = Vec3(ring.center.x - first.center.x, ring.center.y - first.center.y, ring.center.z - first.center.z)
            val along = offset.x * axis.x + offset.y * axis.y + offset.z * axis.z
            if (along >= 0f) {
                val t = (along / total).toFloat()
                assertTrue("$name 在肢体上 ${t * 100}% 处穿进了身体", ring.radius > limbRadius(limb, t) + 0.003f)
            } else {
                // 离肩点越远，半球越细
                val height = -along
                val cap = sqrt((first.radius * first.radius - height * height).coerceAtLeast(0f))
                assertTrue("$name 在肩膀上穿进了身体", ring.radius > cap + 0.003f)
            }
        }
    }

    @Test
    fun `a shirt has a body, a collar and two sleeves, a dress is sleeveless, trousers have legs`() {
        val shirt = shape(GarmentCategory.SHIRT)
        assertEquals(listOf(GarmentPart.BODY, GarmentPart.SEAT, GarmentPart.COLLAR), shirt.pieces.map { it.part }.filter { it != GarmentPart.SLEEVE })
        assertEquals(2, shirt.parts(GarmentPart.SLEEVE).size)

        assertTrue(shape(GarmentCategory.DRESS).parts(GarmentPart.SLEEVE).isEmpty())
        assertEquals(2, shape(GarmentCategory.DRESS, GarmentDesign(sleeveType = SleeveType.LONG)).parts(GarmentPart.SLEEVE).size)

        val trousers = shape(GarmentCategory.TROUSER)
        assertEquals(1, trousers.parts(GarmentPart.BODY).size)
        assertEquals(2, trousers.parts(GarmentPart.LEG).size)
        assertTrue(trousers.parts(GarmentPart.SLEEVE).isEmpty())

        assertEquals(listOf(GarmentPart.BODY, GarmentPart.BODY), shape(GarmentCategory.SKIRT).pieces.map { it.part })
    }

    @Test
    fun `every piece has one positive radius per ring, for every category and fit`() {
        GarmentCategory.entries.forEach { category ->
            Fit.entries.forEach { fit ->
                shape(category, fit = fit).pieces.forEach { piece ->
                    assertEquals(piece.loft.rings.size, piece.loft.radii().size)
                    piece.loft.rings.forEach { ring ->
                        assertTrue("${category.name} ${piece.part} 的半径不对：${ring.radius}", ring.radius > 0f && ring.radius < 1f)
                    }
                }
            }
        }
    }

    @Test
    fun `the sleeve ends where the sleeve length says, so a shorter sleeve ends higher on the arm`() {
        fun cuff(sleeveCm: Double?): Vec3 {
            val sleeve = shape(GarmentCategory.SHIRT, GarmentDesign(sleeveLengthCm = sleeveCm)).parts(GarmentPart.SLEEVE).first()
            return sleeve.loft.rings.last().center
        }

        val shoulder = body.leftArm.rings.first().center
        val spec = PatternMath.sizeSpec(measurements, Sex.MALE, PatternSpec(category = GarmentCategory.SHIRT)).first { it.name == "袖长" }.valueCm
        val full = cuff(null)
        // 袖口在手臂上，离肩点的距离就是袖长
        assertEquals(spec / 100.0, distance(shoulder, full), 0.002)
        assertTrue(distance(shoulder, cuff(40.0)) < distance(shoulder, full) - 0.01)
        assertEquals(0.40, distance(shoulder, cuff(40.0)), 0.002)
        // 袖长超过手臂长时停在手腕，不会一直画下去
        assertEquals(measurements.resolved(MeasureId.ARM_LENGTH, Sex.MALE) / 100.0, distance(shoulder, cuff(90.0)), 0.004)
    }

    @Test
    fun `a short sleeve ends above the elbow and a sleeveless garment has no sleeves`() {
        val short = shape(GarmentCategory.SHIRT, GarmentDesign(sleeveType = SleeveType.SHORT)).parts(GarmentPart.SLEEVE).first()
        assertTrue(short.loft.rings.last().center.y > body.rightArm.rings[2].center.y + 0.02f)
        assertTrue(shape(GarmentCategory.SHIRT, GarmentDesign(sleeveType = SleeveType.SLEEVELESS)).parts(GarmentPart.SLEEVE).isEmpty())
    }

    @Test
    fun `the body follows the garment length and the hem width`() {
        fun hem(lengthCm: Double?, hemCm: Double?): Ring {
            val rows = listOfNotNull(lengthCm?.let { SizeSpecItem("衣长", it) }, hemCm?.let { SizeSpecItem("下摆", it) })
            return shape(GarmentCategory.COAT, rows = rows).parts(GarmentPart.BODY).first().loft.rings.first()
        }

        val long = hem(100.0, null)
        assertEquals(body.landmarks.shoulderY - 1.00f, long.center.y, 1e-4f)
        assertTrue(hem(70.0, null).center.y > long.center.y + 0.25f)
        // 再长也不能拖地
        assertTrue(hem(130.0, null).center.y >= body.heightM * 0.2f - 1e-6f)
        assertTrue(hem(null, 150.0).radius > hem(null, 110.0).radius + 0.03f)
    }

    @Test
    fun `a collar is a band at the neck and a round neck has none`() {
        fun collar(collar: CollarType) = shape(GarmentCategory.SHIRT, GarmentDesign(collarType = collar)).parts(GarmentPart.COLLAR)

        assertTrue(collar(CollarType.TURNDOWN).isNotEmpty())
        assertTrue(collar(CollarType.STAND).isNotEmpty())
        assertTrue(collar(CollarType.ROUND).isEmpty())
        assertTrue(collar(CollarType.NONE).isEmpty())
        assertTrue(collar(CollarType.VNECK).isEmpty())
        // 领子在脖子根上：比脖子粗，在肩线以上
        val band = collar(CollarType.TURNDOWN).first().loft.rings
        assertTrue(band.all { it.radius > body.neckRadius && it.center.y > body.landmarks.shoulderY })
    }

    @Test
    fun `the garment never sinks into the body`() {
        GarmentCategory.entries.forEach { category ->
            Fit.entries.forEach { fit ->
                val garment = shape(category, fit = fit)
                garment.parts(GarmentPart.BODY).forEach { piece ->
                    piece.loft.rings.forEach { ring ->
                        assertTrue("${category.name} 的躯干在 ${ring.center.y} 处穿进了身体", ring.radius > torsoRadius(ring.center.y) + 0.003f)
                        // 前后方向也要在外面：身体和外壳的截面都是扁的
                        assertTrue(ring.radius * piece.depth > torsoRadius(ring.center.y) * body.torsoDepth)
                    }
                    // 两圈之间也要在外面：布面是直的，身体却有鼓出来的地方（大腿根的圆头）
                    val rings = piece.loft.rings
                    val lowest = rings.minOf { it.center.y }
                    val highest = rings.maxOf { it.center.y }
                    for (step in 0..60) {
                        val y = lowest + (highest - lowest) * step / 60f
                        assertTrue("${category.name} ${fit} 的躯干在 $y 处穿进了身体", radiusAt(piece, y) > GarmentShapes.bodyHalfAt(body, y) + 0.002f)
                    }
                }
                garment.parts(GarmentPart.SLEEVE).forEach { piece ->
                    assertOutsideLimb(piece, if (piece.loft.rings.first().center.x < 0f) body.leftArm else body.rightArm, "${category.name} 的袖子")
                }
                garment.parts(GarmentPart.LEG).forEach { piece ->
                    assertOutsideLimb(piece, if (piece.loft.rings.first().center.x < 0f) body.leftLeg else body.rightLeg, "${category.name} 的裤腿")
                }
            }
        }
    }

    @Test
    fun `trouser legs and skirts follow the length given in the conversation`() {
        fun legHem(lengthCm: Double?) =
            shape(GarmentCategory.TROUSER, GarmentDesign(lengthCm = lengthCm)).parts(GarmentPart.LEG).first().loft.rings.last().center.y
        assertTrue(legHem(90.0) > legHem(null) + 0.05f)

        fun skirtHem(lengthCm: Double?) =
            shape(GarmentCategory.SKIRT, GarmentDesign(lengthCm = lengthCm)).parts(GarmentPart.BODY).last().loft.rings.minOf { it.center.y }
        assertEquals(body.landmarks.waistY - 0.50f, skirtHem(50.0), 1e-4f)
    }

    @Test
    fun `the garment is wider than the body at the chest, a looser fit makes it wider, and the model's rows count`() {
        fun chest(fit: Fit = Fit.REGULAR, chestCm: Double? = null): Float {
            val rows = chestCm?.let { listOf(SizeSpecItem("胸围", it)) } ?: emptyList()
            val rings = shape(GarmentCategory.SHIRT, fit = fit, rows = rows).parts(GarmentPart.BODY).first().loft.rings
            return rings.first { abs(it.center.y - body.landmarks.chestY) < 1e-4f }.radius
        }

        assertTrue(chest() > body.landmarks.chestHalf)
        assertTrue(chest(fit = Fit.LOOSE) > chest())
        assertTrue(chest() > chest(fit = Fit.SLIM))
        assertTrue(chest(chestCm = 120.0) > chest(chestCm = 100.0))
    }

    @Test
    fun `a garment for a bigger body is bigger than one for a smaller body`() {
        fun chest(heightCm: Double, chestCm: Double, waistCm: Double, hipCm: Double, sex: Sex): Float {
            val size = BodyMeasurements(
                mapOf(MeasureId.HEIGHT to heightCm, MeasureId.CHEST to chestCm, MeasureId.WAIST to waistCm, MeasureId.HIP to hipCm),
            )
            val spec = PatternSpec(category = GarmentCategory.SHIRT)
            val garment = GarmentShapes.from(
                BodyProfiles.from(size, sex),
                GarmentMeasures(FlowPattern(spec = spec, sizeSpec = PatternMath.sizeSpec(size, sex, spec)), size, sex),
            )
            return garment.parts(GarmentPart.BODY).first().loft.rings.maxOf { it.radius }
        }

        assertTrue(chest(185.0, 110.0, 95.0, 105.0, Sex.MALE) > chest(155.0, 80.0, 60.0, 86.0, Sex.FEMALE))
    }

    @Test
    fun `a long coat reaches lower than a short blouse`() {
        fun hem(category: GarmentCategory) = shape(category).parts(GarmentPart.BODY).first().loft.rings.minOf { it.center.y }
        assertTrue(hem(GarmentCategory.COAT) < hem(GarmentCategory.BLOUSE))
    }

    @Test
    fun `trouser legs end above the floor and open as wide as the hem says, a loose skirt flares more`() {
        val leg = shape(GarmentCategory.TROUSER).parts(GarmentPart.LEG).first().loft.rings.last()
        assertTrue(leg.center.y > 0.02f)
        assertTrue(leg.center.y >= body.landmarks.ankleY - 0.021f)
        val hemCm = PatternMath.sizeSpec(measurements, Sex.MALE, PatternSpec(category = GarmentCategory.TROUSER)).first { it.name == "裤口" }.valueCm
        // 裤口是一条腿平摊的宽度，围长是它的两倍
        assertEquals((hemCm * 2 / (2 * PI) / 100.0).toFloat(), leg.radius, 1e-4f)

        fun flare(fit: Fit): Float {
            val rings = shape(GarmentCategory.SKIRT, fit = fit).parts(GarmentPart.BODY).last().loft.rings
            return rings.maxOf { it.radius } - rings.minOf { it.radius }
        }
        assertTrue(flare(Fit.LOOSE) > flare(Fit.REGULAR))
        assertTrue(flare(Fit.REGULAR) > flare(Fit.SLIM))
    }
}
