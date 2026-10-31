package app.forkbook.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ImageSizingTest {

    @Test fun largePhotosShrinkToTheLongEdge() {
        assertThat(ImageSizing.fit(4000, 3000)).isEqualTo(2048 to 1536)
        assertThat(ImageSizing.fit(3000, 4000)).isEqualTo(1536 to 2048)
    }

    @Test fun smallImagesStayAsTheyAre() {
        assertThat(ImageSizing.fit(800, 600)).isEqualTo(800 to 600)
        assertThat(ImageSizing.fit(2048, 2048)).isEqualTo(2048 to 2048)
    }

    @Test fun extremeAspectRatiosKeepAtLeastOnePixel() {
        assertThat(ImageSizing.fit(100_000, 10)).isEqualTo(2048 to 1)
    }
}
