"""The 20 hand-checked recipes behind Phase 2's acceptance test (planning/ROADMAP.md, Phase 2).

Each line names the USDA food a person would pick and its weight, worked out by hand from that food's USDA
portions (shown in the comment). check_fixture_recipes.py turns this into the expected kcal per serving using
only the raw USDA CSV files, with no code shared with the app or build_fooddb.py. The app must land within ±5 %.
"""

# (line as written, fdcId, grams)  — grams from the portion in the comment
RECIPES = [
    ("Buttermilk-free pancakes", 4, [
        ("1 1/2 cups all-purpose flour", 168894, 1.5 * 125),        # cup = 125 g
        ("3 1/2 tsp baking powder", 172803, 3.5 * 4.6),            # tsp = 4.6 g
        ("1 tbsp sugar", 169655, 200 / 16),                         # cup = 200 g
        ("1/4 tsp salt", 173468, 0.25 * 6),                         # tsp = 6 g
        ("1 1/4 cups whole milk", 171265, 1.25 * 244),              # cup = 244 g
        ("1 large egg", 171287, 50),                                # large = 50 g
        ("3 tbsp butter, melted", 173410, 3 * 14.2),                # tbsp = 14.2 g
    ]),
    ("Chicken and broccoli stir-fry", 4, [
        ("1 lb boneless skinless chicken breasts", 171077, 453.59),
        ("2 tbsp soy sauce", 174277, 2 * 16),                       # tbsp = 16 g
        ("1 tbsp sesame oil", 171016, 13.6),                        # tablespoon = 13.6 g
        ("2 cups broccoli florets", 170379, 2 * 91),                # cup chopped = 91 g
        ("1 red bell pepper, sliced", 170108, 119),                 # medium = 119 g
        ("3 cloves garlic, minced", 169230, 9),                     # clove = 3 g
        ("1 tbsp grated fresh ginger", 169231, 3 * 2),              # tsp = 2 g
        ("2 cups cooked rice", 168878, 2 * 158),                    # cup = 158 g
    ]),
    ("Spaghetti bolognese", 6, [
        ("1 lb ground beef", 174036, 453.59),
        ("1 onion, diced", 170000, 110),                            # medium = 110 g
        ("2 carrots, diced", 170393, 2 * 61),                       # medium = 61 g
        ("2 stalks celery, diced", 169988, 2 * 40),                 # stalk, medium = 40 g
        ("3 cloves garlic, minced", 169230, 9),
        ("1 (28 oz) can crushed tomatoes", 170501, 28 * 28.3495),
        ("2 tbsp tomato paste", 170459, 2 * 16),                    # tbsp = 16 g
        ("2 tbsp olive oil", 171413, 2 * 13.5),                     # tablespoon = 13.5 g
        ("1 lb spaghetti", 169736, 453.59),
        ("salt, to taste", None, 0),
    ]),
    ("Guacamole", 4, [
        ("3 avocados", 171705, 3 * 201),                            # avocado = 201 g
        ("juice of 1 lime", 168156, 44),                            # lime yields = 44 g
        ("1/2 red onion, finely diced", 790577, 0.5 * 197),         # onion, edible = 197 g
        ("1 jalapeño, seeded and minced", 168576, 14),              # pepper = 14 g
        ("1/4 cup chopped fresh cilantro", 169997, 4),              # 1/4 cup = 4 g
        ("1/2 tsp salt", 173468, 3),
        ("1 medium tomato, diced", 170457, 123),                    # medium whole = 123 g
    ]),
    ("Banana bread", 10, [
        ("3 ripe bananas, mashed", 173944, 3 * 118),                # medium = 118 g
        ("1/3 cup butter, melted", 173410, 227 / 3),                # cup = 227 g
        ("3/4 cup sugar", 169655, 0.75 * 200),
        ("1 large egg, beaten", 171287, 50),
        ("1 tsp vanilla extract", 173471, 4.2),                     # tsp = 4.2 g
        ("1 tsp baking soda", 175040, 4.6),
        ("pinch of salt", None, 0),
        ("1 1/2 cups all-purpose flour", 168894, 1.5 * 125),
    ]),
    ("Overnight oats", 1, [
        ("1/2 cup rolled oats", 173904, 0.5 * 81),                  # cup = 81 g
        ("1/2 cup whole milk", 171265, 0.5 * 244),
        ("1/4 cup plain Greek yogurt", 2705422, 0.25 * 245),        # cup = 245 g
        ("1 tbsp chia seeds", 2707590, 168 / 16),                   # cup = 168 g
        ("1 tbsp honey", 169640, 21),                               # tbsp = 21 g
        ("1/2 cup blueberries", 171711, 0.5 * 148),                 # cup = 148 g
    ]),
    ("Black bean soup", 4, [
        ("2 tbsp olive oil", 171413, 27),
        ("1 onion, chopped", 170000, 110),
        ("3 cloves garlic, minced", 169230, 9),
        ("2 (15 oz) cans black beans", 175188, 2 * 15 * 28.3495),
        ("3 cups chicken broth", 172884, 3 * 240),                  # cup = 240 g
        ("1 tsp ground cumin", 170923, 2.1),                        # tsp = 2.1 g
        ("1/4 cup sour cream", 171257, 0.25 * 230),                 # cup = 230 g
    ]),
    ("Cheese omelette", 1, [
        ("3 large eggs", 171287, 150),
        ("1 tbsp butter", 173410, 14.2),
        ("1/4 cup shredded cheddar cheese", 173414, 0.25 * 113),    # cup, shredded = 113 g
        ("2 tbsp whole milk", 171265, 2 * 15),                      # tbsp = 15 g
        ("salt and pepper", None, 0),
    ]),
    ("Greek salad", 4, [
        ("1 cucumber, sliced", 168409, 301),                        # cucumber (8-1/4") = 301 g
        ("2 medium tomatoes, cut into wedges", 170457, 2 * 123),
        ("1/2 red onion, thinly sliced", 790577, 0.5 * 197),
        ("4 oz feta cheese", 173420, 4 * 28.3495),
        ("1/2 cup kalamata olives", 169094, 8 * 8.4),               # tbsp = 8.4 g
        ("3 tbsp olive oil", 171413, 3 * 13.5),
        ("1 tbsp red wine vinegar", 172240, 14.9),                  # tbsp = 14.9 g
    ]),
    ("Chocolate chip cookies", 24, [
        ("2 1/4 cups all-purpose flour", 168894, 2.25 * 125),
        ("1 tsp baking soda", 175040, 4.6),
        ("1 tsp salt", 173468, 6),
        ("1 cup unsalted butter, softened", 173430, 227),
        ("3/4 cup sugar", 169655, 150),
        ("3/4 cup packed brown sugar", 168833, 0.75 * 220),         # cup packed = 220 g
        ("2 large eggs", 171287, 100),
        ("2 tsp vanilla extract", 173471, 8.4),
        ("2 cups semisweet chocolate chips", 167976, 2 * 168),      # cup chips = 168 g
    ]),
    ("Roast chicken thighs and potatoes", 4, [
        ("2 lb boneless skinless chicken thighs", 173627, 2 * 453.59),
        ("1 1/2 lb baby potatoes", 170026, 1.5 * 453.59),
        ("2 tbsp olive oil", 171413, 27),
        ("1 tsp smoked paprika", 171329, 2.3),                      # tsp = 2.3 g
        ("1 tsp garlic powder", 171325, 3.1),                       # tsp = 3.1 g
        ("salt and pepper, to taste", None, 0),
    ]),
    ("Hummus", 8, [
        ("1 (15 oz) can chickpeas, drained and rinsed", 173800, 253),  # can drained = 253 g
        ("1/4 cup tahini", 170189, 4 * 15),                         # tbsp = 15 g
        ("3 tbsp lemon juice", 167747, 3 * 244 / 16),               # cup = 244 g
        ("2 tbsp olive oil", 171413, 27),
        ("1 clove garlic", 169230, 3),
        ("1/2 tsp ground cumin", 170923, 1.05),
        ("3 tbsp water", 173647, 3 * 14.8),
    ]),
    ("Honey soy salmon with rice", 2, [
        ("2 salmon fillets (6 oz each)", 175167, 2 * 6 * 28.3495),
        ("1 cup long-grain white rice", 168877, 185),               # cup = 185 g
        ("1 tbsp soy sauce", 174277, 16),
        ("1 tbsp honey", 169640, 21),
        ("1 cup frozen peas", 170016, 134),                         # cup = 134 g
    ]),
    ("Strawberry banana smoothie", 2, [
        ("2 ripe bananas", 173944, 2 * 118),
        ("1 cup strawberries", 167762, 144),                        # cup, whole = 144 g
        ("1 cup whole milk", 171265, 244),
        ("1/2 cup plain Greek yogurt", 2705422, 0.5 * 245),
        ("1 tbsp peanut butter", 174266, 16),                       # 2 tbsp = 32 g
    ]),
    ("Stovetop mac and cheese", 6, [
        ("8 oz elbow macaroni", 169736, 8 * 28.3495),
        ("3 tbsp butter", 173410, 3 * 14.2),
        ("3 tbsp all-purpose flour", 168894, 3 * 125 / 16),
        ("2 cups whole milk", 171265, 2 * 244),
        ("2 cups shredded cheddar cheese", 173414, 2 * 113),
        ("1/2 tsp salt", 173468, 3),
    ]),
    ("Lentil soup", 6, [
        ("1 cup dried lentils, rinsed", 172420, 192),               # cup = 192 g
        ("1 onion, chopped", 170000, 110),
        ("2 carrots, chopped", 170393, 122),
        ("2 stalks celery, chopped", 169988, 80),
        ("1 (14.5 oz) can diced tomatoes", 170051, 14.5 * 28.3495),
        ("6 cups vegetable broth", 171583, 6 * 221),                # cup = 221 g
        ("2 tbsp olive oil", 171413, 27),
        ("1 tsp ground cumin", 170923, 2.1),
    ]),
    ("Shrimp tacos", 4, [
        ("1 lb shrimp, peeled and deveined", 175179, 453.59),
        ("8 corn tortillas", 175036, 8 * 24),                       # tortilla = 24 g
        ("2 cups shredded cabbage", 169975, 2 * 70),                # cup, shredded = 70 g
        ("1/4 cup mayonnaise", 171009, 0.25 * 220),                 # cup = 220 g
        ("1 avocado, sliced", 171705, 201),
        ("1 tbsp olive oil", 171413, 13.5),
        ("1 tsp chili powder", 171319, 2.7),                        # tsp = 2.7 g
        ("1 lime, cut into wedges", 168155, 67),                    # fruit (2" dia) = 67 g
    ]),
    ("Caprese pasta", 4, [
        ("12 oz penne", 169736, 12 * 28.3495),
        ("2 tbsp olive oil", 171413, 27),
        ("2 cups cherry tomatoes, halved", 170457, 2 * 149),        # cup cherry tomatoes = 149 g
        ("8 oz fresh mozzarella, cubed", 170845, 8 * 28.3495),
        ("1/2 cup fresh basil leaves", 172232, 2 * 6),              # 1/4 cup leaves = 6 g
        ("2 cloves garlic, minced", 169230, 6),
        ("1/4 cup grated parmesan", 171247, 25),                    # cup = 100 g
    ]),
    ("Beef and bean chili", 6, [
        ("1 1/2 lb ground beef", 174036, 1.5 * 453.59),
        ("1 onion, diced", 170000, 110),
        ("1 green bell pepper, diced", 170427, 119),                # medium = 119 g
        ("2 (15 oz) cans kidney beans, drained", 174285, 2 * 266),  # can drained solids = 266 g
        ("1 (28 oz) can crushed tomatoes", 170501, 28 * 28.3495),
        ("2 tbsp chili powder", 171319, 2 * 8),                     # tbsp = 8 g
        ("1 tsp ground cumin", 170923, 2.1),
        ("1 cup beef broth", 171538, 240),                          # cup = 240 g
    ]),
    ("Maple walnut granola", 8, [
        ("3 cups rolled oats", 173904, 3 * 81),
        ("1 cup chopped walnuts", 170187, 117),                     # cup, chopped = 117 g
        ("1/3 cup maple syrup", 169661, 315 / 3),                   # cup = 315 g
        ("1/4 cup coconut oil, melted", 171412, 0.25 * 218),        # cup = 218 g
        ("1/2 tsp ground cinnamon", 171320, 1.3),                   # tsp = 2.6 g
        ("1/2 cup raisins", 168165, 0.5 * 145),                     # cup (not packed) = 145 g
        ("pinch of salt", None, 0),
    ]),
]
