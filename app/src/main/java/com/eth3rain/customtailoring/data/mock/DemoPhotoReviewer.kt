package com.eth3rain.customtailoring.data.mock

import android.graphics.BitmapFactory
import com.eth3rain.customtailoring.domain.PhotoReview
import com.eth3rain.customtailoring.domain.PhotoReviewer
import com.eth3rain.customtailoring.domain.PhotoVerdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 演示实现的照片检查：没有接真实接口时全部放行，只拦下读不出来的文件。
 * 判断「是不是合格的人体照」要靠真实接口，这里不假装能判断。
 */
class DemoPhotoReviewer(
    /** 这张照片能不能正常解码。单独传进来是为了能在单元测试里替换。 */
    private val readable: (String) -> Boolean = ::isDecodable,
    /** 检查用时（毫秒）。稍等一下是为了让「正在检查」的状态看得见。 */
    private val delayMs: Long = 600,
) : PhotoReviewer {

    override suspend fun review(paths: List<String>): PhotoReview = withContext(Dispatchers.Default) {
        delay(delayMs)
        PhotoReview(paths.map { path ->
            if (readable(path)) {
                PhotoVerdict(path, accepted = true)
            } else {
                PhotoVerdict(path, accepted = false, reason = "这张照片读不出来，请换一张")
            }
        })
    }

    private companion object {
        /** 只读图片头，不真正解码，所以大图也很快。 */
        fun isDecodable(path: String): Boolean = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            bounds.outWidth > 0 && bounds.outHeight > 0
        }.getOrDefault(false)
    }
}
