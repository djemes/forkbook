package app.forkbook.core.data.fooddb

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey
import app.forkbook.core.model.NutrientKey

// Tables of the bundled food database, `fooddb.db` (planning/ARCHITECTURE.md §3.2). The file is built by
// tools/fooddb/build_fooddb.py from this schema's exported JSON, so a change here needs a rebuilt file
// and a new FoodDatabase.RELEASE. The app never writes to it.

/**
 * One USDA food, nutrients per 100 g. Columns are named after [NutrientKey] so the build script and
 * [toNutrients] share one vocabulary; null means USDA has no value, never zero.
 */
@Entity(tableName = "food")
data class FoodDbFood(
    @PrimaryKey val fdcId: Long,
    val name: String,
    /** `FOUNDATION`, `SR_LEGACY` or `FNDDS`; matching prefers them in that order. */
    val dataType: String,
    val category: String?,
    @ColumnInfo(name = "ENERGY_KCAL") val energyKcal: Double?,
    @ColumnInfo(name = "PROTEIN_G") val proteinG: Double?,
    @ColumnInfo(name = "CARBS_G") val carbsG: Double?,
    @ColumnInfo(name = "FAT_G") val fatG: Double?,
    @ColumnInfo(name = "SAT_FAT_G") val satFatG: Double?,
    @ColumnInfo(name = "TRANS_FAT_G") val transFatG: Double?,
    @ColumnInfo(name = "MONO_FAT_G") val monoFatG: Double?,
    @ColumnInfo(name = "POLY_FAT_G") val polyFatG: Double?,
    @ColumnInfo(name = "CHOLESTEROL_MG") val cholesterolMg: Double?,
    @ColumnInfo(name = "FIBER_G") val fiberG: Double?,
    @ColumnInfo(name = "SUGARS_G") val sugarsG: Double?,
    @ColumnInfo(name = "ADDED_SUGARS_G") val addedSugarsG: Double?,
    @ColumnInfo(name = "SODIUM_MG") val sodiumMg: Double?,
    @ColumnInfo(name = "POTASSIUM_MG") val potassiumMg: Double?,
    @ColumnInfo(name = "CALCIUM_MG") val calciumMg: Double?,
    @ColumnInfo(name = "IRON_MG") val ironMg: Double?,
    @ColumnInfo(name = "MAGNESIUM_MG") val magnesiumMg: Double?,
    @ColumnInfo(name = "VITAMIN_A_UG") val vitaminAUg: Double?,
    @ColumnInfo(name = "VITAMIN_C_MG") val vitaminCMg: Double?,
    @ColumnInfo(name = "VITAMIN_D_UG") val vitaminDUg: Double?,
    @ColumnInfo(name = "VITAMIN_B12_UG") val vitaminB12Ug: Double?,
    @ColumnInfo(name = "CAFFEINE_MG") val caffeineMg: Double?,
    @ColumnInfo(name = "ALCOHOL_G") val alcoholG: Double?,
    @ColumnInfo(name = "WATER_G") val waterG: Double?,
) {
    fun toNutrients(): Map<NutrientKey, Double> = buildMap {
        fun put(key: NutrientKey, value: Double?) {
            if (value != null) this[key] = value
        }
        put(NutrientKey.ENERGY_KCAL, energyKcal)
        put(NutrientKey.PROTEIN_G, proteinG)
        put(NutrientKey.CARBS_G, carbsG)
        put(NutrientKey.FAT_G, fatG)
        put(NutrientKey.SAT_FAT_G, satFatG)
        put(NutrientKey.TRANS_FAT_G, transFatG)
        put(NutrientKey.MONO_FAT_G, monoFatG)
        put(NutrientKey.POLY_FAT_G, polyFatG)
        put(NutrientKey.CHOLESTEROL_MG, cholesterolMg)
        put(NutrientKey.FIBER_G, fiberG)
        put(NutrientKey.SUGARS_G, sugarsG)
        put(NutrientKey.ADDED_SUGARS_G, addedSugarsG)
        put(NutrientKey.SODIUM_MG, sodiumMg)
        put(NutrientKey.POTASSIUM_MG, potassiumMg)
        put(NutrientKey.CALCIUM_MG, calciumMg)
        put(NutrientKey.IRON_MG, ironMg)
        put(NutrientKey.MAGNESIUM_MG, magnesiumMg)
        put(NutrientKey.VITAMIN_A_UG, vitaminAUg)
        put(NutrientKey.VITAMIN_C_MG, vitaminCMg)
        put(NutrientKey.VITAMIN_D_UG, vitaminDUg)
        put(NutrientKey.VITAMIN_B12_UG, vitaminB12Ug)
        put(NutrientKey.CAFFEINE_MG, caffeineMg)
        put(NutrientKey.ALCOHOL_G, alcoholG)
        put(NutrientKey.WATER_G, waterG)
    }
}

/**
 * Food names for matching. Porter stemming makes "onions" find "Onions, raw"; external content, so the
 * names are stored once, in [FoodDbFood].
 */
@Fts4(contentEntity = FoodDbFood::class, tokenizer = FtsOptions.TOKENIZER_PORTER)
@Entity(tableName = "food_fts")
data class FoodDbFts(
    val name: String,
)

/**
 * A household measure of a food: [amount] × [label] weighs [grams], e.g. 1 × "cup, chopped" = 160 g.
 * [label] is USDA's text without the amount.
 */
@Entity(tableName = "portion", indices = [Index("fdcId")])
data class FoodDbPortion(
    @PrimaryKey val id: Long,
    val fdcId: Long,
    val amount: Double,
    val label: String,
    val grams: Double,
)

/** A curated alias → food, e.g. "scallion" → "Onions, spring or scallions, raw" (tools/fooddb/synonyms.csv). */
@Entity(tableName = "synonym")
data class FoodDbSynonym(
    @PrimaryKey val alias: String,
    val fdcId: Long,
)

/** Build facts: dataset releases, build date, the release id the app expects. */
@Entity(tableName = "info")
data class FoodDbInfo(
    @PrimaryKey val key: String,
    val value: String,
)
