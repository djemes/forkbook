<p align="center"><img src="assets/brand/logo-512.png" width="96" alt="Forkbook logo: a fork standing on an open book"></p>

<h1 align="center">Forkbook</h1>

<p align="center"><b>A free recipe and cooking app for Android.<br>Your recipes stay on your phone.</b></p>

<p align="center">
  <a href="https://github.com/djemes/forkbook/releases/latest">
    <img src="assets/readme/download-light.png" width="300" alt="Download for Android">
  </a>
</p>

<p align="center">
  <a href="https://ko-fi.com/gabemomp"><img src="assets/readme/kofi-button.png" width="200" alt="Support me on Ko-fi"></a>
</p>

<p align="center">
  <img src="assets/readme/badges/status.svg" alt="Status: beta">
  <img src="assets/readme/badges/android.svg" alt="Android 10 or newer">
  <img src="assets/readme/badges/license.svg" alt="License: GPL-3.0">
  <img src="assets/readme/badges/price.svg" alt="Free, no ads">
</p>

<p align="center">
  <img src="assets/readme/banner-light.webp" width="100%" alt="Three Forkbook screens: the Library with lentil soup and tomato pasta pinned at the top, then four more recipes; a lentil soup recipe with its pin, star and share buttons, time, servings, 269 kcal per serving and the ingredients matched to foods; and cooking mode on step 1 with an 8-minute timer running">
</p>

## Why Forkbook

- **Keep your recipes in one place:** write them in, or bring them from a website, a social post or a cookbook.
- **Know what's in them:** nutrition worked out from real food data, not guessed.
- **Cook from them:** one step at a time, with timers that ring.
- **Your data stays on your phone:** no account, no ads, no tracking.
- **Free and open source.**

Forkbook is a sibling of [Forkcast](https://github.com/djemes/forkcast), the calorie tracker: same look and feel, separate apps.

## What it does

<img src="assets/readme/screens/add-light.webp" align="right" width="240" alt="The Add sheet over the Library: Link, PDF, Photo and Write, then Paste text, Open a file, Use an AI chat and Imports">

### Your library

Write a recipe in, with ingredients one per line, as you'd say them. Search by title or ingredient, filter by favorites, cuisine, type, tags, time or calories per serving, and group your recipes by cuisine or type, in a list or a grid. Pin what you're cooking this week to the top. Or ask for something, like "quick dinner, 650 kcal": your own recipes that fit come first.

<br clear="right">

<img src="assets/readme/screens/review-light.webp" align="left" width="240" alt="Reviewing a pasted carrot cake recipe: read by Demo AI, with what it filled in, the lines it added and the words you pasted, then the fields to check before Save">

### Import

Share a link to Forkbook from any app, or paste a link or the recipe's text. Forkbook reads the recipe most websites include, and the caption of a TikTok or YouTube post. Cookbooks come in as a PDF or as photos of their pages, read on your phone, and you tick the recipes you want. You review each import before it joins your library. A link shared while you're offline waits and finishes when you're back. Any AI chat can turn a recipe into one Forkbook reads, with Add › Use an AI chat. Many recipes at once come in as recipe JSON or a zip with their pictures ([the format](docs/IMPORT_FORMAT.md)), and their pictures can also come from links or from a PDF cookbook's pages: you tick the ones you want, and only those that need a look wait for review.

### Share

Share a recipe from its page, or several from the Library, as a PDF anyone can read or print: one tidy page per recipe, with its photo, ingredients, steps and nutrition. Someone with Forkbook can get a recipe file instead, pictures and nutrition included, and tick the ones to add. Your notes go only if you say so.

<br clear="left">

<img src="assets/readme/screens/nutrition-light.webp" align="right" width="240" alt="A recipe's nutrition: Calculated, per serving, 269 kcal with protein, carbs and fat bars, then every nutrient">

### Nutrition

Each ingredient is matched to a food from USDA FoodData Central, stored on your phone so it works offline, or searched online in USDA and Open Food Facts. You can change the food or its weight. Nutrition shows per serving, for the whole recipe or per 100 g, with % Daily Value for vitamins and minerals. It always says how complete it is: Calculated, Partial, or Unavailable.

<br clear="right">

<img src="assets/readme/screens/cooking-light.webp" align="left" width="240" alt="Cooking mode on step 1 of 2: the step in large text, an 8-minute timer button, the ingredients for this step, and the timer counting down">

### Cooking mode

One step at a time in large text, with the ingredients that step needs. Tap a time in a step to start a timer. Several can run at once, and they ring even with Forkbook closed. Change the servings or switch between metric and US amounts for this recipe only, and the screen stays on while you cook.

<br clear="left">

<img src="assets/readme/screens/shopping-light.webp" align="right" width="240" alt="The shopping list, grouped by recipe: lentil soup and tomato pasta, with one item checked off">

### Shopping list

Add a recipe's ingredients at the servings you'll cook, after unticking what you already have. Check items off in the shop, add your own, and sort the list by recipe, by aisle or from A to Z.

### AI, if you want it

With an AI service you set up, Forkbook can read recipes its rules can't, suggest ideas for what you ask, write a recipe, or adapt one: lighter, higher protein, vegetarian, or to fit a calorie target. Nutrition is still worked out from food data, never by the AI. AI is optional, uses your own key (Google's Gemini has a free tier), and asks before anything is sent.

<br clear="right">

<img src="assets/readme/screens/backup-light.webp" align="left" width="240" alt="Backup and data: the backup password is set, Back up now, Back up and share, automatic backup to a folder you choose, and Restore">

### Backups

One encrypted backup file you save wherever you want, and automatic backups to a folder you choose, such as one your cloud drive syncs. Moving to a new phone is a restore away.

Works on phones and tablets, in English and Portuguese (Brazil).

<br clear="left">

## Light and dark

<p align="center">
  <img src="assets/readme/screens/library-light.webp" width="45%" alt="The Library in the light theme: two pinned recipes at the top, then the rest, each with its calories, protein and time">
  &nbsp;
  <img src="assets/readme/screens/library-dark.webp" width="45%" alt="The same Library in the dark theme">
</p>

Forkbook follows your phone's light or dark theme, or you pick one in Settings › Appearance. It can also take its colors from your wallpaper.

## Privacy at a glance

<p align="center">
  <img src="assets/readme/privacy-light.png" width="640" alt="Your phone holds your recipes and their photos, your shopping list and timers, settings and your keys, encrypted. Only what you use connects to it: food databases when you search online (USDA and Open Food Facts); your AI service, optional, with your own key and asked first (recipe text and your requests); your backups, wherever you save them, and Android's device backup if it's on; the recipe websites you import from, read from your phone; and GitHub, to check for updates. No account, no ads, no tracking.">
</p>

Forkbook has no servers and no accounts, and its developer receives none of your data. The [Privacy Policy](PRIVACY.md) lists exactly what goes where.

## Get started

Forkbook is in beta: everything above works, and 1.0 is close. Back up before you install a new version.

1. **Download** the APK from the [latest release](https://github.com/djemes/forkbook/releases/latest).
2. **Install** it: your phone asks once to allow installs from your browser.
3. **Set up:** pick metric or US units, then tap **Add** to bring in your first recipe.

<details>
<summary><b>Questions</b></summary>

**Why isn't it on Google Play?**
Forkbook is a free project by one person and is published here on GitHub. You install it once; after that, Settings › Updates checks this page for new versions.

**Do I need AI?**
No. Writing recipes, importing from most websites, cookbooks, nutrition, cooking mode and the shopping list all work without it. AI is an extra for reading tricky recipes, ideas, writing and adapting, with a key from a provider you choose.

**What leaves my phone?**
Only what a feature you use needs: a food search goes to the food databases, an imported link to its website, a recipe's text or your request to your AI service, an update check to GitHub. Your weight, goals and other health data never go to an AI service. See the [Privacy Policy](PRIVACY.md).

**How do updates work?**
Settings › Updates checks this page's releases, downloads the new version, checks it, and asks Android to install it. Your recipes stay. While this repository is private, the check can't see it: download new versions from this page yourself.
</details>

## Support Forkbook

Forkbook is free, with no ads. If it helps you, you can leave a tip at [ko-fi.com/gabemomp](https://ko-fi.com/gabemomp). Tips are voluntary and don't unlock anything. In the app, the link is in Settings › About.

---

AI is optional, uses your own key, and its output can be wrong: check what it reads or writes before you save it. Forkbook is for adults (18+) and is not medical or dietary advice. Nutrition is an estimate: check allergens and ingredients yourself. See the [Terms of Use and Disclaimer](TERMS.md).

Free and open-source under the [GNU GPL, version 3](LICENSE), with an [additional permission](LICENSE-ADDITIONAL-PERMISSION.md). Food data from [USDA FoodData Central](https://fdc.nal.usda.gov) and [Open Food Facts](https://openfoodfacts.org) (Open Database License). Building it: [CONTRIBUTING.md](CONTRIBUTING.md).

Forkbook is not affiliated with or endorsed by Google, Anthropic, OpenAI, the USDA, Open Food Facts, Instagram, TikTok, YouTube, Samsung, Ko-fi or any recipe site. Product names belong to their owners.
