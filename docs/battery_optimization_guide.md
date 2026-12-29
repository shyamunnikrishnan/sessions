# How Sessions saves battery

Reading for two hours should cost next to nothing. The app does no work while you read: it notes when a session started, and Android's own clocks count the seconds. No foreground service, no wake locks, no alarm that wakes the phone.

## 1. The clock

- **Play** stores the start time of a session in the database. **Pause** stores its end. Time read is worked out from the two, so nothing has to run in between and the app's process may be frozen or stopped.
- **The widgets and the notification** show a system `Chronometer`. The launcher and the system's notification shade draw the ticking seconds, and stop when the screen is off.
- **The notification** is a plain ongoing one (`ReadingNotification`), silent, with Pause and a quick adjust. Since Android 14 it can be swiped away. Its delete intent then posts it again if the clock still runs. Cancelling it from the app on Pause doesn't trigger that.
- **Taps** on a widget or the notification are broadcasts (`TimerActions`). Each changes the database through `TimerRepository`, redraws, and is done.

## 2. Alarms

`TimerAlarms` sets at most two, both `ELAPSED_REALTIME`, never a `_WAKEUP` kind. With the screen off they wait until the phone is next awake, which is when anyone could look.

- **Ring:** every 10 minutes while reading, up to the goal. None without a goal, as the ring then stays empty.
- **Goal:** one alarm to turn the countdown into overtime, only when the main number counts down. It is exact if the user allowed exact alarms, else within a minute's window that the system may stretch. Exact doesn't mean waking the phone: it only makes the change land on time while the screen is on.

Pausing cancels both. One more plain alarm marks the start of the next reading day while a widget is placed, so a widget left overnight shows a fresh day.

## 3. After a reboot, an update or a clock change

Alarms, notifications and the base of a `Chronometer` don't survive these. `RestoreReceiver` reads the database once and sets everything up again if a session is running. Otherwise it only redraws.

## 4. Widgets and screens

- `updatePeriodMillis` is 0 for every widget: Android never polls them. They are redrawn when something changes, and only the kinds that are placed.
- The ring and the bars are drawn at exactly the size they are shown, as `ALPHA_8` masks, a quarter of the size of colour bitmaps. The launcher tints them, so changing between dark and light needs no redraw. Unchanged masks come from a cache.
- The app's own ticking clock runs only while its screen is visible. The line on the other screens that says the clock is running changes once a minute.

## 5. Everything else

- **Quiet while reading** listens for a system broadcast; it doesn't poll.
- **Automatic backup** is one WorkManager job about once a week, never on a low battery, and it saves only when something changed.
- **Open Library** is asked when you search, and when the app is opened, for books still missing a page count or a language: at most 20 a time, and never twice for one it couldn't answer.
