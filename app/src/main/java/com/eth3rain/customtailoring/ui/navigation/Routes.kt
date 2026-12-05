package com.eth3rain.customtailoring.ui.navigation

/** 全部页面路由。 */
object Routes {
    /** 承载底部标签页的外层页面。详情页在它之上进出。 */
    const val MAIN = "main"

    // 底部标签页
    const val HOME = "home"
    const val COMMUNITY = "community"
    const val ME = "me"

    // 「我的」下面的页面
    const val ACCOUNT = "account"
    const val PROFILE = "profile"
    const val RECORDS = "records"
    const val SETTINGS = "settings"

    const val MEASURE = "measure?recordId={recordId}"
    const val FLOW = "flow/{recordId}"
    /** 自己勾勒：从对话流程页进来，画完回到对话。 */
    const val SKETCH = "sketch/{recordId}"
    const val RECORD_DETAIL = "record/{recordId}"
    const val AGENT = "agent"
    const val MY_POSTS = "my_posts"
    const val COMPOSE = "compose?postId={postId}"

    // 社区的二级页面
    const val POST = "post/{postId}"
    const val USER = "user/{userId}"
    const val SEARCH = "search"
    const val TOPIC = "topic/{topic}"

    /** 底部标签页的路由。 */
    val topLevel = setOf(HOME, COMMUNITY, ME)

    /** 使用向导协议里写的页面名对应的路由；不是约定的页面名时返回 null。 */
    fun fromGuide(target: String): String? = when (target) {
        HOME, COMMUNITY, ME, RECORDS, SETTINGS -> target
        "measure" -> measure()
        "search" -> SEARCH
        else -> null
    }

    fun measure(recordId: String? = null): String =
        if (recordId == null) "measure" else "measure?recordId=$recordId"

    fun flow(recordId: String): String = "flow/$recordId"

    fun sketch(recordId: String): String = "sketch/$recordId"

    fun recordDetail(recordId: String): String = "record/$recordId"

    fun compose(postId: String? = null): String =
        if (postId == null) "compose" else "compose?postId=$postId"

    fun post(postId: String): String = "post/$postId"

    fun user(userId: String): String = "user/$userId"

    /** 话题里可能有斜杠、空格等字符，放进路径前要先编码。 */
    fun topic(topic: String): String = "topic/${encodeSegment(topic)}"

    /**
     * 把一段文字编码成路径里的一段：只保留 URI 里不用编码的字符，其余按 UTF-8 逐字节写成 %XX。
     * 画面上显示的是解码后的文字，所以只能用百分号编码，不能丢字符。
     */
    private fun encodeSegment(raw: String): String {
        val allowed = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-!.~'()*"
        val out = StringBuilder()
        for (byte in raw.toByteArray(Charsets.UTF_8)) {
            val code = byte.toInt() and 0xFF
            val ch = code.toChar()
            if (code < 0x80 && ch in allowed) out.append(ch) else out.append("%%%02X".format(code))
        }
        return out.toString()
    }
}
