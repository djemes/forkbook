package app.forkbook.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UnitConversionsTest {

    @Test fun ouncesAndGrams() {
        assertThat(UnitConversions.ozToG(1.0)).isWithin(1e-9).of(28.349523125)
        assertThat(UnitConversions.gToOz(UnitConversions.ozToG(14.0))).isWithin(1e-9).of(14.0)
    }

    @Test fun fluidOuncesAndMilliliters() {
        assertThat(UnitConversions.flOzToMl(8.0)).isWithin(1e-6).of(236.588236)
        assertThat(UnitConversions.mlToFlOz(UnitConversions.flOzToMl(8.0))).isWithin(1e-9).of(8.0)
    }
}
