# Forkbook: project brief

## Vision
**A recipe and cooking companion that makes it easy to find, keep, understand and actually cook food, while staying within a meal's calorie and protein target.**

Forkbook is not a recipe database with a chatbot attached. Its job is to turn a scattered pile of links, Reels and PDF cookbooks into one clean, trustworthy library. It shows what each dish really contains, and it's a pleasure to cook from on a phone propped on the counter or a tablet in the kitchen.

## Who it's for
- **Now:** Gabe, as a personal app. He cooks occasionally and wants to cook more. Recipes come from PDF cookbooks, websites and Instagram. He's losing weight and tracks food in Forkcast.
- **Later, possibly:** other people, through GitHub releases and maybe Google Play. The repository is private for now, but Forkbook is built to Forkcast's standard for a general audience, so going public needs no redesign. No accounts, sync or community features until there's a reason.

## Relationship to Forkcast
- Same family: someone who uses Forkcast feels at home immediately. Same typography, shapes, components, macro colors, navigation model, settings structure, interaction patterns, tone of voice, privacy stance and engineering conventions. Different accent color (tomato red where Forkcast is green) and icon, so the two are told apart at a glance.
- Fully independent: separate repo, `applicationId`, database and releases. Patterns are copied, not shared through a library (`FORKCAST_SYNC.md`).
- **Forkbook owns recipes; Forkcast owns the food log.** After 1.0, "Send to Forkcast" passes a recipe's per-serving nutrition one way, through a documented, versioned share format. Nothing comes back.

## Product principles
1. **Trustworthy numbers.** Nutrition comes from USDA FoodData Central and Open Food Facts, calculated per ingredient. Every number shows where it came from and how complete it is. AI never produces nutrient numbers.
2. **Honest about sources.** Every recipe shows its origin: written by me, imported (website, social, cookbook), AI-generated, or AI-adapted from another recipe.
3. **Kitchen-first.** Big type, one step at a time, tap a time to start a timer, timers you can trust, servings and units you can change on the spot.
4. **Cheap and private AI.** Free-tier Gemini first. Rules before AI, AI only when tapped, nothing personal sent.
5. **Review before saving.** Anything extracted or generated lands in a review screen first.
6. **Offline where it matters.** The library, cooking mode, timers and nutrition math work without a connection. Imports wait for the network and finish later.
7. **Polished Android.** Material 3, adaptive layouts (phone and tablet), share-sheet integration, reliable notifications, state that survives the app being killed.

## Decisions at a glance
Full log in `TECHNICAL_DECISIONS.md`.

| Topic | Decision |
|---|---|
| Name and ID | Forkbook, `app.forkbook`, private `djemes/forkbook` |
| License | GPL-3.0 plus Forkcast's additional permission (ML Kit / Play services) |
| Stack | Same as Forkcast: Kotlin, Compose M3, Hilt, Room, DataStore, Ktor, WorkManager, Coil, ML Kit |
| Distribution | GitHub releases with an in-app updater; private repo for now. A Play flavor is prepared, not shipped |
| Price | Free; a voluntary Ko-fi tip link, same as Forkcast |
| Languages | English and pt-BR, every string in both |
| Units | Metric or US default in Settings; a temporary per-recipe "As written · Metric · US" toggle |
| AI | Provider chain reused from Forkcast (Gemini, Claude, OpenAI-compatible); Gemini free tier as default |
| Discovery | Library search, AI ideas and generated recipes, and a "find it on the web" hand-off to a browser tab. No in-app web search |
| Budget | Typed in by hand (per request or a daily figure in Settings). Health Connect "eaten today" later |
| Working docs | `CLAUDE.md` and `planning/` are local only, as in Forkcast |

## Out of scope for the MVP
Accounts, cloud sync, multiple users, public or community recipes, meal planning, pantry, live web search inside the app, voice control, AI image generation, writing to Health Connect.
