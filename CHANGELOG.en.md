# Changelog

> English version. The original Chinese version is [CHANGELOG.md](CHANGELOG.md).

Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); version numbers follow [Semantic Versioning](https://semver.org/).

## [0.0.3] — 2026-11-10

### Added

- **AI chat accepts image uploads**
  Pick an image with the **Image** button at the bottom left of the chat (class schedule screenshots, meeting invites, notices, handwritten notes — all work). The long edge is scaled down to 1400px and the image is sent along with the text so the model can read the arrangements in it into events; results are still previewed before being written. The image is sent only in that one request — it is not written to disk, not logged, and not stored in any database.

- **Models without vision support are called out explicitly**
  A text-only model rejects an image with 400. The client classifies this failure separately, tells the user clearly "this model cannot read images", lists vision-capable alternatives (`glm-4v-flash` / `qwen-vl-max` / `gpt-4o-mini` / `moonshot-v1-8k-vision-preview`), and puts both the image and the text back into the input box — switch models and just hit send, no need to pick the image again.
  Wrong API key, missing model, exhausted quota and rate limiting are still reported as ordinary errors and are not misclassified as "cannot read images".
  New file `ImageUtil.java`; changes to `AiClient.java`, `AiChatActivity.java`, `AiSettingsActivity.java`.

### Changed

- **AI chat page interaction polish** (checked item by item against a ten-point list: instant feedback / skeleton screens / undo / empty-state guidance / inline validation / progressive disclosure / sensible defaults / preserved input / recoverable errors / explicit completion state)

  - The send button now has four states: default, pressed bounce, "..." while sending, and disabled/greyed out when empty. It is fixed at 64dp wide so changing its label no longer makes the row jump
  - The empty state offers three clickable examples; one tap fills the input box so you do not have to figure out how to phrase things
  - Waiting for a reply now uses a three-dot breathing animation instead of a static "Thinking..."; with an image attached the text changes to "Looking at the image"
  - On failure the reason plus a **Retry** button are shown; the original text and image are already put back, and one tap resends without creating a second user bubble
  - After "Add to calendar" the result summary replaces the message, with **View events / Keep adding / Undo**; Undo removes the entries that were just written
  - Input text is saved as a draft when leaving the page and restored the next time you open it
  - Focused input uses a double-ring outline in the primary color (1dp solid inner + 1dp at 33% opacity outer) instead of the system default glow
  - The attachment bar appears/disappears with a `TransitionManager` height transition; new bubbles fade in with a slight upward motion
  - The send and image buttons are locked while an image is being processed; on failure it says plainly "Try another image"

- **AI settings page interaction polish**

  - Show/hide toggle next to the API key, so typos are visible immediately
  - New **Test connection**: sends a ping with the currently entered endpoint, key and model, and shows success or the specific failure reason right there — no need to go back to the chat page to try it
  - Before saving, the endpoint must start with `http` and the model name must not be empty; errors appear on the corresponding field instead of in a dialog

## [0.0.2] — 2026-11-02

### Added

- **"Ongoing" popup notification**
  When an event starts, a persistent notification appears, styled like a system-level class reminder:

  ```
  Ongoing · Advanced Mathematics
      SB-201 · ~60 min left · ends 12:50
      [######------------------]        <- progress bar
      [End reminder]
  ```

  - The progress bar fills in proportion to how much of the event has elapsed
  - A live countdown in the top right uses `setUsesChronometer` + `setChronometerCountDown`, so the system ticks it itself and the notification does not have to be reposted constantly
  - **End reminder** button: dismisses the notification and cancels the event's remaining alarms for that day
  - The small icon is tinted with the event's category color
  - A separate channel "Ongoing events", distinct from "Event reminders", so it can be turned off without affecting advance reminders
  - Dismissed automatically when the event ends

  Alarms were split from one kind into three: `remind` (advance reminder) / `begin` (start) / `end` (finish); `ReminderReceiver` dispatches on `kind`, and `Store.cancel()` cancels all three kinds and dismisses the notification.
  Files affected: `Store.java`, `ReminderReceiver.java`

- **Category colors matched automatically by name**
  When creating a category, typing its name picks a semantic color automatically, e.g. "Workout" -> green, "Meeting" -> blue, "Doctor" -> rose, "Credit card payment" -> gold. Once you pick a swatch manually, it is no longer overwritten automatically.

- **Custom color picker**
  **Custom color...** at the bottom of the palette: hue / saturation / brightness sliders, a live preview and a hex value, for any RGB color. New file `ColorPickerSheet.java`.

- **"Recompute colors" in category management**
  Re-matches every category color by name and syncs it to all events, for fixing historical data where colors and categories disagree. It overwrites manual choices and asks for confirmation first.

### Fixed

- **Selected date shifted when paging months**
  After selecting a day and paging left/right, the selection highlight jumped to the same day number in the new month (select Oct 30, page to Nov, and it becomes Nov 30; with large day numbers it was also clamped to the end of the month).
  Cause: `onMonthChanged()` called `relocateSelection()`, which moved the selected day-of-month into the new month. That call has been removed — paging only switches the view, the selected date stays put.
  File affected: `MainActivity.java`

- **Changing a category color only recolored some events**
  Each event object stored its own copy of the color (`Event.color`) and rendering read that copy; changing a category color only synced events whose category name matched exactly, so events imported earlier or whose category had been renamed kept the old copy — it looked like "only one of them changed".
  All four render paths (month-grid event dots, month-view card stripes, day-view event blocks, week-view event blocks) now query the category live via `Store.colorOf(e)`.
  Files affected: `Store.java`, `AgendaAdapter.java`, `DayView.java`, `WeekTimelineView.java`

### Changed

- **Category palette rebuilt as a brighter 12-color semantic palette**
  The old 9-color low-saturation greyish palette was hard to tell apart and carried no meaning. There are now 12 scenario-based colors, about 12% brighter:

  | Meaning | Example keywords | Color |
  |---|---|---|
  | Work | meeting / shift / project / client / overtime | `#4A86D8` blue |
  | Study | class / exam / homework / thesis | `#7C7EE8` indigo |
  | Sport | workout / running / swimming / yoga | `#35BE7F` green |
  | Life | daily / chores / shopping / cooking | `#2FB9BC` teal |
  | Important | urgent / due / deadline | `#E85F5F` red |
  | Health | doctor / checkup / follow-up / medication | `#E76AA0` rose |
  | Social | party / dinner / birthday / team event | `#F0922F` orange |
  | Travel | flight / train / hotel / trip | `#47AFE3` sky blue |
  | Finance | bill / payment / repayment / reimbursement | `#D9AB3C` gold |
  | Family | parents / kids / relatives | `#C08A52` brown |
  | Entertainment | movie / game / series / relax | `#9E7AE0` purple |
  | Other | (fallback when no keyword matches) | `#8C97A6` grey |

  Upgrades migrate automatically: colors on the old palettes (the 9-color palette from 0.0.1 and the first 12-color palette in early 0.0.2) are remapped by category name; manually chosen colors are untouched. Migration flag: `cat_palette_v3`.

## [0.0.1] — 2026-10-30

### Added

- Pure native Java rewrite, no Gradle and no third-party dependencies
- Five custom-drawn views: year / month / week / day / agenda
- Month page swipe-up panel: the panel rises to cover the calendar, and at the end only the selected date's row remains
- Lunar calendar and solar-term engine (1900–2100)
- Repeating events, all-day events, reminders (on time / 5, 15, 30 min or 1 hour early)
- Category management with drag reordering, 9 theme colors, light/dark following the system
- AI add event (OpenAI-compatible endpoints)
- Import (JSON / regex-parsed text), export (JSON), search, home-screen widget

### Changed

- Package moved from `com.moshang.trip` to `com.moshang.schedule` (this is a new app; old data must be exported and re-imported)
