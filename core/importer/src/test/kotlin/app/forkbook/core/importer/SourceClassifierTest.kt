package app.forkbook.core.importer

import app.forkbook.core.model.SourcePlatform
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SourceClassifierTest {

    @Test fun socialHosts() {
        assertThat(SourceClassifier.classify("https://www.instagram.com/reel/abc/")).isEqualTo(SourcePlatform.INSTAGRAM)
        assertThat(SourceClassifier.classify("https://vm.tiktok.com/xyz")).isEqualTo(SourcePlatform.TIKTOK)
        assertThat(SourceClassifier.classify("https://youtu.be/abc")).isEqualTo(SourcePlatform.YOUTUBE)
        assertThat(SourceClassifier.classify("https://m.youtube.com/watch?v=abc")).isEqualTo(SourcePlatform.YOUTUBE)
    }

    @Test fun anythingElseIsAWebPage() {
        assertThat(SourceClassifier.classify("https://example.com/recipe")).isEqualTo(SourcePlatform.WEB)
        assertThat(SourceClassifier.classify("  http://example.com  ")).isEqualTo(SourcePlatform.WEB)
    }

    @Test fun lookalikeHostsAreNotThePlatform() {
        assertThat(SourceClassifier.classify("https://notinstagram.com/p/1")).isEqualTo(SourcePlatform.WEB)
        assertThat(SourceClassifier.classify("https://instagram.com.example.org/p/1")).isEqualTo(SourcePlatform.WEB)
    }

    @Test fun onlyHttpAndHttpsAreFollowed() {
        assertThat(SourceClassifier.classify("file:///etc/passwd")).isNull()
        assertThat(SourceClassifier.classify("javascript:alert(1)")).isNull()
        assertThat(SourceClassifier.classify("not a url")).isNull()
    }
}
