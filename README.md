<div align="center">
  <img src="docs/images/icon.svg" width="112" alt="">
  <h1>Sessions</h1>
  <p><strong>A quiet reading timer for Android, made for your home screen.</strong></p>
  <p><a href="https://github.com/shyamunnikrishnan/sessions/releases/latest"><strong>Download</strong></a> · Android 12 or later · free and open source</p>
</div>

Tap play when you open your book and pause when you put it down. Sessions keeps the time, remembers your page, and estimates when you'll finish. No ads, no account, no streaks to keep up.

<p align="center">
  <img src="docs/images/widgets.png" width="32%" alt="Two of the widgets on a home screen, with the clock running">
  <img src="docs/images/book.png" width="32%" alt="The page of a book: when you'll finish it, the time left, and a graph of pages over time">
  <img src="docs/images/history.png" width="32%" alt="A week of reading, each day a line in the colours of its books">
</p>

## Download

**[Get the latest APK](https://github.com/shyamunnikrishnan/sessions/releases/latest)** and open it on your phone. Android may ask you to allow installs from your browser, as Sessions isn't on Google Play. All of its code is here to read, and your reading history stays on your phone.

For updates, add this page's address to [Obtainium](https://github.com/ImranR98/Obtainium), an app that updates apps from GitHub.

<details>
<summary>Check that an APK is genuine</summary>

Run `apksigner verify --print-certs Sessions.apk` with the name of your file. The SHA-256 fingerprint of the certificate must be:

```
3b007c7cbb5c3a2c4feeb04c77aac31c4b68c116e42134f396aee2642b24df52
```

</details>

## What it does

- **Times your reading.** Start from a widget or the app, and pause from the notification too. Interrupted? Press play again within a few minutes and the session goes on, without the break. Count up, or down to a daily goal.
- **Lives on your home screen.** Four widgets, from a small clock to one with your book and your last seven days.
- **Tells you when you'll finish.** Note your page now and then, and each book shows the time left, a likely date and your pages over time. Or pick a date, and see how much reading a day it takes.
- **Looks back.** Every session by week and month, stats for each year, and your finished books as a wall of covers. Share a finished book, a month or a year as a picture. Forgot to start the clock? Add the session later.
- **Is easy on the battery.** No service runs while you read: Android's own clock counts the seconds. [How that works](docs/battery_optimization_guide.md)
- **Looks the way you like.** Light or dark, with one accent colour: orange, your own, or your book's.
- **Leaves your data with you.** Save everything to one file, or let the app do it every week. Export your days and sessions as CSV.

<p align="center">
  <img src="docs/images/today.png" width="32%" alt="Today in light mode: the clock and the books being read">
  <img src="docs/images/books.png" width="32%" alt="Books: those being read, and the covers of the finished ones">
  <img src="docs/images/share.png" width="32%" alt="Sharing a finished book as a picture">
</p>

## Questions

**Do I have to note pages?** No. Your time, history and stats work without them. Note them if you want to know when you'll finish.

**Does it work with e-books and audiobooks?** Yes, it times any kind of reading. For a finish date it needs page numbers, such as those your e-reader shows.

**Can I bring my books from Goodreads?** The ones you're reading now, from a Goodreads export. Others you can search for in the app or add by hand.

## Privacy

Your reading history is stored on your phone. The app has no analytics and no server of its own. It goes online only for [Open Library](https://openlibrary.org), which receives what you search for, and the title, author or ISBN of your books when the app looks up a cover, page count or language. It does some of that by itself. Links to Goodreads open in your browser or its app.

Sessions may use the internet, show notifications and carry on after a restart. Do Not Disturb and exact alarms are used only if you allow them. If Android's own backup is on, your phone may include the app's data in it.

## Contributing

Bug reports and ideas are welcome in [Issues](https://github.com/shyamunnikrishnan/sessions/issues). For a bug, please say which phone and Android version you use, and what you did just before. Please open an issue before a larger pull request, so we can agree on it first.

Ratings, badges and streaks won't be added: Sessions is quiet on purpose.

It's written in Kotlin with Jetpack Compose. [docs/BUILDING.md](docs/BUILDING.md) explains how to build it and how the code is laid out.

## Credits

Book data and covers come from [Open Library](https://openlibrary.org). The fonts are [Inter](https://github.com/rsms/inter) and [Newsreader](https://github.com/productiontype/Newsreader), under the SIL Open Font License. Built with [Claude Code](https://claude.com/claude-code). Sessions is not affiliated with Goodreads or Open Library.

## License

Copyright © 2026 Shyam Unnikrishnan

Sessions is free software under the [GNU General Public License, version 3](LICENSE). You may use, study, change and share it. If you share a changed version, you must share its source code under the same license.
