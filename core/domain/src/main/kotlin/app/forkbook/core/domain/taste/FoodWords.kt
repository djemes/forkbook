package app.forkbook.core.domain.taste

import app.forkbook.core.domain.PhraseBook
import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.FoodGroup.BEANS
import app.forkbook.core.model.FoodGroup.BEEF
import app.forkbook.core.model.FoodGroup.EGGS
import app.forkbook.core.model.FoodGroup.FISH
import app.forkbook.core.model.FoodGroup.GELATIN
import app.forkbook.core.model.FoodGroup.HONEY
import app.forkbook.core.model.FoodGroup.LAMB
import app.forkbook.core.model.FoodGroup.MILK
import app.forkbook.core.model.FoodGroup.OTHER_MEAT
import app.forkbook.core.model.FoodGroup.PEANUTS
import app.forkbook.core.model.FoodGroup.PORK
import app.forkbook.core.model.FoodGroup.POULTRY
import app.forkbook.core.model.FoodGroup.SESAME
import app.forkbook.core.model.FoodGroup.SHELLFISH
import app.forkbook.core.model.FoodGroup.SOY
import app.forkbook.core.model.FoodGroup.TREE_NUTS
import app.forkbook.core.model.FoodGroup.WHEAT

/** What a phrase says about an ingredient. */
internal data class FoodHit(
    val groups: Set<FoodGroup> = emptySet(),
    /** Made of things its name doesn't say ("curry paste", "stock cube"): only its label knows. */
    val mixed: Boolean = false,
    /** Flavors a recipe rather than being what it's about: fish sauce doesn't make a stew a fish one. */
    val minor: Boolean = false,
)

/**
 * The foods behind diet styles and "Leave out" (PLAN-15, PLAN-16), in English and Portuguese, folded. Longest phrase
 * first, so "peanut butter" isn't butter and "coconut milk" isn't milk. When in doubt a phrase names more kinds, not
 * fewer. It's a word list, never a promise: a recipe can leave things out and a label can hold more.
 */
internal object FoodWords {
    val BOOK: PhraseBook<FoodHit> by lazy { PhraseBook(MILKS + EGG + SEA + NUTS + GRAINS + SOYS + SEEDS + MEATS + OTHERS + PACKAGED + PLAIN) }

    /** Words that take kinds of food out of what they're said of: "vegan butter", "egg-free mayonnaise". */
    val FREE_FROM: PhraseBook<Set<FoodGroup>> by lazy {
        val meats = setOf(POULTRY, BEEF, PORK, LAMB, OTHER_MEAT, FISH, SHELLFISH, GELATIN)
        PhraseBook(
            listOf(
                listOf("vegan", "vegano", "vegana", "plant based") to listOf(meats + setOf(MILK, EGGS, HONEY)),
                listOf("vegetarian", "vegetariano", "vegetariana", "veggie", "meatless", "meat free") to listOf(meats),
                listOf("dairy free", "non dairy", "nondairy", "milk free", "sem leite", "sem laticinio") to listOf(setOf(MILK)),
                listOf("gluten free", "wheat free", "sem gluten", "sem trigo") to listOf(setOf(WHEAT)),
                listOf("egg free", "eggless", "sem ovo") to listOf(setOf(EGGS)),
                listOf("nut free", "sem nozes", "sem castanha") to listOf(setOf(TREE_NUTS, PEANUTS)),
                listOf("peanut free", "sem amendoim") to listOf(setOf(PEANUTS)),
                listOf("soy free", "sem soja") to listOf(setOf(SOY)),
            ),
        )
    }

    private fun food(groups: Set<FoodGroup>, vararg phrases: String) = phrases.toList() to listOf(FoodHit(groups))

    private fun food(group: FoodGroup, vararg phrases: String) = food(setOf(group), *phrases)

    private fun minor(groups: Set<FoodGroup>, vararg phrases: String) = phrases.toList() to listOf(FoodHit(groups, minor = true))

    private fun mixed(groups: Set<FoodGroup>, vararg phrases: String) = phrases.toList() to listOf(FoodHit(groups, mixed = true, minor = true))

    private val MILKS = listOf(
        food(
            MILK, "milk", "cream", "butter", "buttermilk", "ghee", "cheese", "parmesan", "parmigiano", "parmigiano reggiano", "mozzarella", "feta",
            "ricotta", "cheddar", "halloumi", "mascarpone", "gouda", "brie", "gruyere", "provolone", "pecorino", "camembert", "cream cheese",
            "cottage cheese", "goat cheese", "blue cheese", "gorgonzola", "burrata", "paneer", "queso", "queso fresco", "cotija", "monterey jack",
            "pepper jack", "manchego", "asiago", "emmental", "fontina", "havarti", "yogurt", "yoghurt", "kefir", "labneh", "sour cream",
            "creme fraiche", "half and half", "half half", "whey", "casein", "condensed milk", "evaporated milk", "ice cream", "dulce de leche",
            "creamer", "curd", "white chocolate", "whey protein", "goat milk", "skyr", "quark",
            "leite", "creme de leite", "nata", "manteiga", "queijo", "parmesao", "mucarela", "mussarela", "requeijao", "iogurte", "coalhada",
            "leite condensado", "leite em po", "doce de leite", "catupiry", "ricota", "soro de leite", "creme azedo", "chantilly", "sorvete",
            "queijo coalho", "queijo de cabra", "chocolate branco", "leite ninho",
        ),
        food(setOf(MILK, SOY), "milk chocolate", "chocolate", "chocolate chip", "chocolate ao leite", "gotas de chocolate"),
        food(SOY, "dark chocolate", "bittersweet chocolate", "semisweet chocolate", "chocolate amargo", "chocolate meio amargo"),
        food(setOf(MILK, EGGS), "custard", "pudim"),
        food(setOf(MILK, WHEAT), "bechamel", "molho branco", "alfredo sauce"),
        food(
            emptySet(), "coconut milk", "coconut cream", "cream of coconut", "leite de coco", "creme de coco", "oat milk", "leite de aveia", "rice milk",
            "leite de arroz", "cocoa butter", "manteiga de cacau", "apple butter", "butter bean", "butter lettuce", "butterhead lettuce", "cream of tartar",
            "cremor tartaro", "plant milk", "plant based milk", "leite vegetal", "manteiga vegetal", "creme vegetal", "coconut butter", "manteiga de coco",
            "coconut yogurt", "iogurte de coco",
        ),
    )

    private val EGG = listOf(
        food(
            EGGS, "egg", "egg white", "egg yolk", "egg wash", "quail egg", "duck egg", "meringue", "ovo", "clara", "gema", "clara de ovo", "gema de ovo",
            "ovo de codorna", "merengue", "egg substitute",
        ),
        minor(setOf(EGGS), "mayonnaise", "mayo", "aioli", "maionese"),
        food(setOf(EGGS, MILK), "hollandaise", "molho holandes"),
        food(setOf(EGGS, WHEAT), "egg noodle", "egg roll wrapper", "wonton wrapper", "massa com ovos"),
        food(emptySet(), "egg replacer", "flax egg", "chia egg"),
    )

    private val SEA = listOf(
        food(
            FISH, "fish", "salmon", "tuna", "cod", "haddock", "halibut", "tilapia", "trout", "sardine", "anchovy", "mackerel", "snapper", "sea bass",
            "bass", "catfish", "mahi mahi", "swordfish", "herring", "pollock", "flounder", "sole", "monkfish", "grouper", "branzino", "roe", "caviar",
            "white fish", "peixe", "salmao", "atum", "bacalhau", "sardinha", "anchova", "truta", "cavala", "pescada", "merluza", "robalo",
            "linguado", "file de peixe", "lombo de salmao", "lombo de bacalhau", "pirarucu", "tambaqui",
        ),
        minor(
            setOf(FISH), "fish sauce", "fish stock", "anchovy paste", "anchovy fillet", "worcestershire", "worcestershire sauce", "dashi", "bonito",
            "bonito flake", "molho de peixe", "molho ingles", "caldo de peixe", "aliche",
        ),
        food(
            SHELLFISH, "shrimp", "prawn", "crab", "crabmeat", "lobster", "crayfish", "crawfish", "langoustine", "scampi", "krill", "clam", "mussel",
            "oyster", "scallop", "squid", "calamari", "octopus", "cuttlefish", "shellfish", "camarao", "siri", "caranguejo", "lagosta", "lagostim",
            "lula", "polvo", "mexilhao", "ostra", "marisco", "vieira", "vongole", "carne de siri",
        ),
        minor(setOf(SHELLFISH), "shrimp paste", "clam juice", "dried shrimp", "camarao seco"),
        minor(setOf(SHELLFISH, WHEAT, SOY), "oyster sauce", "molho de ostra"),
        food(setOf(FISH, SHELLFISH), "seafood", "frutos do mar", "fruto do mar", "surimi", "crab stick", "imitation crab", "kani"),
        mixed(setOf(FISH, EGGS, MILK), "caesar dressing", "molho caesar"),
        food(emptySet(), "oyster mushroom", "king oyster mushroom", "cogumelo ostra"),
    )

    private val NUTS = listOf(
        food(
            TREE_NUTS, "almond", "walnut", "pecan", "cashew", "pistachio", "hazelnut", "filbert", "macadamia", "macadamia nut", "brazil nut", "pine nut",
            "chestnut", "nut", "mixed nuts", "almond flour", "almond meal", "almond milk", "almond butter", "cashew butter", "cashew cream",
            "cashew milk", "nut butter", "nut milk", "marzipan", "praline", "frangipane", "almond extract", "almond paste", "amendoa", "noz", "nozes",
            "castanha", "castanha de caju", "castanha do para", "castanha do brasil", "avela", "pistache", "pinoli", "farinha de amendoa",
            "farinha de amendoas", "leite de amendoa", "leite de amendoas", "leite de castanha", "marzipa", "pasta de amendoa",
        ),
        food(setOf(TREE_NUTS, MILK, SOY), "nutella", "hazelnut spread", "creme de avela", "gianduja"),
        food(setOf(TREE_NUTS, MILK), "pesto"),
        food(setOf(TREE_NUTS, EGGS), "nougat", "macaron", "torrone"),
        mixed(setOf(TREE_NUTS, PEANUTS), "trail mix"),
        food(
            PEANUTS, "peanut", "groundnut", "peanut butter", "peanut oil", "amendoim", "pasta de amendoim", "manteiga de amendoim", "oleo de amendoim",
            "pacoca", "pe de moleque",
        ),
        food(setOf(PEANUTS, SOY), "peanut sauce", "satay sauce", "molho de amendoim"),
        food(emptySet(), "water chestnut", "nutmeg", "noz moscada", "coconut", "coco"),
    )

    private val GRAINS = listOf(
        food(
            WHEAT, "flour", "wheat flour", "wheat", "whole wheat", "wheat germ", "wheat bran", "all purpose flour", "bread flour", "cake flour", "pastry flour",
            "self rising flour", "self raising flour", "bulgur", "bulgur wheat", "semolina", "couscous", "farro", "spelt", "seitan", "vital wheat gluten",
            "gluten", "bread", "breadcrumb", "bread crumb", "panko", "crouton", "cracker", "graham cracker", "pasta", "spaghetti", "penne", "macaroni",
            "lasagna noodle", "lasagna", "lasagna sheet", "fettuccine", "linguine", "rigatoni", "orzo", "fusilli", "farfalle", "noodle", "ramen", "udon", "soba",
            "tortilla", "flour tortilla", "pita", "pita bread", "bun", "hamburger bun", "hot dog bun", "baguette", "ciabatta", "sourdough", "sourdough starter", "phyllo",
            "filo", "pizza dough", "pizza crust", "gnocchi", "english muffin", "bread roll", "dinner roll", "biscuit", "cookie", "cornbread", "toast",
            "flatbread", "wrap", "bagel", "pretzel", "orecchiette", "tagliatelle", "pappardelle", "vermicelli", "angel hair", "matzo", "digestive biscuit",
            "trigo", "farinha de trigo", "farinha", "farinha integral", "trigo para quibe", "farinha de rosca", "pao", "macarrao", "espaguete", "talharim",
            "massa", "massa de lasanha", "massa para lasanha", "massa de pastel", "massa de pizza", "lasanha", "bolacha", "biscoito", "torrada",
            "cuscuz marroquino", "tortilha", "pao frances", "pao sirio", "pao integral", "pao de forma", "fermento natural", "levain", "nhoque", "biscoito maisena",
        ),
        food(setOf(WHEAT, MILK), "naan", "croissant", "puff pastry", "pie crust", "pie dough", "pastry dough", "shortcrust pastry", "massa folhada"),
        food(setOf(WHEAT, MILK, EGGS), "brioche", "challah", "cake", "pancake", "waffle", "ladyfinger", "bolo", "panqueca"),
        food(setOf(MILK, EGGS), "pao de queijo"),
        minor(setOf(WHEAT, SOY), "soy sauce", "teriyaki", "teriyaki sauce", "hoisin", "hoisin sauce", "gochujang", "black bean sauce", "molho de soja", "shoyu", "molho shoyu"),
        minor(setOf(WHEAT, SOY, FISH), "ponzu"),
        food(
            emptySet(), "rice noodle", "rice vermicelli", "rice flour", "corn flour", "cornflour", "corn tortilla", "tapioca flour", "coconut flour", "oat flour",
            "buckwheat", "buckwheat flour", "potato flour", "cassava flour", "glass noodle", "cellophane noodle", "shirataki noodle", "rice paper",
            "sweet rice flour", "masa harina", "masa", "rice pasta", "zucchini noodle", "spaghetti squash", "lasanha de berinjela",
            "farinha de mandioca", "farinha de milho", "farinha de arroz", "farinha de aveia", "farinha de coco", "farinha de linhaca", "farinha de tapioca",
            "macarrao de arroz", "massa de arroz", "massa de tapioca", "espaguete de abobrinha", "trigo sarraceno", "cuscuz", "massa de tomate",
            "pasta de tomate", "pasta de alho", "pasta de pimenta", "plastic wrap",
        ),
        food(BEANS, "chickpea flour", "gram flour", "besan", "farinha de grao de bico", "chickpea pasta", "lentil pasta"),
    )

    private val SOYS = listOf(
        food(
            SOY, "soy", "soya", "soybean", "tofu", "tempeh", "edamame", "natto", "bean curd", "soy milk", "soy protein", "textured vegetable protein", "tvp",
            "soja", "proteina de soja", "pts", "carne de soja", "leite de soja", "broto de soja",
        ),
        minor(setOf(SOY), "miso", "miso paste", "white miso", "tamari", "liquid aminos", "soybean oil", "oleo de soja", "misso", "doenjang", "soy lecithin"),
        food(emptySet(), "coconut aminos", "aminos de coco"),
    )

    private val SEEDS = listOf(
        minor(setOf(SESAME), "sesame", "sesame seed", "sesame oil", "tahini", "tahina", "tahine",
            "gergelim", "pasta de gergelim", "oleo de gergelim", "za atar", "zaatar", "benne", "gomasio"),
        food(setOf(SESAME, BEANS), "hummus", "homus"),
        food(SESAME, "halva"),
        mixed(setOf(SESAME), "everything bagel seasoning"),
        mixed(setOf(SESAME, FISH), "furikake"),
        mixed(setOf(SESAME, TREE_NUTS), "dukkah"),
    )

    private val MEATS = listOf(
        food(
            POULTRY, "chicken", "turkey", "duck", "goose", "quail", "hen", "poultry", "chicken breast", "chicken thigh", "ground chicken", "ground turkey",
            "turkey bacon", "turkey sausage", "chicken sausage", "turkey breast", "rotisserie chicken", "frango", "galinha", "peru", "pato", "codorna",
            "chester", "sobrecoxa", "coxa", "peito de frango", "peito de peru", "galeto", "carne de frango", "frango caipira", "linguica de frango",
            "salsicha de peru", "lombo de peru",
        ),
        minor(setOf(POULTRY), "chicken broth", "chicken stock", "turkey broth", "chicken fat", "schmaltz", "caldo de galinha", "caldo de frango"),
        food(
            BEEF, "beef", "steak", "veal", "brisket", "sirloin", "ribeye", "rib eye", "flank steak", "skirt steak", "short rib", "oxtail", "ground beef",
            "corned beef", "beef chuck", "chuck roast", "hamburger", "hamburger patty", "pastrami", "bresaola", "beef jerky", "filet mignon", "beef sausage",
            "carne moida", "carne bovina", "boi", "bife", "alcatra", "picanha", "patinho", "acem", "maminha", "fraldinha", "file mignon", "contrafile", "contra file",
            "musculo", "costela", "cupim", "carne seca", "carne de sol", "charque", "coxao mole", "coxao duro", "lagarto", "vitela", "rabada", "mocoto",
            "carne de boi", "costela bovina", "carne de panela",
        ),
        minor(setOf(BEEF), "beef broth", "beef stock", "beef tallow", "tallow", "caldo de carne"),
        food(
            PORK, "pork", "bacon", "ham", "prosciutto", "pancetta", "chorizo", "salami", "pepperoni", "guanciale", "spare rib", "baby back rib", "sausage",
            "italian sausage", "hot dog", "bratwurst", "kielbasa", "andouille", "andouille sausage", "nduja", "mortadella", "speck", "soppressata", "carnitas",
            "pork belly", "pork shoulder", "pork loin", "porco", "suino", "suina", "carne de porco", "carne suina", "lombo", "lombo de porco", "pernil",
            "linguica", "calabresa", "linguica calabresa", "paio", "presunto", "toucinho", "salsicha", "salame", "torresmo", "bisteca", "costelinha",
        ),
        minor(setOf(PORK), "lard", "bacon fat", "bacon grease", "ham hock", "banha", "banha de porco"),
        food(LAMB, "lamb", "mutton", "goat", "goat meat", "cordeiro", "carneiro", "cabrito", "bode"),
        food(
            OTHER_MEAT, "meat", "venison", "rabbit", "bison", "ground meat", "minced meat", "mince", "meatball", "liver", "pate", "foie gras", "giblet", "carne",
            "coelho", "figado", "almondega", "moela", "deli meat", "lunch meat",
        ),
        minor(setOf(OTHER_MEAT), "bone broth", "caldo de osso", "meat broth"),
        food(emptySet(), "jackfruit", "carne de jaca", "coconut meat", "cauliflower steak", "pimenta calabresa"),
    )

    private val OTHERS = listOf(
        food(GELATIN, "gelatin", "gelatine", "marshmallow", "gummy", "jello", "jell o", "collagen", "gelatina", "gelatina sem sabor", "colageno", "aspic"),
        minor(setOf(HONEY), "honey", "mel", "honey mustard", "hot honey"),
        food(
            BEANS, "bean", "black bean", "kidney bean", "pinto bean", "white bean", "cannellini bean", "navy bean", "refried bean", "fava bean", "lima bean", "chickpea",
            "garbanzo", "garbanzo bean", "lentil", "red lentil", "split pea", "black eyed pea", "feijao", "feijao preto", "feijao carioca", "feijao branco",
            "feijao fradinho", "lentilha", "grao de bico", "dal", "falafel",
        ),
        food(emptySet(), "agar agar", "agar", "green bean", "vanilla bean", "coffee bean", "cocoa bean", "bean sprout", "string bean", "broto de feijao"),
    )

    /** What only the label knows. Kinds named here are usual in it. */
    private val PACKAGED = listOf(
        mixed(
            emptySet(), "sauce", "molho", "dressing", "salad dressing", "marinade", "marinada", "stock cube", "bouillon", "bouillon cube", "broth", "stock", "caldo",
            "caldo em cubo", "tablete de caldo", "seasoning mix", "seasoning packet", "spice mix", "taco seasoning", "curry paste", "red curry paste", "green curry paste",
            "pasta de curry", "barbecue sauce", "bbq sauce", "molho barbecue", "margarine", "margarina", "granola", "muesli", "cereal", "protein powder", "candy",
            "sprinkle", "frosting", "icing", "pie filling", "tempero pronto", "sazon", "gravy", "gravy mix", "kimchi", "onion soup mix", "soup mix", "creme de cebola",
            "cream of mushroom soup", "cream of chicken soup", "burger", "patty", "meat substitute", "chili sauce", "sweet chili sauce", "enchilada sauce", "pasta sauce",
            "stuffing", "stuffing mix", "granulado", "confeito", "vegetable bouillon", "curry roux", "topping", "recheio",
        ),
        mixed(setOf(POULTRY), "chicken stock cube", "chicken bouillon", "chicken bouillon cube", "caldo de galinha em cubo", "caldo de galinha em po"),
        mixed(setOf(BEEF), "beef stock cube", "beef bouillon", "beef bouillon cube", "caldo de carne em cubo", "caldo de carne em po"),
        mixed(setOf(WHEAT), "cake mix", "pancake mix", "baking mix", "brownie mix", "bisquick", "mistura para bolo", "mistura para panqueca"),
        mixed(setOf(MILK, WHEAT), "cookie dough", "cheesecake"),
    )

    /** Known, and none of the kinds above. */
    private val PLAIN = listOf(food(emptySet(), *PlainFoods.WORDS.toTypedArray()))
}
