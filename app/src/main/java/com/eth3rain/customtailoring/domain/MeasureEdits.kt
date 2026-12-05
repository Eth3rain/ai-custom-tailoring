package com.eth3rain.customtailoring.domain

import com.eth3rain.customtailoring.util.Formats
import kotlin.math.round

/**
 * 在量体数据卡上加减的规则，都是纯函数。
 * 改动先落在本地，三维人体立刻跟着变；稍后再合并成一句话告诉模型（「调整量体数据：肩宽 44.5 厘米」）。
 * 模型回数据时整组替换量体数据，用户刚改过的几项要写回去，不能被它盖掉。
 */
object MeasureEdits {

    /** 自动发给模型的那句话的开头。 */
    const val PREFIX = "调整量体数据"

    /** 每按一次加减的量：长度、围度 0.5 厘米，体重 0.5 公斤。 */
    const val STEP = 0.5

    /** 减到这个数就不再往下减，免得出现 0 或负数。 */
    private const val FLOOR_CM = 10.0
    private const val FLOOR_KG = 10.0

    /**
     * 把 [measurements] 里的 [id] 加上 [delta]，结果保留一位小数。
     * 这一项原来没有数值时原样返回；用户改过的项不再带模型给的置信度。
     */
    fun adjust(measurements: BodyMeasurements, id: MeasureId, delta: Double): BodyMeasurements {
        val current = measurements[id] ?: return measurements
        val floor = if (id.isWeight) FLOOR_KG else FLOOR_CM
        val value = round((current + delta).coerceAtLeast(floor) * 10.0) / 10.0
        return measurements.copy(
            values = measurements.values + (id to value),
            confidence = measurements.confidence - id,
        )
    }

    /** 告诉模型的那句话，例如「调整量体数据：肩宽 44.5 厘米、腰围 78 厘米」。按改动的先后排列。 */
    fun message(edits: Map<MeasureId, Double>): String = PREFIX + "：" + edits.entries.joinToString("、") { (id, value) ->
        "${id.label} ${Formats.trim(value)} ${if (id.isWeight) "公斤" else "厘米"}"
    }

    /**
     * 把 [edits] 里的几项写回 [state] 的量体数据。并入模型回的数据块之后调用：
     * 还没告诉模型的改动，和这一轮刚告诉模型的改动，都以用户改的为准。
     */
    fun keep(state: FlowState, edits: Map<MeasureId, Double>): FlowState {
        val measurements = state.measurements ?: return state
        if (edits.isEmpty()) return state
        return state.copy(
            measurements = measurements.copy(
                values = measurements.values + edits,
                confidence = measurements.confidence - edits.keys,
            ),
        )
    }
}
