package app.forkbook.core.domain.ingredient

import app.forkbook.core.model.MeasureUnit

/**
 * Unit words in ingredient lines, English and Portuguese: names, plurals and abbreviations. "T" (tablespoon) and "t"
 * (teaspoon) are told apart by case, as old US recipes write them. Portuguese spoons and cups reach here already in
 * one form ("colher de sopa", "xícara"), from [LineText.portugueseMeasures].
 */
internal object UnitWords {

    data class Read(val unit: MeasureUnit, val raw: String, val length: Int)

    private val WORDS: Map<MeasureUnit, List<String>> = mapOf(
        MeasureUnit.GRAM to listOf("grams", "gram", "grammes", "gramme", "gramas", "grama", "gr", "g"),
        MeasureUnit.KILOGRAM to listOf("kilograms", "kilogram", "kilos", "kilo", "quilogramas", "quilograma", "quilos", "quilo", "kgs", "kg"),
        MeasureUnit.MILLIGRAM to listOf("milligrams", "milligram", "miligramas", "miligrama", "mg"),
        MeasureUnit.OUNCE to listOf("ounces", "ounce", "oz"),
        MeasureUnit.POUND to listOf("pounds", "pound", "lbs", "lb"),
        MeasureUnit.MILLILITER to listOf("milliliters", "milliliter", "millilitres", "millilitre", "mililitros", "mililitro", "mls", "ml"),
        MeasureUnit.CENTILITER to listOf("centiliters", "centiliter", "centilitres", "centilitre", "cl"),
        MeasureUnit.DECILITER to listOf("deciliters", "deciliter", "decilitres", "decilitre", "dl"),
        MeasureUnit.LITER to listOf("liters", "liter", "litres", "litre", "litros", "litro", "l"),
        MeasureUnit.TEASPOON to listOf("teaspoons", "teaspoon", "teasp", "tsps", "tsp", "ts", "colher de chá"),
        MeasureUnit.TABLESPOON to listOf("tablespoons", "tablespoon", "tablesp", "tbsps", "tbsp", "tbls", "tbl", "tbs", "tb", "colher de sopa"),
        MeasureUnit.FLUID_OUNCE to listOf("fluid ounces", "fluid ounce", "fl. oz", "fl oz", "fl.oz", "floz"),
        MeasureUnit.CUP to listOf("cups", "cup", "c", "xícaras", "xícara", "xicaras", "xicara", "xíc", "xic"),
        MeasureUnit.PINT to listOf("pints", "pint", "pts", "pt"),
        MeasureUnit.QUART to listOf("quarts", "quart", "qts", "qt"),
        MeasureUnit.GALLON to listOf("gallons", "gallon", "gal"),
        MeasureUnit.PINCH to listOf("pinches", "pinch", "smidgen", "pitadas", "pitada"),
        MeasureUnit.DASH to listOf("dashes", "dash", "splash", "splashes", "drizzle", "fio"),
        MeasureUnit.DROP to listOf("drops", "drop", "gotas", "gota"),
        MeasureUnit.CLOVE to listOf("cloves", "clove", "dentes", "dente"),
        MeasureUnit.SLICE to listOf("slices", "slice", "rashers", "rasher", "fatias", "fatia", "rodelas", "rodela"),
        MeasureUnit.PIECE to listOf("pieces", "piece", "pcs", "pc", "pedaços", "pedaço", "pedacos", "pedaco", "unidades", "unidade"),
        MeasureUnit.CAN to listOf("cans", "can", "tins", "tin", "latas", "lata"),
        MeasureUnit.JAR to listOf("jars", "jar", "potes", "pote", "vidros", "vidro"),
        MeasureUnit.PACKAGE to listOf(
            "packages", "package", "packets", "packet", "pkgs", "pkg", "packs", "pack", "boxes", "box", "bags", "bag",
            "cartons", "carton", "containers", "container", "envelopes", "envelope", "sachets", "sachet", "blocks", "block",
            "pacotes", "pacote", "caixas", "caixa", "caixinhas", "caixinha", "sachês", "sachê", "saches", "sache",
        ),
        MeasureUnit.STICK to listOf("sticks", "stick", "paus", "pau"),
        MeasureUnit.BUNCH to listOf("bunches", "bunch", "maços", "maço", "macos", "maco"),
        MeasureUnit.SPRIG to listOf("sprigs", "sprig", "ramos", "ramo", "raminhos", "raminho", "galhos", "galho"),
        MeasureUnit.HANDFUL to listOf("handfuls", "handful", "punhados", "punhado"),
        MeasureUnit.HEAD to listOf("heads", "head", "cabeças", "cabeça", "cabecas", "cabeca"),
        MeasureUnit.STALK to listOf("stalks", "stalk", "ribs", "rib", "talos", "talo"),
        MeasureUnit.LEAF to listOf("leaves", "leaf", "folhas", "folha"),
        MeasureUnit.FILLET to listOf("fillets", "fillet", "filets", "filet", "filés", "filé"),
        MeasureUnit.STRIP to listOf("strips", "strip", "tiras", "tira"),
        MeasureUnit.CUBE to listOf("cubes", "cube", "cubos", "cubo", "tabletes", "tablete"),
        MeasureUnit.SHEET to listOf("sheets", "sheet"),
        MeasureUnit.BOTTLE to listOf("bottles", "bottle", "garrafas", "garrafa"),
    )

    // Single letters only count in their own case: "T"/"t" are spoons, "c" is a cup, "g" and "l" as written.
    private val CASE_SENSITIVE = mapOf("T" to MeasureUnit.TABLESPOON, "t" to MeasureUnit.TEASPOON)

    private val PATTERN: Regex = run {
        val all = WORDS.values.flatten().sortedByDescending { it.length }.joinToString("|") { Regex.escape(it).replace("\\ ", "\\s*") }
        // A unit may carry a trailing dot ("tbsp.", "oz.") and is followed by a non-letter.
        Regex("""^($all)\.?(?![\p{L}])""", RegexOption.IGNORE_CASE)
    }
    private val CASE_PATTERN = Regex("""^([Tt])\.?(?![\p{L}])""")

    private val BY_WORD: Map<String, MeasureUnit> =
        WORDS.flatMap { (unit, words) -> words.map { it.replace(" ", "") to unit } }.toMap()

    /** The unit at the start of [text] (already trimmed), or null. */
    fun read(text: String): Read? {
        CASE_PATTERN.find(text)?.let { m ->
            // "t" or "T" alone; anything longer ("tbsp", "tsp") is read below.
            return Read(CASE_SENSITIVE.getValue(m.groupValues[1]), m.value, m.value.length)
        }
        val m = PATTERN.find(text) ?: return null
        val word = m.groupValues[1].lowercase().replace(Regex("""\s+"""), "")
        val unit = BY_WORD[word] ?: return null
        return Read(unit, m.value, m.value.length)
    }

    /** The unit a USDA portion label starts with and the rest ("cup, chopped" → CUP, "chopped"). */
    fun leadingUnit(label: String): Pair<MeasureUnit, String>? {
        val r = read(label.trim()) ?: return null
        return r.unit to label.trim().substring(r.length).trim(' ', ',')
    }

    /** True when [text] starts with a mass or volume unit, used for "(14 oz)" style package sizes. */
    fun isMeasure(unit: MeasureUnit) = unit.isMass || unit.isVolume

    /** Containers and pieces whose weight a parenthetical gives per item: "2 (14 oz) cans" is 28 oz. */
    fun isContainer(unit: MeasureUnit?) = unit == null || !isMeasure(unit)
}
