# Recipe JSON for Forkbook

Forkbook reads recipes written as [schema.org `Recipe`](https://schema.org/Recipe) JSON, the same data most recipe websites carry. Use it to bring in many recipes at once: from another app, a script, a spreadsheet, or an AI chat's answer to Forkbook's AI template (Add › Use an AI chat).

To share recipes between two phones with Forkbook, use Share… instead. It writes a Forkbook file (`.forkbook-recipes`) that keeps everything, nutrition matches included.

## Ways in

- **A file:** Add › Open a file (also at the top of Imports), or "Open with" Forkbook. A `.json` or `.txt` file, up to 24 MB.
- **A zip:** the same, with a plain `.zip` holding one or more `.json` files and their pictures. Use one when the pictures make the JSON too big.
- **Text:** Paste text, or share text to Forkbook. One recipe goes to review; two or more open the checklist, as a file does.

Every file opens a checklist with one row per recipe. Tick the ones you want and tap Add. Most go straight to your Library. A row marked **Needs a look** goes to Imports for review first when:

- it isn't a whole recipe: no `name`, no ingredients or no steps
- it doesn't say how many servings it makes (`recipeYield`)
- an ingredient line has no amount ("flour"). "Salt, to taste", "a pinch of nutmeg" and "parsley (optional)" are fine as they are
- it looks like a recipe already in your Library (it starts unticked)
- its picture can't be read

After Add, the message that follows has Undo, which takes everything that tap added out again.

## A recipe

```json
{
  "@context": "https://schema.org",
  "@type": "Recipe",
  "name": "Margherita pizza",
  "description": "A thin, crisp base.",
  "recipeYield": "2 servings",
  "prepTime": "PT20M",
  "cookTime": "PT10M",
  "totalTime": "PT2H",
  "recipeCuisine": "Italian",
  "recipeCategory": "Main course",
  "keywords": "pizza, weekend",
  "url": "https://example.com/margherita",
  "image": "pizza.jpg",
  "recipeIngredient": [
    { "@type": "HowToSection", "name": "Dough", "itemListElement": ["300 g flour", "190 ml warm water", "1 tsp salt"] },
    { "@type": "HowToSection", "name": "Topping", "itemListElement": ["200 g mozzarella", "100 g passata", "Basil leaves (optional)"] }
  ],
  "recipeInstructions": [
    { "@type": "HowToSection", "name": "Dough", "itemListElement": [
      { "@type": "HowToStep", "text": "Mix the flour, water and salt, and knead for 10 minutes." },
      { "@type": "HowToStep", "text": "Leave to rise for 1 hour." }
    ] },
    { "@type": "HowToStep", "text": "Stretch, top and bake at 250 °C for 10 minutes." }
  ]
}
```

Several recipes go in a list, `[ {…}, {…} ]`, or in a `@graph`. Words around the JSON and Markdown code fences are skipped, so an AI chat's answer can be pasted as it is.

### Fields

| Field | What Forkbook does with it |
|---|---|
| `name` | The title. Needed. |
| `recipeIngredient` | One string per line, as written, with its amount and unit. Lines can be grouped: a `HowToSection` with a `name` and its lines in `itemListElement`, as above. Needed. |
| `recipeInstructions` | Strings, `HowToStep` objects with `text`, or `HowToSection`s of them. Needed. |
| `recipeYield` | Servings, from a number or text like "4 servings". Without it, the recipe goes to review. |
| `prepTime`, `cookTime`, `totalTime` | ISO 8601 durations, like `PT1H30M`. |
| `description`, `recipeCuisine`, `keywords`, `recipeCategory` | Kept. `keywords` become tags, `recipeCategory` a course, which helps the Library's groups. |
| `url` | The source link, shown on the recipe. Only `https://` and `http://` links are kept. |
| `image` | The picture. See below. |
| `author`, `publisher` | The source's author and site name. |
| `nutrition` | Ignored. Forkbook calculates nutrition from food databases, never from a file. |
| `forkbookTemplate` | Set by the AI template. A recipe with it is labeled AI-converted. |

Units and amounts are never converted: the recipe keeps its own words.

### Pictures

`image` can be:

- **a link**, `"https://example.com/pizza.jpg"`, fetched when the recipe is added while online and skipped offline
- **the picture itself**, as a data URI (`"data:image/jpeg;base64,/9j/4AAQ…"`) or plain base64
- **a file's name** in the same zip: `"pizza.jpg"` or `"images/pizza.jpg"`. Forkbook looks for that path, then for it beside the JSON file, then for the only file in the zip with that name.

Pictures must be JPEG, PNG or WebP (Forkbook checks the bytes, not the name), up to 15 MB each. Each one is decoded and saved again, upright and with no location or camera data. A picture that can't be read sends its recipe to review, where you can add one.

## A zip

```
my-recipes.zip
├── recipes.json        a list of recipes, or one file per recipe
├── pizza.jpg
└── images/
    └── soup.png
```

Up to 5,000 files and 500 recipes in one zip. Other files are ignored.
