<div align="center">
  <img src="docs/images/icon.svg" width="112" alt="">
  <h1>Sessions</h1>
  <p><strong>A quiet reading timer for Android, made for your home screen.</strong></p>
  <p>
    <a href="https://github.com/shyamunnikrishnan/sessions/releases/latest"><img src="https://img.shields.io/github/v/release/shyamunnikrishnan/sessions?label=release&labelColor=1C1714&color=EC7854" alt="Latest release"></a>
    <img src="https://img.shields.io/badge/Android-12%2B-EC7854?labelColor=1C1714" alt="Android 12 or later">
    <a href="LICENSE"><img src="https://img.shields.io/github/license/shyamunnikrishnan/sessions?labelColor=1C1714&color=EC7854" alt="License"></a>
  </p>
  <p>
    <a href="#download">Download</a> ·
    <a href="#features">Features</a> ·
    <a href="#privacy">Privacy</a> ·
    <a href="#build-it-yourself">Build</a> ·
    <a href="#contributing">Contributing</a>
  </p>
</div>

Tap play when you open your book and pause when you put it down. Sessions keeps the time, remembers where you are, and shows how your day, week and year of reading add up. There are no ads, accounts, badges or nagging notifications.

<p align="center">
  <img src="docs/images/widgets.png" width="32%" alt="The widgets on a home screen">
  <img src="docs/images/today.png" width="32%" alt="Today: the clock and the books being read">
  <img src="docs/images/book.png" width="32%" alt="The page of a book, with its finish date and pages over time">
</p>
<p align="center">
  <img src="docs/images/books.png" width="32%" alt="Books: those being read, and the covers of the finished ones by year">
  <img src="docs/images/history.png" width="32%" alt="History: a week, with each day as a line in the colours of its books">
  <img src="docs/images/share.png" width="32%" alt="Sharing a year as a picture">
</p>

## Features

**The clock**
- Start, pause and adjust it from the app, a widget or the notification. They always agree.
- Interrupted? Press play again within a few minutes and the same session goes on, without the break.
- Count down to a daily goal, or simply count up. Goals are optional.
- Turn on Do Not Disturb while you read, if you like. It goes off again when you stop.
- Your day can end later than midnight, so late-night reading counts for the right day.

**Four widgets**
- Small, wide, tall and large, all with a live clock and a play button.
- The larger ones add your current book and the last seven days.

**Your books**
- Search [Open Library](https://openlibrary.org), add a book by hand, or import your currently-reading shelf from a Goodreads export.
- All of them in one tab: the ones you're reading, the covers of those you finished, year by year, and archived ones.
- Use a found cover, a photo of your own copy, or a spine colour.
- Read a book again without losing the first time.

**When you'll finish**
- Note the page you're on, and each book's page shows how much reading is left, around when you'll finish, and your pages over time.
- Pick a date to finish by and see how much reading a day it takes.
- Skip the notes, an introduction or pages in the middle, and they don't count as left to read.
- Go back and read a chapter again: it counts for your pace, and you don't lose your place in the book.
- Add word counts to two or more finished books, and the app works out your reading speed in words a minute.

**Looking back**
- History by week, with each day as a line in the colours of its books, and by month, down to each session, which you can edit. Forgot to start the clock? Add a session to any day.
- A summary when you finish a book: time, days, sessions and pages an hour.
- Stats for each year and for all time: weeks, times of day, milestones, most-read books, languages, and every book you finished as a wall of covers.
- A short report for each month.
- Share a finished book, a month, a year or all time as a picture, made on your phone. A book can stand on the colour of its cover, and a year can be shown without its covers.

**Your data stays yours**
- Save everything to one file, or let the app save a weekly copy to a folder you choose. A restore can be undone for a week.
- Export your days and sessions as CSV.

It follows your light or dark theme, works with large text, and has one accent colour: orange, another you pick, or one that follows the book you're reading.

## Download

Get the latest APK from [Releases](https://github.com/shyamunnikrishnan/sessions/releases/latest) and open it on a phone with Android 12 or later. Android may ask you to allow installs from your browser or file manager.

For updates, add this repository's address to [Obtainium](https://github.com/ImranR98/Obtainium), or watch the repository for releases.

To check that an APK is genuine, its signing certificate has this SHA-256 fingerprint:

```
3b007c7cbb5c3a2c4feeb04c77aac31c4b68c116e42134f396aee2642b24df52
```

## Privacy

Your reading history is stored on your phone. The app has no analytics and no server of its own. It uses the internet only for this:

- **Open Library** receives what you search for, and the title, author or ISBN of a book when the app looks up its cover, page count or language.
- **Goodreads** opens in your browser when you tap one of its links. The app sends nothing in the background.

If Android's own backup is switched on, your phone may include the app's data in it.

## Build it yourself

You need JDK 21 and the Android SDK (platform 37). Open the project in Android Studio, or run:

```sh
./gradlew testDebugUnitTest assembleDebug
```

The APK is in `app/build/outputs/apk/debug/`. More in [docs/BUILDING.md](docs/BUILDING.md), including release signing.

### How it works

Kotlin, Jetpack Compose with Material 3, Glance for the widgets, Room and DataStore for storage.

No service runs while you read. The app stores when a session started, and Android's own chronometers count the seconds in the widget and notification, so the clock uses very little battery. Every tap goes through `TimerRepository`, the only code that changes the clock; then the notification, alarms and widgets are redrawn from the database.

| Package | What it holds |
| --- | --- |
| `domain` | Plain rules and arithmetic, unit-tested: reading days, goals, pace, history, reports |
| `data` | Database, settings, backups, and book lookups |
| `timer` | The clock, its notification and alarms |
| `ui` | The app's screens and sheets |
| `widget` | The home-screen widgets |

[docs/battery_optimization_guide.md](docs/battery_optimization_guide.md) explains how the clock runs without using the battery.

## Contributing

Bug reports and ideas are welcome in [Issues](https://github.com/shyamunnikrishnan/sessions/issues). For a bug, please say which phone and Android version you use, and what you did just before.

Please open an issue before a larger pull request, so we can agree on it first. Sessions is quiet on purpose: it will not get badges, streak pressure, book ratings, ads or an account.

## Credits

- Book data and covers: [Open Library](https://openlibrary.org)
- Fonts: [Inter](https://github.com/rsms/inter) and [Newsreader](https://github.com/productiontype/Newsreader), under the SIL Open Font License
- Built with [Claude Code](https://claude.com/claude-code)

Sessions is not affiliated with Goodreads or Open Library.

## License

Copyright © 2026 Shyam Unnikrishnan

Sessions is free software under the [GNU General Public License, version 3](LICENSE). You may use, study, change and share it. If you share a changed version, you must share its source code under the same license.
