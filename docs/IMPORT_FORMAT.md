# Recipe JSON for Forkbook

Forkbook reads recipes written as JSON, to bring in many at once: from another app, a script, a spreadsheet, or an AI chat's answer to Forkbook's AI template (Add › Use an AI chat). It reads two shapes:

- **Forkbook's own**, below. It's what the AI template asks for, with plain field names and the ingredients and steps in sections.
- **[schema.org `Recipe`](https://schema.org/Recipe)**, the data most recipe websites carry.

To share recipes between two phones with Forkbook, use Share… instead. It writes a Forkbook file (`.forkbook-recipes`) that keeps everything, nutrition matches included. A Forkbook file from before 1.0's recipe format isn't read.

## Ways in

- **A file:** Add › Open a file (also at the top of Imports), or "Open with" Forkbook. A `.json` or `.txt` file, up to 24 MB.
- **A zip:** the same, with a plain `.zip` holding one or more `.json` files and their pictures. Use one when the pictures make the JSON too big, or when an AI chat takes the pictures out of a PDF.
- **Text:** Paste text, or share text to Forkbook. One recipe goes to review; two or more open the checklist, as a file does.

Every file opens a checklist with one row per recipe. Tick the ones you want and tap Add. Most go straight to your Library. A row marked **Needs a look** goes to Imports for review first when:

- it isn't a whole recipe: no name, no ingredients or no steps
- it doesn't say how many servings it makes
- an ingredient line has no amount ("flour"). "Salt, to taste", "a pinch of nutmeg" and "parsley (optional)" are fine as they are
- an ingredient line came without its parts and Forkbook's rules can't tell them apart with confidence ("2 x", "For the sauce:")
- part of its JSON doesn't follow the format (see [What doesn't follow the format](#what-doesnt-follow-the-format))
- it looks like a recipe already in your Library (it starts unticked)
- its picture can't be read

After Add, the message that follows has Undo, which takes everything that tap added out again. Pictures given as links are downloaded afterwards; see [Pictures](#pictures).

## Forkbook's shape

Version 2 of the format (Forkbook 1.0). Each ingredient is its line as written, with its parts beside it: the amount, the unit, what it is, how it's prepared, a note, what can be used instead, the aisle, and what to buy when that isn't the ingredient itself. The line is what the recipe page shows; the parts are what scaling and the shopping list work with.

```json
{
  "format": "forkbook-recipes",
  "version": 2,
  "ai_converted": true,
  "recipes": [
    {
      "name": "Lemon chicken with herb yogurt",
      "description": "Roast chicken thighs with lemon and garlic, and a cool yogurt sauce.",
      "servings": 4,
      "prep_minutes": 15,
      "cook_minutes": 35,
      "total_minutes": 50,
      "unit_system": "us",
      "cuisine": "Mediterranean",
      "course": "Mains",
      "tags": ["chicken", "weeknight"],
      "source": { "name": "Example Kitchen", "url": "https://example.com/lemon-chicken", "author": "A. Cook" },
      "image": "https://example.com/photos/lemon-chicken.jpg",
      "video": "https://www.youtube.com/watch?v=aBcDeFgHiJk",
      "notes": "The yogurt sauce keeps for two days in the fridge.",
      "ingredient_sections": [
        {
          "title": null,
          "items": [
            { "text": "2 lb boneless chicken thighs", "quantity": 2, "unit": "lb", "name": "boneless chicken thigh", "aisle": "meat_fish" },
            { "text": "3–4 cloves garlic, smashed then peeled", "quantity": { "min": 3, "max": 4 }, "unit": "clove", "name": "garlic", "preparation": "smashed then peeled", "aisle": "produce" },
            { "text": "2 Tbsp EVOO", "quantity": 2, "unit": "tbsp", "name": "extra virgin olive oil", "aisle": "pantry" },
            { "text": "Zest of 1 lemon", "quantity": 1, "name": "lemon zest", "aisle": "produce", "buy": { "name": "lemon", "quantity": 1 } },
            { "text": "Salt and pepper, to taste", "name": "salt and pepper", "to_taste": true, "aisle": "spices" }
          ]
        },
        {
          "title": "For the herb yogurt",
          "items": [
            { "text": "1 cup Greek yogurt (or sour cream)", "quantity": 1, "unit": "cup", "name": "greek yogurt", "alternatives": ["sour cream"], "aisle": "dairy_eggs" },
            { "text": "2 Tbsp fresh lemon juice", "quantity": 2, "unit": "tbsp", "name": "lemon juice", "preparation": "fresh", "aisle": "produce", "buy": { "name": "lemon", "quantity": 1, "estimate": true } },
            { "text": "1 small bunch dill, chopped (optional)", "quantity": 1, "unit": "bunch", "name": "dill", "preparation": "chopped", "optional": true, "aisle": "produce" },
            { "text": "1 tsp honey (I like a mild clover honey)", "quantity": 1, "unit": "tsp", "name": "honey", "note": "I like a mild clover honey", "aisle": "pantry" }
          ]
        }
      ],
      "step_sections": [
        {
          "title": null,
          "items": [
            { "text": "Heat the oven to 425 °F. Toss the chicken with the garlic, olive oil, lemon zest, salt and pepper." },
            { "text": "Roast until golden and cooked through.", "timer_minutes": 35 }
          ]
        },
        {
          "title": "For the herb yogurt",
          "items": [
            { "text": "Stir the yogurt, lemon juice, dill and honey together, and season to taste." }
          ]
        }
      ]
    }
  ]
}
```

### The file

| Field | What it is |
|---|---|
| `format` | `"forkbook-recipes"`. |
| `version` | `2`. A file without it, or with `1` (what Forkbook's AI template asked for before 1.0), isn't read: Forkbook says it was made with an older template and offers to copy the new one. A higher number asks for a Forkbook update. |
| `ai_converted` | `true` when an AI chat wrote the file, as the AI template asks. Those recipes are labeled AI-converted and show `AI·review` until checked. Leave it out for your own data. It can also be set on one recipe. |
| `recipes` | The list of recipes. |

A list of recipes with no envelope around it, or a single recipe, reads too, when it uses this version's fields (`ingredient_sections`) or says `"version": 2` on each recipe.

### A recipe

| Field | What Forkbook does with it |
|---|---|
| `name` | The title. Needed. |
| `ingredient_sections` | A list of sections, `{"title": "For the sauce", "items": [...]}`, with `"title": null` for a recipe without parts. Each item is an ingredient (below). Needed. |
| `step_sections` | A list of sections in the same way. Each item is `{"text": "Simmer until thick.", "timer_minutes": 20}`. `timer_minutes` (it can have a fraction) adds a timer to a step whose words don't name a time; a time in the words is found anyway. Needed. |
| `servings` | How many servings it makes, as a number. Without it the recipe goes to review, unless `yield` says servings. |
| `yield` | What it makes when that isn't servings: `{"amount": 24, "label": "cookies"}`, or words ("24 cookies"). |
| `prep_minutes`, `cook_minutes`, `total_minutes` | Whole minutes. |
| `unit_system` | `"us"` or `"metric"`: how the recipe writes its amounts. |
| `cuisine` | Free text. One of the Library's cuisines (Brazilian, Portuguese, Italian, French, Spanish, Mediterranean, Middle Eastern, Indian, Asian, Mexican, Latin American, American) places it in that group. |
| `course` | One of the Library's types (Breakfast, Mains, Soups, Salads, Sides, Snacks & dips, Desserts, Bread & baking, Drinks, Sauces), kept as a course. Several, as a list or with commas, are kept too. |
| `tags` | A list of short words, or words with commas. |
| `source` | Where it's from: `{"name": "…", "url": "…", "author": "…"}`. `source_name`, `source_url` and `author` at the top read too. Only `https://` and `http://` links are kept. |
| `notes` | The recipe's own tips, kept as their lines. |
| `image`, `image_file`, `image_pdf_page` | The picture. See below. |
| `video` | The recipe's own video. See [Videos](#videos). |

### An ingredient

| Field | Type | Example | What it is |
|---|---|---|---|
| `text` | string | `"3–4 cloves garlic, smashed then peeled"` | The line exactly as the recipe writes it, shown as written and never converted. Needed. |
| `quantity` | number, or `{"min", "max"}` | `{"min": 3, "max": 4}` | The amount. Fractions as decimals (1.5 for 1½). None for "salt, to taste". |
| `unit` | a word from the list below | `"clove"` | None for a count ("2 eggs"). |
| `name` | string | `"garlic"` | What it is, in the recipe's language: lowercase, singular, with no brand, preparation or abbreviation ("extra virgin olive oil", never "EVOO"). |
| `preparation` | string | `"smashed then peeled"` | How it's cut or prepared. |
| `note` | string | `"I like Lundberg jasmine rice"` | Any other remark on the line. |
| `optional` | boolean | `true` | The recipe says it's optional. |
| `to_taste` | boolean | `true` | "To taste": no amount, and it never scales. |
| `alternatives` | list of strings | `["Greek yogurt"]` | What can be used instead. |
| `aisle` | a word from the list below | `"produce"` | Where a shop keeps it. |
| `buy` | `{"name", "quantity", "unit", "estimate"}` | `{"name": "lemon", "quantity": 2, "estimate": true}` | Only when what you buy isn't the ingredient itself: a lemon for lemon juice or zest. `estimate` when the quantity was worked out, not stated. |

Units: `tsp`, `tbsp`, `cup`, `fl_oz`, `pint`, `quart`, `gallon`, `ml`, `cl`, `dl`, `l`, `mg`, `g`, `kg`, `oz`, `lb`, `clove`, `piece`, `slice`, `can`, `jar`, `package`, `bottle`, `bunch`, `sprig`, `stalk`, `leaf`, `head`, `stick`, `fillet`, `strip`, `cube`, `sheet`, `handful`, `pinch`, `dash`, `drop`. A unit written out of habit ("tablespoons", "Tbsp.") is read as its word.

Aisles: `produce` (fruit and vegetables), `meat_fish`, `dairy_eggs`, `bakery`, `pantry` (dry and canned food), `spices`, `frozen`, `drinks`, `household` (anything that isn't food), `other`.

Only `text` is needed. A part that's left out is read from the line by Forkbook's own rules, in English and Portuguese, with no AI: "2 colheres (sopa) de azeite" is 2 tbsp of azeite, "3 tbsp lemon juice" buys about 1½ lemons. A plain string in place of an ingredient object is read the same way.

### What doesn't follow the format

Nothing is dropped. A unit or aisle that isn't on the lists, an amount that isn't a number (or a range whose `min` is above its `max`), `buy` without a name, an ingredient without `text` (its line is put together from its parts), or an item that can't be read: the line is kept, the part that failed is left to the rules, and the recipe goes to review, which lists each one with its line.

Numbers can be written as strings ("4"), and a time as an ISO 8601 duration ("PT1H30M"). Fields Forkbook doesn't know are skipped, and nutrition is never read: Forkbook calculates it from food databases.

## schema.org Recipe JSON

```json
{
  "@context": "https://schema.org",
  "@type": "Recipe",
  "name": "Margherita pizza",
  "recipeYield": "2 servings",
  "prepTime": "PT20M",
  "recipeCuisine": "Italian",
  "recipeCategory": "Main course",
  "keywords": "pizza, weekend",
  "url": "https://example.com/margherita",
  "image": "pizza.jpg",
  "recipeIngredient": [
    { "@type": "HowToSection", "name": "Dough", "itemListElement": ["300 g flour", "190 ml warm water", "1 tsp salt"] },
    { "@type": "HowToSection", "name": "Topping", "itemListElement": ["200 g mozzarella", "100 g passata"] }
  ],
  "recipeInstructions": [
    { "@type": "HowToSection", "name": "Dough", "itemListElement": [
      { "@type": "HowToStep", "text": "Mix the flour, water and salt, and knead for 10 minutes." }
    ] },
    { "@type": "HowToStep", "text": "Stretch, top and bake at 250 °C for 10 minutes." }
  ]
}
```

Several recipes go in a list, `[ {…}, {…} ]`, or in a `@graph`. Words around the JSON and Markdown code fences are skipped in both shapes, so an AI chat's answer can be pasted as it is.

| Field | What Forkbook does with it |
|---|---|
| `name` | The title. Needed. |
| `recipeIngredient` | One string per line, as written, or `HowToSection`s with a `name` and their lines in `itemListElement`. Each line's parts are read from it by Forkbook's rules. Needed. |
| `recipeInstructions` | Strings, `HowToStep` objects with `text`, or `HowToSection`s of them. Needed. |
| `recipeYield` | Servings, from a number or text like "4 servings". |
| `prepTime`, `cookTime`, `totalTime` | ISO 8601 durations. |
| `description`, `recipeCuisine`, `keywords`, `recipeCategory` | Kept. `keywords` become tags, `recipeCategory` a course. |
| `url` | The source link. Only `https://` and `http://` links are kept. |
| `image` | The picture. See below. |
| `video` | The recipe's own video: a link, a `VideoObject` with `embedUrl`, `contentUrl` or `url`, or a list of them. See [Videos](#videos). |
| `author`, `publisher` | The source's author and site name. |
| `nutrition` | Ignored. |
| `forkbookTemplate` | Set by Forkbook's first AI template. A recipe with it is labeled AI-converted. |

## Pictures

In Forkbook's shape, the first of these that gives a picture is used:

1. **`image_file`**: a file's name in the same zip, `"pizza.jpg"` or `"photos/pizza.jpg"`. Forkbook looks for that path, then for it beside the JSON file, then for the only file in the zip with that name.
2. **`image`**: a direct link to the photo, `"https://example.com/pizza.jpg"`. Never a guessed one.
3. **`image_pdf_page`**: for recipes from a PDF cookbook, the page with the recipe's picture, counted from the PDF file's first page (not the number printed on the page). When a file has recipes with it, the checklist offers **Pick the PDF**: pick the same PDF, and Forkbook takes the picture that stands out on each recipe's page, on the phone. If most recipes' titles aren't on or beside their page but are a fixed number of pages away (the numbers printed in the book, put off by a cover and contents pages), it moves every page by that much. A page with no clear picture (none big enough, two or more of about the same size, or a scanned book where each page is one picture) sends its recipe to review, where **From the PDF** shows the pictures on that page and the pages around it, and can crop one from any page. The PDF is kept on the phone until those recipes are saved or discarded, and never goes into a backup. A PDF that needs a password can't be opened.

In schema.org JSON, `image` can be a link, a file's name in the zip, or the picture itself as a data URI (`"data:image/jpeg;base64,/9j/4AAQ…"`) or plain base64. The picture itself works in `image_file` too.

Pictures in the file or zip are read when it's opened and shown on the checklist. **Links are downloaded after Add**, in the background, so Add never waits: an Imports entry counts them ("Downloading pictures, 9 of 24"), waits for a connection when there's none, and goes once they're all in. One that can't be downloaded is listed there, with Retry now and Add photo. A picture only ever lands on a recipe that still has none. Settings › Imports › Download recipe pictures turns link downloads off, for these and for imported web pages; pictures inside a file still come in.

Pictures must be JPEG, PNG or WebP (Forkbook checks the bytes, not the name), up to 15 MB each. Each one is decoded and saved again, upright and with no location or camera data. A picture in the file that can't be read, with no link to fall back on, sends its recipe to review, where you can add one.

## Videos

A recipe can have one video, shown on its page under the photo. Videos are never downloaded: they play from where they are.

- **YouTube** (`https://www.youtube.com/watch?v=…`, `youtu.be/…`, Shorts, embed links) and **Vimeo** (`https://vimeo.com/…`, with an unlisted video's private part, `player.vimeo.com/video/…`) play in the recipe page, in their own embedded players. They're kept as their watch links: `https://www.youtube.com/watch?v=ID` (with `&t=90s` for a start time) and `https://vimeo.com/ID`.
- **A video file over HTTPS** (`.mp4`, `.m4v`, `.webm`, `.mov`, `.mkv`, `.3gp`) plays in Forkbook's own player.
- **Anything else** (Instagram, TikTok, Facebook, another site, an `http://` file) is kept as written and opens in its app or the browser.

Only `https://` and `http://` links are read. A video whose uploader doesn't allow playing it in other apps opens on its own site. In schema.org JSON, a YouTube or Vimeo link wins over a file, and a file over another site's page.

When a recipe comes from a web page, Forkbook looks for its video there, with no AI: the recipe's schema.org `video` first (also a `VideoObject` it points to by `@id`), then a YouTube or Vimeo player inside the recipe card, or the only one in the article. Players in ad slots, sidebars, headers and footers, and players that start by themselves with the sound off, are skipped. A recipe from a YouTube video, a TikTok or an Instagram reel gets that post as its video.

## A zip

```
my-recipes.zip
├── recipes.json        a list of recipes, or one file per recipe
├── pizza.jpg
└── photos/
    └── soup.png
```

Up to 5,000 files and 500 recipes in one zip. Other files are ignored. An AI chat that can run code can make one from a PDF: the AI template asks it to take each recipe's photo out, name it in `image_file`, and put the photos and `recipes.json` in one zip.
