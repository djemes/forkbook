package app.forkbook.navigation

import app.forkbook.core.data.notify.OpenExtra
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OpenRequestTest {
    @Test fun aReadyImportOpensItsReview() {
        assertThat(OpenRequest.parse(OpenExtra.review("job"))).isEqualTo(OpenRequest.Review("job"))
    }

    @Test fun anImportThatNeedsAHandOpensImports() {
        assertThat(OpenRequest.parse(OpenExtra.imports("job"))).isEqualTo(OpenRequest.Imports)
    }

    @Test fun aTimerOpensItsStep() {
        assertThat(OpenRequest.parse(OpenExtra.cooking("r", 2))).isEqualTo(OpenRequest.Cooking("r", 2))
    }

    @Test fun theShortcuts() {
        assertThat(OpenRequest.parse("link")).isEqualTo(OpenRequest.Shortcut(OpenExtra.ADD_LINK))
        assertThat(OpenRequest.parse("search")).isEqualTo(OpenRequest.Shortcut(OpenExtra.SEARCH))
        assertThat(OpenRequest.parse("imports")).isEqualTo(OpenRequest.Imports)
    }

    @Test fun anythingElseIsIgnored() {
        assertThat(OpenRequest.parse(null)).isNull()
        assertThat(OpenRequest.parse("nothing")).isNull()
    }
}
