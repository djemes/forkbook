package app.forkbook.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SearchQueryTest {

    @Test fun everyWordBecomesALowercasePrefix() {
        assertThat(SearchQuery.ftsMatch("Chick  Curry")).isEqualTo("chick* curry*")
    }

    @Test fun ftsSyntaxCannotGetThrough() {
        assertThat(SearchQuery.ftsMatch("\"rice\" OR -beans* NEAR(x)")).isEqualTo("rice* or* beans* near* x*")
        assertThat(SearchQuery.ftsMatch("  ** -- \"\" ")).isNull()
        assertThat(SearchQuery.ftsMatch("")).isNull()
    }

    @Test fun accentedAndNonLatinLettersAreKept() {
        assertThat(SearchQuery.tokens("Crème brûlée, pão de queijo")).containsExactly("crème", "brûlée", "pão", "de", "queijo").inOrder()
        assertThat(SearchQuery.tokens("麻婆豆腐 2")).containsExactly("麻婆豆腐", "2").inOrder()
    }

    @Test fun repeatsAndVeryLongQueriesAreTrimmed() {
        assertThat(SearchQuery.tokens("egg egg EGG")).containsExactly("egg")
        assertThat(SearchQuery.tokens((1..40).joinToString(" ") { "w$it" })).hasSize(12)
    }
}
