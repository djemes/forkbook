package app.forkbook.ui.share

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.forkbook.R
import app.forkbook.core.data.backup.RecipeFiles
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.nutrition.NutritionRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.domain.RecipeFileName
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientUnit
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.ui.backup.BackupShares
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.NutrientText
import app.forkbook.ui.nutrition.nutrientNameRes
import app.forkbook.ui.recipe.cookbookSourceText
import app.forkbook.ui.recipe.originText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** How recipes are shared (IMP-14, IMP-15). */
enum class ShareFormat(val mimeType: String) {
    /** A `.forkbook-recipes` file someone with Forkbook adds to their Library. */
    FILE(RecipeFileName.MIME_TYPE),

    /** A PDF to read or print, one page per recipe. */
    PDF("application/pdf"),
}

/**
 * Writes shared recipes to the app's share folder, as "Back up and share" does, and returns the uri for Android's
 * share sheet. [res] is the screen's, so the PDF and the file name are in the app's language.
 */
@Singleton
class RecipeShares @Inject constructor(
    private val files: RecipeFiles,
    private val recipes: RecipeRepository,
    private val nutrition: NutritionRepository,
    private val settings: SettingsRepository,
    private val covers: CoverImageStore,
    private val shares: BackupShares,
) {
    suspend fun write(ids: List<String>, format: ShareFormat, includeNotes: Boolean, label: String, res: Resources): Uri {
        val locale = res.configuration.locales[0]
        val base = RecipeFileName.of(LocalDate.now(), label)
        return when (format) {
            ShareFormat.FILE -> shares.write(base) { out -> files.write(ids, includeNotes, out) }
            ShareFormat.PDF -> {
                val name = base.removeSuffix(RecipeFileName.EXTENSION) + PDF_EXTENSION
                val energy = settings.settings.first().energy
                val pages = ids.distinct().mapNotNull { recipes.get(it) }.map { RecipeRules.forSharing(it, includeNotes) }
                    .map { recipe -> page(recipe, res, locale, energy) }
                try {
                    shares.write(name) { out ->
                        val labels = PdfLabels(
                            ingredients = res.getString(R.string.recipe_ingredients),
                            steps = res.getString(R.string.recipe_steps),
                            nutrition = res.getString(R.string.editor_nutrition_title),
                            notes = res.getString(R.string.recipe_notes),
                            madeWith = res.getString(R.string.share_pdf_made_with),
                        )
                        withContext(Dispatchers.IO) { RecipePdf(labels, PaperSize.forCountry(locale.country), locale).write(pages, out) }
                    }
                } finally {
                    pages.forEach { it.cover?.recycle() }
                }
            }
        }
    }

    private suspend fun page(recipe: Recipe, res: Resources, locale: Locale, energy: EnergyUnit): PdfRecipe {
        val result = nutrition.calculate(recipe, nutrition.foodsFor(recipe))
        val cover = recipe.coverImagePath?.let { withContext(Dispatchers.IO) { decodeCover(covers.file(it)) } }
        return RecipePdfContent.from(recipe, result, res, locale, energy, cover)
    }

    /** At most [MAX_EDGE] wide: sharp in print, and a PDF that still goes by message. */
    private fun decodeCover(file: File): Bitmap? {
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_EDGE) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val PDF_EXTENSION = ".pdf"
        const val MAX_EDGE = 1000
    }
}

/** A recipe in the words of its PDF page (IMP-15): as written, in the app's language, units as the user set them. */
object RecipePdfContent {
    private val SHOWN = listOf(NutrientKey.ENERGY_KCAL, NutrientKey.PROTEIN_G, NutrientKey.CARBS_G, NutrientKey.FAT_G)

    fun from(recipe: Recipe, result: NutritionCalculator.Result, res: Resources, locale: Locale, energy: EnergyUnit, cover: Bitmap?): PdfRecipe {
        val s = recipe.source
        return PdfRecipe(
            title = recipe.title,
            // "Mine" and "Shared with you" say nothing to a reader; every other origin does, and AI always shows (rule 14).
            origin = recipe.origin.takeUnless { it == Origin.MANUAL || it == Origin.SHARED }?.let { originText(res, it, s.platform) },
            source = listOfNotNull(
                s.cookbookTitle?.let { cookbookSourceText(res, it, s.cookbookPage) },
                s.name,
                s.author?.let { res.getString(R.string.recipe_source_author, it) },
            ).distinct().joinToString(res.getString(R.string.list_separator)).ifEmpty { null },
            description = recipe.description,
            facts = facts(recipe, res, locale),
            tags = recipe.tags.map { it.name },
            ingredients = lines(recipe.ingredients.map { it.groupLabel to it.originalText }),
            steps = lines(recipe.steps.map { it.sectionLabel to it.text }),
            nutrition = nutrition(result, res, locale, energy),
            nutritionNote = when (result.status) {
                NutritionStatus.CALCULATED -> res.getString(R.string.share_pdf_nutrition_calculated)
                NutritionStatus.PARTIAL -> res.getString(R.string.share_pdf_nutrition_partial)
                else -> null
            },
            notes = recipe.notes,
            cover = cover,
            footer = if (recipe.personalOnly) res.getString(R.string.share_pdf_personal) else s.url,
        )
    }

    private fun facts(recipe: Recipe, res: Resources, locale: Locale): List<String> = listOfNotNull(
        res.getQuantityString(R.plurals.recipe_servings, Formats.pluralCount(recipe.servings), Formats.number(recipe.servings, locale)),
        recipe.yieldText,
        recipe.prepMin?.let { res.getString(R.string.recipe_time_prep, Formats.duration(it, locale)) },
        recipe.cookMin?.let { res.getString(R.string.recipe_time_cook, Formats.duration(it, locale)) },
        recipe.totalMin?.let { res.getString(R.string.share_pdf_total, Formats.duration(it, locale)) },
        recipe.cuisine,
    )

    /** A heading whenever the group or section changes, then the line. */
    private fun lines(rows: List<Pair<String?, String>>): List<PdfLine> = buildList {
        var group: String? = null
        rows.filter { it.second.isNotBlank() }.forEach { (label, text) ->
            if (label != null && label != group) add(PdfLine(label, heading = true))
            group = label
            add(PdfLine(text))
        }
    }

    private fun nutrition(result: NutritionCalculator.Result, res: Resources, locale: Locale, energy: EnergyUnit): List<Pair<String, String>> {
        if (result.status == NutritionStatus.UNAVAILABLE) return emptyList()
        return SHOWN.mapNotNull { key ->
            val value = result.perServing[key] ?: return@mapNotNull null
            val amount = value.amount ?: return@mapNotNull null
            val text = if (key.unit == NutrientUnit.KCAL && energy == EnergyUnit.KJ) {
                res.getString(R.string.unit_kj, NutrientText.number(UnitConversions.kcalToKj(amount), key.unit, locale))
            } else {
                res.getString(NutrientText.unitRes(key.unit), NutrientText.number(amount, key.unit, locale))
            }
            val shown = if (value.status == NutritionStatus.PARTIAL) res.getString(R.string.nutrition_at_least_short, text) else text
            res.getString(nutrientNameRes(key)) to shown
        }
    }
}
