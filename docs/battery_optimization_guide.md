# Sessions: Battery Optimization Architecture (Android 17 / Pixel 9 Pro)

**Target:** Pixel 9 Pro (Tensor G4, LTPO OLED, Android 17 / API 37)  
**Goal:** `0.0%` drain while paused and effectively unmeasurable (`~0.01%–0.05%`) drain across a 2-hour locked reading session, with zero wake locks and zero foreground service overhead.

## 1. Core Shift: Zero-Process Timer (Eliminate the Foreground Service)

Because chimes, the 3-hour check-in, and the Quick Settings tile are cut from v1, **do not run a Foreground Service** while reading.

- **How to track time with a frozen process:**
  1. On **Play**, write `start_epoch_ms` (wall-clock UTC) to Room/DataStore and update the widget's `RemoteViews` `Chronometer` (countdown mode, base = `SystemClock.elapsedRealtime() + remainingMs`).
  2. Post a standard **ongoing `Notification`** (via `NotificationManagerCompat`, *not* `startForeground()`):
     - `setOngoing(true)` (prevents dismissal on the lock screen and on "Clear all")
     - `setUsesChronometer(true)`
     - `setChronometerCountDown(true)` (pre-goal) / `setChronometerCountDown(false)` (post-goal)
     - `setWhen(System.currentTimeMillis() + remainingMs)` (pre-goal) / `setWhen(goalReachedEpochMs)` (post-goal)
     - `setSilent(true)` (prevents re-alerting sound/vibration on updates or re-posts)
     - **Notification copy:** Before goal, show the active book title (e.g., `"Piranesi"` or `"Reading"`). Because Android's notification chronometer does not support a `"+"` prefix (it counts up as `"14:00"` past goal), carry the overtime state in the notification text: **`"Past goal · Piranesi"`** (or **`"Past goal"`** when no book is active).
     - Attach `PendingIntent.getBroadcast(...)` actions for **Pause** and **`+30s`**.
  3. On **Pause** or **`±30s`**, a lightweight `BroadcastReceiver` (using `goAsync()`) updates Room, redraws the widget, updates or cancels the notification, and finishes in `< 50ms`.
- **Why this matters on Android 17:** Android 17 enforces stricter foreground-service and process-memory limits. With no active `Service`, Android's App Freezer suspends your app process cleanly for the entire reading session while SystemUI (notification) and Pixel Launcher (widget) handle the 1-second `Chronometer` ticks natively.

### 1.1 Keeping the Ongoing Notification Unswipeable (Android 14–17)

Starting in Android 14, both standard `setOngoing(true)` notifications and Foreground Service notifications can be swiped away when the phone is unlocked.

**Use `setDeleteIntent` + `BroadcastReceiver`:**
1. Attach a `PendingIntent.getBroadcast(...)` (pointing to an explicit `NotificationDismissedReceiver`, `FLAG_IMMUTABLE`) via `NotificationCompat.Builder.setDeleteIntent(pendingIntent)`.
2. Inside `NotificationDismissedReceiver.onReceive()` (using `goAsync()`), check Room/DataStore: if `isRunning == true`, immediately re-post the same silent (`setSilent(true)`) ongoing `Chronometer` notification; if `isRunning == false`, do nothing.
3. On **Pause**, persist `isRunning = false` first, then call `NotificationManagerCompat.cancel(NOTIFICATION_ID)` (programmatic `cancel()` does not trigger `deleteIntent`).

## 2. Wakeup-Free Scheduling & Exact Goal-Met Flip

Never use `RTC_WAKEUP`, `ELAPSED_REALTIME_WAKEUP`, or `PowerManager.WakeLock` anywhere in the app.

- **10-minute ring progress ticks (while `isRunning && elapsed < goal_seconds`):**
  - Schedule using inexact **non-wakeup** `AlarmManager.ELAPSED_REALTIME` (`set()` or `setWindow()`).
  - If the phone is locked in Doze, Android does not wake the CPU; the alarm fires automatically on the next wake/unlock, snapping the ring bitmap to exact progress.
  - Cancel immediately on **Pause** or once **`elapsed >= goal_seconds`** (the `100%` closed ring never changes during overtime).
- **Single countdown → overtime flip at `goalReachedEpochMs`:**
  - Without exact alarms, Android can delay an inexact alarm by up to ~10 minutes, leaving a negative countdown (`"−3:12"`) if the screen is on.
  - Request the optional `SCHEDULE_EXACT_ALARM` permission (one-time grant in Settings). When `alarmManager.canScheduleExactAlarms()` is `true`, schedule the single goal-met flip using **non-wakeup `AlarmManager.setExact(AlarmManager.ELAPSED_REALTIME, elapsedRealtimeAtGoal, pendingIntent)`**. Because it is non-wakeup, it costs zero extra battery while the phone is locked, yet flips cleanly at `0:00` when the screen is on.
  - If the permission is not granted, fall back gracefully to inexact `setWindow(AlarmManager.ELAPSED_REALTIME, ...)`.
- **Note on `ACTION_USER_PRESENT`:** Do not register `ACTION_USER_PRESENT` in `AndroidManifest.xml` (blocked for implicit manifest receivers on Android 8+). Non-wakeup `ELAPSED_REALTIME` already fires on the next wake/unlock.

## 3. Reboot & App-Update Recovery

Because `SystemClock.elapsedRealtime()` resets to `0` on reboot (and all pending `AlarmManager` triggers and notifications are cleared), register a lightweight manifest `BroadcastReceiver` for `ACTION_BOOT_COMPLETED` (and `ACTION_MY_PACKAGE_REPLACED`):

1. Query Room for any active session (`end_epoch_ms == null`).
2. If none is active, exit immediately (zero runtime cost the rest of the time).
3. If a session is active, compute current elapsed time from wall-clock `start_epoch_ms`, redraw the tall widget with a fresh `elapsedRealtime()` chronometer base, re-post the ongoing notification (with `"Past goal · <Book>"` if already past goal), and re-schedule the non-wakeup alarms.

## 4. Widget Provider, Bitmap IPC & Compose Hygiene

- **Disable automatic widget polling:** Set `android:updatePeriodMillis="0"` in `res/xml/tall_widget_info.xml` so Android never triggers periodic 30-minute background refreshes.
- **Right-size ring bitmaps:** Render the dial ring `Bitmap` at exact widget `dp × displayMetrics.density` (e.g., `~504×504px` for `168dp` on Pixel 9 Pro). Avoid oversized `ARGB_8888` Binder payloads under Android 17's memory limiter.
- **Dirty-check the 7-day bar bitmap:** Only regenerate the 7-day bar bitmap when a day's rounded minute total actually changes.
- **Lifecycle-scoped Compose ticker:** Run the app's 1-second UI loop strictly inside `repeatOnLifecycle(Lifecycle.State.STARTED)` so it stops immediately when backgrounded or locked.
- **Pixel 9 Pro LTPO OLED synergy:** Pixel Launcher automatically suspends `Chronometer` ticks when the home screen is not visible, and the `#1C1714` near-black dark surface minimizes OLED pixel draw.
