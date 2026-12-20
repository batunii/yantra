# Component audit: things that look alike but are built more than once

> **The rule (the user's).** Things that look alike come from one component. Changing how they look
> should mean changing one place, not several copies of the same thing.
>
> **Scope.** This sweep covers every screen under `app/src/main/java/ie/shoonya/yantra/`, plus
> `res/drawable` for the glyphs. Paths below are relative to that package. Line numbers are from
> 2026-12-20. Other agents are editing `ui/node`, `ui/home/WeekHome.kt`, `ui/smart`,
> `ui/components`, `widget/`, `web/`, `relay/` and `ui/pair` right now, so re-grep a line before
> acting on it.
>
> **How to read it.** Findings are ordered by how much a user would notice. **Effort** is S (under
> half a day), M (a day or two) or L (several days, with on-phone checks). Before you start one, read
> [design-system.md](design-system.md) and [design-system-conflicts.md](design-system-conflicts.md);
> several findings here are the *structural* cause of a C-entry there.
>
> **Already in flight.** The task-row agent has added `ui/components/TaskRow.kt`. It has
> `TaskRowBody` (title of up to two lines, `TitleStrike`, the lead and trailing slots, `MetaLine`) and
> `TaskGlyph` (26dp, three states, priority frame, swipe trace). The list page and smart-list rows
> (`TextualBlockRow`) and the Week's `TaskLine` already use them, and `rowMetaParts` (`ui/format/RowMeta.kt`)
> decides which chips appear. Its KDoc says it does **not** own the glyph's column, the in-progress
> band, the swipe or the drag. Each finding is tagged:
>
> - **[task-row agent]**: that agent is doing it now. Don't start it.
> - **[after task-row]**: it touches the same files. Do it as a follow-up once that agent lands.
> - **[free]**: no current agent owns the files involved.

---

## R1. A task is drawn by nine different rows (partly in flight)

**Status (2026-12-20):** **Partly.** #1–#8 and the page band glyph are on `TaskRowBody` / `TaskGlyph` (`RowDensity` added; rail, Stats, Search tasks moved; Archive and the calendar day list keep `Line`, whose `struck` is now the pen). **Waiting: widgets** for #9.

**What's duplicated:** how a task looks in a list.

**Where**

| # | Row | Location | Glyph | Title | Under the title | Strike |
|---|---|---|---|---|---|---|
| 1 | List and page rows | `TextualBlockRow`, `node/NodePageScreen.kt:2735`, via `TaskRowBody` | 26 | 2 lines, 15 | `MetaLine` | `InkStrike` |
| 2 | Smart list | `smart/SmartListScreen.kt:234` `SmartTaskRow`, which wraps #1 | 26 | as #1 | as #1 | as #1 |
| 3 | Week | `home/WeekHome.kt:1034` `TaskLine`, now `TaskGlyph`, with its own `Lead` and `Line` (:988, :1001) | 26 | 1 line before, `TaskRowBody` now | `WhereMark` (:1219) | `InkStrike` |
| 4 | Calendar rail | `calendar/TaskRail.kt:208` `RailRow` | none | 2 lines at **14.5** `body` W500 | "planned N×" at 11 | none |
| 5 | Stats breakdown | `focus/StatsScreen.kt:852` `BreakdownRow` | `YantraCheckbox` at **20**, direct | 1 line at **15.5** `card` | duration | none |
| 6 | Search results | `search/SearchScreen.kt:270` `ResultRow` | none | 2 lines at 15 | snippet plus a plain dim "where" string (:312) | done shows as **muted**, not struck |
| 7 | Archive | `archive/ArchiveScreen.kt:159` `ArchivedRow` | none, uses `Line` | `Line` | "finished N days ago" | none |
| 8 | Calendar day list | `calendar/CalendarScreen.kt:758` `DayRow` | none; a 60dp hour column, "due" for an untimed task | `Line` | "until 14:00" | none |
| 9 | List widget | `widget/ListWidget.kt:~816` `TaskRow` (Glance) | drawable glyph (`m.box`) | 1 line | one meta `Text`: date · `#labels` · list | `LineThrough` |
| also | Page-band title glyph | `NodePageScreen.kt:1919` | `YantraCheckbox` at **30** | page title | | |

**How they differ today**

- A done task is struck with ink in #1 to #3, struck with a line in #9, and only greyed in #6.
- The glyph comes in 26, 20 and 30 sizes. C24 allows only 26 and 20, so the band's 30 is off the
  system.
- Where a task lives is drawn four ways:
  - `WhereMark`, a dot plus a lerped name (#3);
  - a plain dim string (#6);
  - a list chip with a dot (#2, via `rowChips`);
  - inline meta text (#9).
- The rail's title is 14.5 W500, where every other row is 15.

**Proposal.** Keep `TaskRowBody` and `TaskGlyph` (`ui/components/TaskRow.kt`) as the one task row,
and add a `density: RowDensity = Regular | Compact` parameter. Compact means the 20 glyph, one line
and no chips.

- Move #4 onto `TaskRowBody` with no glyph slot (the rail arms; it doesn't tick).
- Move #5 onto `Compact`.
- Move #6's task hits onto `TaskRowBody`, with `struck` instead of muted, and the "where" through
  `WhereMark`.
- #7 and #8 can stay on `Line`, but their done state should use `TitleStrike`.
- Snap the band glyph to 26, or name a third "page title" size in the system.
- #9 cannot share Compose code; see R2.

**Risk:** the rail's drag and the search highlight marks have to go through the slots. Search's
`marked()` returns an `AnnotatedString`, which `TaskRowBody` already accepts.

**Effort:** M. #1 to #3 are **[task-row agent]**; #4 to #8 and the band glyph are **[after
task-row]**.

## R2. The widget works out a row's facts a second time

**Status (2026-12-20):** **Resolved (app side)** by the shape rule: `rowMetaParts` (`ui/format/RowMeta.kt`) is the one pure function that turns a task into its row line, and `rowMetaText` gives notifications the same words. The widget is to call it (widget agent).

**What's duplicated:** turning a task into what its row says.

**Where**

- The app: `rowChips` (`components/RowContext.kt:287`) plus `chipFor` / `chipForKind`
  (`components/Chips.kt:40-140`).
- The widget: `buildRows` (`widget/ListWidget.kt:282-327`) plus the meta assembly in `TaskRow`
  (:773-790 and :900-945).

**How they differ today**

- **Overdue.** The app colours only the date chip. The widget colours a bell mark and the date
  text, and treats a deadline as overdue from the day before (`todayStart + DAY_MS`, :318).
- **Order.** The app goes date, then person, then tags in their hue with a `Label` mark, then the
  rest. The widget goes date, then `#name` tags (capped at two), then the list name. It has no
  person and no priority chip.
- **Hiding.** `hideTodayDue` and the pinned-tag filter run again in the widget; the app has its own
  `planRow` / `RowGrammar`.

**Proposal.** A pure, Compose-free `RowFacts` (new `data/filter/RowFacts.kt`, beside `Salience`)
holding:

- `due: DateFact?` and `deadline: DateFact?`, each with a label, a status and `overdue`;
- `priority: String?`;
- `person`;
- `tags: List<TagFact>`;
- `list: ListFact?`;
- `workspaceHue`;
- `reminder: Boolean`.

It is computed once from node, values and grammar. `rowChips` maps `RowFacts` to `ChipData`. The
widget maps `RowFacts` to its Glance texts. Both read the same order and the same overdue rule.

**Risk:** widget unit tests (`groupToday`, `buildRows`) pin the current output. Migrate them to
`RowFacts`.

**Effort:** M. **[after task-row]** and after the widget agent; it touches `RowContext.kt`,
`Chips.kt` and `ListWidget.kt`.

## R3. Priority colour follows three different rules

**Status (2026-12-20):** **Partly.** `priorityLevel` / `priorityInk` (`RowContext.kt`) and `TaskGlyph(priority = name)` are in; the Week and list/page rows use them. **Waiting: widgets** (`ListWidget.kt:332` `priorityColors[...]` → `priorityLevel`).

**What's duplicated:** how a task's priority becomes its frame colour.

**Where**

- Week: `home/WeekHome.kt:1167-1170` maps the name: `"high"` gives `y.overdue`, `"medium"` gives
  `y.warning`.
- List and page: `node/NodePageScreen.kt:3160` uses `chips.firstOrNull { it.isPriority }?.color`,
  which is the **select option's stored colour** (`components/Chips.kt:89`).
- Widget: `widget/ListWidget.kt:309` uses `priorityColors[name]`, the raw stored colour, with no dark
  twin (C26, not done).

**How they differ today.** The same High task can be crimson on the Week and the option's own hue on
its list, while the widget draws the light-theme value on a dark widget.

**Proposal.** `fun priorityInk(name: String?, dark: Boolean): Color?` in
`ui/components/RowContext.kt`, keyed on the canonical option name and returning the `YantraInk`
crimson or amber. Change `TaskGlyph`'s parameter from `frameTint: Color?` to `priority: String?`, so
hosts cannot invent a rule. The widget calls the same function through `palette.ink { … }`.

**Risk:** low. A user who recoloured the High option loses that colour on rows, but the system
already says priority is crimson or amber.

**Effort:** S. **[after task-row]**: it changes `TaskRow.kt`'s signature.

## R4. Swipe-to-start is written three times

**Status (2026-12-20):** **Done.** `components/SwipeToStart.kt`; the Week, list/page rows and the page glyph share it (needs a check on the phone).

**What's duplicated:** the rightward swipe that marks a task in progress.

**Where**

- `home/WeekHome.kt:1050-1085`: `awaitEachGesture` with `awaitHorizontalTouchSlopOrCancellation` and
  `horizontalDrag`.
- `node/NodePageScreen.kt:3092-3150`: `detectHorizontalDragGestures` plus `handOverRing`.
- `node/NodePageScreen.kt:~1880-1917`: the page band's title glyph, with its own
  `bandSwipe`, `bandCommit` and `bandArmed`.

All three hard-code the 72dp commit, the 1.25× ceiling, spring 0.7 and the haptic tick.

**How they differ today**

- Only the page hands the ring over (`handOverRing`). On the Week, the traced ring springs back to 0
  after commit and the state then pops in.
- The Week claims only rightward slop, so a leftward drag reaches the pager. The page claims any
  horizontal drag.

**Proposal.** A new `ui/components/SwipeToStart.kt` with:

- `rememberSwipeToStart(key, inProgress, onToggle, rightOnly = true): SwipeToStartState`;
- `Modifier.swipeToStart(state, enabled)`;
- `state.progress: () -> Float` for `TaskGlyph`;
- `state.offset` for a band (R5).

**Risk:** this is gesture code; check it on the phone. The task-row KDoc explicitly leaves it to the
hosts.

**Effort:** M. **[after task-row]**.

## R5. The in-progress wash has three implementations

**Status (2026-12-20):** **Done.** `Modifier.startedWash` + `WashJoin` in `ListSurface.kt`; the Week, `ListGroupRow` and the page `Wrapper` share it.

**What's duplicated:** the `startedWash` band behind a task you are on.

**Where**

- `components/ListSurface.kt:52-63` `ListGroupRow`: a static background at radius surface.
- `node/NodePageScreen.kt:2525-2560`: a static background, with joined corners (`WashJoin`) and a
  `WASH_LEAD` of 10.
- `home/WeekHome.kt:1095-1125`: `drawBehind`, animated 220 / 160 ms, inset `PAGE_MARGIN - 10.dp`,
  following the swipe, with the row growing from 48 to **64**dp (:1129).

**How they differ today.** On the Week the wash fades in and the row grows. On a list it appears
at once and the row doesn't change height. Only the page joins neighbouring washes.

**Proposal.** `Modifier.startedWash(started: Boolean, join: WashJoin = NONE, swipe: (() -> Float)? =
null)` in `ListSurface.kt`. It animates the way the Week does, everywhere.

**Risk:** the list page's `arrives()` and placement springs; recomposition (keep it reading in
draw).

**Effort:** S to M. **[after task-row]**.

## R6. Dates: four "Today / Tomorrow" functions and 20 format patterns

**Status (2026-12-20):** **Partly.** `ui/format/Dates.kt`; every app call site moved, `WeekModel.dayName/dayDate/weekSpan` and the calendar's inline span deleted (week-title bug fixed, tested). `dateLabel` / `dateTimeLabel` / `deadlineLabel` in `Common.kt` remain as one-line delegates for the widget. **Waiting: widgets.**

**What's duplicated:** turning a date into words.

**Relative-day functions**

- `components/Common.kt:295` `dateLabel`: "Today", or "**Dec 21**" (`MMM d`), or "Dec 21, 2027".
- `calendar/WeekModel.kt:52` `dayName` and :65 `dayDate`: "Tomorrow" with "Mon **21 Dec**", or
  "Monday" with "21 Dec".
- `archive/ArchiveScreen.kt:185` `finishedLabel`: "today", "yesterday", "N days ago", or "Dec 2026".
- `components/DueSheet.kt:148`: "Today" and "Tomorrow" presets.

**Patterns** (`ofPattern`), many of them identical:

| Pattern | Locations |
|---|---|
| `"EEE d MMM"` | `node/MeetingDetails.kt:50`, `node/EventBlockRow.kt:41`, `calendar/CalendarScreen.kt:97` |
| `"EEEE d MMMM"` | `components/Sheets.kt:236`, `calendar/TimelineView.kt:185`, `calendar/CalendarScreen.kt:123`, `home/WeekHome.kt:~631` |
| `"EEEE d MMM"` | `home/HomeScreen.kt:675`, `widget/ListWidget.kt:593` |
| `"MMM yyyy"` | `archive/ArchiveScreen.kt:196`, `calendar/CalendarScreen.kt:96` |
| others | `"EEE d MMM yyyy"` (`EventSheet.kt:364`), `"MMM d, HH:mm"` (`focus/FocusScreen.kt:769`), `"d MMM yyyy"` with `Locale.ENGLISH` (`data/filter/RuleForm.kt:479`), `"EEE d"` (`widget/CalendarWidgetModel.kt:246`) |

**How they differ today**

- **Day and month order.** A row's due chip says "Dec 21" and focus history says "Dec 21, 14:00",
  while the Week heading, the calendar and event rows say "21 Dec". The same date reads in two
  orders on screens one tap apart.
- **Week span bug.** The calendar's week title builds its span inline
  (`CalendarScreen.kt:119`: `"${first.dayOfMonth} – ${last.format(WEEK_END)}"`). Across a month end
  it gives "28 – 3 Jan", where `weekSpan` (`WeekModel.kt:106`) gives "28 Dec – 3 Jan".

**Proposal.** A new `ui/format/Dates.kt` holding:

- `relativeDay(d, today)`;
- `short(d)`, giving "21 Dec", or "21 Dec 2027" in another year;
- `withWeekday(d)`;
- `long(d)` and `spoken(d)`;
- `monthYear(d)`;
- `weekSpan(week)`, moved from `WeekModel`;
- `ago(d)`.

`dateLabel` and `dayName` become one-line delegates, then are deleted once their callers have moved.

**Risk:** unit tests on `dateLabel` and the widget labels assert "Dec 21". Pick the day-first order
(the majority, and DESIGN's examples) and update the tests.

**Effort:** M. The file itself is **[free]**; the call sites wait for their owners.

## R7. Clock times: six hard-coded "HH:mm" against six localized ones

**Status (2026-12-20):** **Partly.** `Clock` in `ui/format/Dates.kt`; every app `"HH:mm"` and `ofLocalizedTime` replaced. **Waiting: widgets** (`CalendarWidgetModel.kt:138-140`).

**What's duplicated:** formatting a time of day.

**Where**

- **24-hour always (`"HH:mm"`):**
  - `calendar/CalendarScreen.kt:124` and :593;
  - `home/WeekHome.kt:~632` `CLOCK`;
  - `home/HomeScreen.kt:882` `CLOCK_FMT`;
  - `node/EventBlockRow.kt:42`;
  - `node/MeetingDetails.kt:51`.
- **Localized (`ofLocalizedTime(SHORT)`):**
  - `components/Common.kt:307`;
  - `calendar/EventSheet.kt:365`;
  - `components/DueSheet.kt:130`;
  - `reminders/ReminderReceiver.kt:212` and :328;
  - `settings/NotificationSettings.kt:70`.
- **A third rule of its own:** `widget/CalendarWidgetModel.kt:138-140` and :387, `h:mm` plus a
  meridiem.
- The time picker reads `is24HourFormat` (`Sheets.kt:380`).

**How they differ today.** On a 12-hour phone, the Week, the calendar list, event rows and Home's
Next say "14:00". The due chip, the event sheet, reminders and the calendar widget say "2:00 PM".

**Proposal.** `Clock.format(time: LocalTime, context)` in `ui/format/Dates.kt`, honouring
`DateFormat.is24HourFormat`, plus `Clock.range(a, b)`. Every hard-coded "HH:mm" constant is deleted.

**Risk:** gutter widths on the timeline and Week (the 60dp `HOUR_COLUMN`) need checking with "12:30
PM".

**Effort:** S to M. **[free]** to write; call sites follow R6.

## R8. Durations: 90 minutes is spelled four ways

**Status (2026-12-20):** **Done.** `ui/format/Durations.kt` ("1h 30m"); `durationLabel`, `bookedWords`, `lengthWords`, `lengthLabel` deleted or delegating, `minutesWords` delegates, Stats' hand-parsed spoken form replaced.

**What's duplicated:** formatting a length of time.

**Where**

| Function | Location | 90 min | 120 min |
|---|---|---|---|
| `durationLabel` | `components/Common.kt:326` | "1h 30m" | "2h **0m**" |
| `bookedWords` | `home/HomeScreen.kt:885` | "1h 30m" | "2h" |
| `lengthWords` | `node/MeetingDetails.kt:371` | "1h 30m" | "2 hours" (45 gives "45 min") |
| `lengthLabel` | `calendar/EventSheet.kt:401` | "90 min" | "2 hours" |
| `minutesWords` | `data/filter/RuleForm.kt:473` | "1 h 30 min" | "2 h" |
| Stats `Figure` | `focus/StatsScreen.kt:735` | "1h 30m" | as `durationLabel`, plus "123h" past 100 hours, and a hand-parsed spoken form |

**Proposal.** In `ui/format/Durations.kt`:

- `short(minutes)` gives "1h 30m" or "2h";
- `words(minutes)` gives "1 hour 30 min";
- `spoken(minutes)` is for accessibility.

`sessionClock` stays as the running clock.

**Risk:** `RuleForm` lives in `data/` and is unit-tested, so put the pure part in `data/format/` and
import it from `ui`.

**Effort:** S. **[free]**.

## R9. A value chip has nine looks (the "pill inside a task, square outside" question)

**Status (2026-12-20):** **Resolved** by the shape rule (design-system.md, "Shape means"): round pill = tap to change (page, filters); square chip = needs you (overdue, today, "You" in shared), drawn only by `MetaLine`; everything else on a row is text. Done meanwhile: the row chip's dot is round (as `WorkspaceDot`); `SelectionChip` is `NeutralChip(enabled)`. `CaptureChip` waits for widgets.

**What's duplicated:** the small chip that shows a value.

**Where**

| Chip | Location | Shape | Padding | Dot | Pressed? |
|---|---|---|---|---|---|
| `PropertyChip` (row) | `components/Common.kt:128` | **tiny 4** | 8 / 2 | square, tiny | no |
| `PropertyPill` (task page header) | `node/PropertyPills.kt:~560` | **capsule** | 10 / 5 | **round** | yes |
| `LabelChip` (property sheet) | `node/PropertyPills.kt:381` | capsule | 10 / 5 | n/a | yes |
| `EventWhenChip` | `node/EventBlockRow.kt:261` | tiny 4 | 8 / **4** | n/a | no |
| `AllDayChip` | `calendar/TimelineView.kt:1068` | capsule | 8 / 4, compact 5 / 2 | n/a | yes |
| `CaptureChip` | `widget/QuickAddActivity.kt:311` | capsule | 11 / 6 | n/a | yes |
| `NewListChip` | `components/ListSuggestions.kt:238` | hand-rolled | n/a | n/a | n/a |
| `DurationChip` | `focus/FocusScreen.kt:346` | card radius | n/a | n/a | n/a |
| `SelectionChip` | `node/NodePageScreen.kt:3763` | a copy of `NeutralChip` with its own 0.38 disabled alpha (:3733) | | | |

**How they differ today.** The same Due date, the same tag and the same colour are a square-cornered
tag on the row and a capsule on the task page, with a square dot in one and a round dot in the
other. That is exactly what the user asked about.

**Proposal.** One `ValueChip(chip: ChipData, onClick: (() -> Unit)? = null, size: Row | Header)` in
`components/Common.kt`. Pressing changes only the hit target (`minimumInteractiveComponentSize`),
never the shape.

The shape needs a system decision, because C21 says "read-only tag = tiny" and the key law says a
pressed thing is a capsule. Recommend one shape for a value wherever it appears. Then:

- `PropertyPill` and `LabelChip` call `ValueChip(size = Header)`;
- `EventWhenChip` and `AllDayChip` become `ValueChip` with a neutral style;
- `SelectionChip` becomes `NeutralChip`.

**Risk:** the header's taps (menus anchored to the pill) must keep their anchor.

**Effort:** M. **[after task-row]** for `PropertyChip`; `PropertyPills.kt` is not that agent's file,
but `ui/node` is busy.

## R10. A label or workspace colour is resolved 24 times

**Status (2026-12-20):** **Partly.** `YantraColors.label / labelText / labelWash` in `theme/YantraColors.kt`; every app copy and `whereInk`'s second recipe replaced. **Waiting: widgets** (`WidgetChips.kt:108`, `CalendarWidget.kt:742`, `ListWidget.kt`).

**What's duplicated:** turning a stored label or workspace colour into an on-screen colour.

**Where.** `Color(LabelPalette.display(x, isDark))` is written by hand in 15 files:

- `HomeScreen.kt:528`, :782 and :1060;
- `Running.kt:334` and :344;
- `EventBlockRow.kt:69` and :71;
- `TimelineView.kt:689` and :702;
- `SettingsScreen.kt:214` and :245;
- `ListWidget.kt:802`, :910 and :941;
- `MeetingDetails.kt:96`, `SmartListScreen.kt:245`, `EventSheet.kt:335`, `StatsScreen.kt:482`,
  `ListGlyph.kt:92`, `Common.kt:112`, `Sheets.kt:741`, `WeekHome.kt:1228` and
  `CalendarWidget.kt:735`.

The text ink derived from that colour comes in two recipes:

- `chipStyleFor` (`Common.kt:117`) lerps toward white by 0.45 on dark and toward black by 0.35 on
  light;
- `whereInk` and `WhereMark` (`Page.kt:950` and :961) lerp 62% from muted toward the colour.

**How they differ today.** One tag colour shows two different text tints: in a row chip, and in
the list name beside it.

**Proposal.** In `theme/YantraColors.kt`, add:

- `fun YantraColors.label(stored: Long?): Color?`;
- `labelText(stored)`, the one text recipe;
- `labelWash(stored)`, the chip ground at 14% / 20%.

Glance gets the same three as `WidgetPalette.label(...)`.

**Risk:** none visible if the chip recipe is kept. Deciding between the two text recipes is a
design call.

**Effort:** S. **[free]**: it only adds to theme. Migrating call sites comes later.

## R11. Title type styles are copied by hand at 13 sites

**Status (2026-12-20):** **Done.** `YantraTextStyles` in `Theme.kt`; the components and the hand copies read it.

**What's duplicated:** the size, weight and tracking of display titles.

**Where**

- **The 32 hero:** `ScreenTitle` (`Page.kt:139`) is copied in `HomeScreen.kt:912`,
  `WeekHome.kt:483` and `FocusScreen.kt:382`. Each sets 32 / W800 / −0.8 / lh 38 itself.
  `SignInScreen.kt:1077` puts the device code at the same size.
- **The 24 screen:** `Heading(large)` (`Page.kt:214`) and `Stat` (`Page.kt:621`) are copied in
  `FocusScreen.kt:730`.
- **The 22 title:** four sites, four treatments:
  - `NodePageScreen.kt:3042`: display face, −0.3, lh 28;
  - `StatsScreen.kt:831`: display face, no tracking;
  - `SmartListBuilder.kt:349`: the **text** face;
  - `MeetingDetails.kt:138`: the **mono** face.
- **The 19 sheet title:** `SheetTitle` (`Sheets.kt:131`) and `BarTitle` (`Chrome.kt:313`) are two
  copies of one style. `InkScreen.kt:617` and :629, and `EventSheet.kt:237` and :249 (no tracking),
  set it again.

**How they differ today.** Small tracking and face differences, the biggest being the meeting
title in mono. Any future change to the hero has to be made in four places.

**Proposal.** `object YantraTextStyles { hero; screen; title; sheetTitle; card; row }` in
`theme/Theme.kt`. Each is a full `TextStyle` with its face, weight, tracking, line height and
`tnum`. The components read these styles, and so do the four hand copies.

**Risk:** low.

**Effort:** S. **[free]** for Theme; call sites follow their owners.

## R12. The small mono "instrument" label, ten times with five trackings

**Status (2026-12-20):** **Done.** `YantraTextStyles.instrument`; `SlotKey` in `ink/InkParts.kt`; `MeetingDetails`' field names are `SectionLabel`. Left: the page bar's running-clock readout (12sp, its own key).

**What's duplicated:** the mono caption used for labels and readouts.

**Where.** 15 call sites set `YantraMono` with `YantraType.caption` by hand. Tracking by site:

| Tracking | Sites |
|---|---|
| 1.4 | `SectionLabel` (`Common.kt:235`) |
| 0.8 | `MeetingDetails.kt:342` (uppercase); `ink/PenKit.kt:378` and `ink/InkDock.kt:320`, which are the **same slot-label block** twice, at different stroke sizes (30×16 and 28×12) |
| 1.2 | `Running.kt:203` and :549 |
| 1.0 | `CalendarScreen.kt:623`, `FocusScreen.kt:609` |
| 0.5 | `NodePageScreen.kt:1793` (at `section` size) |
| other | `NodePageScreen.kt:3449`, the ink title in uppercase |

**Proposal**

- A `YantraTextStyles.instrument` style (mono caption W700, tracking 1.4, per C37), used at each of
  these sites.
- A shared `SlotKey(slot, on, onClick, strokeSize)` in `ink/InkParts.kt` for the PenKit and dock
  copies.
- `MeetingDetails.kt:342` should be a `SectionLabel`. C7 says it is; the code still hand-rolls it.

**Effort:** S. **[free]**, except the `ui/node` sites.

## R13. Five top bars

**Status (2026-12-20):** **Done.** `TopBar` (with `BAR_INSET`) now draws the page bar, the smart-list header and Focus; Ink uses `BAR_INSET`.

**What's duplicated:** the bar with Back at the top of a screen.

**Where**

- `TopBar` (`components/Chrome.kt:283`): 12 / 6 padding. `PageHeader` uses it on eight screens.
- Hand-rolled copies:
  - `smart/SmartListScreen.kt:117`: 12, with top 6 and bottom 12;
  - `focus/FocusScreen.kt:210`: 12 / 6, on the `NavCircle` itself;
  - `node/NodePageScreen.kt:~1690` `PageBand`: **`PAGE_MARGIN` 22**, with 10 / 10;
  - `ink/InkScreen.kt:600`: `YantraSpace.m`, at `INK_BAR` height.

**How they differ today.** On a task page, Back sits 10dp further in from the edge than on every
other screen, and the band is 8dp taller.

**Proposal.** `TopBar` gains a `below` slot (the smart list's eyebrow; this is C8's open item) and
keeps its single `trailing` key (C16). `PageBand`, the smart-list header and Focus then use `TopBar`;
Ink may keep its fixed-height bar, but should use `TopBar`'s horizontal inset.

**Risk:** the page band folds and holds the running clock, so its fold animation must survive.

**Effort:** M. **[after task-row]** and after the smart-list agent (`NodePageScreen`,
`SmartListScreen`).

## R14. About 16 round icon keys built by hand

**Status (2026-12-20):** **Partly.** `IconKey` / `KeyFill` in `Chrome.kt`; `NavCircle`, `BarKey`, `MonthKey`, the builder's ×, DueSheet's ×, the rail chevron, Stats' play, `TransportKey`, the send key and Home's settings disc use it. Left on purpose: Focus's 76dp animated pause, `IconCell` (a radio), timeline handles, ink keys.

**What's duplicated:** a mark in a circular press area.

**Where.** Each is a `clip(CircleShape).clickable` box built at the call site:

- **Bare:**
  - `TaskRail.kt:287` (48, Medium, dim);
  - `SmartListBuilder.kt:511` and :557 (48);
  - `HomeScreen.kt:1014` (48) and :804 `IconCell`;
  - `components/Sheets.kt:354` `MonthKey` (**40**, **Small**);
  - `DueSheet.kt:174`;
  - `StatsScreen.kt:930`;
  - `SettingsScreen.kt:203`;
  - `TimelineView.kt:608`, :901 and :989.
- **Filled `accentFill`:**
  - `components/Running.kt:693` `TransportKey` (48);
  - `components/ListSurface.kt:174` send (40 drawn in 48);
  - `focus/FocusScreen.kt:612` pause (76).
- **Ink:** `InkParts.kt:233` `CustomInkKey` and `InkDock.kt:265` `WidthDot`.
- **In the kit:** `NavCircle` (`Chrome.kt:87` and :118, 38 on `tileWarm`) and `BarKey` (`Page.kt:888`,
  mark at **23**).

**How they differ today.** The same role ("a mark you press") draws its mark at 16, 20, 23 or 24,
in muted or dim, with a target of 40 or 48.

**Proposal.** `IconKey(mark, onClick, label, fill = None | Quiet | Accent, drawn: Dp = 48.dp,
markSize = YantraIcons.Medium)` in `components/Chrome.kt`. The target is always at least 48.
`NavCircle` becomes `IconKey(fill = Quiet, drawn = 38.dp)` and `BarKey` becomes `IconKey(fill =
None)` at Large.

**Effort:** M. Partly **[free]**: Sheets, Builder, Stats, Settings, DueSheet and the calendar can
go first.

## R15. Four capture fields

**Status (2026-12-20):** **Waiting: widgets and decision.** `QuickAddActivity` is the widget agent's; offering suggestions in the Week line and create sheet is a behaviour change to decide.

**What's duplicated:** the text field you type a new task into.

**Where.** Each wires `BasicTextField`, an accent cursor, IME Done and `rememberCaptureHighlight`
itself:

- `components/ListSurface.kt:147` `QuickAddBar`;
- `home/HomeScreen.kt:1286`, the create sheet, at `headlineSmall`;
- `home/WeekHome.kt:1303` `BlankLine`;
- `widget/QuickAddActivity.kt:201`.

Other hand-rolled fields: `EventSheet.kt:231` and :345, and `InkScreen.kt:611` (C40).

**How they differ today.** `LabelSuggestions` and `LinkSuggestions` appear only on the task page
(`NodePageScreen`). Typing `#` or `[[` in the Week's blank line, the create sheet or the widget's
quick add highlights the token but offers nothing. CLAUDE.md lists this gap for the create sheet.

**Proposal.** `CaptureField(value, onValueChange, onSubmit, textStyle, suggestions: Boolean = true,
placeholder)` in a new `components/CaptureField.kt`. It owns the highlight, the cursor, the IME and
the suggestion strip.

**Risk:** the Week's line keeps its focus and bring-into-view requesters, so those need passing
through. The widget activity is outside the app theme.

**Effort:** M. **[after task-row]** (WeekHome) and after the widget agent.

## R16. Four ways to pick something up

**Status (2026-12-20):** **Waiting: phone check.** Gesture code, last in the order; not started without a device to check on.

**What's duplicated:** long-press, lift and drag.

**Where**

- **Week:** `home/WeekHome.kt:415-445` detects the long press by hand with `withTimeoutOrNull`,
  draws a floating title "ghost" at :588-605, and autoscrolls at :395-408.
- **Page blocks:** `node/NodePageScreen.kt:689-800` and :2130-2180. The row itself scales by 1.02,
  and the page has its own edge creep.
- **Calendar rail:** `calendar/TaskRail.kt:238` uses `detectDragGesturesAfterLongPress`. Nothing
  lifts; the row is only tinted `accentFill`.
- **Timeline blocks:** `calendar/TimelineView.kt:798` and :1123.

The only shared part is `Modifier.carried()` (`Page.kt:811`).

**How they differ today.** On the Week a task leaves a faint copy and a card follows your finger;
on a list the row itself lifts; on the rail nothing lifts.

**Proposal.** In `components/Drag.kt`:

- `rememberEdgeAutoScroll(state)`;
- a `CarriedTitle(title)` ghost, shared by the Week and the rail;
- a `Modifier.liftOnLongPress(...)` that reports root coordinates.

The page's in-list reorder stays its own, but uses the same autoscroll.

**Risk:** high, because this is gesture code. Check every change on the phone.

**Effort:** L. Do it last.

## R17. An event or sitting is drawn eight ways

**Status (2026-12-20):** **Waiting: decision.** Which look an event takes in a list (ring, hour column or clock mark) is a design call.

**What's duplicated:** how an appointment appears in a list.

**Where**

- `node/EventBlockRow.kt:56`: a 30dp spine, a wash and a `when` chip. `BrokenEventRow` is at :201.
- `home/WeekHome.kt:1242` `HappeningLine`: an 8dp ring, the hour, the title.
- `calendar/CalendarScreen.kt:758` `DayRow`: a 60dp hour column, "until …".
- `home/HomeScreen.kt:820` `NextRow`: a Clock mark in a 34dp box, the time in mono caption.
- `calendar/TimelineView.kt:658` `BlockChip` and :1068 `AllDayChip` (the timeline itself).
- `widget/CalendarWidget.kt:~735`: the widget's row.
- `node/MeetingDetails.kt:96-140`: the header.

**How they differ today.** In a list context, the same meeting has a ring (Week), a spine and wash
(page), an hour column (calendar list) or a clock mark (Home).

**Proposal.** `EventLine(title, start, end, allDay, ours, tint, onOpen)` in `components/Page.kt`,
for the three list contexts: Week, calendar day list and Home Next. The page's `EventBlockRow`
keeps its wash, which is sanctioned by C7, but uses `EventLine`'s text block. Timeline blocks stay
their own instrument.

**Effort:** M. Partly **[after task-row]** (WeekHome).

## R18. Home's row menus are written three times

**Status (2026-12-20):** **Done.** `NodeActionsMenu` and `RenameDialog` in `Sheets.kt`; Home's three menus and the smart list's use them.

**What's duplicated:** the long-press menu on a home row.

**Where**

- `home/HomeScreen.kt:1099-1103` (`ViewRow`), :1167-1173 (`HomeRow`) and :1243-1244 (group).
- `smart/SmartListScreen.kt:145`.
- The rename dialog is titled "Rename" (`HomeScreen.kt:650`) in one place and "Rename view"
  (`SmartListScreen.kt:415`) in the other.

**Proposal.** `NodeActionsMenu(expanded, onDismiss, kind, onRename, onMove: (() -> Unit)?,
onPin: (() -> Unit)?, onDelete)` and one `RenameDialog(kind)` in `components/Sheets.kt`.

**Effort:** S.

## R19. The "Today" key, twice

**Status (2026-12-20):** **Done.** `TodayKey` in `Page.kt`.

**What's duplicated:** the accent "Today" word key.

**Where.** `WordKey("Today", ink = y.accentText, ground = y.accentFill)` at
`calendar/CalendarScreen.kt:311` and `home/WeekHome.kt:678`.

**Proposal.** `TodayKey(onClick)` in `components/Page.kt`.

**Effort:** S. **[after task-row]**.

## R20. Progress words: "to go", "left" and "open" for the same count

**Status (2026-12-20):** **Partly.** `Progress` in `ui/format/Durations.kt` ("to go"); the list header, the Week's Today note and Home's top line use it. **Waiting: widgets** (`ListWidget.kt:677` already says "to go").

**What's duplicated:** the sentence that counts remaining tasks.

**Where**

- `node/NodePageScreen.kt:3942`: "N to go · M done" / "All done".
- `calendar/WeekModel.kt:80` `leftToday`: "N left" / "All done".
- `home/HomeScreen.kt:996`: "N open" / "nothing open".
- `home/HomeScreen.kt:1094`: a bare "$open".
- `widget/ListWidget.kt:187` `openCount`: a bare number.

**Proposal.** `Progress.words(open, done)` and `Progress.short(open)` in `ui/format/`, with one verb
chosen.

**Effort:** S. **[free]**.

## R21. Alpha literals in place of tokens

**Status (2026-12-20):** **Partly.** `DISABLED_ALPHA` added and used at the three disabled sites; the other literals are swapped as files are touched.

**What's duplicated:** washes and dims written as raw alphas.

**Where.** There are 42 `.copy(alpha = …)` outside `theme/`, with 18 distinct values:

- `textDim` at 0.4, 0.5, 0.55 and 0.6;
- `accent` at 0.05, 0.15, 0.16, 0.35, 0.45 (×2) and 0.55;
- `tileBorder` at 0.18, 0.45 and 0.5.

The disabled alpha is 0.4 at `Sheets.kt:616` and `Page.kt:543`, and **0.38** at
`NodePageScreen.kt:3733`. This extends C35.

**Proposal.** In `YantraColors`, add `disabledAlpha = 0.4f`, `faint(ink)`, and the C12 timeline tick
alphas as named roles. Replace the literals as each file is touched.

**Effort:** S each. Hygiene.

## R22. The glyph's geometry lives in static drawables too

**Status (2026-12-20):** **Partly.** `MarkGateDrawablesTest` pins every widget and launcher gate to `MarkGate.build`; `bhupuraPath` deleted. Drawables untouched (widget agent).

**What's duplicated:** the gate (bhupura) path.

**Already consolidated in code.** `domain/MarkGate.build` feeds `markGatePath`
(`components/YantraGlyph.kt:59`), `bhupuraPath` (an alias at :55, which can be deleted) and
`domain/SessionMark.gatePath` (:89).

**The remaining copies** are hand-written `pathData` in `res/drawable`:

- `ic_widget_bhupura_outline` and `ic_widget_bhupura_solid`;
- `ic_widget_check_idle`, `ic_widget_check_done` and `ic_widget_check_progress_ring`;
- `ic_widget_mark` and `ic_widget_mark_paused`;
- `ic_launcher_foreground`, `fg_day` and the four `fg_night_*`.

If the gate changes, these drift without anyone noticing.

**Proposal.** A JVM unit test that renders `MarkGate.build` to an SVG path string and compares it
with each drawable's `pathData`, or a small generator script. Delete the `bhupuraPath` alias.

**Effort:** S. **[free]** for the test; the drawables belong to the widget agent.

---

## Checked and already single-sourced

These need no work:

- **Overlays.** Every sheet, dialog and menu goes through `YantraSheet`, `YantraDialog` or
  `YantraMenu`. The only raw `Dialog` and `DropdownMenu` are inside those components. The one
  exception is `SmartListBuilder.kt:200`'s `ModalBottomSheet` (C5, deliberately left).
- **Empty states.** `ComposedEmpty` has six real callers. The exceptions are Stats' sanctioned
  `NoFocusYet`, the Glance `EmptyState`, and the plain text at `DeviceCalendarSetting.kt:147`.
- **Done section.** `DoneSectionHeader` (`components/SettledSections.kt:115`) is shared by the list
  page and the smart list.
- **Settings rows.** `SettingRow` and the widget's `ToggleCard` are thin wrappers over `Line` and
  `SwitchLine`. `ToggleCard` and `SettingCard` now hold no card, and could be renamed.
- **Section labels.** These are `SectionLabel` and `SectionHead` everywhere except the R12 sites.
- **Pairing screens.** The pairing agent's new `ui/pair` screens should be built from `PageHeader`,
  `Line`, `YantraButton`, `Note` and `YantraField`, and the R6 to R8 formatters. Check that when they
  land.

## Widget call sites to switch over (when the widget agent lands)

The app side is done; these are the widget's copies, each with the function to call instead:

- `widget/ListWidget.kt:71-73, 324-328`: `dateLabel` / `dateTimeLabel` / `deadlineLabel` →
  `Dates.label` / `Dates.labelWithTime` / `Dates.countdown`; then delete the delegates in
  `components/Common.kt`.
- `widget/ListWidget.kt:610` and `widget/CalendarWidget.kt:478, 671`: `"EEE d MMM"` →
  `Dates.withWeekday`. `widget/CalendarWidgetModel.kt:246` `"EEE d"`: keep or add to `Dates`.
- `widget/CalendarWidgetModel.kt:138-140`: `h:mm` / `H:mm` → `Clock.format` (`Clock.phone24`, or
  `DateFormat.is24HourFormat(context)`).
- `widget/ListWidget.kt:299, 332, 460`: `priorityColors[name]` → `priorityLevel(name)`, mapped to
  the palette's `overdue` / `warning`.
- `widget/WidgetChips.kt:108-110`: the hand-written lookup and text recipe → `y.label(stored)`,
  `y.labelText(base)`, `y.labelWash(base)`.
- `widget/CalendarWidget.kt:742` and `ListWidget.kt` label colours → `YantraColors.label`.
- `widget/ListWidget.kt:189, 677`: the count → `Progress.short`.
- `widget/QuickAddActivity.kt`: `CaptureChip` (R9) and the capture field (R15).
- `res/drawable` gate paths: already guarded by `MarkGateDrawablesTest`.

## Order of consolidation work

Each step lists the files it touches, so that two agents never edit the same file.

1. **Now, no collisions: only new files and the theme.**
   - New: `ui/format/Dates.kt` (R6, R7), `ui/format/Durations.kt` or `data/format/Durations.kt`
     (R8), and `Progress` (R20).
   - In `theme/Theme.kt`: `YantraTextStyles` (R11, R12).
   - In `theme/YantraColors.kt`: `label()`, `labelText()`, `labelWash()` and `disabledAlpha` (R10,
     R21).
   - A `MarkGate` drawable test under `app/src/test` (R22).
   - Nothing existing is migrated yet.
2. **Free screens adopt step 1 and R14:**
   - `calendar/CalendarScreen.kt` (including the week-span bug), `calendar/EventSheet.kt`,
     `calendar/TimelineView.kt` and `calendar/WeekModel.kt`;
   - `archive/ArchiveScreen.kt`, `focus/FocusScreen.kt`, `focus/StatsScreen.kt`;
   - `settings/*`, `reminders/ReminderReceiver.kt`, `search/SearchScreen.kt`, `ink/*` (R12
     `SlotKey`);
   - `components/Sheets.kt` (`MonthKey`, then R18's menu and dialog), `components/DueSheet.kt`;
   - `data/filter/RuleForm.kt`.

   Add `IconKey` to `components/Chrome.kt` first, because `components/` is shared with the task-row
   agent; coordinate on that file.
3. **When the task-row agent lands, as one follow-up in the same files:**
   - R3: change `TaskGlyph`'s signature to take `priority`;
   - R4: new `components/SwipeToStart.kt`;
   - R5: `startedWash` in `ListSurface.kt`.

   Files: `components/TaskRow.kt`, `ListSurface.kt`, `home/WeekHome.kt`, `node/NodePageScreen.kt`.
   Then R1 #4 to #8: `calendar/TaskRail.kt`, `focus/StatsScreen.kt`, `search/SearchScreen.kt`,
   `archive/ArchiveScreen.kt`, `calendar/CalendarScreen.kt`.
4. **When the widget agent lands:**
   - R2: `data/filter/RowFacts.kt`, `components/RowContext.kt`, `components/Chips.kt` and
     `widget/ListWidget.kt`;
   - R3's widget half;
   - R7 in `widget/CalendarWidgetModel.kt`;
   - the R22 drawables.
5. **Chips (R9).** This needs the shape decision recorded in `design-system.md` first. Files:
   `components/Common.kt`, `node/PropertyPills.kt`, `node/EventBlockRow.kt`,
   `calendar/TimelineView.kt`, `widget/QuickAddActivity.kt`, `components/ListSuggestions.kt` and
   `node/NodePageScreen.kt` (`SelectionChip`).
6. **Headers and rows of the busy screens:**
   - R13: `components/Chrome.kt`, `node/NodePageScreen.kt`, `smart/SmartListScreen.kt`,
     `focus/FocusScreen.kt`, `ink/InkScreen.kt`;
   - R17: `components/Page.kt`, `home/WeekHome.kt`, `home/HomeScreen.kt`, `calendar/CalendarScreen.kt`,
     `node/EventBlockRow.kt`;
   - R18 and R19: `home/HomeScreen.kt`, `smart/SmartListScreen.kt`, `home/WeekHome.kt`.
7. **Capture (R15).** New `components/CaptureField.kt`, plus `ListSurface.kt`, `home/HomeScreen.kt`,
   `home/WeekHome.kt` and `widget/QuickAddActivity.kt`.
8. **Drag (R16), last and phone-checked.** New `components/Drag.kt`, plus `home/WeekHome.kt`,
   `calendar/TaskRail.kt`, `calendar/DayWithRail.kt` and `node/NodePageScreen.kt`.
9. **Hygiene throughout.** R21's literals, and step 1's styles, swapped in as each file is touched,
   together with C32 and C33.
