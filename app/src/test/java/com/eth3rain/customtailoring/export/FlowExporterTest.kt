package com.eth3rain.customtailoring.export

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.engine.PatternMath
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 导出的文字内容：文件名、JSON 和 CSV 的格式稳定，数值和页面上看到的一致。 */
class FlowExporterTest {

    private val measurements = Anthropometry.referenceSet(175.0, 70.0, Sex.MALE)

    private val spec = PatternSpec(category = GarmentCategory.SHIRT, colorArgb = 0xFF2F5D8A)

    private val stamp = Regex("-\\d{8}-\\d{4}\\.")

    private fun data(
        pattern: FlowPattern = FlowPattern(
            spec = spec,
            design = GarmentDesign(lengthCm = 76.0, sleeveLengthCm = 55.5),
            // 模型把胸围这一行改成了 112
            sizeSpec = PatternMath.sizeSpec(measurements, Sex.MALE, spec).map { if (it.name == "胸围") it.copy(valueCm = 112.0) else it },
            suggestedSize = "L · 175/96A",
            notes = listOf("肩宽偏宽, 建议做插肩袖", "标准版型"),
        ),
        demo: Boolean = true,
        name: String = "衬衫/休闲: 第一版",
    ) = ExportData(
        recordName = name,
        createdAt = 1_700_000_000_000L,
        exportedAt = 1_700_000_000_000L,
        profile = FlowProfile(sex = Sex.MALE, heightCm = 175.0, weightKg = 70.0, confirmed = true),
        measurements = measurements,
        pattern = pattern,
        demo = demo,
    )

    @Test
    fun `formats are found by the keys the model writes, unknown ones are dropped`() {
        assertEquals(ExportFormat.JSON, ExportFormat.fromKey("json"))
        assertEquals(ExportFormat.PDF, ExportFormat.fromKey(" PDF "))
        assertEquals("image/png", ExportFormat.PNG.mimeType)
        assertNull(ExportFormat.fromKey("xlsx"))
    }

    @Test
    fun `file names carry the record name without characters a file name cannot have`() {
        val name = FlowExporter.suggestedFileName(data(), ExportFormat.PDF)
        assertTrue(name, Regex("量体成衣-衬衫_休闲_ 第一版-\\d{8}-\\d{4}\\.pdf").matches(name))

        val blank = FlowExporter.suggestedFileName(data(name = "  "), ExportFormat.JSON)
        assertTrue(blank, Regex("量体成衣-记录-\\d{8}-\\d{4}\\.json").matches(blank))

        // 太长的名字截短，时间戳和扩展名照旧
        val long = FlowExporter.suggestedFileName(data(name = "x".repeat(80)), ExportFormat.CSV)
        assertEquals("量体成衣-" + "x".repeat(40), long.replace(stamp, "").removeSuffix("csv"))
    }

    @Test
    fun `the report lists what was measured, the whole spec table and the design values`() {
        val sections = FlowExporter.reportSections(data())
        assertEquals(listOf("个人资料", "量体数据", "制版数据", "成品规格", "设计参数", "制版说明", "说明"), sections.map { it.title })

        assertEquals(listOf(listOf("性别", "男"), listOf("身高", "175.0 cm"), listOf("体重", "70.0 kg")), sections[0].rows)
        assertEquals(listOf("项目", "数值", "单位", "置信度"), sections[1].rows.first())
        assertEquals(MeasureId.entries.size, sections[1].rows.size - 1)
        // 参考数据没有置信度，这一格留空
        assertTrue(sections[1].rows.contains(listOf("体重", "70", "kg", "")))

        val garment = sections[2].rows
        assertTrue(garment.contains(listOf("品类", "衬衫")))
        assertTrue(garment.contains(listOf("袖型", "长袖")))
        assertTrue(garment.contains(listOf("领型", "翻领")))
        assertTrue(garment.contains(listOf("颜色", "#2F5D8A")))
        assertTrue(garment.contains(listOf("推荐尺码", "L · 175/96A")))

        // 模型给的行覆盖了推算的行；对话里调过的衣长、袖长写回同名的行，和展开图上一致
        val sizes = sections[3].rows
        assertTrue(sizes.contains(listOf("衣长", "76")))
        assertTrue(sizes.contains(listOf("胸围", "112")))
        assertTrue(sizes.contains(listOf("袖长", "55.5")))
        assertEquals(listOf(listOf("衣长", "76"), listOf("袖长", "55.5")), sections[4].rows)
        assertEquals(listOf(listOf("肩宽偏宽, 建议做插肩袖"), listOf("标准版型")), sections[5].rows)

        // 演示实现给出的数据要标明
        assertTrue(sections[6].rows.any { it.first().contains("演示实现给出的数据") })
        assertFalse(FlowExporter.reportSections(data(demo = false))[6].rows.any { it.first().contains("演示实现") })

        // 展开图下面的那行小字也是：单看一张图（PNG）要知道它是示意，演示画的还要标明
        assertEquals("基础版型示意，不是可以直接下料的裁剪图 · 演示数据", FlowExporter.imageNote(demo = true))
        assertEquals("基础版型示意，不是可以直接下料的裁剪图", FlowExporter.imageNote(demo = false))
    }

    @Test
    fun `lower garments talk about trouser length and have no sleeve or collar rows`() {
        val trouserSpec = PatternSpec(category = GarmentCategory.TROUSER)
        val sections = FlowExporter.reportSections(
            data(
                FlowPattern(
                    spec = trouserSpec,
                    design = GarmentDesign(lengthCm = 100.0),
                    sizeSpec = PatternMath.sizeSpec(measurements, Sex.MALE, trouserSpec),
                ),
            ),
        )
        assertTrue(sections[2].rows.none { it.first() == "袖型" || it.first() == "领型" })
        assertEquals(listOf(listOf("裤长", "100")), sections[4].rows)
        assertTrue(sections[3].rows.contains(listOf("裤长", "100")))
        // 空的小节不放
        assertFalse(sections.any { it.title == "制版说明" })
    }

    @Test
    fun `json has fixed field names and reads back`() {
        val root = Json.parseToJsonElement(FlowExporter.json(data())).jsonObject

        assertEquals("AI 量体成衣", root["app"]!!.jsonPrimitive.content)
        assertEquals("1", root["schema"]!!.jsonPrimitive.content)
        assertEquals("true", root["demo"]!!.jsonPrimitive.content)
        val record = root["record"]!!.jsonObject
        assertEquals("衬衫/休闲: 第一版", record["name"]!!.jsonPrimitive.content)
        assertTrue(record["createdAt"]!!.jsonPrimitive.content, record["createdAt"]!!.jsonPrimitive.content.startsWith("2023-11-1"))

        val profile = root["profile"]!!.jsonObject
        assertEquals("MALE", profile["sex"]!!.jsonPrimitive.content)
        assertEquals("175.0", profile["heightCm"]!!.jsonPrimitive.content)
        assertTrue(profile["age"] is JsonNull)
        assertEquals("true", profile["confirmed"]!!.jsonPrimitive.content)

        val rows = root["measurements"]!!.jsonArray
        assertEquals(MeasureId.entries.size, rows.size)
        val chest = rows.first { it.jsonObject["id"]!!.jsonPrimitive.content == "CHEST" }.jsonObject
        assertEquals("胸围", chest["name"]!!.jsonPrimitive.content)
        assertEquals("cm", chest["unit"]!!.jsonPrimitive.content)
        assertTrue(chest["confidence"] is JsonNull)

        val pattern = root["pattern"]!!.jsonObject
        assertEquals("SHIRT", pattern["category"]!!.jsonPrimitive.content)
        assertEquals("衬衫", pattern["categoryLabel"]!!.jsonPrimitive.content)
        assertEquals("4281294218", pattern["colorArgb"]!!.jsonPrimitive.content)
        assertEquals("#2F5D8A", pattern["colorHex"]!!.jsonPrimitive.content)
        val design = pattern["design"]!!.jsonObject
        assertEquals("衣长", design["lengthLabel"]!!.jsonPrimitive.content)
        assertEquals("55.5", design["sleeveLengthCm"]!!.jsonPrimitive.content)
        assertTrue(design["collarType"] is JsonNull)
        val sizes = pattern["sizeSpec"]!!.jsonArray
        assertEquals("112.0", sizes.first { it.jsonObject["name"]!!.jsonPrimitive.content == "胸围" }.jsonObject["valueCm"]!!.jsonPrimitive.content)
        assertEquals("76.0", sizes.first { it.jsonObject["name"]!!.jsonPrimitive.content == "衣长" }.jsonObject["valueCm"]!!.jsonPrimitive.content)
        assertEquals("肩宽偏宽, 建议做插肩袖", pattern["notes"]!!.jsonArray.first().jsonPrimitive.content)
    }

    @Test
    fun `csv opens in a spreadsheet with its chinese intact and quotes fields that need it`() {
        val csv = FlowExporter.csv(data())

        // 带 BOM；除 BOM 外每个换行都是 CRLF，Excel 直接打开不乱码
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.substring(1).split("\r\n").none { it.contains('\n') || it.contains('\r') })
        assertTrue(csv.contains("AI 量体成衣 导出（演示数据）\r\n"))
        assertTrue(csv.contains("记录,衬衫/休闲: 第一版\r\n"))
        assertTrue(csv.contains("量体数据\r\n项目,数值,单位,置信度\r\n身高,175,cm,\r\n"))
        assertTrue(csv.contains("成品规格\r\n项目,厘米\r\n衣长,76\r\n胸围,112\r\n"))
        // 里有半角逗号的格子加引号
        assertTrue(csv.contains("\r\n\"肩宽偏宽, 建议做插肩袖\"\r\n"))
    }
}
