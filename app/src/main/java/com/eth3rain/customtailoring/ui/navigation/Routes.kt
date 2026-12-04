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
    const val PATTERN = "pattern/{recordId}"
    const val TRY_ON = "tryon/{recordId}"
    const val RECORD_DETAIL = "record/{recordId}"
    const val AGENT = "agent"
    const val MY_POSTS = "my_posts"
    const val COMPOSE = "compose?postId={postId}"

    /** 底部标签页的路由。 */
    val topLevel = setOf(HOME, COMMUNITY, ME)

    /** 使用向导协议里写的页面名对应的路由；不是约定的页面名时返回 null。 */
    fun fromGuide(target: String): String? = when (target) {
        HOME, COMMUNITY, ME, RECORDS, SETTINGS -> target
        "measure" -> measure()
        else -> null
    }

    fun measure(recordId: String? = null): String =
        if (recordId == null) "measure" else "measure?recordId=$recordId"

    fun pattern(recordId: String): String = "pattern/$recordId"

    fun tryOn(recordId: String): String = "tryon/$recordId"

    fun recordDetail(recordId: String): String = "record/$recordId"

    fun compose(postId: String? = null): String =
        if (postId == null) "compose" else "compose?postId=$postId"
}
