package com.eth3rain.customtailoring.domain

/** 一张照片的检查结论。 */
data class PhotoVerdict(
    val path: String,
    val accepted: Boolean,
    /** 不通过的原因，给用户看的；通过时为空。 */
    val reason: String? = null,
)

/**
 * 一组照片的检查结果，顺序和提交的照片一致。
 * 只有每一张都通过才算通过；某张没有结论时按不通过处理。
 */
data class PhotoReview(val verdicts: List<PhotoVerdict>) {

    val passed: Boolean get() = verdicts.isNotEmpty() && verdicts.all { it.accepted }

    val failures: List<PhotoVerdict>
        get() = verdicts.filterNot { it.accepted }.map { it.copy(reason = it.reason?.takeIf(String::isNotBlank) ?: DEFAULT_REASON) }

    companion object {
        const val DEFAULT_REASON = "不符合拍摄要求"

        /** 没有拿到某张照片的结论时用的原因。 */
        const val MISSING_REASON = "没有得到这张照片的检查结果"

        /**
         * 把检查方给出的结论对齐到提交的照片：结论多于照片时多出的丢掉，
         * 少于照片时缺的按「没有结论」算，顺序以提交的照片为准。
         */
        fun of(paths: List<String>, verdicts: List<PhotoVerdict>): PhotoReview {
            val byPath = verdicts.associateBy { it.path }
            return PhotoReview(paths.map { path -> byPath[path] ?: PhotoVerdict(path, accepted = false, reason = MISSING_REASON) })
        }
    }
}

/** 检查服务没有正常返回时抛出，[message] 是给用户看的原因。 */
class PhotoReviewException(message: String) : Exception(message)

/**
 * 照片合规检查：判断照片是不是符合要求的全身人体照，而不是风景、半身、多人照之类的内容。
 * 它不是量体制版用的大模型，是单独的一个接口。
 */
interface PhotoReviewer {

    /** 逐张检查，结论和 [paths] 一一对应。服务出错时抛 [PhotoReviewException]。 */
    suspend fun review(paths: List<String>): PhotoReview
}
