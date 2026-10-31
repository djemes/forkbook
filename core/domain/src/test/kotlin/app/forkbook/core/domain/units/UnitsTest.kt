package app.forkbook.core.domain.units

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.UnitSystem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class KitchenNumberTest {
    @Test fun nearestKitchenFraction() {
        assertThat(KitchenNumber.fraction(0.3, listOf(2, 3, 4, 8))).isEqualTo(KitchenNumber(1.0 / 3, 0, 1, 3))
        assertThat(KitchenNumber.fraction(1.5, listOf(2, 3, 4))).isEqualTo(KitchenNumber(1.5, 1, 1, 2))
        assertThat(KitchenNumber.fraction(0.24, listOf(2, 4))).isEqualTo(KitchenNumber(0.25, 0, 1, 4))
        assertThat(KitchenNumber.fraction(0.95, listOf(2, 4))).isEqualTo(KitchenNumber(1.0, 1, 0, 1))
        assertThat(KitchenNumber.fraction(2.0, listOf(2, 4)).isFraction).isFalse()
        // 6/8 reduces to 3/4
        assertThat(KitchenNumber.fraction(0.75, listOf(8))).isEqualTo(KitchenNumber(0.75, 0, 3, 4))
    }
}

class KitchenRoundingTest {
    @Test fun gramsByMagnitude() {
        assertThat(KitchenRounding.round(7.3, MeasureUnit.GRAM).value).isEqualTo(7.5)
        assertThat(KitchenRounding.round(43.4, MeasureUnit.GRAM).value).isEqualTo(43.0)
        assertThat(KitchenRounding.round(453.59, MeasureUnit.GRAM).value).isEqualTo(455.0)
        assertThat(KitchenRounding.round(1361.0, MeasureUnit.GRAM).value).isEqualTo(1360.0)
        assertThat(KitchenRounding.round(1.234, MeasureUnit.KILOGRAM).value).isWithin(1e-9).of(1.25)
    }

    @Test fun spoonsToQuartersAndEighths() {
        assertThat(KitchenRounding.round(0.13, MeasureUnit.TEASPOON)).isEqualTo(KitchenNumber(0.125, 0, 1, 8))
        assertThat(KitchenRounding.round(1.3, MeasureUnit.TABLESPOON)).isEqualTo(KitchenNumber(1.25, 1, 1, 4))
    }

    @Test fun cupsUseThirdsToo() {
        assertThat(KitchenRounding.round(0.66, MeasureUnit.CUP)).isEqualTo(KitchenNumber(2.0 / 3, 0, 2, 3))
        assertThat(KitchenRounding.round(12.3, MeasureUnit.CUP)).isEqualTo(KitchenNumber(12.5, 12, 1, 2))
    }

    @Test fun countsStayReadable() {
        assertThat(KitchenRounding.round(1.5, null)).isEqualTo(KitchenNumber(1.5, 1, 1, 2))
        assertThat(KitchenRounding.round(0.7, null)).isEqualTo(KitchenNumber(2.0 / 3, 0, 2, 3))
        assertThat(KitchenRounding.round(4.4, null)).isEqualTo(KitchenNumber(4.5, 4, 1, 2))
        assertThat(KitchenRounding.round(13.4, null).value).isEqualTo(13.0)
    }
}

class UnitConverterTest {
    @Test fun asWrittenChangesNothing() {
        assertThat(UnitConverter.convert(2.0, MeasureUnit.CUP, UnitSystem.AS_WRITTEN, 0.53))
            .isEqualTo(UnitConverter.Converted(2.0, MeasureUnit.CUP, false))
    }

    @Test fun usMassToMetricIsExact() {
        val c = UnitConverter.convert(1.0, MeasureUnit.POUND, UnitSystem.METRIC)
        assertThat(c.unit).isEqualTo(MeasureUnit.GRAM)
        assertThat(c.value).isWithin(0.001).of(453.592)
        assertThat(c.approximate).isFalse()
        assertThat(UnitConverter.convert(3.0, MeasureUnit.POUND, UnitSystem.METRIC).unit).isEqualTo(MeasureUnit.KILOGRAM)
    }

    @Test fun metricToUsMass() {
        val c = UnitConverter.convert(200.0, MeasureUnit.GRAM, UnitSystem.US)
        assertThat(c.unit).isEqualTo(MeasureUnit.OUNCE)
        assertThat(c.value).isWithin(0.01).of(7.05)
        assertThat(UnitConverter.convert(1.0, MeasureUnit.KILOGRAM, UnitSystem.US).unit).isEqualTo(MeasureUnit.POUND)
    }

    @Test fun liquidCupsBecomeMillilitres() {
        val c = UnitConverter.convert(1.0, MeasureUnit.CUP, UnitSystem.METRIC, gramsPerMl = 1.03, isLiquid = true)
        assertThat(c.unit).isEqualTo(MeasureUnit.MILLILITER)
        assertThat(c.value).isWithin(0.01).of(236.59)
        assertThat(c.approximate).isFalse()
    }

    @Test fun dryCupsBecomeApproximateGramsWithADensity() {
        // All-purpose flour: 125 g per cup in USDA.
        val c = UnitConverter.convert(2.0, MeasureUnit.CUP, UnitSystem.METRIC, gramsPerMl = 125 / 236.5882365)
        assertThat(c.unit).isEqualTo(MeasureUnit.GRAM)
        assertThat(c.value).isWithin(0.01).of(250.0)
        assertThat(c.approximate).isTrue()
    }

    @Test fun dryCupsWithoutDensityStayVolumes() {
        val c = UnitConverter.convert(2.0, MeasureUnit.CUP, UnitSystem.METRIC)
        assertThat(c.unit).isEqualTo(MeasureUnit.MILLILITER)
        assertThat(c.approximate).isFalse()
    }

    @Test fun spoonsStayInMetric() {
        assertThat(UnitConverter.convert(1.0, MeasureUnit.TABLESPOON, UnitSystem.METRIC, 0.9).unit).isEqualTo(MeasureUnit.TABLESPOON)
    }

    @Test fun metricVolumesPickUsUnits() {
        assertThat(UnitConverter.convert(5.0, MeasureUnit.MILLILITER, UnitSystem.US).unit).isEqualTo(MeasureUnit.TEASPOON)
        assertThat(UnitConverter.convert(30.0, MeasureUnit.MILLILITER, UnitSystem.US).unit).isEqualTo(MeasureUnit.TABLESPOON)
        val cup = UnitConverter.convert(250.0, MeasureUnit.MILLILITER, UnitSystem.US)
        assertThat(cup.unit).isEqualTo(MeasureUnit.CUP)
        assertThat(cup.value).isWithin(0.01).of(1.06)
        assertThat(UnitConverter.convert(1.0, MeasureUnit.LITER, UnitSystem.US).unit).isEqualTo(MeasureUnit.CUP)
    }

    @Test fun weightsNeverBecomeCupsInUs() {
        assertThat(UnitConverter.convert(500.0, MeasureUnit.GRAM, UnitSystem.US, gramsPerMl = 0.9).unit).isEqualTo(MeasureUnit.POUND)
    }

    @Test fun countsAreLeftAlone() {
        assertThat(UnitConverter.convert(3.0, MeasureUnit.CLOVE, UnitSystem.METRIC).unit).isEqualTo(MeasureUnit.CLOVE)
    }
}

class ScalerTest {
    private fun scale(line: String, factor: Double, system: UnitSystem = UnitSystem.AS_WRITTEN, gramsPerMl: Double? = null, gramsPerItem: Double? = null) =
        Scaler.scale(IngredientLineParser.parse(line), factor, system, gramsPerMl, gramsPerItem)!!

    @Test fun doublingCups() {
        val a = scale("3/4 cup sugar", 2.0)
        assertThat(a.number).isEqualTo(KitchenNumber(1.5, 1, 1, 2))
        assertThat(a.unit).isEqualTo(MeasureUnit.CUP)
    }

    @Test fun halvingEggsShowsTheirWeight() {
        val a = scale("3 large eggs", 0.5, gramsPerItem = 50.0)
        assertThat(a.number).isEqualTo(KitchenNumber(1.5, 1, 1, 2))
        assertThat(a.gramsHint).isWithin(0.01).of(75.0)
    }

    @Test fun wholeCountsHaveNoHint() {
        assertThat(scale("2 eggs", 2.0, gramsPerItem = 50.0).gramsHint).isNull()
    }

    @Test fun rangesScaleBothEnds() {
        val a = scale("2-3 cloves garlic", 2.0)
        assertThat(a.number.value).isEqualTo(4.0)
        assertThat(a.numberMax!!.value).isEqualTo(6.0)
    }

    @Test fun scaledAndConverted() {
        val a = scale("1 lb ground beef", 1.5, UnitSystem.METRIC)
        assertThat(a.unit).isEqualTo(MeasureUnit.GRAM)
        assertThat(a.number.value).isEqualTo(680.0)
    }

    @Test fun rangeKeepsOneUnit() {
        val a = scale("3-4 cups broth", 1.0, UnitSystem.METRIC)
        assertThat(a.unit).isEqualTo(MeasureUnit.MILLILITER)
        assertThat(a.numberMax!!.value).isEqualTo(945.0)
    }

    @Test fun noAmountNoDisplay() {
        assertThat(Scaler.scale(IngredientLineParser.parse("salt, to taste"), 2.0, UnitSystem.US)).isNull()
    }

    @Test fun factor() {
        assertThat(Scaler.factor(4.0, 6.0)).isEqualTo(1.5)
        assertThat(Scaler.factor(0.0, 6.0)).isEqualTo(1.0)
    }
}

class TemperatureConverterTest {
    private fun convert(text: String, target: TemperatureConverter.Scale) =
        TemperatureConverter.find(text).map { TemperatureConverter.convert(it, target) }

    @Test fun ovenFahrenheitToCelsius() {
        assertThat(convert("Preheat the oven to 350°F.", TemperatureConverter.Scale.CELSIUS)).containsExactly(180.0)
        assertThat(convert("Bake at 400 °F for 20 minutes", TemperatureConverter.Scale.CELSIUS)).containsExactly(200.0)
        assertThat(convert("Heat to 425 degrees F", TemperatureConverter.Scale.CELSIUS)).containsExactly(220.0)
        assertThat(convert("Roast at 375F", TemperatureConverter.Scale.CELSIUS)).containsExactly(190.0)
        assertThat(convert("oven at 325 ºF", TemperatureConverter.Scale.CELSIUS)).containsExactly(160.0)
    }

    @Test fun celsiusToFahrenheit() {
        assertThat(convert("Bake at 180°C", TemperatureConverter.Scale.FAHRENHEIT)).containsExactly(350.0)
        assertThat(convert("200 °C (fan 180 °C)", TemperatureConverter.Scale.FAHRENHEIT)).containsExactly(400.0, 350.0)
        assertThat(convert("220C", TemperatureConverter.Scale.FAHRENHEIT)).containsExactly(425.0)
    }

    @Test fun lowTemperaturesRoundToFive() {
        assertThat(convert("warm milk to 110°F", TemperatureConverter.Scale.CELSIUS)).containsExactly(45.0)
        assertThat(convert("water at 40 °C", TemperatureConverter.Scale.FAHRENHEIT)).containsExactly(105.0)
    }

    @Test fun alreadyInTargetIsNull() {
        assertThat(convert("Bake at 180°C", TemperatureConverter.Scale.CELSIUS)).containsExactly(null)
    }

    @Test fun pairsAreLeftAlone() {
        val spans = TemperatureConverter.find("Preheat to 350°F (175°C).")
        assertThat(spans).hasSize(2)
        assertThat(spans.all { it.hasCounterpart }).isTrue()
        assertThat(TemperatureConverter.find("350°F/180°C").all { it.hasCounterpart }).isTrue()
    }

    @Test fun notTemperatures() {
        assertThat(TemperatureConverter.find("Add 2 c sugar and 3 eggs")).isEmpty()
        assertThat(TemperatureConverter.find("Cook for 25 minutes")).isEmpty()
        assertThat(TemperatureConverter.find("1 cup flour")).isEmpty()
    }

    @Test fun spanCoversTheText() {
        val text = "Bake at 350°F until golden"
        val span = TemperatureConverter.find(text).single()
        assertThat(text.substring(span.range)).isEqualTo("350°F")
    }
}
