# Backlog

Ideas and known small issues. Nothing here is committed; the owner picks what happens and when. Add to it freely, and remove what ships. Requirement IDs are in `PRODUCT_REQUIREMENTS.md`.

## Small known issues

- The app window focuses the Library's search field by itself; `ForkbookApp` clears it. Seen on the Android 37 emulators, VERIFY on the phone

## After 1.0

- Pantry and inventory; meal planning; merged shopping lists by aisle (SHOP-3)
- Collections (LIB-8); ratings (LIB-9)
- Hands-free voice; volume keys for next and previous step (CK-12)
- Bulk import of a list of links (IMP-12)
- "Ask Gemini to watch this video" (IMP-6)
- Cooking assistant (DSC-9); live web search through provider tools (DSC-10)
- "Eaten today" from Health Connect, read-only (DSC-7)
- % daily values (NUT-8)

## Languages

- Parsing recipes written in Portuguese: unit words, number words and food synonyms. The app itself ships in pt-BR; the parser and the bundled food names are English
- Latin American Spanish (es-419), as in Forkcast's backlog
- Brazil's TACO food table as a local food source

## Google Play

Same list as Forkcast's `docs/BACKLOG.md`: build the `play` flavor (no updater, no donation link), Data safety form, developer account. A free app can never become paid on Play, so decide first.

## Not planned

Cloud sync and accounts, multiple users, public recipe sharing (it would have to exclude personal-only recipes and copied text and images).
