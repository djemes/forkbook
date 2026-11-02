package app.forkbook.testing

import android.graphics.drawable.ColorDrawable
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers

/**
 * Coil without decoding: every picture is a paper-colored square. Robolectric's native graphics abort the test process
 * when a picture is decoded off the main thread ("Class not found: java/nio/LongBuffer" on CI).
 */
object TestImages {
    private const val PAPER = 0xFFF2ECDF.toInt()

    fun install() = SingletonImageLoader.setUnsafe { context ->
        // On the calling thread, so a screenshot always has the picture in it.
        ImageLoader.Builder(context).coroutineContext(Dispatchers.Unconfined).components { add(Paper) }.build()
    }

    private object Paper : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
            SuccessResult(ColorDrawable(PAPER).asImage(), chain.request, DataSource.MEMORY)
    }
}
