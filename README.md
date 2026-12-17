<p align="center">
  <img src="site/icon.svg" width="96" alt="Eventually icon">
</p>

<h1 align="center">Eventually</h1>

<p align="center"><b>Career events in Singapore, the moment they appear.</b><br>
Hackathons, career fairs, workshops, industry talks and networking nights, picked for your course and year.</p>

<p align="center">
  <a href="https://eventually-7iq.pages.dev"><b>Get Eventually at eventually-7iq.pages.dev</b></a>
</p>

---

## Get the app

Everything you need is on the **[Eventually website](https://eventually-7iq.pages.dev)**:

| You have | Use |
|---|---|
| An Android phone | **[Download the app](https://eventually-7iq.pages.dev/#install)**. It takes about two minutes, and the website walks you through it. |
| An iPhone, iPad or any computer | **[Open the web app](https://eventually-7iq.pages.dev/app/)** in your browser. On iPhone, add it to your home screen. |
| Chrome, Edge or Firefox on a computer | **[Install the browser extension](https://eventually-7iq.pages.dev/#extension)** for desktop alerts. |

It's free, with no account, no advertisements and no subscription. Once the Android app is installed, it updates itself: an "Update available" card appears when a new version is ready.

## What it does

- **Finds events everywhere at once.** Luma, Meetup, Eventbrite, university event pages (NTU, NUS, SMU), SGInnovate, GovTech, Google Developer Groups, dev.events and student Telegram channels.
- **Tells you the moment something appears.** A "Don't miss" alert goes out for hackathons and events with limited places, so you can apply before they fill up.
- **Shows only events that help your career.** Leisure events, paid surveys, and events that are full or closed are left out.
- **Picks events for you.** Each event gets a match score based on your course, year, interests and free time, and is checked against entry rules such as "Year 2 and above" or "Singapore Citizens only".
- **Keeps your details private.** Everything stays encrypted on your phone (or in your browser for the web app), and you can edit or delete it at any time.
- **Goes easy on your battery.** Checks pause overnight and slow down in battery saver.

More screenshots, answers to common questions and the install guide are all on the **[website](https://eventually-7iq.pages.dev)**.

---

## For developers

This repository holds the source code for the app, the website, the web app and the extension. If you just want to use Eventually, go to the [website](https://eventually-7iq.pages.dev) instead.

<details>
<summary>How it works and how the project is laid out</summary>

### How it works

The Android app does all the work **on the phone**: there is no server, no account and no paid API. A background job checks the sources that are due, merges duplicates across sites, scores each event with transparent keyword rules (`core/CareerScorer.kt`), and sends a notification for anything new that matches your settings.

The web app and the extension can't fetch these sites from a browser, so a GitHub Actions job (`.github/workflows/feed.yml`) runs the same engine every 30 minutes and publishes the results as `events.json` on the `feed` branch.

### Project layout

- `core/` is pure Kotlin: the models, the parsers for each source, the scorer, de-duplication and the engine. Run its tests with `SKIP_ANDROID=1 ./gradlew :core:test`.
- `app/` is the Android app (Jetpack Compose).
- `site/` is the website, and `site/app/` is the web app. Both deploy to Cloudflare Pages.
- `extension/` is the browser extension, packaged from the web app's files.
- `.github/workflows/build.yml` tests, builds a signed app file, publishes a release with a list of changes, and updates the website.

### Signing

The release signing key is not in this repository. Builds read it from the `SIGNING_KEY_BASE64` and `SIGNING_PASSWORD` Actions secrets, so every release installs over the last one. Versions built before 16 December 2026 used an older key: anyone still on one of those needs to uninstall it once before installing a new version.

</details>

<p align="center">Made by <a href="https://github.com/Soumil-bcs">Soumil</a>, a Computer Science student at NTU.</p>
