# Security

Forkbook keeps everything on your phone. There are no Forkbook servers, no accounts and no analytics. This page explains what the app stores, how it's protected, what it connects to, and how to report a problem.

## Reporting a vulnerability

Please report security problems privately through GitHub: on this repository, open **Security → Report a vulnerability** (GitHub's private vulnerability reporting). Don't open a public issue for a vulnerability. Forkbook is maintained by one person in their spare time, so replies are best effort; you'll get an answer as soon as possible, and a fix ships as a normal release through GitHub.

Supported versions: only the latest release gets fixes.

## What Forkbook stores, and where

Everything lives in the app's private storage, which other apps can't read.

| Data | Where | Protection |
|---|---|---|
| Your recipes, their foods and nutrition, your shopping list, imports in progress, AI services and their usage | App database (Room) | Android's app sandbox and the phone's own encryption |
| The bundled food database | A separate read-only database file | Same |
| Settings | App settings file (DataStore) | Same |
| API keys you add (AI services, USDA, YouTube) and your backup password | One encrypted file | Encrypted with AES-256-GCM (Tink); the key that encrypts it is held by the Android Keystore and never leaves it |
| Recipe cover photos | App storage | Same as the database |
| Cookbook PDFs and page photos you import | App storage | Page photos are re-encoded before saving, which removes all EXIF data including location. A PDF is deleted once its pages are read (or, when you pick it for its recipes' pictures, once those recipes are saved or discarded), page photos once the recipes from them are saved or discarded |
| Safety copy taken before a "Replace" restore | App storage, left out of Android's cloud backup | Same as the database; the last three are kept |
| A copy of the recipes from before the 1.0 recipe format (only on phones updated from a beta) | App storage, left out of Android's cloud backup | Same as the database |
| Crash report (only after a crash) | App storage, excluded from every backup | Contains app and Android versions, the device model and code locations only; never error messages, your data or keys. Nothing is sent; the Library offers to save it, and it's deleted once saved or dismissed |

### Keys

- Saved keys are shown masked. Showing or copying one asks for your fingerprint, face or screen lock, and the unlock lasts about a minute on that screen. The same unlock protects showing, changing or removing the backup password.
- While a key is visible, the screen can't be screenshotted or recorded and is hidden in Recents.
- A copied key is marked sensitive (hidden in the clipboard preview on Android 13+) and is cleared from the clipboard after a minute, or right away with "Clear clipboard now".
- A key you're typing stays in memory only while its field is open; it isn't kept in the screen's saved state, and it's saved only when you tap Save.
- Keys are never written to logs, the recipe data inside a backup, crash reports, notifications or intents. The one exception is a backup's own keys file, described under Backups. The backup password is never in any file. A test saves a fake key and checks that it appears in no file the app writes except the encrypted store and a backup's keys file.
- **Trade-off:** background work (reading an import while the app is closed) has to read the key without asking you to unlock, so the Keystore key isn't tied to your fingerprint. Anyone who can run code as Forkbook on an unlocked phone could use your keys. Revoke a key at its provider if your phone is lost.

### Backups

- **Backup files** (`.forkbook`) go only where you choose in Android's file picker, or to a folder you pick for automatic backups. A backup holds everything needed to move to a new phone: your recipes, cover photos, shopping list, settings, AI services and the API keys you added. It never holds your backup password or per-phone state such as this phone's permissions.
- **Encryption:** backups are encrypted with your backup password: AES-256-GCM, with the key derived from the password by Argon2id (64 MiB, 3 passes). Nobody can recover a forgotten password, so without it a backup can't be opened.
- **Back up without encryption** is a separate choice you have to make yourself, after a warning and your phone's unlock. Anyone who has that file can read your recipes and use your API keys, so keep it somewhere safe.
- **Android's device backup** (Google One, or a transfer to a new phone) includes your recipes but never the keys file or per-phone state. Cloud backups also leave out cover photos, cookbooks still being read and safety copies.

### Files you import

Backup files are treated as untrusted. Forkbook checks the format and version before changing anything, limits the size of every part as it reads, refuses paths that point outside its own folders, keeps only cover files with the names it writes itself, and takes a safety copy before a Replace. AI services named in a backup are listed in the preview, and services that use a server you didn't add on this phone arrive turned off.

Web pages, posts, recipe files, PDFs and photos you import are read as text by the app's own rules (and, if you set one up and allow it, your AI service); nothing in them runs as code. Every import is shown to you first: a recipe file lists its recipes for you to tick, and other imports go to review before they're saved. Pictures in a recipe file are decoded and saved again as JPEG without EXIF.

## What Forkbook connects to

Only services you use or set up, always over HTTPS:

| Service | When | What is sent |
|---|---|---|
| USDA FoodData Central (`api.nal.usda.gov`) | Search online in the food picker, if turned on | The search text, and your USDA key if you added one (USDA's shared demo key otherwise) |
| Open Food Facts (`world.openfoodfacts.org`, `search.openfoodfacts.org`) | Search online in the food picker, if turned on | The search text |
| The website of a link you import | Importing a link | A request for the page and its picture |
| The website a recipe file's picture link points to | Adding recipes from a file or pasted text whose pictures are links, unless downloading pictures is off in Settings › Imports | A request for that picture |
| YouTube (`www.youtube-nocookie.com`, `www.youtube.com`, `i.ytimg.com`), Vimeo (`player.vimeo.com`, `vimeo.com/api/oembed.json`), or the site of a video file | Opening a recipe with a video loads its picture and title, unless Show video previews is off; tapping play loads the video's player (YouTube in its privacy-enhanced mode, Vimeo with Do Not Track) or streams the file | The video's link. Videos are never downloaded |
| TikTok and YouTube's preview services (`www.tiktok.com/oembed`, `www.youtube.com/oembed`), YouTube Data API (`www.googleapis.com`) | Importing a TikTok or YouTube link; the Data API only with your YouTube key | The link, and your key for the Data API |
| Your AI services: Google Gemini (`generativelanguage.googleapis.com`), Anthropic Claude (`api.anthropic.com`), or an OpenAI-compatible server you enter | Only if you set up AI and allow it to receive recipes | The recipe text it's asked to read or change, your request and the meal's targets when you ask for ideas, a written recipe or an adaptation, and your key |
| GitHub (`api.github.com` and GitHub's download storage) | When you check for updates, and the optional daily check | Nothing about you; the update file is downloaded and its checksum and signing certificate are verified before installing |

- An OpenAI-compatible server you add yourself (for example Ollama on your own network) may use plain `http`; the app warns you when you enter one. Every other connection refuses plain `http` in code.
- Standard certificate checks; no custom trust settings.
- Text recognition for scanned pages and photos (ML Kit) runs on the phone with a bundled model. Its built-in usage reporting to Google is switched off in the app's manifest, so no ML Kit data leaves the phone.
- Forkbook never writes to Health Connect.

## Other notes

- The release APK is signed with one key, the same for every release. The in-app updater refuses an update signed with a different key, with a lower version, or whose checksum doesn't match.
- Release builds are minified with R8. Forkbook's own code doesn't write to the Android log or log network requests.
- Other apps can open Forkbook at a screen (the Library, a cooking step, an import or its review, Settings › AI services, Backup & data, Updates), the way a notification or a launcher shortcut does. That only navigates; it can't change any data. Sharing a link, text, PDF, photos or a recipe file to Forkbook starts an import, which shows you what it found before anything is saved.
- Static analysis (Android lint, detekt), the full test suite and a secret scan (gitleaks) run on every push.
