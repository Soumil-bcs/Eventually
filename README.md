# Event Radar

An Android app that finds **career-building events in Singapore**, such as career fairs, hackathons, workshops, industry talks, mentoring and networking. It tells you the moment one first appears anywhere.

- **Discover:** every upcoming event, grouped by day. Each event has a colour-coded career-value badge and a 0–100 career match score. You can filter by time, by kind of gain and by free events, or show only new events.
- **Event page:** the full description, time, venue with a map link, cost, registration status, deadline, spots left and hosts. It also explains why the event is worth going to, gives a preparation checklist you can tick off, lists every site the event was found on with when it was first spotted, and has a notes box.
- **Saved:** events you marked Interested or Going. You get a reminder the day before, with what to prepare.
- **Places:** the venues where career events are happening, such as Lorong AI, BLOCK71, NTU, NUS and SGInnovate, with their upcoming events.
- **Sources:** shows the health of each source, lets you turn sources on or off, and holds the alert settings.

## How it works

Everything runs **on the phone**, with no server, no account and no paid API. Every 15 minutes, a background job (WorkManager) checks the sources that are due. It merges duplicates across sites, scores each event with transparent keyword rules (`core/CareerScorer.kt`), and sends a notification for anything new that scores above your alert threshold.

| Source | How it's read |
|---|---|
| Luma, all Singapore events plus 16 targeted searches | Luma's public JSON API |
| Luma organisers | Every organiser of a career-relevant Singapore event is followed automatically, so their next event is caught as soon as it's posted, even before it shows up in Luma's Discover listings |
| Lorong AI, Claude SG, AI Bot Builders SG | Luma calendars |
| Meetup Singapore (11 searches) | Page data (Apollo cache) |
| Eventbrite Singapore (9 category and keyword pages) | Page data and schema.org JSON-LD |
| NTU, NUS, SMU, SGInnovate, GovTech, dev.events, GDG Singapore, Peatix | schema.org JSON-LD on listing and event pages, with a text fallback |

## Project layout

- `core/` is pure Kotlin: the models, the parsers for each source, the scorer, the de-duplication logic and the engine. Run its unit tests with `SKIP_ANDROID=1 ./gradlew :core:test`.
- `app/` is the Android app (Jetpack Compose).
- `.github/workflows/build.yml` runs the tests, builds a signed APK and publishes it as a GitHub release on every push to `main`.

## Install / update on your phone

1. Open https://eventually-7iq.pages.dev on your phone (or the latest GitHub release) and download the app file.
2. Open the file and allow your browser or file manager to "install unknown apps".
3. Open Eventually and allow notifications and background running. On Samsung, also check Settings › Battery › Background usage limits, and make sure Eventually isn't listed under "Sleeping apps".

New versions install over the old one and keep your saved events. Versions built before 16 December 2026 used an older signing key: uninstall that one first, then restore your backup.

## Signing

The release signing key is not in this repo. CI reads it from the `SIGNING_KEY_BASE64` and `SIGNING_PASSWORD` Actions secrets, so every release installs over the last one. Builds without those secrets are unsigned.
