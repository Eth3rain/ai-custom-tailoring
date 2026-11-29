package com.eth3rain.customtailoring.modelstore

import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.ModelInfo
import com.eth3rain.customtailoring.domain.ModelInput
import com.eth3rain.customtailoring.domain.ModelTask
import com.eth3rain.customtailoring.domain.OutputBinding

/**
 * 应用内置的模型清单。
 *
 * 后端的模型托管方式确定后，把 [ModelInfo.downloadUrl] 和 [ModelInfo.sha256] 换成真实值；
 * 或在设置里填写「模型清单地址」，让应用从服务器拉取同样的 JSON 数组。
 */
object BuiltInModels {

    val all: List<ModelInfo> = listOf(
        ModelInfo(
            id = "body-measure-v1",
            task = ModelTask.MEASUREMENT,
            name = "人体测量模型",
            version = "待发布",
            sizeBytes = 0,
            downloadUrl = "",
            bindings = MeasureId.entries.mapIndexed { index, id ->
                OutputBinding(element = index, measure = id, label = id.label)
            },
            notes = "输入全身照，输出 11 项身体数据。模型文件由后端提供后填入下载地址。",
        ),
        ModelInfo(
            id = "pattern-design-v1",
            task = ModelTask.PATTERN,
            name = "款式制版模型",
            version = "待发布",
            sizeBytes = 0,
            downloadUrl = "",
            input = ModelInput.MEASUREMENTS,
            outputIsImage = true,
            notes = "输入身体数据，输出版型预览图。模型文件由后端提供后填入下载地址。",
        ),
    )
}
