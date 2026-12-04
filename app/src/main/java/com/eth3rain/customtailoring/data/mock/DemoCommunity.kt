package com.eth3rain.customtailoring.data.mock

import com.eth3rain.customtailoring.data.local.CommunityData
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostTopics
import java.util.concurrent.TimeUnit

/**
 * 社区第一次打开时放进去的演示数据：几位示例用户和几条动态。
 * 配图由调用方按「图片键」提供，缺图时那条动态就没有配图。
 */
object DemoCommunity {

    private val HOUR = TimeUnit.HOURS.toMillis(1)

    private val MINUTE = TimeUnit.MINUTES.toMillis(1)

    val USERS = listOf(
        CommunityUser("u_ling", "裁缝阿玲", "十年裁缝，专注衬衫和西装"),
        CommunityUser("u_mu", "木木成衣", "自己量，自己做"),
        CommunityUser("u_ye", "叶师傅版房", "版房日常"),
        CommunityUser("u_nan", "阿南的手作", "连衣裙爱好者"),
        CommunityUser("u_zhou", "周周试衣间", "每一件都先试穿"),
    )

    fun seed(images: Map<String, String>, now: Long = System.currentTimeMillis()): CommunityData = CommunityData(
        seeded = true,
        users = USERS,
        posts = listOf(
            post(images, "p1", "u_ling", now - 13 * MINUTE,
                "第一件自己量的衬衫下线了。胸围放量 8 cm，肩线按量体结果收了 0.5 cm，上身很服帖。#衬衫 #自制成衣",
                imageKeys = listOf("shirt_blue")),
            post(images, "p2", "u_nan", now - 42 * MINUTE,
                "补了侧面照之后臀围修正了，连衣裙的腰线终于对了。侧面照真的很有用。#连衣裙 #量体小技巧",
                imageKeys = listOf("dress_pink")),
            post(images, "p3", "u_mu", now - 2 * HOUR,
                "拍量体照片的要点：穿贴身的薄衣服，站在纯色墙前，离镜头 2 到 3 米，全身都要在画面里。下面是我的正面和侧面，给大家参考。#量体拍照",
                imageKeys = listOf("figure_front", "figure_side"),
                allowAsExample = true),
            post(images, "p4", "u_ye", now - 5 * HOUR,
                "今天开了两件西装外套的版，领子和驳头最费工夫。#西装 #制版",
                imageKeys = listOf("jacket_grey")),
            post(images, "p5", "u_zhou", now - 27 * HOUR,
                "大衣试穿，袖子觉得有点长，在对话里让模型改短了 2 cm，三维模型立刻就变了。#大衣 #三维试穿",
                imageKeys = listOf("coat_camel")),
            post(images, "p6", "u_ling", now - 50 * HOUR,
                "裤装打版，裤长按腿长数据来，腰头留了 2 cm 的松量。#裤装 #制版",
                imageKeys = listOf("trousers_navy")),
            post(images, "p7", "u_mu", now - 74 * HOUR,
                "半身裙的褶量试了三种，最后选了中间那种。#半身裙 #自制成衣",
                imageKeys = listOf("skirt_green")),
            post(images, "p8", "u_nan", now - 4 * 24 * HOUR,
                "量体之前记得先在「我的 → 个人资料」里填好性别、身高和体重，对话里大模型会直接问你要不要采用，省得每次重说。#量体小技巧"),
            post(images, "p9", "u_zhou", now - 5 * 24 * HOUR,
                "第一次拍侧面照只拍了半身，点「下一步」被检查拦下来了，只好重拍。正面照一定要全身都拍进去。#量体拍照"),
        ),
    )

    private fun post(
        images: Map<String, String>,
        id: String,
        author: String,
        at: Long,
        text: String,
        imageKeys: List<String> = emptyList(),
        allowAsExample: Boolean = false,
    ): Post = Post(
        id = id,
        authorId = author,
        createdAt = at,
        text = text,
        imagePaths = imageKeys.mapNotNull(images::get),
        topics = PostTopics.extract(text),
        allowAsExample = allowAsExample,
    )
}
