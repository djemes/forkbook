package app.forkbook.ui.imports

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.R
import app.forkbook.core.domain.groups.GroupSignals
import app.forkbook.core.domain.groups.RecipeGrouper
import app.forkbook.core.importer.JsonImage
import app.forkbook.core.importer.RecipeJson
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.Origin
import app.forkbook.core.model.TypeGroup
import app.forkbook.ui.library.cuisineName
import app.forkbook.ui.library.typeName
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/** Phase 8.10: the AI template in both languages reads back as what it asks for, and its lists land in the Library's groups. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AiTemplateTest {

    private val languages = listOf(Locale.ENGLISH, Locale.forLanguageTag("pt-BR"))

    private fun resources(locale: Locale): Resources {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) }).resources
    }

    @Test fun everyPlaceholderIsFilled() = languages.forEach { locale ->
        val text = AiTemplate.text(resources(locale))
        assertThat(text).doesNotContain("{cuisines}")
        assertThat(text).doesNotContain("{courses}")
        assertThat(text).doesNotContain("{example}")
    }

    @Test fun theTemplatesInTheTwoLanguagesAreTheirOwn() {
        val (en, pt) = languages.map { AiTemplate.text(resources(it)) }
        assertThat(en).startsWith("Turn the recipes")
        assertThat(pt).startsWith("Transforme as receitas")
        assertThat(pt).contains("\"Brasileira\"")
    }

    @Test fun everyFieldTheReaderKnowsIsInTheTemplate() = languages.forEach { locale ->
        val text = AiTemplate.text(resources(locale))
        FIELDS.forEach { assertThat(text).contains(it) }
        // No unit list and no amount fields: lines stay as written (rule 13). No nutrition from a chat (rule 2).
        assertThat(text).doesNotContain("\"unit\"")
        assertThat(text).doesNotContain("\"amount\"")
        assertThat(text).doesNotContain("nutrition")
    }

    @Test fun theExampleReadsAsTheRecipeItShows() = languages.forEach { locale ->
        val res = resources(locale)
        val example = res.openRawResource(R.raw.ai_template_example).use { it.readBytes().decodeToString() }
        assertThat(AiTemplate.text(res)).contains(example.trim())
        val item = RecipeJson.items(example).single()
        val draft = item.draft
        assertThat(draft.origin).isEqualTo(Origin.AI_CONVERTED)
        assertThat(draft.servings).isEqualTo(2.0)
        assertThat(draft.prepMin).isEqualTo(20)
        assertThat(draft.totalMin).isEqualTo(110)
        assertThat(draft.ingredients.map { it.group }.distinct()).hasSize(2)
        assertThat(draft.steps.first().section).isNotNull()
        assertThat(draft.steps.last().section).isNull()
        assertThat(item.image).isInstanceOf(JsonImage.Web::class.java)
        assertThat(draft.imageUrl).startsWith("https://example.com/")
        assertThat(draft.sourceUrl).startsWith("https://example.com/")
        // Phase 8.15: the recipe's own video, as a YouTube watch link.
        assertThat(draft.videoUrl).isEqualTo("https://www.youtube.com/watch?v=aBcDeFgHiJk")
        assertThat(AiTemplate.text(res)).contains("- video: ")
        assertThat(draft.notes).isNotEmpty()
        assertThat(draft.categories).hasSize(1)

        // Its cuisine and course are words from the lists above it.
        assertThat(draft.cuisine).isEqualTo(res.getString(R.string.group_cuisine_italian))
        assertThat(draft.categories.single()).isEqualTo(res.getString(R.string.group_type_mains))
    }

    @Test fun everyCuisineAndCourseItListsLandsInItsGroup() = languages.forEach { locale ->
        val res = resources(locale)
        CuisineGroup.entries.filter { it != CuisineGroup.OTHER }.forEach { group ->
            val name = res.getString(cuisineName(group))
            assertWithMessage("$locale $name").that(RecipeGrouper.detect(GroupSignals(title = "X", cuisine = name)).cuisine).isEqualTo(group)
        }
        TypeGroup.entries.filter { it != TypeGroup.OTHER }.forEach { group ->
            val name = res.getString(typeName(group))
            assertWithMessage("$locale $name").that(RecipeGrouper.detect(GroupSignals(title = "X", tags = listOf(name))).type).isEqualTo(group)
        }
    }

    private companion object {
        val FIELDS = listOf(
            "name", "description", "servings", "yield", "prep_minutes", "cook_minutes", "total_minutes", "cuisine", "course", "tags",
            "source_name", "source_url", "author", "notes", "image", "image_file", "image_pdf_page", "ingredients", "steps", "section", "items",
            "\"format\": \"forkbook-recipes\"", "\"version\": 1", "\"ai_converted\": true", "recipes.json", ".zip",
        )
    }
}
