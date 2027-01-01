package app.forkbook.ui.plan

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import app.forkbook.R
import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.NutrientKey
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.LocalEnergyUnit
import java.util.Locale
import kotlin.math.roundToInt

/** A typed amount: [base] in kcal or grams (CLAUDE.md rule 13); null when blank. [valid] is false for a slip. */
internal data class TypedAmount(val base: Double?, val valid: Boolean)

/** Energy is typed in the unit the user reads, kcal or kJ. */
internal class AmountReader(val key: NutrientKey, private val kj: Boolean, private val locale: Locale) {
    fun text(amount: Double?): String = amount?.let { Formats.editable(shown(it), locale) }.orEmpty()

    fun shown(amount: Double): Double = (if (kj) UnitConversions.kcalToKj(amount) else amount).let { if (key == NutrientKey.ENERGY_KCAL) it.roundToInt().toDouble() else it }

    fun read(text: String, range: ClosedFloatingPointRange<Double>): TypedAmount {
        if (text.isBlank()) return TypedAmount(null, true)
        val typed = Formats.parseNumber(text, locale)?.let { if (kj) UnitConversions.kjToKcal(it) else it }
        return TypedAmount(typed, typed != null && typed in range)
    }

    /** "500", for the message that names the range. */
    fun bound(amount: Double): String = Formats.number(shown(amount), locale)
}

@Composable
internal fun amountReader(key: NutrientKey): AmountReader =
    AmountReader(key, key == NutrientKey.ENERGY_KCAL && LocalEnergyUnit.current == EnergyUnit.KJ, LocalConfiguration.current.locales[0])

@Composable
internal fun AmountField(
    label: String,
    text: String,
    onText: (String) -> Unit,
    reader: AmountReader,
    range: ClosedFloatingPointRange<Double>,
    modifier: Modifier = Modifier,
) {
    val valid = reader.read(text, range).valid
    val unit = when {
        reader.key != NutrientKey.ENERGY_KCAL -> R.string.targets_unit_g
        LocalEnergyUnit.current == EnergyUnit.KJ -> R.string.targets_unit_kj
        else -> R.string.targets_unit_kcal
    }
    OutlinedTextField(
        value = text,
        onValueChange = onText,
        label = { Text(label) },
        suffix = { Text(stringResource(unit)) },
        isError = !valid,
        supportingText = if (valid) null else ({ Text(stringResource(R.string.targets_invalid, reader.bound(range.start), reader.bound(range.endInclusive))) }),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}
