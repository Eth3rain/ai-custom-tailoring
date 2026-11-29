package com.eth3rain.customtailoring.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally

/** 页面滑动过渡的时长（毫秒）。 */
const val PAGE_SLIDE_MS = 360

/** 标签页之间淡入淡出的时长（毫秒）。 */
const val TAB_FADE_IN_MS = 220
const val TAB_FADE_OUT_MS = 150

/** 与 Android 的 BackEventCompat.EDGE_LEFT / EDGE_RIGHT 取值相同，放在这里是为了能脱离 Android 类做测试。 */
const val SWIPE_EDGE_LEFT = 0
const val SWIPE_EDGE_RIGHT = 1

/**
 * 返回手势里当前页面滑出的方向：从左边缘开始时向右（1），从右边缘开始时向左（-1）。
 * 未知时按从左边缘开始处理。
 */
fun backSlideDirection(swipeEdge: Int?): Int = if (swipeEdge == SWIPE_EDGE_RIGHT) -1 else 1

/**
 * 进入详情页：新页面从右侧整屏滑入，底下的页面（带底部导航栏）向左整屏滑出。
 * 两页首尾相接，像推一条纸带。
 */
fun pagePushEnter(): EnterTransition =
    slideInHorizontally(tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing)) { it }

fun pagePushExit(): ExitTransition =
    slideOutHorizontally(tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing)) { -it }

/**
 * 返回：当前页面沿手势方向整屏滑出，上一页从另一侧整屏滑回。
 *
 * 上一页被推出去时停在屏幕左侧一整屏的位置，所以不管手势从哪边开始，它从对面滑回来都不会跳。
 * 返回手势左、右边缘都能触发，这里必须两个方向都自洽。
 *
 * 不加淡入淡出，这样手势进行中页面是跟着手指移动的，松手后从当前位置继续滑完，两个阶段没有跳变。
 */
fun pagePopEnter(swipeEdge: Int? = null): EnterTransition {
    val direction = backSlideDirection(swipeEdge)
    return slideInHorizontally(tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing)) { -direction * it }
}

fun pagePopExit(swipeEdge: Int? = null): ExitTransition {
    val direction = backSlideDirection(swipeEdge)
    return slideOutHorizontally(tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing)) { direction * it }
}

/** 标签页之间切换用淡入淡出，滑动会让人误以为是进入了新页面。 */
fun tabFadeIn(): EnterTransition = fadeIn(tween(TAB_FADE_IN_MS))

fun tabFadeOut(): ExitTransition = fadeOut(tween(TAB_FADE_OUT_MS))
