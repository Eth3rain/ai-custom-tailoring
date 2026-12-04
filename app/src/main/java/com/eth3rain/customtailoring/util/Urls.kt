package com.eth3rain.customtailoring.util

/** 服务地址的整理与拼接。 */
object Urls {

    /** 去掉首尾空白和末尾斜杠；补全缺失的协议头。空串保持为空。 */
    fun normalizeBase(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://$s"
        return s.trimEnd('/')
    }

    /** 去掉地址末尾的 /v1：这样填不填 v1，都能拼出 /v1/... 的接口地址。 */
    fun apiBase(raw: String): String = normalizeBase(raw).removeSuffix("/v1")

    /** 拼接路径，保证中间只有一个斜杠。 */
    fun join(base: String, path: String): String = normalizeBase(base) + "/" + path.trimStart('/')

    fun isValidHttpUrl(raw: String): Boolean {
        val s = normalizeBase(raw)
        return s.startsWith("http://") || s.startsWith("https://")
    }
}
