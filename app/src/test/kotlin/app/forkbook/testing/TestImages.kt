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

    /** [color]: the pictures' one color, paper by default; a dark one stands for a dark photo. */
    fun install(color: Int = PAPER) = SingletonImageLoader.setUnsafe { context ->
        // On the calling thread, so a screenshot always has the picture in it.
        ImageLoader.Builder(context).coroutineContext(Dispatchers.Unconfined).components { add(Flat(color)) }.build()
    }

    /** A dark photo, like a dish on black slate. */
    const val DARK_PHOTO = 0xFF2B2622.toInt()

    private class Flat(private val color: Int) : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
            SuccessResult(ColorDrawable(color).asImage(), chain.request, DataSource.MEMORY)
    }
}
