package app.forkbook.core.domain.groups

import app.forkbook.core.model.CuisineGroup.AMERICAN
import app.forkbook.core.model.CuisineGroup.ASIAN
import app.forkbook.core.model.CuisineGroup.BRAZILIAN
import app.forkbook.core.model.CuisineGroup.FRENCH
import app.forkbook.core.model.CuisineGroup.INDIAN
import app.forkbook.core.model.CuisineGroup.ITALIAN
import app.forkbook.core.model.CuisineGroup.LATIN_AMERICAN
import app.forkbook.core.model.CuisineGroup.MEDITERRANEAN
import app.forkbook.core.model.CuisineGroup.MEXICAN
import app.forkbook.core.model.CuisineGroup.MIDDLE_EASTERN
import app.forkbook.core.model.CuisineGroup.PORTUGUESE
import app.forkbook.core.model.CuisineGroup.SPANISH
import app.forkbook.core.model.TypeGroup.BREAD
import app.forkbook.core.model.TypeGroup.BREAKFAST
import app.forkbook.core.model.TypeGroup.DESSERTS
import app.forkbook.core.model.TypeGroup.DRINKS
import app.forkbook.core.model.TypeGroup.MAINS
import app.forkbook.core.model.TypeGroup.SALADS
import app.forkbook.core.model.TypeGroup.SAUCES
import app.forkbook.core.model.TypeGroup.SIDES
import app.forkbook.core.model.TypeGroup.SNACKS
import app.forkbook.core.model.TypeGroup.SOUPS

/**
 * The words behind the Library's groups (LIB-12), in English and Portuguese. Weights: 6 names a group outright
 * ("Italian", "soup", "lasagna"), 3–4 leans ("pizza" is mostly Italian, "pie" mostly a dessert), 1–2 only adds up
 * with others. Where a phrase is read, and how much it counts there, is in [RecipeGrouper].
 *
 * Better lists arrive with app updates: nothing is stored, so every recipe is placed again with the new words.
 */
internal object GroupWords {

    /** Names, dishes and type words: read in the title, the cuisine field, tags, the description and the steps. */
    val NAMED: GroupDictionary by lazy { GroupDictionary(CUISINE_NAMES + NOT_A_CUISINE + DISHES + TYPE_WORDS) }

    /** Signature ingredients: read only in the ingredient names. Each counts once. */
    val INGREDIENTS: GroupDictionary by lazy { GroupDictionary(CUISINE_INGREDIENTS + TYPE_INGREDIENTS) }

    /** Words in the steps that point at a type ("knead", "deixe crescer"). */
    val STEPS: GroupDictionary by lazy { GroupDictionary(STEP_WORDS) }

    /** Words after which, in a title, a side, salad or sauce is what comes with the dish: "Steak with salad". */
    val CONNECTORS: Set<String> = setOf("with", "in", "on", "over", "and", "ao", "aos", "com", "no", "na", "nos", "nas", "em", "sobre", "e")

    private val CUISINE_NAMES = listOf(
        cuisine(
            BRAZILIAN, "brazilian", "brasileiro", "brasileira", "brasileirinho", "mineiro", "mineira", "baiano", "baiana", "nordestino",
            "nordestina", "gaucho", "gaucha", "carioca", "paulista", "capixaba", "paraense", "caipira", "sertanejo", "sertaneja",
        ),
        cuisine(PORTUGUESE, "portuguese", "portugues", "portuguesa", "alentejana", "alentejano", "lisboeta", "transmontana"),
        cuisine(
            ITALIAN, "italian", "italiano", "italiana", "tuscan", "toscana", "toscano", "sicilian", "siciliana", "siciliano", "roman",
            "romana", "neapolitan", "napolitana", "napolitano", "genovese", "venetian", "veneziana", "pugliese", "calabrian",
        ),
        cuisine(FRENCH, "french", "frances", "francesa", "provencal", "provencale", "parisian", "parisiense", "normande", "lyonnaise", "bretonne"),
        cuisine(SPANISH, "spanish", "espanhol", "espanhola", "catalan", "catala", "basque", "andalusian", "andaluz", "valenciana"),
        cuisine(MEDITERRANEAN, "mediterranean", "mediterraneo", "mediterranea", "greek", "grego", "grega", "cretan", "cypriot", "cipriota"),
        cuisine(
            MIDDLE_EASTERN, "middle eastern", "oriente medio", "arabe", "arabic", "arab", "lebanese", "libanes", "libanesa", "turkish",
            "turco", "turca", "moroccan", "marroquino", "marroquina", "persian", "persa", "iranian", "israeli", "israelense", "syrian",
            "sirio", "siria", "egyptian", "egipcio", "egipcia", "tunisian", "algerian", "north african", "armenian", "armenio", "armenia",
        ),
        cuisine(
            INDIAN, "indian", "indiano", "indiana", "punjabi", "goan", "kerala", "bengali", "south indian", "north indian", "mughlai",
            "pakistani", "sri lankan", "nepali", "nepalese",
        ),
        cuisine(
            ASIAN, "asian", "asiatico", "asiatica", "oriental", "japanese", "japones", "japonesa", "chinese", "chines", "chinesa", "thai",
            "tailandes", "tailandesa", "korean", "coreano", "coreana", "vietnamese", "vietnamita", "indonesian", "indonesio", "indonesia",
            "filipino", "filipina", "malaysian", "malaio", "malaia", "singaporean", "cantonese", "cantones", "sichuan", "szechuan",
            "hunan", "taiwanese", "burmese", "cambodian", "laotian",
        ),
        cuisine(MEXICAN, "mexican", "mexicano", "mexicana", "tex mex", "texmex", "yucatan", "oaxacan"),
        cuisine(
            LATIN_AMERICAN, "latin american", "latino americano", "latino americana", "latinoamericano", "latinoamericana", "latin",
            "latino", "latina", "peruvian", "peruano", "peruana", "argentinian", "argentine", "argentino", "argentina", "colombian",
            "colombiano", "colombiana", "venezuelan", "venezuelano", "venezuelana", "cuban", "cubano", "cubana", "chilean", "chileno",
            "chilena", "caribbean", "caribenho", "caribenha", "jamaican", "jamaicano", "jamaicana", "puerto rican", "dominican",
            "ecuadorian", "bolivian", "boliviano", "boliviana", "uruguayan", "uruguaio", "uruguaia", "paraguayan", "paraguaio", "paraguaia",
        ),
        cuisine(AMERICAN, "american", "americano", "americana", "southern", "cajun", "creole", "new england", "new york", "californian", "hawaiian"),
    )

    /** Names that are about something else: "French toast" is breakfast, not French; "Greek yogurt" isn't Greek food. */
    private val NOT_A_CUISINE = listOf(
        dish(AMERICAN, BREAKFAST, "french toast", "rabanada americana", cw = 3.0),
        dish(AMERICAN, SIDES, "french fries", "batata frita francesa", cw = 2.0),
        dish(null, BREAKFAST, "greek yogurt", "iogurte grego", tw = 2.0),
        dish(null, BREAKFAST, "english muffin", tw = 3.0),
        dish(null, BREAKFAST, "belgian waffle", tw = 6.0),
        dish(BRAZILIAN, BREAD, "pao frances", "pao francesinho", cw = 3.0),
        dish(BRAZILIAN, SIDES, "arroz a grega", cw = 3.0),
        dish(null, DESSERTS, "german chocolate cake", "swiss roll", "rocambole"),
        dish(null, SAUCES, "molho ingles", "worcestershire sauce"),
        dish(BRAZILIAN, BREAD, "pao sirio", cw = 1.0),
        dish(BRAZILIAN, MAINS, "file a parmegiana", "bife a parmegiana", "frango a parmegiana", "bife a milanesa", cw = 3.0),
        neutral(
            "dutch oven", "french press", "spanish onion", "italian parsley", "salsa italiana", "salsinha italiana", "american cheese",
            "batata doce", "sweet potato", "sweet potatoes", "milho doce", "sweet corn", "pimentao doce", "sweet pepper",
        ),
    )

    private val DISHES = listOf(
        // Italian
        dish(
            ITALIAN, MAINS, "lasagna", "lasagne", "lasanha", "risotto", "risoto", "carbonara", "bolognese", "bolonhesa", "gnocchi", "nhoque",
            "ravioli", "tortellini", "cannelloni", "canelone", "osso buco", "ossobuco", "saltimbocca", "piccata", "parmigiana",
            "cacio e pepe", "amatriciana", "puttanesca", "calzone", "stromboli", "cacciatore", "scaloppine", "involtini", "vitello tonnato",
            "macarronada",
        ),
        dish(ITALIAN, MAINS, "parmegiana", cw = 4.0),
        dish(ITALIAN, MAINS, "pizza", cw = 4.0),
        dish(
            ITALIAN, MAINS, "pasta", "spaghetti", "espaguete", "penne", "fettuccine", "fettuccini", "linguine", "rigatoni", "fusilli", "tagliatelle",
            "talharim", "pappardelle", "orecchiette", "farfalle", "alfredo",
            cw = 4.0,
            tw = 4.0,
        ),
        dish(ITALIAN, SAUCES, "pesto", "marinara", "ragu", "pomodoro", tw = 4.0),
        dish(ITALIAN, DESSERTS, "tiramisu", "panna cotta", "cannoli", "cannolo", "gelato", "affogato", "zabaglione", "semifreddo", "biscotti", "panforte"),
        dish(ITALIAN, BREAD, "focaccia", "ciabatta", "piadina", "grissini", "panettone"),
        dish(ITALIAN, SNACKS, "bruschetta", "crostini", "arancini", "antipasto", "antipasti", "caponata"),
        dish(ITALIAN, SALADS, "caprese", "panzanella", tw = 5.0),
        dish(ITALIAN, SOUPS, "minestrone", "ribollita", "stracciatella"),
        dish(ITALIAN, SIDES, "polenta", cw = 3.0, tw = 2.0),
        dish(ITALIAN, BREAKFAST, "frittata", cw = 4.0, tw = 2.0),
        dish(ITALIAN, DRINKS, "limoncello", "aperol", "negroni", "bellini"),
        // Brazilian
        dish(
            BRAZILIAN, MAINS, "feijoada", "moqueca", "bobo de camarao", "bobo", "vatapa", "escondidinho", "baiao de dois", "feijao tropeiro",
            "tropeiro", "galinhada", "arroz carreteiro", "carreteiro", "virado a paulista", "vaca atolada", "frango com quiabo",
            "xinxim", "tutu de feijao", "tutu", "picadinho", "rabada", "dobradinha", "buchada", "carne de sol", "arroz de pequi",
            "tacaca", "manicoba", "pato no tucupi", "galinha caipira", "frango caipira", "cuscuz paulista", "arroz de forno",
            "panqueca de carne", "torta de frango", "empadao", "bife acebolado",
        ),
        dish(BRAZILIAN, MAINS, "strogonoff", "estrogonofe", "stroganoff", "estrogonoff", cw = 3.0),
        dish(BRAZILIAN, MAINS, "churrasco", "picanha", "maminha", "fraldinha", cw = 4.0, tw = 5.0),
        dish(
            BRAZILIAN, DESSERTS, "brigadeiro", "brigadeirao", "beijinho", "quindim", "cocada", "pacoca", "canjica", "curau", "pe de moleque",
            "cajuzinho", "bolo de rolo", "bolo de fuba", "bolo de cenoura", "bolo de milho", "bolo de mandioca", "romeu e julieta", "pave",
            "sagu", "bolinho de chuva", "mousse de maracuja", "olho de sogra", "bem casado", "bombom", "doce de abobora", "pudim de leite",
            "manjar", "cartola", "torta holandesa", "palha italiana",
        ),
        dish(BRAZILIAN, DESSERTS, "pudim", "doce de leite", "goiabada", "arroz doce", cw = 3.0),
        dish(BRAZILIAN, DESSERTS, "pao de mel", cw = 3.0),
        dish(
            BRAZILIAN, SNACKS, "pao de queijo", "coxinha", "acaraje", "pastel", "pasteis", "empadinha", "empada", "bolinho de aipim",
            "bolinho de mandioca", "bolinho de arroz", "dadinho de tapioca", "biscoito de polvilho", "torresmo",
            "mandioca frita", "aipim frito",
        ),
        dish(BRAZILIAN, SIDES, "farofa", "couve a mineira", "couve refogada", "pirao", "vinagrete", "arroz branco", "feijao carioca"),
        dish(BRAZILIAN, SALADS, "maionese de batata", "salpicao"),
        dish(BRAZILIAN, BREAKFAST, "tapioca", "crepioca", "cuscuz nordestino", "cuscuz de milho", "mingau", "pamonha", cw = 4.0, tw = 4.0),
        dish(BRAZILIAN, DRINKS, "chimarrao", "caipirinha", "caipiroska", "quentao", "batida de coco", "batida", "guarana", "caldo de cana"),
        dish(BRAZILIAN, BREAKFAST, "acai na tigela", "acai bowl", "acai", cw = 4.0, tw = 4.0),
        dish(BRAZILIAN, SOUPS, "caldo de feijao", "caldo de mandioca", "sopa de mandioquinha", "canjiquinha", "mungunza", cw = 4.0),
        dish(BRAZILIAN, BREAD, "pao de forma caseiro", "broa de milho", "rosca doce", "cuca", "chipa", cw = 3.0, tw = 4.0),
        // Portuguese
        dish(PORTUGUESE, DESSERTS, "pastel de nata", "pasteis de nata", "pao de lo", "bolo de bolacha", "toucinho do ceu", "ovos moles", "serradura"),
        dish(
            PORTUGUESE, MAINS, "bacalhau a bras", "bacalhau a gomes de sa", "bacalhau com natas", "bacalhoada", "francesinha", "bifana",
            "cozido a portuguesa", "arroz de pato", "alheira", "carne de porco a alentejana", "polvo a lagareiro", "arroz de marisco",
        ),
        dish(PORTUGUESE, MAINS, "bacalhau", cw = 3.0, tw = 3.0),
        dish(PORTUGUESE, SOUPS, "caldo verde", "acorda"),
        dish(PORTUGUESE, SNACKS, "bolinho de bacalhau", "pastel de bacalhau", "pasteis de bacalhau", cw = 4.0),
        dish(PORTUGUESE, MAINS, "piri piri", "peri peri", cw = 4.0, tw = 2.0),
        dish(PORTUGUESE, DESSERTS, "rabanada", cw = 2.0, tw = 5.0),
        dish(BRAZILIAN, null, "rabanada", cw = 2.0),
        // French
        dish(
            FRENCH, MAINS, "ratatouille", "coq au vin", "boeuf bourguignon", "bourguignon", "cassoulet", "croque monsieur", "croque madame",
            "duck a l orange", "blanquette", "pot au feu", "tartiflette", "confit de canard", "steak frites", "sole meuniere", "bouillabaisse",
            "quiche", "quiche lorraine",
        ),
        dish(
            FRENCH, DESSERTS, "creme brulee", "tarte tatin", "madeleine", "macaron", "eclair", "profiterole", "mille feuille", "millefeuille",
            "clafoutis", "souffle", "crepe suzette", "financier", "palmier", "mousse au chocolat", "choux", "paris brest", "creme caramel",
            "tarte au citron", "petit gateau", "petit four",
        ),
        dish(FRENCH, BREAD, "croissant", "baguette", "brioche", "pain de mie", "pain au chocolat", "fougasse"),
        dish(FRENCH, SOUPS, "vichyssoise", "soupe a l oignon", "french onion soup", "veloute", "potage"),
        dish(FRENCH, SAUCES, "bechamel", "hollandaise", "bearnaise", "beurre blanc", "veloute sauce", "remoulade"),
        dish(FRENCH, SALADS, "nicoise", "salade nicoise"),
        dish(FRENCH, SIDES, "gratin dauphinois", "pommes anna", "pommes puree", "haricots verts"),
        dish(FRENCH, null, "crepe", "crepes", "galette", "confit", "gratin", cw = 3.0),
        dish(FRENCH, SNACKS, "gougeres", "rillettes", "tapenade", cw = 4.0),
        // Spanish
        dish(SPANISH, MAINS, "paella", "fabada", "cocido madrileno", "tortilla espanola", "spanish tortilla", "pisto", "albondigas", "pulpo a la gallega"),
        dish(SPANISH, SOUPS, "gazpacho", "salmorejo", "ajo blanco"),
        dish(SPANISH, SNACKS, "tapas", "tapa", "croquetas", "patatas bravas", "pan con tomate", "gambas al ajillo", "pimientos de padron", "pintxos"),
        dish(SPANISH, DESSERTS, "crema catalana", "turron", "tarta de santiago", "torrijas"),
        dish(SPANISH, DRINKS, "sangria", "tinto de verano", "horchata de chufa"),
        dish(SPANISH, DESSERTS, "churros", "churro", cw = 3.0),
        dish(LATIN_AMERICAN, null, "churros", "churro", cw = 2.0),
        // Mediterranean (Greek and the rest)
        dish(MEDITERRANEAN, MAINS, "moussaka", "souvlaki", "gyro", "gyros", "pastitsio", "kleftiko", "stifado", "spanakopita", "mediterranean bowl"),
        dish(MEDITERRANEAN, SALADS, "horiatiki", "greek salad", "salada grega"),
        dish(MEDITERRANEAN, SNACKS, "tzatziki", "dolmades", "taramasalata", "melitzanosalata", "saganaki"),
        dish(MEDITERRANEAN, SOUPS, "avgolemono", "fasolada"),
        dish(MEDITERRANEAN, DESSERTS, "loukoumades", "galaktoboureko"),
        // Middle Eastern
        dish(
            MIDDLE_EASTERN, SNACKS, "hummus", "homus", "humus", "baba ganoush", "baba ghanoush", "babaganoush", "babaganuche", "muhammara", "labneh",
            "falafel", "manakish", "manaeesh", "borek", "burek",
        ),
        dish(MIDDLE_EASTERN, SNACKS, "esfiha", "esfirra", "sfiha", "kibbeh", "quibe", "kibe cru", "quibe cru", cw = 4.0, tw = 4.0),
        dish(BRAZILIAN, null, "esfiha", "esfirra", "kibe", "quibe", cw = 2.0),
        dish(
            MIDDLE_EASTERN, MAINS, "shawarma", "kafta", "kofta", "kofte", "tagine", "tajine", "mujadara", "maqluba", "mansaf", "shish kebab",
            "doner", "lahmacun", "imam bayildi", "fatteh", "mansaf", "musakhan", "shakshouka",
        ),
        dish(MIDDLE_EASTERN, MAINS, "kebab", "kebabs", "couscous", "cuscuz marroquino", cw = 4.0, tw = 4.0),
        dish(MIDDLE_EASTERN, SALADS, "tabbouleh", "tabouleh", "tabule", "fattoush", "shirazi"),
        dish(MIDDLE_EASTERN, SOUPS, "harira", "shorba"),
        dish(MIDDLE_EASTERN, DESSERTS, "baklava", "knafeh", "kunafa", "kanafeh", "halva", "halwa", "maamoul", "basbousa", "malabi", "atayef"),
        dish(MIDDLE_EASTERN, SIDES, "pilaf", "pilaff", "pilau", "arroz sirio", "arroz com lentilha", cw = 3.0, tw = 4.0),
        dish(MIDDLE_EASTERN, BREAKFAST, "shakshuka", "menemen", tw = 3.0),
        // Indian
        dish(
            INDIAN, MAINS, "tikka masala", "butter chicken", "murgh makhani", "korma", "vindaloo", "biryani", "chana masala", "palak paneer",
            "saag paneer", "aloo gobi", "rogan josh", "jalfrezi", "madras", "tandoori", "dal makhani", "paneer", "saag", "keema",
            "khichdi", "rajma", "pav bhaji", "dhansak",
        ),
        dish(INDIAN, MAINS, "dal", "dhal", "daal", "dahl", cw = 6.0, tw = 4.0),
        dish(INDIAN, MAINS, "curry", "caril", cw = 3.0, tw = 4.0),
        dish(INDIAN, MAINS, "masala", cw = 4.0, tw = 2.0),
        dish(INDIAN, SNACKS, "samosa", "pakora", "bhaji", "onion bhaji", "chaat", "vada", "pani puri"),
        dish(INDIAN, BREAD, "naan", "chapati", "chapatti", "roti", "paratha", "puri", "kulcha", cw = 6.0, tw = 4.0),
        dish(INDIAN, BREAKFAST, "dosa", "idli", "poha", "upma", "uttapam"),
        dish(INDIAN, SIDES, "raita", "pulao", "jeera rice", "kachumber"),
        dish(INDIAN, SAUCES, "chutney", cw = 4.0, tw = 4.0),
        dish(INDIAN, DESSERTS, "kheer", "gulab jamun", "jalebi", "rasmalai", "barfi", "ladoo", "laddu", "halwa de cenoura", "gajar halwa", "kulfi"),
        dish(INDIAN, DRINKS, "lassi", "masala chai", "chai"),
        // Asian
        dish(
            ASIAN, MAINS, "teriyaki", "tempura", "yakitori", "katsu", "tonkatsu", "donburi", "katsudon", "oyakodon", "gyudon", "okonomiyaki",
            "sukiyaki", "shabu shabu", "karaage", "pad thai", "pad see ew", "pad kra pao", "green curry", "red curry", "yellow curry",
            "massaman", "panang", "larb", "bibimbap", "bulgogi", "japchae", "tteokbokki", "galbi", "kung pao", "chow mein", "lo mein",
            "char siu", "mapo tofu", "general tso", "orange chicken", "beef and broccoli", "nasi goreng", "mie goreng", "rendang",
            "adobo", "pancit", "banh mi", "bun cha", "yakisoba", "frango xadrez", "carne xadrez", "xadrez", "sushi", "sashimi", "temaki",
            "uramaki", "hossomaki", "poke", "poke bowl", "hot pot", "curry japones", "japanese curry", "kare raisu",
        ),
        dish(ASIAN, MAINS, "stir fry", "stir fried", "salteado", "refogado oriental", "fried rice", "arroz frito", "yakimeshi", "chop suey", cw = 3.0, tw = 4.0),
        dish(
            ASIAN, SOUPS, "ramen", "pho", "tom yum", "tom kha", "miso soup", "sopa de miso", "missoshiru", "laksa", "wonton soup", "udon", "soba",
            "hot and sour soup", "congee", "jook",
        ),
        dish(
            ASIAN, SNACKS, "gyoza", "dumpling", "dim sum", "bao", "baozi", "spring roll", "rolinho primavera", "harumaki", "egg roll", "wonton",
            "lumpia", "satay", "edamame", "onigiri", "takoyaki", "summer roll", "rice paper roll",
            cw = 5.0,
            tw = 5.0,
        ),
        dish(ASIAN, SALADS, "som tam", "papaya salad", "sunomono", "goi cuon", "kimchi"),
        dish(ASIAN, DESSERTS, "mochi", "dorayaki", "mango sticky rice", "matcha cake"),
        dish(ASIAN, DRINKS, "bubble tea", "boba", "matcha latte", "thai iced tea"),
        dish(ASIAN, SAUCES, "teriyaki sauce", "molho teriyaki", "ponzu", "tare", "nuoc cham", "sweet chili sauce", "curry paste"),
        dish(ASIAN, SIDES, "gohan", "sushi rice", "arroz japones", "bok choy", "pak choi", cw = 4.0, tw = 4.0),
        dish(ASIAN, null, "miso", "matcha", cw = 3.0),
        // Mexican
        dish(
            MEXICAN, MAINS, "taco", "burrito", "enchilada", "fajita", "tamale", "tamales", "tamal", "pozole", "mole", "chilaquiles", "carnitas",
            "al pastor", "birria", "barbacoa", "sopes", "gorditas", "tostada", "cochinita pibil", "chiles rellenos", "flautas", "taquitos",
            "burrito bowl", "chimichanga",
        ),
        dish(MEXICAN, MAINS, "quesadilla", cw = 6.0, tw = 3.0),
        dish(MEXICAN, SNACKS, "guacamole", "nachos", "pico de gallo", "queso dip", "queso fundido", "elote", "esquites"),
        dish(MEXICAN, SNACKS, "salsa", cw = 2.0, tw = 4.0),
        dish(MEXICAN, SOUPS, "tortilla soup", "sopa de tortilla", "sopa azteca", "menudo"),
        dish(MEXICAN, SIDES, "mexican rice", "arroz mexicano", "refried beans", "frijoles", "frijoles refritos", "arroz a mexicana"),
        dish(MEXICAN, BREAKFAST, "huevos rancheros", "huevos a la mexicana", "breakfast burrito", "molletes"),
        dish(MEXICAN, DRINKS, "margarita", "horchata", "agua fresca", "michelada", "paloma"),
        dish(MEXICAN, BREAD, "tortillas", "tortilla", "tortilha", cw = 3.0, tw = 3.0),
        dish(MEXICAN, MAINS, "chili con carne", cw = 3.0),
        dish(AMERICAN, MAINS, "chili con carne", "chili", cw = 2.0, tw = 4.0),
        // Latin American
        dish(
            LATIN_AMERICAN, MAINS, "ceviche", "cebiche", "lomo saltado", "aji de gallina", "anticuchos", "asado", "choripan", "ropa vieja",
            "arroz con pollo", "sancocho", "bandeja paisa", "pastel de choclo", "jerk chicken", "jerk", "pabellon", "matambre",
            "milanesa a la napolitana", "locro", "mofongo", "arroz con gandules", "picadillo",
        ),
        dish(
            LATIN_AMERICAN, SNACKS, "empanada", "empanadas", "arepa", "arepas", "pupusa", "tostones", "maduros", "patacones", "causa", "humita",
            "provoleta", "papas a la huancaina",
            cw = 5.0,
            tw = 4.0,
        ),
        dish(LATIN_AMERICAN, DESSERTS, "alfajor", "alfajores", "tres leches", "dulce de leche", "picarones", "suspiro limeno", "arroz con leche", "flan de coco"),
        dish(LATIN_AMERICAN, DRINKS, "pisco sour", "mojito", "chicha morada", "cuba libre", "pina colada", "daiquiri", "mate", "terere"),
        dish(LATIN_AMERICAN, SAUCES, "chimichurri", "salsa criolla", "sofrito", "aji verde", "salsa huancaina"),
        dish(null, DESSERTS, "flan", tw = 5.0),
        // American
        dish(
            AMERICAN, MAINS, "mac and cheese", "macaroni and cheese", "meatloaf", "pot roast", "gumbo", "jambalaya", "sloppy joe", "pulled pork",
            "brisket", "philly cheesesteak", "cheesesteak", "chicken and waffles", "fried chicken", "chicken pot pie", "pot pie",
            "shrimp and grits", "buffalo chicken", "chicken fried steak", "baby back ribs", "bbq ribs", "barbecue ribs", "grilled cheese",
            "hot dog", "cachorro quente", "corn dog", "cobb salad", "chili dog", "nashville hot chicken",
        ),
        dish(
            AMERICAN, MAINS, "burger", "hamburger", "hamburguer", "cheeseburger", "smash burger", "smashburger", "x burguer", "x tudo", "x salada",
            "x bacon",
            cw = 4.0,
            tw = 6.0,
        ),
        dish(AMERICAN, SOUPS, "clam chowder", "chowder", "corn chowder"),
        dish(AMERICAN, BREAD, "cornbread", "biscuits", "dinner rolls", "banana bread", "zucchini bread", "pumpkin bread", "monkey bread", cw = 3.0, tw = 6.0),
        dish(
            AMERICAN, BREAKFAST, "biscuits and gravy", "eggs benedict", "hash browns", "hash brown", "grits", "dutch baby", "breakfast sandwich",
            "pancakes", "panqueca americana", "panquecas americanas",
            cw = 3.0,
            tw = 6.0,
        ),
        dish(
            AMERICAN, DESSERTS, "pecan pie", "pumpkin pie", "key lime pie", "apple pie", "cherry pie", "s mores", "smores", "red velvet", "cobbler",
            "peach cobbler", "whoopie pie", "rice krispie", "brownie", "brownies", "blondie", "chocolate chip cookie", "chocolate chip cookies",
            "cheesecake", "funnel cake",
            cw = 3.0,
            tw = 6.0,
        ),
        dish(
            AMERICAN, SNACKS, "buffalo wings", "chicken wings", "deviled eggs", "mozzarella sticks", "onion rings", "jalapeno poppers",
            "spinach dip", "onion dip", "pigs in a blanket", "nuggets",
            cw = 3.0,
            tw = 5.0,
        ),
        dish(
            AMERICAN, SIDES, "coleslaw", "potato salad", "corn on the cob", "creamed spinach", "baked beans", "stuffing", "succotash",
            "mashed potatoes",
            cw = 2.0,
            tw = 6.0,
        ),
        dish(
            AMERICAN, SAUCES, "ranch", "ranch dressing", "bbq sauce", "barbecue sauce", "molho barbecue", "buffalo sauce", "thousand island",
            "gravy",
            cw = 3.0,
            tw = 6.0,
        ),
        dish(AMERICAN, DRINKS, "eggnog", "milkshake", "root beer float", "lemonade", "iced tea", cw = 2.0, tw = 6.0),
        dish(AMERICAN, MAINS, "barbecue", "bbq", "ribs", "caesar salad", "waldorf", cw = 3.0, tw = 2.0),
    )

    private val TYPE_WORDS = listOf(
        type(
            BREAKFAST, "breakfast", "cafe da manha", "desjejum", "brunch", "pancake", "waffle", "granola", "porridge", "oatmeal", "overnight oats",
            "aveia overnight", "scrambled eggs", "ovos mexidos", "ovo mexido", "ovo frito", "fried eggs", "fried egg", "omelet", "omelette",
            "omelete", "smoothie bowl", "avocado toast", "torrada de abacate", "muesli", "bircher", "chia pudding", "pudim de chia",
            "breakfast bowl", "huevos", "ovos fritos", "eggs on toast", "bagel", "french toast", "mingau de aveia",
        ),
        type(BREAKFAST, "panqueca", "toast", "torrada", w = 2.0),
        type(
            MAINS, "main course", "main dish", "main", "entree", "prato principal", "pratos principais", "refeicao principal", "refeicoes principais",
            "dinner", "jantar", "janta", "supper", "lunch", "almoco",
            "weeknight", "one pot", "sheet pan", "casserole", "stew", "ensopado", "guisado", "cozido", "roast", "assado", "steak", "bife",
            "meatball", "almondega", "almondegas", "chops", "costeleta", "costela", "rocambole de carne", "torta salgada", "fricasse", "lamen",
            "pot roast", "bolo salgado", "chicken pie", "meat pie", "shepherds pie", "shepherd s pie", "cottage pie", "fish pie", "steak pie",
            "pork pie", "savory pie", "savoury pie", "fish and chips", "roast chicken", "frango assado",
        ),
        type(MAINS, "noodles", "noodle", "grilled", "grelhado", "grelhada", "frito", "frita", "empanado", "empanada", "stuffed", "recheado", "recheada", w = 2.0),
        type(MAINS, "sandwich", "sanduiche", "wrap", "burrito", "lanche natural", w = 3.0),
        type(MAINS, "bowl", w = 2.0),
        type(
            MAINS, "chicken", "frango", "galinha", "beef", "carne", "pork", "porco", "suino", "lamb", "cordeiro", "fish", "peixe", "salmon",
            "salmao", "tilapia", "cod", "tuna", "atum", "shrimp", "camarao", "prawn", "tofu", "turkey", "peru", "duck", "pato", "sausage",
            "linguica", "pernil", "lombo", "fillet", "file", "file mignon", "alcatra", "patinho", "acem", "musculo", "contrafile", "lula",
            "polvo", "mussels", "mexilhao", "seafood", "frutos do mar", "meat", "veal", "vitela", "macarrao",
            w = 2.0,
        ),
        type(SOUPS, "soup", "sopa", "chowder", "bisque", "consomme", "canja", "borscht", "broth", "caldo", "minestra", "zuppa", "sopao"),
        type(SOUPS, "stock", "fundo", "cream of", "creme de", w = 3.0),
        type(SALADS, "salad", "salada", "slaw", "salad bowl", "salada de frutas", "fruit salad", "grain salad"),
        type(
            SIDES, "side dish", "side", "sides", "acompanhamento", "guarnicao", "mashed", "pure", "pure de batata", "fries", "batata frita",
            "batatas fritas", "roasted vegetables", "legumes assados", "legumes salteados", "roasted potatoes", "batata assada", "batatas assadas",
            "batata rustica", "batatas rusticas", "garlic bread", "pao de alho", "green beans", "vagem", "creamed corn", "steamed rice",
            "arroz soltinho", "pickles", "picles", "pickled", "gratinado", "roast potatoes", "roast vegetables",
        ),
        type(SIDES, "rice", "arroz", "feijao", "beans", "quinoa", "cuscuz", w = 2.0),
        type(
            SNACKS, "snack", "snacks", "petisco", "petiscos", "aperitivo", "appetizer", "appetiser", "starter", "finger food", "dip", "pate", "patê",
            "canape", "canapes", "tira gosto", "boteco", "bar food", "energy balls", "energy bites", "protein balls", "bolinha proteica",
            "granola bar", "barrinha", "trail mix", "crackers", "popcorn", "pipoca", "chips", "charcuterie", "cheese board", "tabua de frios",
            "mezze", "meze", "crisps", "croquete", "croquetes", "bolinho", "bolinhos", "salgadinho", "salgadinhos", "salgado", "salgados",
            "pastinha", "spread", "pasta de grao de bico", "pasta de ricota", "pasta de atum", "patinha",
        ),
        type(SNACKS, "lanche", "entrada", "wings", "bites", w = 3.0),
        type(
            DESSERTS, "dessert", "desserts", "sobremesa", "cake", "cupcake", "cheesecake", "brownie", "cookie", "cookies", "pudding", "mousse",
            "ice cream", "sorvete", "sorbet", "popsicle", "picole", "custard", "fudge", "candy", "doce", "docinho", "docinhos", "doces", "truffle",
            "trufa", "crumble", "pavlova", "meringue", "merengue", "suspiro", "donut", "doughnut", "rosquinha", "sundae", "banana split",
            "bread pudding", "rice pudding", "frosting", "brittle", "praline", "caramel", "caramelo", "tart", "tartlet", "torta doce",
            "torta de limao", "torta de morango", "bolo", "bolos", "gelatina", "geladinho", "sacole", "chocolate cake", "bolo de chocolate",
            "naked cake", "bombom", "trufas", "sonho", "carolina", "petit gateau", "palha", "nega maluca", "pudim", "creme de papaya", "biscoitinho",
            "amanteigado", "amanteigados",
        ),
        type(DESSERTS, "pie", "torta", "biscoito", "bolacha", "muffin", "crisp", "ganache", "cobertura", "icing", "sweet", "sweets", w = 3.0),
        type(
            BREAD, "bread", "pao", "paes", "loaf", "rolls", "buns", "bun", "pao caseiro", "pao de forma", "pao integral", "pao de batata",
            "pao de leite", "pao doce", "pao australiano", "pao de hamburguer", "pao de hot dog", "pao de cachorro quente", "sourdough",
            "sourdough starter", "fermento natural", "fermentacao natural", "levain", "flatbread", "pita", "pretzel", "challah", "babka", "brioche",
            "dough", "pizza dough", "massa de pizza", "massa de pastel", "massa de torta", "massa podre", "pie crust", "pie dough", "focaccia",
            "baguete", "bisnaguinha", "broa", "rosca", "scone", "scones", "crackers caseiros", "panettone", "chipa", "pao de queijo de frigideira",
            "cinnamon roll", "cinnamon rolls", "pao de canela", "croissant",
        ),
        type(BREAD, "baking", "massa", "muffin", w = 1.0),
        type(
            DRINKS, "drink", "drinks", "bebida", "bebidas", "beverage", "smoothie", "vitamina", "juice", "suco", "lemonade", "limonada", "cocktail",
            "coquetel", "mocktail", "drinque", "drinques", "punch", "ponche", "iced tea", "cha gelado", "latte", "cappuccino", "frappe",
            "frappuccino", "milkshake", "milk shake", "shake", "hot chocolate", "chocolate quente", "eggnog", "gemada", "kombucha", "infused water",
            "agua saborizada", "agua aromatizada", "spritz", "mulled wine", "vinho quente", "refresco", "soda italiana", "italian soda",
            "golden milk", "leite dourado", "iced coffee", "cafe gelado", "cold brew", "chai latte", "detox", "suco verde", "green juice", "licor",
            "liqueur",
        ),
        type(DRINKS, "tea", "cha", "coffee", "cafe", "kefir", w = 3.0),
        type(
            SAUCES, "sauce", "sauces", "molho", "molhos", "dressing", "molho de salada", "vinaigrette", "aioli", "mayonnaise", "mayo",
            "maionese caseira", "marinade", "marinada", "salsa verde", "hot sauce", "molho de pimenta", "pimenta caseira", "ketchup", "relish",
            "coulis", "calda", "syrup", "xarope", "compota", "compote", "jam", "geleia", "dry rub", "rub", "spice mix", "spice blend",
            "mistura de temperos", "tempero caseiro", "tempero baiano", "seasoning", "pasta de alho", "garlic paste", "manteiga de ervas",
            "herb butter", "compound butter", "molho branco", "molho de tomate", "tomato sauce", "molho pesto", "glaze", "condiment", "condimento",
        ),
        type(SAUCES, "maionese", "tempero", "mustard", "mostarda", w = 3.0),
    )

    private val CUISINE_INGREDIENTS = listOf(
        // Mexican
        cuisine(
            MEXICAN, "corn tortilla", "tortilla de milho", "chipotle", "tomatillo", "poblano", "masa harina", "cotija", "refried beans",
            "feijao refrito", "queso fresco", "ancho chili", "guajillo", "mexican oregano", "enchilada sauce", "taco seasoning", "tempero mexicano",
            w = 2.0,
        ),
        cuisine(MEXICAN, "tortilla", "tortilha", "tortillas", "jalapeno", "pinto beans", "tostadas", w = 1.5),
        cuisine(MEXICAN, "black beans", "cumin", "cominho", "cilantro", "avocado", "abacate", "lime", w = 0.5),
        // Italian
        cuisine(
            ITALIAN, "parmigiano", "parmigiano reggiano", "pecorino", "pancetta", "prosciutto", "guanciale", "arborio", "carnaroli",
            "lasagna noodles", "lasagna sheets", "massa de lasanha", "massa para lasanha", "gnocchi", "san marzano", "italian seasoning", "marsala",
            "pesto", "mascarpone", "passata", "sugo", "fresh mozzarella", "burrata", "pizza dough",
            w = 2.0,
        ),
        cuisine(
            ITALIAN, "parmesan", "parmesao", "spaghetti", "espaguete", "penne", "fettuccine", "linguine", "rigatoni", "fusilli", "tagliatelle",
            "talharim", "orzo", "polenta", "balsamic", "balsamico", "ricotta", "ricota", "sun dried tomatoes", "tomate seco", "mozzarella",
            "mussarela", "mucarela",
            w = 1.0,
        ),
        cuisine(ITALIAN, "basil", "manjericao", "oregano", "oregano seco", "capers", "alcaparra", "pasta", "olive oil", w = 0.3),
        // Brazilian
        cuisine(
            BRAZILIAN, "polvilho", "polvilho azedo", "polvilho doce", "carne seca", "charque", "catupiry", "azeite de dende", "dende",
            "queijo minas", "queijo coalho", "goiabada", "guarana", "cachaca", "paio", "tucupi", "jambu", "farinha de mandioca", "farinha de milho",
            "flocao", "requeijao cremoso", "linguica calabresa", "calabresa", "costelinha", "pequi", "rapadura", "leite de coco",
            "farinha de tapioca", "goma de tapioca",
            w = 2.0,
        ),
        cuisine(
            BRAZILIAN, "requeijao", "leite condensado", "doce de leite", "creme de leite", "mandioca", "aipim", "macaxeira", "feijao preto",
            "feijao carioca", "couve", "chuchu", "quiabo", "fuba", "maracuja", "pimenta biquinho", "pimenta de cheiro", "tempero baiano", "sazon",
            "cheiro verde",
            w = 1.0,
        ),
        cuisine(BRAZILIAN, "bacalhau", "coentro", w = 0.5),
        neutral("couve flor", "couve de bruxelas", "salsa", "salsinha"),
        // Portuguese
        cuisine(PORTUGUESE, "bacalhau", "salt cod", "chourico", "vinho verde", "piri piri", "peri peri", "vinho do porto", "port wine", "presunto pata negra", w = 2.0),
        // French
        cuisine(
            FRENCH, "herbes de provence", "ervas de provence", "bouquet garni", "cornichons", "comte", "gruyere", "emmental", "creme fraiche",
            "brie", "camembert", "roquefort", "cognac", "calvados", "tarragon", "estragao", "dijon", "mostarda dijon", "beurre",
            w = 1.5,
        ),
        cuisine(FRENCH, "shallot", "echalota", "chalota", "puff pastry", "massa folhada", "white wine", "vinho branco", "brandy", "thyme", "tomilho", w = 0.4),
        // Spanish
        cuisine(
            SPANISH, "manchego", "serrano ham", "jamon", "jamon serrano", "presunto serrano", "pimenton", "piquillo", "bomba rice", "paella rice",
            "arroz para paella", "sherry", "jerez", "chorizo espanhol", "spanish chorizo",
            w = 2.0,
        ),
        cuisine(SPANISH, "saffron", "acafrao", "acafrao verdadeiro", "smoked paprika", "paprica defumada", "paprika defumada", "chorizo", w = 1.0),
        // Mediterranean
        cuisine(MEDITERRANEAN, "feta", "kalamata", "kalamata olives", "phyllo", "filo", "massa filo", "orzo", "greek yogurt", "iogurte grego", "halloumi", w = 1.5),
        cuisine(
            MEDITERRANEAN, "olives", "azeitonas", "azeitona", "oregano", "oregano seco", "cucumber", "pepino", "lemon", "limao siciliano",
            "olive oil", "azeite",
            w = 0.3,
        ),
        // Middle Eastern
        cuisine(
            MIDDLE_EASTERN, "tahini", "tahine", "tahin", "sumac", "sumagre", "za atar", "zaatar", "zatar", "pomegranate molasses", "melaco de roma",
            "bulgur", "trigo para quibe", "trigo para kibe", "trigo sarraceno", "harissa", "ras el hanout", "preserved lemon", "limao em conserva",
            "labneh", "coalhada seca", "freekeh", "pimenta siria", "baharat", "dukkah", "rose water", "agua de rosas", "pistachio", "pistache",
            w = 2.0,
        ),
        cuisine(
            MIDDLE_EASTERN, "chickpeas", "grao de bico", "pita", "pao sirio", "couscous", "cuscuz marroquino", "lentils", "lentilha", "eggplant",
            "berinjela", "allspice", "pimenta da jamaica", "mint", "hortela",
            w = 0.5,
        ),
        // Indian
        cuisine(
            INDIAN, "garam masala", "paneer", "curry leaves", "folhas de curry", "fenugreek", "feno grego", "asafoetida", "kasuri methi",
            "chana dal", "urad dal", "toor dal", "masoor dal", "ghee", "tikka masala paste", "tandoori masala", "chaat masala", "amchur",
            "mustard seeds", "sementes de mostarda", "cardamom pods", "naan",
            w = 2.0,
        ),
        cuisine(
            INDIAN, "turmeric", "curcuma", "acafrao da terra", "curry powder", "curry em po", "curry", "cardamom", "cardamomo", "basmati",
            "arroz basmati", "coriander powder", "coentro em po", "cumin seeds", "cominho em graos", "tamarind", "tamarindo",
            w = 1.0,
        ),
        cuisine(
            INDIAN, "chili powder", "yogurt", "iogurte natural", "ginger garlic paste", "lentils", "lentilha", "chickpeas", "grao de bico",
            "cilantro", "coentro",
            w = 0.3,
        ),
        // Asian
        cuisine(
            ASIAN, "fish sauce", "molho de peixe", "nam pla", "oyster sauce", "molho de ostra", "mirin", "miso", "missô", "gochujang", "gochugaru",
            "kimchi", "nori", "alga nori", "wasabi", "dashi", "hondashi", "bok choy", "pak choi", "hoisin", "lemongrass", "capim limao",
            "capim santo", "galangal", "thai basil", "kaffir lime", "lime leaves", "folhas de limao kaffir", "rice noodles", "macarrao de arroz",
            "bifum", "udon", "soba", "ramen noodles", "macarrao para yakisoba", "five spice", "cinco especiarias", "curry paste", "pasta de curry",
            "sushi rice", "arroz japones", "arroz para sushi", "sake", "shiitake", "shimeji", "kombu", "tofu", "panko", "sriracha", "doubanjiang",
            "shaoxing", "rice vinegar", "vinagre de arroz", "sesame oil", "oleo de gergelim", "toasted sesame oil", "furikake", "katsuobushi",
            "edamame",
            w = 2.0,
        ),
        cuisine(
            ASIAN, "soy sauce", "shoyu", "molho shoyu", "tamari", "star anise", "anis estrelado", "bean sprouts", "broto de feijao", "moyashi",
            "sweet chili sauce", "molho agridoce", "jasmine rice", "arroz jasmim", "coconut milk", "leite de coco", "tamarind",
            w = 1.5,
        ),
        cuisine(ASIAN, "ginger", "gengibre", "sesame seeds", "gergelim", "scallions", "cebolinha", "rice", "cashews", "castanha de caju", "lime", w = 0.3),
        // Latin American
        cuisine(
            LATIN_AMERICAN, "aji amarillo", "aji panca", "rocoto", "chimichurri", "dulce de leche", "masarepa", "harina pan", "arepa flour",
            "plantain", "platano", "yuca", "jerk seasoning", "scotch bonnet", "sofrito", "achiote", "annatto", "pisco", "chicha", "choclo",
            "queso blanco", "mate", "erva mate",
            w = 2.0,
        ),
        cuisine(LATIN_AMERICAN, "aji", "quinoa", w = 0.5),
        // American
        cuisine(
            AMERICAN, "buttermilk", "bbq sauce", "barbecue sauce", "molho barbecue", "ranch", "graham crackers", "marshmallow", "marshmallows",
            "cajun seasoning", "old bay", "american cheese", "queijo cheddar americano", "corn syrup", "xarope de milho", "hamburger buns",
            "pao de hamburguer", "hot dog buns", "pecans", "noz peca", "pecan", "cheddar", "maple syrup", "xarope de bordo", "cornmeal", "grits",
            "peanut butter", "pasta de amendoim", "chocolate chips", "gotas de chocolate", "pickles", "relish",
            w = 1.0,
        ),
        cuisine(AMERICAN, "bacon", "ketchup", "mustard", "brown sugar", "acucar mascavo", w = 0.3),
    )

    private val TYPE_INGREDIENTS = listOf(
        type(
            DESSERTS, "condensed milk", "leite condensado", "powdered sugar", "icing sugar", "confectioners sugar", "acucar de confeiteiro",
            "acucar impalpavel", "sprinkles", "granulado", "chocolate granulado", "confeitos", "whipped cream", "chantilly", "creme chantilly",
            "gelatina incolor", "unflavored gelatin", "caramel", "caramelo", "doce de leite", "dulce de leche", "chocolate meio amargo",
            "dark chocolate", "chocolate ao leite", "milk chocolate", "white chocolate", "chocolate branco", "cocoa powder", "cacau em po",
            "chocolate em po", "nescau", "ovomaltine", "cream cheese frosting", "vanilla extract", "extrato de baunilha", "essencia de baunilha",
            "biscoito maisena", "biscoito champanhe", "ladyfingers", "graham crackers",
            w = 1.5,
        ),
        type(
            DESSERTS, "sugar", "acucar", "acucar refinado", "acucar cristal", "chocolate", "cacau", "cocoa", "baking powder", "fermento em po",
            "fermento quimico", "vanilla", "baunilha", "gelatin", "gelatina", "brown sugar", "acucar mascavo", "honey", "mel",
            w = 0.6,
        ),
        type(
            BREAD, "yeast", "dry yeast", "instant yeast", "active dry yeast", "fresh yeast", "fermento biologico", "fermento biologico seco",
            "fermento biologico fresco", "fermento seco", "bread flour", "farinha para pao", "farinha de trigo para pao", "levain",
            "sourdough starter", "fermento natural",
            w = 2.0,
        ),
        type(BREAD, "flour", "farinha de trigo", "all purpose flour", "whole wheat flour", "farinha integral", w = 0.6),
        type(BREAKFAST, "rolled oats", "aveia em flocos", "granola", "chia seeds", "chia", "oats", "aveia", w = 1.0),
        type(
            MAINS, "chicken breast", "chicken thighs", "peito de frango", "file de frango", "sobrecoxa", "coxa", "frango", "chicken", "ground beef",
            "carne moida", "beef", "carne", "patinho", "acem", "alcatra", "musculo", "fraldinha", "costela", "pork", "pork loin", "lombo", "pernil",
            "bisteca", "porco", "lamb", "cordeiro", "salmon", "salmao", "tilapia", "cod", "fish fillet", "file de peixe", "peixe", "shrimp",
            "camarao", "camaroes", "prawns", "sausage", "linguica", "turkey", "peru", "duck", "pato", "tofu", "tempeh", "seitan", "lentils",
            "lentilha", "steak", "bife",
            w = 1.5,
        ),
        type(
            MAINS, "spaghetti", "espaguete", "penne", "fettuccine", "linguine", "rigatoni", "pasta", "macarrao", "noodles", "lasagna noodles",
            "massa de lasanha",
            w = 1.0,
        ),
        type(
            SOUPS, "stock", "broth", "caldo de legumes", "caldo de galinha", "caldo de carne", "chicken stock", "vegetable stock", "chicken broth",
            "vegetable broth", "beef stock",
            w = 0.7,
        ),
        type(
            SALADS, "lettuce", "alface", "mixed greens", "salad greens", "mix de folhas", "folhas verdes", "romaine", "alface romana", "arugula",
            "rucula", "rocket", "agriao", "watercress", "spinach leaves", "baby spinach",
            w = 1.0,
        ),
        type(
            DRINKS, "ice", "ice cubes", "gelo", "cubos de gelo", "club soda", "sparkling water", "agua com gas", "soda water", "tonic water",
            "agua tonica", "vodka", "gin", "rum", "tequila", "cachaca", "whisky", "whiskey", "champagne", "espumante", "prosecco",
            w = 1.5,
        ),
    )

    private val STEP_WORDS = listOf(
        type(
            BREAD, "knead", "kneading", "sove", "sovar", "sovando", "let rise", "let it rise", "deixe crescer", "deixe descansar ate dobrar",
            "until doubled", "dobrar de volume", "dobre de tamanho", "proof", "second rise", "punch down", "shape into a loaf", "modele os paes",
            "boleie", "bolear",
            w = 1.5,
        ),
        type(
            DESSERTS, "frost", "frosting", "decorate", "decore", "confeite", "sprinkle with powdered sugar", "polvilhe acucar", "unmold",
            "desenforme", "caramelize the sugar", "faca uma calda", "calda de caramelo", "cobertura",
            w = 1.0,
        ),
        type(
            DRINKS, "blend until smooth", "bata no liquidificador", "bata tudo no liquidificador", "coqueteleira", "cocktail shaker",
            "strain into a glass", "coe para um copo", "sirva com gelo", "serve over ice", "serve gelado",
            w = 1.0,
        ),
        type(SALADS, "toss the salad", "misture as folhas", "dress the salad", "tempere a salada", w = 1.0),
        type(SIDES, "serve as a side", "sirva como acompanhamento", "serve alongside", "serve with the main", w = 2.0),
        type(SOUPS, "ladle", "sirva em cumbucas", "sirva quente em", "bata com mixer", "immersion blender", "mixer de mao", w = 0.7),
        type(SAUCES, "store in a jar", "guarde em um pote", "transfer to a jar", "keeps in the fridge", "dura na geladeira", w = 1.0),
    )
}
