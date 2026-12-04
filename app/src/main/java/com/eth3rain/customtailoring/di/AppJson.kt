package com.eth3rain.customtailoring.di

import kotlinx.serialization.json.Json

/** 全应用共用的 JSON 配置：记录文件、设置和云端接口的返回都用它。 */
val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = true
    // 旧版本存下的枚举值（例如已经移除的本地引擎）读成默认值，整条记录不至于作废
    coerceInputValues = true
}
