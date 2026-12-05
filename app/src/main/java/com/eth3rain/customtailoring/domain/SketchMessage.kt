package com.eth3rain.customtailoring.domain

/**
 * 勾勒完成时替用户发给大模型的那句话：说明图是自己勾勒的，再带上品类和要求。
 * 大模型靠这句话区分勾勒图和参考图，应用自己的演示剧本也靠它。
 */
fun sketchMessage(category: GarmentCategory?, words: String): String {
    val wants = listOfNotNull(category?.let { "品类是${it.label}" }, words.trim().takeIf { it.isNotEmpty() })
    return "这是我勾勒的款式，" + if (wants.isEmpty()) "就按这个样子来" else wants.joinToString("，")
}
