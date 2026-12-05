package com.eth3rain.customtailoring.export

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.engine.GarmentMeasures
import com.eth3rain.customtailoring.util.Formats
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 可以保存的四种格式。模型在数据块里用 [key] 写（例如 `"exports":["json","csv","png","pdf"]`），
 * 页面上的保存卡按它给出按钮。
 */
enum class ExportFormat(val key: String, val label: String, val extension: String, val mimeType: String) {
    JSON("json", "JSON 数据文件", "json", "application/json"),
    CSV("csv", "CSV 数据表格", "csv", "text/csv"),
    PNG("png", "PNG 制版展开图", "png", "image/png"),
    PDF("pdf", "PDF 汇总报告", "pdf", "application/pdf");

    companion object {
        /** 数据块里的写法对应的格式；不认识的返回 null。 */
        fun fromKey(key: String): ExportFormat? = entries.firstOrNull { it.key == key.trim().lowercase() }
    }
}

/** 导出用的那份数据：一条记录在对话里得出的资料、量体和制版结果。 */
data class ExportData(
    val recordName: String,
    val createdAt: Long,
    val exportedAt: Long,
    val profile: FlowProfile,
    val measurements: BodyMeasurements,
    val pattern: FlowPattern,
    /** 这次对话用的是演示实现：文件里要标明是演示数据。 */
    val demo: Boolean,
) {
    val sex: Sex get() = profile.sex.takeIf { it != Sex.UNSPECIFIED } ?: Sex.MALE
}

/** 报告里的一节：一个标题，下面几行。表格的表头也算一行。 */
internal data class ReportSection(val title: String, val rows: List<List<String>>)

/**
 * 把量体制版的结果写成文件。JSON 和 CSV 在这里直接生成文字；PNG 和 PDF 要画图，在 [ExportFiles] 里。
 * 文件里的文字内容都来自同一份 [reportSections]，数值和页面上看到的一致。
 */
object FlowExporter {

    private val json = Json { prettyPrint = true; prettyPrintIndent = "  " }

    /** 文件名里不能有的字符：\ / : * ? " < > | 和控制字符。 */
    private val unsafe = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    /** 建议的文件名：量体成衣-记录名-时间.扩展名。 */
    fun suggestedFileName(data: ExportData, format: ExportFormat): String {
        val name = data.recordName.replace(unsafe, "_").trim().take(40).ifBlank { "记录" }
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").format(Instant.ofEpochMilli(data.exportedAt).atZone(ZoneId.systemDefault()))
        return "量体成衣-$name-$stamp.${format.extension}"
    }

    /**
     * 展开图下面的一行小字，PNG 和 PDF 里的图都带：单看一张图时也要知道它是示意；
     * 演示实现画出来的，这里照 [reportSections] 的规矩标明。
     */
    internal fun imageNote(demo: Boolean): String =
        listOfNotNull("基础版型示意，不是可以直接下料的裁剪图", "演示数据".takeIf { demo }).joinToString(" · ")

    /** 报告的每一节。空的小节不放。 */
    internal fun reportSections(data: ExportData): List<ReportSection> {
        val pattern = data.pattern
        val spec = pattern.spec
        val design = pattern.design
        val upper = !spec.category.lowerBody
        val notes = listOfNotNull(
            "展开图是按量体和制版数据画的基础版型示意，不是可以直接下料的裁剪图。",
            "这份文件里有演示实现给出的数据，不代表真实的量体和制版结果。".takeIf { data.demo },
        )
        return listOfNotNull(
            ReportSection(
                "个人资料",
                listOfNotNull(
                    listOf("性别", data.profile.sex.label),
                    data.profile.heightCm?.let { listOf("身高", Formats.cm(it)) },
                    data.profile.weightKg?.let { listOf("体重", Formats.kg(it)) },
                    data.profile.age?.let { listOf("年龄", "$it 岁") },
                ),
            ),
            ReportSection(
                "量体数据",
                listOf(listOf("项目", "数值", "单位", "置信度")) + MeasureId.entries.mapNotNull { id ->
                    val value = data.measurements[id] ?: return@mapNotNull null
                    listOf(id.label, Formats.trim(value), id.unit, data.measurements.confidence[id]?.let { Formats.percent(it) } ?: "")
                },
            ),
            ReportSection(
                "制版数据",
                listOfNotNull(
                    listOf("品类", spec.category.label),
                    listOf("风格", spec.style.label),
                    listOf("面料", spec.fabric.label),
                    listOf("版型", spec.fit.label),
                    if (upper) listOf("袖型", design.sleeveType(spec.category).label) else null,
                    if (upper) listOf("领型", design.collarType(spec.category).label) else null,
                    listOf("颜色", colorHex(spec.colorArgb)),
                    pattern.suggestedSize.takeIf { it.isNotBlank() }?.let { listOf("推荐尺码", it) },
                ),
            ),
            ReportSection(
                "成品规格",
                listOf(listOf("项目", "厘米")) + GarmentMeasures(pattern, data.measurements, data.sex).rows().map { listOf(it.name, Formats.trim(it.valueCm)) },
            ),
            ReportSection(
                "设计参数",
                listOfNotNull(
                    design.lengthCm?.let { listOf(spec.category.lengthLabel, Formats.trim(it)) },
                    design.sleeveLengthCm?.let { listOf("袖长", Formats.trim(it)) },
                    design.collarCm?.let { listOf("领围", Formats.trim(it)) },
                    design.hemCm?.let { listOf("下摆", Formats.trim(it)) },
                    design.easeCm?.let { listOf("松量", Formats.trim(it)) },
                ),
            ).takeIf { it.rows.isNotEmpty() },
            ReportSection("制版说明", pattern.notes.map { listOf(it) }).takeIf { pattern.notes.isNotEmpty() },
            ReportSection("说明", notes.map { listOf(it) }),
        )
    }

    /** JSON：资料、量体、制版数据（含整张成品规格表和设计参数），字段名固定，方便后端或别的软件读取。 */
    fun json(data: ExportData): String {
        val pattern = data.pattern
        val spec = pattern.spec
        val design = pattern.design
        val root = buildJsonObject {
            put("app", "AI 量体成衣")
            put("schema", 1)
            put("demo", data.demo)
            put("record", buildJsonObject {
                put("name", data.recordName)
                put("createdAt", isoTime(data.createdAt))
                put("exportedAt", isoTime(data.exportedAt))
            })
            put("profile", buildJsonObject {
                put("sex", data.profile.sex.name)
                put("sexLabel", data.profile.sex.label)
                put("heightCm", data.profile.heightCm)
                put("weightKg", data.profile.weightKg)
                put("age", data.profile.age)
                put("confirmed", data.profile.confirmed)
            })
            put("measurements", buildJsonArray {
                MeasureId.entries.forEach { id ->
                    val value = data.measurements[id]
                    if (value != null) {
                        add(
                            buildJsonObject {
                                put("id", id.name)
                                put("name", id.label)
                                put("value", value)
                                put("unit", id.unit)
                                put("confidence", data.measurements.confidence[id])
                            },
                        )
                    }
                }
            })
            put("pattern", buildJsonObject {
                put("category", spec.category.name)
                put("categoryLabel", spec.category.label)
                put("style", spec.style.name)
                put("styleLabel", spec.style.label)
                put("fabric", spec.fabric.name)
                put("fabricLabel", spec.fabric.label)
                put("fit", spec.fit.name)
                put("fitLabel", spec.fit.label)
                put("colorArgb", spec.colorArgb)
                put("colorHex", colorHex(spec.colorArgb))
                put("source", spec.source.name)
                put("suggestedSize", pattern.suggestedSize)
                put("design", buildJsonObject {
                    put("lengthCm", design.lengthCm)
                    put("lengthLabel", spec.category.lengthLabel)
                    put("sleeveLengthCm", design.sleeveLengthCm)
                    put("collarCm", design.collarCm)
                    put("hemCm", design.hemCm)
                    put("easeCm", design.easeCm)
                    put("sleeveType", design.sleeveType?.name)
                    put("collarType", design.collarType?.name)
                })
                put("sizeSpec", buildJsonArray {
                    GarmentMeasures(pattern, data.measurements, data.sex).rows().forEach { row ->
                        add(buildJsonObject {
                            put("name", row.name)
                            put("valueCm", row.valueCm)
                        })
                    }
                })
                put("notes", buildJsonArray { pattern.notes.forEach { add(it) } })
            })
        }
        return json.encodeToString(JsonElement.serializer(), root)
    }

    /** CSV：每一节先写标题，再一行一条。带 BOM、用 CRLF 换行，Excel 直接打开中文不乱码。 */
    fun csv(data: ExportData): String {
        val lines = mutableListOf(
            "AI 量体成衣 导出" + if (data.demo) "（演示数据）" else "",
            "记录,${csvField(data.recordName)}",
            "量体时间,${Formats.dateTime(data.createdAt)}",
            "导出时间,${Formats.dateTime(data.exportedAt)}",
            "",
        )
        reportSections(data).forEach { section ->
            lines += csvField(section.title)
            section.rows.forEach { row -> lines += row.joinToString(",") { csvField(it) } }
            lines += ""
        }
        return "\uFEFF" + lines.joinToString("\r\n")
    }

    private fun csvField(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + value.replace("\"", "\"\"") + "\"" else value

    private fun colorHex(argb: Long): String = String.format("#%06X", argb and 0xFFFFFF)

    private fun isoTime(epochMs: Long): String =
        DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
}
