package app.forkbook.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UnitSystemTest {

    @Test fun `us customary countries get us units`() {
        assertThat(UnitSystem.forCountry("US")).isEqualTo(UnitSystem.US)
        assertThat(UnitSystem.forCountry("us")).isEqualTo(UnitSystem.US)
    }

    @Test fun `everywhere else, and an unknown region, gets metric`() {
        assertThat(UnitSystem.forCountry("BR")).isEqualTo(UnitSystem.METRIC)
        assertThat(UnitSystem.forCountry("")).isEqualTo(UnitSystem.METRIC)
    }
}
