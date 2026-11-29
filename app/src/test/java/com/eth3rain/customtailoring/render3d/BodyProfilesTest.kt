package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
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

class GarmentShapesTest {

    private val body = BodyProfiles.from(Anthropometry.referenceSet(170.0, 65.0, Sex.MALE), Sex.MALE)

    private val length = 0.7f

    @Test
    fun `a shirt has a body piece and two sleeves`() {
        val shirt = GarmentShapes.from(body, PatternSpec(category = GarmentCategory.SHIRT), length)
        assertEquals(3, shirt.pieces.size)
    }

    @Test
    fun `a dress has no sleeves and trousers have a waist piece and two legs`() {
        assertEquals(1, GarmentShapes.from(body, PatternSpec(category = GarmentCategory.DRESS), length).pieces.size)
        assertEquals(3, GarmentShapes.from(body, PatternSpec(category = GarmentCategory.TROUSER), length).pieces.size)
        assertEquals(1, GarmentShapes.from(body, PatternSpec(category = GarmentCategory.SKIRT), length).pieces.size)
    }

    @Test
    fun `every piece has one radius per ring`() {
        GarmentCategory.entries.forEach { category ->
            GarmentShapes.from(body, PatternSpec(category = category), length).pieces.forEach { piece ->
                assertEquals(piece.loft.rings.size, piece.loft.radii().size)
            }
        }
    }

    @Test
    fun `the garment is wider than the body at the chest`() {
        val shirt = GarmentShapes.from(body, PatternSpec(category = GarmentCategory.SHIRT), length)
        val chestRing = shirt.pieces.first().loft.rings.first { kotlin.math.abs(it.center.y - body.landmarks.chestY) < 1e-4f }
        assertTrue(chestRing.radius > body.landmarks.chestHalf)
    }

    @Test
    fun `a looser fit makes a wider garment`() {
        fun chestRadius(fit: Fit): Float {
            val garment = GarmentShapes.from(body, PatternSpec(category = GarmentCategory.SHIRT, fit = fit), length)
            return garment.pieces.first().loft.rings.first { kotlin.math.abs(it.center.y - body.landmarks.chestY) < 1e-4f }.radius
        }
        assertTrue(chestRadius(Fit.LOOSE) > chestRadius(Fit.REGULAR))
        assertTrue(chestRadius(Fit.REGULAR) > chestRadius(Fit.SLIM))
    }

    @Test
    fun `a garment for a bigger body is bigger than one for a smaller body`() {
        val big = BodyProfiles.from(
            BodyMeasurements(mapOf(MeasureId.HEIGHT to 185.0, MeasureId.CHEST to 110.0, MeasureId.WAIST to 95.0, MeasureId.HIP to 105.0)),
            Sex.MALE,
        )
        val small = BodyProfiles.from(
            BodyMeasurements(mapOf(MeasureId.HEIGHT to 155.0, MeasureId.CHEST to 80.0, MeasureId.WAIST to 60.0, MeasureId.HIP to 86.0)),
            Sex.FEMALE,
        )
        fun chestRadius(body: BodyProfile) =
            GarmentShapes.from(body, PatternSpec(category = GarmentCategory.SHIRT), length).pieces.first().loft.rings
                .first { kotlin.math.abs(it.center.y - body.landmarks.chestY) < 1e-4f }.radius
        assertTrue(chestRadius(big) > chestRadius(small))
    }

    @Test
    fun `a long coat reaches lower than a short blouse`() {
        fun hem(pieces: List<GarmentPiece>) = pieces.first().loft.rings.minOf { it.center.y }
        val coat = GarmentShapes.from(body, PatternSpec(category = GarmentCategory.COAT), null)
        val blouse = GarmentShapes.from(body, PatternSpec(category = GarmentCategory.BLOUSE), null)
        assertTrue(hem(coat.pieces) < hem(blouse.pieces))
    }
}
