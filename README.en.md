# Schedule Reminder

> English version. The original Chinese version is [README.md](README.md).

A **pure native Java** Android calendar / class-schedule app. No Gradle, no third-party dependencies, not a single line of Kotlin — it is built by hand with `aapt2` + `javac` + `d8` + `apksigner`, and the APK is about **176 KB**.

| | |
|---|---|
| Version | 0.0.3 |
| Package | `com.moshang.schedule` |
| Minimum Android | Android 7.0 (API 24) |
| Target Android | Android 14 (API 34) |
| License | GNU GPL-3.0 |

## Features

### Five views

All drawn on `Canvas`; no system widgets are used:

- **Year**: 12 mini month calendars (3 columns x 4 rows), dates with events are marked, tap to open the month view
- **Month**: a week-starting-on-Sunday month grid; each cell shows the lunar date and solar term in small type plus event dots; drag left/right to follow the finger, snap back or settle on release; a swipe-up event panel sits below
- **Week**: a timeline with hour labels on the left and 7 day columns, events positioned by start/end time, a red line for today, auto-scrolled to the current hour on entry
- **Day**: a 24-hour timeline with event blocks
- **Agenda**: a cross-date agenda list grouped by date

### Events

- Repeat rules: never / daily / weekly / monthly; "specific multiple dates" is also supported (generated on import, not offered in the form)
- Repeats can have an end date
- All-day events, end time, location, notes
- Reminders: none / on time / 5 min / 15 min / 30 min / 1 hour before
- Categories: rename / recolor / delete are all supported; drag the handle to reorder
- Category colors are matched automatically by name: typing "Workout" turns it green, "Meeting" turns it blue; you can also pick from a 12-color palette or use the built-in color picker for any color

### Other

- **Lunar calendar and solar terms**: a 1900–2100 lunar engine (`Lunar.java`) with the 24 solar terms and common holidays; each month cell shows the lunar date in small type and the panel header shows the ganzhi (sexagenary) info bar
- **9 theme colors**: Campus Blue / Pine Green / Dusk Blue / Celadon / Sage / Mist Purple / Graphite / Rose / Wheat, automatically brightened in dark mode
- **Light/dark**: follows the system, with two complete color palettes
- **Search**: across titles, locations and notes
- **Import**: full JSON import, or paste class-schedule text parsed by regex (handles multiple entries glued onto one line and expands multi-date entries automatically)
- **Export**: full JSON export to a file
- **AI add event**: works with any OpenAI-compatible endpoint; plain language or a screenshot can be parsed into events, previewed first, then written
- **Home-screen widget**: shows today's date and the first 4 events of the day

### Reminder chain

- `AlarmManager.setExactAndAllowWhileIdle` (API 23+, falling back to `setExact` on older versions), with an independent PendingIntent per event id
- `BootReceiver` reschedules all alarms after boot
- Tapping the notification opens the app; there are no inline action buttons (silent heads-up banners on Android 11+ require an extra muted audio track, which this version does not do)

## The month page's swipe-up panel

The month page has a single movable layer. Two stages of displacement handle both "covering the calendar" and "scrolling through the events":

```
SwipePanel (FrameLayout)
├── MonthView (calendar)   fixed placeholder, clipped internally row by row
└── panel                  height = container height, moves up as a whole
    ├── head  lunar bar      pinned to the top of the panel
    └── body  event cards    moves up separately in stage two
```

| Stage | Range | Behavior |
|---|---|---|
| First | 0 ~ (calendar height - one row) | The whole panel moves up; the calendar is clipped row by row in proportion |
| Second | Beyond that | The panel top stays pinned; only the body content keeps moving up |

The calendar collapse is mapped proportionally to progress: `calShift = top of selected row x (panel displacement / total travel)`. Proportional mapping means any row reaches the end of the travel exactly as it touches the top — with a difference-based calculation, selecting the first row would hit the limit after only 84dp of finger movement, leaving that row frozen for the rest of the drag.

Damping follows a square-root curve of accumulated finger displacement, independent of time:

```
gain = 0.06 + 0.87 x sqrt(displacement / 110dp)     position is the integral over displacement
```

Within 90dp of an endpoint it switches to cubic decay: with 60dp left, pushing 200 only moves 58; with 30dp left it moves 7; the last 10dp barely moves at all. Light and quick at the start, magnetic near the end.

Release decision: on an upward swipe, check whether the panel has passed half its travel; on a downward swipe, check whether the calendar is more than half expanded. Speeds above 550 / 600 dp/s settle immediately by direction. Return animations run 150–280ms with an ease-out curve.

Implementation note: `dispatchTouchEvent` is overridden rather than `onInterceptTouchEvent` — once a child View calls `requestDisallowInterceptTouchEvent`, the parent stops receiving MOVE events and damping silently stops working. On a real device this looks like "there is no damping at all", which is very hard to spot from the code.

## UI rules

| Item | Value |
|---|---|
| Primary color | `#172E61` (only for selected / today / primary buttons) |
| Canvas / card | `#F5F6F8` / `#FCFDFE` (dark: `#15191F` / `#202630`) |
| Corner radius | cards 13dp, sheets 16dp, FAB 20dp |
| Grid | 4dp baseline: month cell 56dp, view bar 44dp, card gap 8dp |
| Today vs selected | Today is an outlined ring, selected is a solid block — distinguishable without color |
| Numerals | All tabular numerals (`tnum`) so time does not jitter while paging |
| Touch targets | Icons 40dp, primary buttons 48dp |
| Category palette | 12 semantic colors (Work Blue / Study Indigo / Sport Green / Important Red ...), kept separate from delete-red and weekend colors |

Every sheet (options, confirmation, date, time wheel, toggles) is custom-drawn; system controls such as `AlertDialog` / `DatePickerDialog` / `Spinner` are not used.

## Build

You need three things: `build-tools` (aapt2 / zipalign / apksigner), `android.jar`, and `r8.jar`.

```bash
# 1) Toolchain (Tencent Cloud mirror)
curl -O https://mirrors.cloud.tencent.com/AndroidSDK/build-tools_r34-linux.zip
curl -O https://mirrors.cloud.tencent.com/AndroidSDK/platform-35_r01.zip
curl -O https://mirrors.cloud.tencent.com/nexus/repository/maven-public/com/android/tools/r8/9.5.23/r8-9.5.23.jar

# 2) Environment variables
export ANDROID_TOOLS=/path/to/tools   # contains android-14/ (build-tools) and android-35/android.jar
export KS_PASS=<your keystore password>

# 3) Build
bash build.sh        # -> build/app-signed.apk
```

Pipeline: `aapt2 compile -> aapt2 link -> javac --release 8 -> d8 -> zip -> zipalign -f -p 4 -> apksigner sign`.

Two pitfalls you will hit:

1. **`javac` must be passed `--release 8`**. Bytecode produced by a newer JDK cannot be handled by older `d8` versions for anonymous inner classes inside instance methods: it throws `NullPointerException` and then fails silently.
2. **`apksigner` hangs on network filesystems** (it reports `Failed to read chunk` and stalls). `cp` the file to `/dev/shm` or `/tmp` before signing and it finishes in a second. `build.sh` already includes this step.

> The signing key `schedule.keystore` is not in the repository (it is in `.gitignore`). The password is passed through the `KS_PASS` environment variable; the script stores no credentials. Losing the key means new builds can no longer be installed over old ones, so back it up separately.

## Layout

```
├── AndroidManifest.xml
├── build.sh                    # one-command build
├── build_obf.sh                # R8 obfuscated build
├── proguard-rules.pro
├── res/                        # colors / dimensions / drawables / animations / widget layout
├── src/com/moshang/schedule/   # 39 Java classes
│   ├── MainActivity.java       # main screen, view switching, menu
│   ├── SwipePanel.java         # month page swipe-up panel: gestures, damping, snapping
│   ├── MonthView / WeekTimelineView / DayView / YearView
│   ├── EventEditActivity / ImportActivity / SearchActivity
│   ├── CategoryActivity / CategoryOrderActivity / CategorySheet
│   ├── AiChatActivity / AiSettingsActivity / AiClient / AiParser / AiConfig
│   ├── Store.java              # SharedPreferences persistence + repeat rules + alarm scheduling
│   ├── Event.java / Category.java
│   ├── Lunar.java              # lunar engine (1900-2100)
│   ├── Theme.java              # 9 theme colors
│   ├── ReminderReceiver / BootReceiver / ScheduleWidget
│   └── Sheet / OptionSheet / ConfirmSheet / DateSheet / TimeSheet
│       / WheelView / ToggleView / SegmentBar / TitleBar / Press
└── skin/                       # design and build helper scripts (pure Python)
    ├── ams_skin.py             # design tokens (palette / radius / stroke)
    ├── ams_skin_java.py        # appearance of custom-drawn widgets
    ├── skill_rules.py          # calendar interaction spec revisions
    └── make_icon.py            # launcher icon generation
```

## AI setup

Main screen `⋮` -> **AI add event** -> **Settings** in the top right:

1. Pick a provider: DeepSeek / Zhipu GLM / Qwen / Moonshot Kimi / OpenAI / custom — the endpoint and a default model name are filled in automatically
2. Enter the API key -> Save

Requests use the standard `POST {base}/chat/completions` with `Authorization: Bearer <key>`.

### Letting the AI read images

The **Image** button at the bottom left of the chat lets you attach one picture: a class schedule, a meeting invite, a chat log, a notice screenshot or a handwritten note all work. A thumbnail and the file size appear above the input box; on send, the image and the text go to the model together.

Image processing: read the dimensions to compute a sampling rate before decoding (to avoid OOM on large images), correct orientation using EXIF, scale the long edge down to 1400px, start at JPEG quality 80 and step it down whenever the file exceeds 900 KB, then embed it as `data:image/jpeg;base64,...` in an `image_url` multimodal message. Images are never written to disk and exist only for that one request.

**The model must support visual input.** A text-only model returns 400 when it receives an image; the client recognizes this case and says "this model cannot read images", then puts both the image and the text back into the input box so you can switch models and just hit send again. Common vision models: `glm-4v-flash` (Zhipu, free), `qwen-vl-max` (Qwen), `gpt-4o-mini` (OpenAI), `moonshot-v1-8k-vision-preview` (Kimi). These are available as quick-select blocks on the settings page: one tap fills in the model name.

## Data and privacy

- Event data is stored locally as JSON in SharedPreferences (`schedule_store`); no network access, no uploads
- The AI feature's API key is stored locally only (`schedule_ai`); it is not committed, not uploaded and not logged; chat content is sent directly to the provider you configure
- Only 6 permissions: `INTERNET` (AI only), `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `VIBRATE`, `WAKE_LOCK`; no storage, location, contacts, camera or microphone
- The repository has been scanned for credentials: no hardcoded keys, no email addresses, no server endpoints

## Versions

- **0.0.3** — AI chat accepts image uploads (class schedules / notice screenshots read directly into events); models without vision support are called out explicitly with alternatives; the AI chat and settings pages were polished against a ten-item interaction checklist (four-state send button, example prompts, three-dot breathing animation, retryable failures, undo after adding, draft preservation, connection test, key visibility toggle). See [CHANGELOG.en.md](CHANGELOG.en.md)
- **0.0.2** — Added an "Ongoing" popup notification (progress bar + countdown + end button); fixed the selected date shifting when paging months and category color changes not reaching every event; the category palette became a brightened 12-color semantic palette with a custom color picker and "Recompute colors". See [CHANGELOG.en.md](CHANGELOG.en.md)
- **0.0.1** — First public release. Pure native Java rewrite; the month page switched to the swipe-up panel interaction; the package moved from `com.moshang.trip` to `com.moshang.schedule` (this is a new app, so old data must be exported and re-imported)

## License

[GNU General Public License v3.0](LICENSE) © 2026 BEAVER-fishcake · [github.com/BEAVER-fishcake](https://github.com/BEAVER-fishcake)

This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for details.

> If you distribute compiled artifacts (APKs), you must also provide the complete corresponding source code for that version, as required by GPL-3.0.
