package com.eth3rain.customtailoring.ui.navigation

/** 全部页面路由。 */
object Routes {
    /** 承载四个底部标签页的外层页面。详情页在它之上进出。 */
    const val MAIN = "main"

    const val HOME = "home"
    const val RECORDS = "records"
    const val MODELS = "models"
    const val SETTINGS = "settings"
    const val MEASURE = "measure?recordId={recordId}"
    const val PATTERN = "pattern/{recordId}"
    const val TRY_ON = "tryon/{recordId}"
    const val RECORD_DETAIL = "record/{recordId}"
    const val AGENT = "agent"

    /** 底部标签页的路由。 */
    val topLevel = setOf(HOME, RECORDS, MODELS, SETTINGS)

    fun measure(recordId: String? = null): String =
        if (recordId == null) "measure" else "measure?recordId=$recordId"

    fun pattern(recordId: String): String = "pattern/$recordId"

    fun tryOn(recordId: String): String = "tryon/$recordId"

    fun recordDetail(recordId: String): String = "record/$recordId"
}
