<p align="center">
  <img src="site/icon.svg" width="88" alt="Eventually icon">
</p>

<h1 align="center">Eventually</h1>

<p align="center"><b>Career events in Singapore, the moment they appear.</b></p>

> **Looking for the app?** Everything for users is on the website, **[eventually-7iq.pages.dev](https://eventually-7iq.pages.dev)**: the Android download, the web app for iPhone and computers, the browser extension, and help.
>
> This README covers the **code**: how Eventually works, how the project is organised, and how to build it.

## How it works

Eventually reads public event listings from about 20 websites, merges duplicates, scores each event for how much it helps a student's career, and checks it against the user's course, year and free time.

- **No server, no paid services, no AI at runtime.** Scoring and matching are plain, explainable rules, and every result says why.
- **The Android app does everything on the phone.** It fetches, scores and alerts in the background, so there is no server to run, and phones aren't blocked by sites the way cloud servers sometimes are.
- **The web app and extension** can't read these sites from a browser. Instead, a GitHub Actions job runs the same engine every 30 minutes and publishes a public `events.json`. Personal matching then runs in the browser (`site/app/match.js`), so profiles never leave the device.

```
Event websites ──▶ core/ engine ──┬──▶ app/  Android app (runs the engine on the phone)
                                  └──▶ feed.yml ──▶ events.json ──▶ site/app/ web app + extension/
```

**One background check, step by step**

1. **Schedule:** WorkManager runs a check every 15, 30 or 120 minutes, depending on the user's setting. It pauses overnight and runs at most every 5 hours in battery saver (`Pacing.kt`).
2. **Fetch:** only the sources that are due are fetched, in parallel. One failing source never stops the others (`RadarEngine.kt`).
3. **Parse:** each site type has its own parser (`core/parse/`): Luma's JSON, Meetup's and Eventbrite's page data, schema.org JSON-LD for university pages, Telegram channel previews and the Google Developer Groups API.
4. **Merge:** an event found on several sites becomes one event. A duplicate is the same day with titles that overlap by 70% or more.
5. **Score:** each event gets a 0 to 100 career score from keyword rules (`CareerScorer.kt`). Leisure events are pushed down, and events with no work or industry link are never shown.
6. **Match:** the score is adjusted for the user, such as +18 for a core topic of their degree or −20 for a time they're usually busy. Entry rules like "Year 2 and above" are checked too (`Personal.kt`, `Eligibility.kt`).
7. **Alert:** new matches are sent as a daily summary or straight away. Hackathons and limited-place events ("Don't miss") always go out straight away (`DontMiss.kt`). Full or closed events are dropped (`Availability.kt`).

**Privacy:** the user's details are encrypted on the phone with AES-GCM, using a key held in the Android Keystore. Optional backups use a password-derived key (PBKDF2). The web app keeps its profile in the browser's local storage.

## Project layout

| Folder | What's in it |
|---|---|
| `core/` | The engine in pure Kotlin (no Android): sources, parsers, scoring, matching, the feed builder and tests |
| `app/` | The Android app (Jetpack Compose): screens, encrypted storage, background work, in-app updates |
| `site/` | The website, with the web app in `site/app/` (plain HTML, CSS and JavaScript) |
| `extension/` | The browser extension (Manifest V3), packaged from the web app's files |
| `.github/workflows/` | Build and release, website deploy, the 30-minute feed, and source checks |

Sources are listed in `core/Sources.kt`. To add one, add a `SourceConfig` there (usually `HTML_LISTING` with a `linkPattern` that matches the site's event pages), then check it with the probe command below.

## Building and testing

You need JDK 17. The Android app also needs the Android SDK (compile SDK 35, minimum Android 8).

```bash
SKIP_ANDROID=1 ./gradlew :core:test                          # engine tests, no Android SDK needed
PROBE_ONLY=nus SKIP_ANDROID=1 ./gradlew :core:probe          # check a source against the live site
./gradlew :app:assembleDebug                                 # Android debug build
```

The web app has no build step: serve `site/` with any static server and open `/app/`.

## Releases

Each push of app code to `main` runs `build.yml`. It tests the engine, builds a signed app file, publishes a GitHub release listing what changed, and redeploys the website with the new file. The app checks for new releases and updates itself from inside the app.

The signing key isn't in this repository. CI reads it from the `SIGNING_KEY_BASE64` and `SIGNING_PASSWORD` secrets.

**Built with:** Kotlin, Jetpack Compose, WorkManager, OkHttp, Jsoup, kotlinx.serialization, plain JavaScript, GitHub Actions and Cloudflare Pages.

---

<p align="center">Made by <a href="https://github.com/Soumil-bcs">Soumil</a>, a Computer Science student at NTU · <a href="https://eventually-7iq.pages.dev">eventually-7iq.pages.dev</a></p>
