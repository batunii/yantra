# Where the app disagrees with its design system

> This lists every place found where a screen departs from the system in
> [design-system.md](design-system.md). It is for discussion: nothing here has been fixed. For each
> entry the choice is either **change the system** (the departure becomes the rule) or **change the
> screen** (it comes onto the system).
>
> **Severity.**
> - **Visible**: a user would notice the inconsistency.
> - **Hygiene**: the look is the same, and only the tokens are off.
>
> **References.** Paths are relative to `app/src/main/java/ie/shoonya/yantra/`.
> `NodePageScreen.kt` was being edited during this audit, so its line numbers may have moved by
> about 12. Re-grep before you act on one.
>
> **Coverage.** Every screen was audited: Week, Lists home, list and task page (including selection
> mode), smart lists and builder, Today, Calendar (day, week, month, rail, event sheet), Search,
> Focus timer, Focus stats, Ink, Settings (appearance, colour, calendars), Archive, GitHub sign-in,
> Add workspace, share target, widgets (Glance) and their settings, notifications, and splash.
> - Search, Archive (apart from C15 and C22), Add workspace (apart from C6) and AppNav had nothing
>   of their own.
> - There are no Material `Icons.*`, no `infiniteRepeatable` and no literal font sizes outside the
>   items below.

**Count: 31 visible, 14 hygiene.**

**Top of the list:**

- **C1**: the accent on appointments.
- **C3**: crimson off task rows.
- **C2**: a crimson Delete.
- **C4–C6**: cards on Settings, the rule builder and sign-in.
- **C15**: touch targets under 48dp.
- **C16**: controls in the top band.
- **C26**: the widgets.
- **C20**: calendar and dock margins.

---

## Visible

### C1 — The accent is spent on appointments

**Status:** Applied: screen change. Timeline blocks, all-day chips, the day row's hour, the page's event tag, Join, and Home's Next row are neutral. The accent stays on sittings, the selected block and the now line. Alternative not taken: add booked time to the accent's list.

**Where it happens**

- Calendar day row hour: `calendar/CalendarScreen.kt:813`.
- Timeline block: fill `accentFill` at `calendar/TimelineView.kt:761`, title `accentText` at :865,
  time at :883, spine `accent` at :709.
- AllDayChip: `TimelineView.kt:1071` and :1079.
- Event row on a page: `EventWhenChip` at `node/EventBlockRow.kt:266-281`.
- MeetingDetails Join buttons: `node/MeetingDetails.kt:163-179` and :361-370.
- Home `NextRow`: `home/HomeScreen.kt:827` and :864.

**What it does.** Every appointment wears the accent.

**What the system says.** The accent is the user's own effort: today, done, a running clock, the add
key, the chosen control. An appointment is not one of those.

**Why it might be intentional.** The comments call an appointment "the thing with a fixed place",
and the calendar wanted one hue for booked time (`TimelineView.kt:676`).

**Options**

- *Change the system:* add "time you have booked" to the accent's list, as effort you committed in
  advance.
- *Change the screens:* draw blocks on `tileWarm` with the workspace spine, and keep the accent for
  the block you are on and the now line.

**Recommendation:** decide this first, because it sets the calendar's whole palette. I lean toward
changing the screens. With an accent on every block, a day has no way left to say "you are here",
which is exactly what §2.1's "spent, not spread" warns about.

### C2 — Delete is crimson in one bar and quiet in the other

**Status:** Applied: screen change. The block bar's Delete is the quiet NeutralChip with the Delete mark, matching the selection bar. DangerChip is deleted.

**Where it happens**

- Block bar `DangerChip`: `node/NodePageScreen.kt:3607` and :3720-3734. It has an `overdueChipBg`
  fill, a 1dp crimson border, and crimson text and mark.
- Selection bar Delete (about :3697): `quiet = true`.

**What the system says.** A destructive act is its word on the raised surface, with no colour and
no border (`Sheets.kt:118`).

**Why it might be intentional.** The KDoc calls it "the one chip that needs to look like a warning".

**Options**

- *Change the system:* allow crimson for delete everywhere. This breaks §2.1.
- *Change the screen:* `DangerChip` becomes a quiet `NeutralChip` with the Delete mark.

**Recommendation:** change the screen. The two bars sit on the same page and should agree.

### C3 — Crimson and amber appear outside task rows

**Status:** Applied: screen change + system change. Sign-in notes, the list widget's OVERDUE heading, the due sheet's reminder warning and the assignee sheet's "can't see this repo" are neutral. The system now allows the task page's Due pill and the Settings legend (C45).

**Where it happens**

- `sync/SyncBits.kt:29-48`: a private `Note` that draws a crimson pill banner (`overdue` on
  `overdueChipBg`). It is used on SignIn (:818, :895-899, :1015) and AddWorkspace (:260).
- `widget/ListWidget.kt:294` and :683: the "OVERDUE · n" section heading is crimson.
- `components/DueSheet.kt:246`: the reminder-reach message is amber.
- `node/AssigneeSheet.kt:257`: "can't see this repo" is amber.
- `node/PropertyPills.kt:553`: an overdue Due pill in the page header goes crimson.
- `settings/SettingsScreen.kt:376-377`: the Ink legend. This one is the legend explaining the
  colours, so it is a fair exception.

**What the system says.** Crimson and amber mean priority, and appear on task rows only.

**Why it might be intentional.** These are errors and warnings, and red and amber are the usual
convention for them.

**Options**

- *Change the system:* give "the app is warning you" a layer of its own (amber only, never crimson),
  and allow the legend and a task's own header pill.
- *Change the screens:* errors become plain `Note` text (muted or primary ink); the overdue widget
  heading goes neutral, and the rows carry the crimson.

**Recommendation:**

- Change the system for two cases: the task page header pill (the same task, the same fact) and the
  legend.
- Change every other screen, starting with the SyncBits banner, which is the loudest.

### C4 — Settings: cards and hand-rolled choosers

**Status:** Applied: screen change. Cards are gone (glyph sample, device calendars), calendar rows use SwitchLine, links and Forget are WordKeys, the workspace dot has a 40dp press, ColourChoice's ring is the accent, IconChoice is W700 at radius 16, and the wall preview is 16.

**Where it happens**

- The glyph sample sits on a `cardBg` card: `settings/SettingsScreen.kt:392-403`.
- The Calendars section is wrapped in `SettingCard`, a `cardBg` card with its own type:
  `settings/DeviceCalendarSetting.kt:254-263`.
- The calendar rows are hand-rolled:
  - each has a 20dp disc checkbox and is about 40dp tall: `DeviceCalendarSetting.kt:170-217`;
  - two text links each use a different radius and are under 48dp, and one uses a typed `›` as its
    mark: :136-143 and :222-237.
- `IconChoice`: `settings/Appearance.kt:172-187`.
  - It is a pressed card at radius 24.
  - It shows its chosen state with a 2dp accent ring.
  - Its label is W800 at 15.5.
- `ColourChoice` shows its chosen state with a 2dp `textPrimary` ring: `Appearance.kt:205-221`. So
  the same screen marks "chosen" in two different ways.
- The wall preview panel is at radius 24: `Appearance.kt:236-262`.
- The workspace colour dot is a 14dp tap target: `SettingsScreen.kt:198-210`.
- "Forget" is a `SelectChip` with `selected = false`, used as a destructive act:
  `SettingsScreen.kt:220`.

**What the system says**

- One ground: no cards.
- No outlines.
- Choosing is done with `SelectChip` or `Swatch`.
- A switch is a `SwitchLine`.
- A destructive act is `ButtonTone.Quiet`.

**Why it might be intentional.** The icon preview has to show a tile, and the comments defend the
ring gap.

**Options**

- *Change the system:* add a "preview tile" part (a picture of something, chosen by a ring).
- *Change the screen:*
  - calendar rows become `SwitchLine`s;
  - the glyph sample and calendar card lose their fill;
  - Forget becomes a Quiet button;
  - the colour dot becomes a `Swatch`.

**Recommendation**

- Change the system for `IconChoice` and `ColourChoice`. Name one chosen-ring (accent) and use it
  for both.
- Change everything else on the screen.

### C5 — The rule builder: cards, a full-screen Material sheet, a second date picker

**Status:** Applied: screen change, partly. The builder uses YantraDatePicker (its own MonthGrid is deleted), its group add chips are NeutralChip, the count is W700, the remove keys are 48 and "Show fewer" is neutral. Not done: the Material full-screen sheet becoming a route needs a navigation refactor. The rule tile is documented.

**Where it happens**

- Condition tiles are cards: `smart/SmartListBuilder.kt:462-474` (`Tile`), at `tileWarm` and 16dp,
  also used at :366.
- It opens in Material's `ModalBottomSheet` with `RectangleShape`, no handle and a `page` fill:
  :197-205.
- `MonthGrid` (:747-805) is a hand-rolled calendar instead of `YantraDatePicker`, with W800 digits.
- Add actions use two different parts: inside a group they are `SelectChip(selected = false)` (:573);
  at the top level they are `NeutralChip` (:323, :326, :902).
- Chip sizes are mixed: Medium at :236 and :359-373, Small at :243-284 and :664.
- The live count is 22sp W800: :347.

**What the system says**

- No fills under content.
- Use `YantraSheet` or a route.
- Use one date picker.
- Use `NeutralChip` for an offer.
- Keep W800 for the 32 and 24 words.

**Why it might be intentional.** "A page, not a card over one". A tile is a control's ground.

**Options**

- *Change the system:* name a "rule tile" part (an editable clause is a control and wears its fill),
  and a "sheet page" part (a full-height editor).
- *Change the screen:* make it a real route, with clauses as rows and `YantraDatePicker`.

**Recommendation**

- Change the system for the tile. It reads well, and a rule *is* a control.
- Change the screen for the Material sheet (make it a route), for `MonthGrid` (use
  `YantraDatePicker`), and for the add chips (use `NeutralChip`).

### C6 — Sign-in: a Material dialog, cards, a bordered panel, underlined links

**Status:** Applied: screen change + system change. RepoHasTasksDialog is a YantraDialog. Link is a neutral word with a forward mark and a 48dp press. Note has no pill and no crimson. The account line has no card and a neutral tick. DeviceCodePanel is tileWarm with no border (system: "a code to copy").

**Where it happens**

- `RepoHasTasksDialog` is a Material `AlertDialog` with a `TextButton`:
  `sync/SignInScreen.kt:1192-1220`. Its confirm label is "USE THE REPOSITORY" in uppercase, accent,
  12sp, with +1.4 tracking.
- The signed-in account sits on a `cardBg` card with an accent Check: :864-890.
- `DeviceCodePanel` (:1060-1087):
  - a `cardBg` fill with a **1dp `tileBorder` border**;
  - the code is set at 32sp with +4 tracking, a second 32sp word on the screen.
- `Link` is underlined accentText at about 26dp tall: `sync/SyncBits.kt:51-61`. It is used about 7
  times on SignIn and AddWorkspace.
- The crimson banners are C3.

**What the system says**

- Use `ConfirmDialog` or `YantraDialog`.
- One ground.
- No outlines.
- One large word.
- Links are not the accent's job, and targets are 48dp.

**Why it might be intentional.** The device code must be readable across a room. Underline is the
convention everyone knows.

**Options**

- *Change the system:* add "a code to copy" as a named instrument part (`MonoLarge` on `tileWarm`, no
  border).
- *Change the screen:* use `ConfirmDialog` with Quiet and Solid, a bare row for the account, and a
  `WordKey` with the `OpenOut` mark for each link.

**Recommendation**

- Change the screen for the dialog (it is the most off-system surface in the app) and for the links.
- Change the system for the device code, but drop its border.

### C7 — Event rows and meeting details are cards with tiny accent links

**Status:** Applied: screen change + system change. EventWhenChip is a neutral tag. MeetingDetails' Join is a Quiet YantraButton, More/Less/Edit/Open/compact Join are WordKeys, and description links are 48dp and neutral. The header label is a SectionLabel. The system lets the event row keep its wash.

**Where it happens**

- `node/EventBlockRow.kt:77-84`: the event row has a fill (`tint` at 16% or `cardBg`) at radius 16.
  `BrokenEventRow` (:205-209) has none.
- `EventWhenChip` (:266-281): block radius 8, accent.
- `node/MeetingDetails.kt:101`: a `cardBg` header card.
- MeetingDetails section labels are hand-rolled (mono, uppercase): :111-120.
- MeetingDetails text links "More details ›", "Edit", "Open in the calendar app ›" (:211-232,
  :271-301):
  - accent;
  - about 26dp tall;
  - radius 8;
  - a typed `›`.

**What the system says**

- Rows have no fill.
- Chips are keys.
- Use `SectionLabel`.
- Actions are `WordKey` or `YantraButton`, at least 48dp.

**Why it might be intentional.** The event row matches the block's look on the day view.

**Options**

- *Change the system:* an event embedded in a page is a "block" and keeps its wash.
- *Change the screen:* a `Line` with a spine.

**Recommendation**

- Keep the wash. It mirrors the calendar block, but follow C1's decision on its colour.
- Change the links and chips.

### C8 — The smart list has its own header and a filled notice

**Status:** Applied: screen change, partly. The eyebrow mark is neutral at 16, the emoji is at row size, both NavCircles use the default icon size, and AbsentWorkspaces is a plain sentence. Not done: the PageHeader eyebrow slot (judgement: the header already works; adding a slot is a component API change for one caller).

**Where it happens**

- `smart/SmartListScreen.kt:117-189`: a hand-rolled header (a `NavCircle` row, an eyebrow, a
  `ScreenTitle`) that doesn't fold like `PageHeader`.
  - The marks are 20dp and 18dp: :129 and :141.
  - The eyebrow is tappable ("Edit rules"), which duplicates the More menu: :154-178.
  - The eyebrow's mark is accent.
  - A user emoji is drawn at 17sp: :164.
- `AbsentWorkspaces` is a `neutralChipBg` box at 16dp: :432-444.

**What the system says.** `PageHeader`, the reach law, and no fills on the page.

**Why it might be intentional.** The eyebrow is meant to sit under the bar.

**Options**

- *Change the system:* `PageHeader` gains an eyebrow slot.
- *Change the screen:* use `PageHeader`, and turn the notice into a `Note`.

**Recommendation:** change the system, by adding the eyebrow slot to `PageHeader`. Then move this
screen onto it.

### C9 — The kit has two soft buttons, and two chips that look alike

**Status:** Applied: system change. AccentPillButton is deleted, and YantraButton's KDoc no longer says Soft is bordered. Rule documented: a NeutralChip carries a mark. Not done: the page text bar's Cut, Highlight and Underline chips have no mark, because no such marks exist yet.

**Where it happens**

- `components/YantraUi.kt:53`: `AccentPillButton` has an accent border.
  - It has no callers.
  - `YantraButton(Soft)`'s KDoc says "bordered", but Soft has no border.
- `NeutralChip` (an act, `YantraUi.kt:91`) and an unselected `SelectChip` (a choice) are
  pixel-identical `tileWarm` capsules.

**What the system says.** One button and one chip.

**Options**

- *Change the system:* give `NeutralChip` a distinguishing mark rule (it always carries a mark).
- *Change the code:* delete `AccentPillButton` and fix the KDoc.

**Recommendation**

- Delete `AccentPillButton`.
- Rule that a `NeutralChip` always leads with a mark (most already do), so an act and a choice are
  told apart.

### C10 — The capture bar's send key

**Status:** Applied: screen change. The capture bar's send key is a 40dp circle in a 48dp press with no border, and the bar keeps its height. QuickAdd's send is a circle, its chips are capsules, and its sheet has no border.

**Where it happens**

- `components/ListSurface.kt:167-176`: a 40dp key at radius 16 (`panel`) with a 1dp `accentBorder`.
- The quick-add widget sheet does the same: `widget/QuickAddActivity.kt:287-290` (38dp, radius 16).
  - It has a hand-rolled chip at radius 16 (:328-331), whose comment wrongly says "as SelectChip
    draws it".
  - It has a 1dp border round the sheet (:198).

**What the system says.** Pressed means a circle, no outline, 48dp.

**Options**

- *Change the system:* none plausible.
- *Change the screen:* a 48dp circle at `accentFill`.

**Recommendation:** change the screen.

### C11 — A lifted item looks different on two screens

**Status:** Applied: screen change + system change. New `Modifier.carried()` (cardBg, 12dp shadow, no outline) is used by Home's week drag and by a block lifted on a page.

**Where it happens**

- `node/NodePageScreen.kt:2070-2075`: 12dp shadow, `tileWarm`, and a 1dp `tileBorder`.
- `home/WeekHome.kt:601-604`: `cardBg` and a 1dp `accentBorder`.

**What the system says.** One "carried" look (§2.3 names "a task being carried" as a floating
surface), with no outline.

**Options**

- *Change the system:* name a `Carried` modifier: `cardBg` plus the 12dp shadow.
- *Change the screens:* use it in both places.

**Recommendation:** both. Add the part, then move both screens onto it.

### C12 — Timeline lines and selection rings

**Status:** Applied: system change (timeline ticks and the selected block's ring are allowed).

**Where it happens**

- `calendar/TimelineView.kt:563-575`: hour lines at `tileBorder@0.5` and half-hour lines at 0.18.
- Day-column separators: :432 and :502.
- The selected block has a 1.5dp accent border: :768.
- The draft block has a 1dp accent border: :1161.
- The edge puck has a 2.5dp accent ring: :987.

**What the system says.** "The hours of a timeline" are a sanctioned exception (DESIGN §2.3). Column
separators, half-hours and the selection rings are not covered, and the hairline token is `hairline`,
not an alpha of `tileBorder`.

**Options**

- *Change the system:* extend the timeline exception to column rules, half-hours and the selection
  ring, and name their alphas.
- *Change the screen:* keep the hour lines only, and show selection with a wash.

**Recommendation:** change the system. A ruler needs its ticks, and a ring is what a resize puck is.

### C13 — "What is this time for?" uses Material's sheet

**Status:** Applied: screen change. PickForRange is a YantraSheet, and "Something else — make an event" is a WordKey.

**Where it happens**

- `calendar/CalendarScreen.kt:616`: `ModalBottomSheet(containerColor = y.page)`, with the default
  28dp shape and default handle. Its title is hand-rolled (:631-637).
- An accent text link: :653-662.

**What the system says.** `YantraSheet` and `SheetTitle`. The event sheet opened from the same
screen already uses them.

**Options**

- *Change the system:* none.
- *Change the screen:* use `YantraSheet` and a `WordKey`.

**Recommendation:** change the screen.

### C14 — The block bar has vertical dividers

**Status:** Applied: screen change. The three rules are now an 8dp space (on top of the chips' own 8dp gap). Check on the phone that the groups still read apart.

**Where it happens**

- `node/NodePageScreen.kt:3549-3555`, :3573-3579 and :3588-3594: three 1×22dp `hairline` rules.

**What the system says.** Nothing is drawn between things. Space separates groups.

**Why it might be intentional.** They separate convert from insert.

**Options**

- *Change the system:* allow a rule inside a toolbar.
- *Change the screen:* replace each rule with a `YantraSpace.m` gap.

**Recommendation:** change the screen, and look at it on the phone. If the groups blur together,
revisit.

### C15 — Touch targets under 48dp

**Status:** Applied: screen change. 48dp for the builder remove keys, the player's TransportKey, the due sheet's clear ×, Search's clear, the rail rows and their open chevron, Home's ViewRow / group header / search entry / icon cells, the focus notification buttons, the share rows and Change list, the Stats back row, and the sign-in/meeting links. Second pass: the ink fold key has a 48dp press. Not done: the row's "open as page" chevron (enlarging it moves the row's layout and the alignment just fixed; needs a look on the phone first), and the selection bar's 38dp keys (the selection work sized them so the bar does not jump; behaviour left alone). NavCircle keeps 38 drawn (Compose widens the press when nothing is near).

**What the system says.** Every target is at least 48dp (`LINE_HEIGHT`, `TRACK` and `INK_KEY` all
say so).

**Options**

- *Change the system:* allow 44 for dense secondary keys.
- *Change the screens:* keep the drawn size, but grow the hit area to 48 with
  `minimumInteractiveComponentSize` or padding.

**Recommendation:** change the screens. This is the largest group in the audit. The fix is
invisible, and it is the likely cause of the "misaligned chevron / hard to hit" reports.

**Every target found under 48dp:**

| Where | Size |
|---|---|
| `NavCircle` default (`components/Chrome.kt:71`), used about 28 times | 38 |
| Archive "Put back" (`archive/ArchiveScreen.kt:173-180`) | 34, with a 17dp icon |
| Search clear (`search/SearchScreen.kt:250-255`) | 44 |
| Rail row (`calendar/TaskRail.kt:249`) | 44 |
| Rail chevron (`TaskRail.kt:285`) | 44 |
| Timeline edge handle (`TimelineView.kt:914`) | 34 |
| Builder remove keys (`SmartListBuilder.kt:507`, :553) | 32 |
| Builder month arrows (:761) | 36 |
| Builder "Show fewer" (:914-923) | about 28 |
| `SyncBits.Link` | about 26 |
| MeetingDetails links | about 26 |
| Calendar-setting links (C4) | about 27 and 36 |
| Share target: list rows (`share/ShareTargetActivity.kt:186-196`) | about 44 |
| Share target: "Change list" (:217-225) | about 35 |
| `TransportKey` (`components/Running.kt:696`) | 44 |
| Selection bar (`NodePageScreen.kt:3619-3662`) | 38 |
| Row "open as page" chevron (`NodePageScreen.kt:3271-3293`) | about 16–30; this is the chevron the user reported |
| Ink fold key (:3428-3445) | about 32 |
| Property pills (`node/PropertyPills.kt:384-395`, :555-580) | about 26 |
| Home `ViewRow` (`home/HomeScreen.kt:1064`) | about 44 |
| Home `SearchEntry` (:1467-1481) | 44 |
| Home `IconCell` (:803) | 44 |
| Home group header (:1205-1210) | about 40 |
| DueSheet clear-time × (`components/DueSheet.kt:170-181`) | about 40 |
| Settings workspace dot (C4) | 14 |
| Ink colour-picker hue track (`ink/InkScreen.kt:1185-1188`) | 28 |
| Running-clock readout in the page band (`NodePageScreen.kt:1675-1692`) | about 30 |
| Notification transport buttons (`res/layout/notification_focus.xml:94-118`) | 40 |
| Widget keys (`widget/ListWidget.kt:216-219`, `CalendarWidget.kt:376`, `FocusWidget.kt:153`) | 28, 34 and 38 |

### C16 — Controls in the top band

**Status:** Applied: system change (back plus one quiet trailing key). Not done: the builder's top Save is still duplicated; it is kept because it is within reach on a tall sheet (judgement — the alternative is to drop it). Not done: the page band keeps Solo, Focus and More — folding two into the menu changes how the page works, so it waits for the user's call. The selection bar's Select all stays (new selection code, behaviour left alone).

**Where it happens**

- Home's Settings disc: `home/HomeScreen.kt:1011`.
- The calendar's "Today" `WordKey` in the `PageHeader` actions: `calendar/CalendarScreen.kt:305-314`.
- The node page band's Solo, Focus and More keys, and the clock readout:
  `NodePageScreen.kt:1656-1712`. The Focus `NavCircle` is accent while idle (:1699).
- The selection bar's Select all / none: :3619-3662.
- The smart list's "Edit rules" eyebrow: C8.
- The rule builder's Save, which is duplicated at the bottom: `SmartListBuilder.kt:214` and
  :383-388.

**What the system says.** The top third holds the name and Back only (DESIGN §6 "Reach").

**Why it might be intentional.** Home's and the calendar's are "the same key in the same place".

**Options**

- *Change the system:* the bar may hold back and **one** quiet trailing key (a `NavCircle` or
  `WordKey`), and never the screen's primary act.
- *Change the screens:* move all of these into the bottom bar or dock.

**Recommendation:** change the system, to the one-key rule. Then move what is left: the builder's
top Save, the page band's three keys down to one, and the selection bar's Select all into the
selection action bar.

### C17 — Hand-rolled empty states

**Status:** Applied: system change + screen change. ComposedEmpty has a `mark` slot, and Focus's empty state uses it. Stats' NoFocusYet stays as the one titled "ceremony" empty, which the system now documents.

**Where it happens**

- Focus: `focus/FocusScreen.kt:288-305`. A 60dp mark, 40dp side padding, an accent check at 55%.
- Stats: `focus/StatsScreen.kt:810-841`. A 112dp glyph, a 22sp W700 title, and 72dp top padding.

**What the system says.** Use `ComposedEmpty`, as Home, Archive, Search and smart lists do.

**Why it might be intentional.** The Stats glyph "speaks the page's own grammar".

**Options**

- *Change the system:* `ComposedEmpty` gets a `mark` slot.
- *Change the screens:* use the plain part.

**Recommendation:** change the system (a mark slot), and keep one layout.

### C18 — Type off the ramp, and extra W800

**Status:** Applied: screen change + system change. The focus headline is W800 / −0.8 / 38, Session complete is W800 / −0.6, and Home's count and the builder count are W700. The system names the figure size (60/28) and a widget ramp.

**Where it happens**

- Focus setup headline: `focus/FocusScreen.kt:386-392`. 32sp at **W700**, lh 39, −0.4. That is
  lighter and looser than every `ScreenTitle`.
- "Session complete": :732-740. 24sp at W700.
- Stats headline figure: `focus/StatsScreen.kt:642-645` and :752-755. 60sp W800, with units at 28.
  This is the biggest word in the app.
- Builder count: 22 W800, C5.
- Home open count: W800 beside the greeting, `HomeScreen.kt:995`.
- Device code at 32: C6.
- Appearance label: W800 at 15.5, C4.
- Smart-list emoji at 17sp: C8.
- Widgets: 13, 18, 26 and 34sp in `ListWidget.kt:216-219`, `FocusWidget.kt:152-155` and
  `CalendarWidget.kt:370-385`.

**What the system says.** The `YantraType` ramp only, and W800 only for the 32 and 24 large words.

**Options**

- *Change the system:* add a `figure` token (60/28, an instrument reading) and a widget sub-ramp.
- *Change the screens:* bring the focus titles onto `ScreenTitle` and `Heading`, and drop W800 from
  the counts.

**Recommendation**

- Change the system for the Stats figure and the widget sizes.
- Change the screens for the rest.

### C19 — Motion longer than 250ms

**Status:** Applied: system change (one-shot brand ceremonies may exceed 250ms).

**Where it happens**

- Splash: a 620ms draw and then a bouncy spring (0.55): `ui/SplashScreen.kt:68-69`.
- Focus Done "settle": a low-stiffness spring of about 500ms or more, `FocusScreen.kt:701-704`.
- Strata choreography, 350–550ms: `focus/YantraFocus.kt:125-128`.
- Session arc, 400ms: `FocusScreen.kt:823` and `StatsScreen.kt:986`. This is already the sanctioned
  live-arc exception.

**What the system says.** One-shot, under 250ms (DESIGN §2.4).

**Options**

- *Change the system:* add a short "ceremonies" list (splash, the strata deposit, a session's end)
  allowed up to about 650ms, still one-shot.
- *Change the screens:* shorten them.

**Recommendation:** change the system. These are the brand moments, and they are one-shot.

### C20 — Screen edges other than 22dp

**Status:** Applied: system change + screen change. DATA_MARGIN is documented for timelines, and the player now starts at BAR_MARGIN.

**Where it happens**

- Calendar month: 12dp, `calendar/CalendarScreen.kt:472` and :491.
- Calendar day timeline: 8dp, `calendar/DayWithRail.kt:277`.
- Calendar week timeline: 4dp, `DayWithRail.kt:294`.
- Calendar tray: 10dp, :360 and :385.
- The dock has three left edges:
  - capture field 14 (`ListSurface.kt:136`);
  - suggestion strip 14 (`ListSuggestions.kt:219`);
  - player 18 start and 10 end (`Running.kt:421`).
- Focus empty: 40.
- Share card: 12 outer.

**What the system says.** 22 everywhere (`PAGE_MARGIN`), and `BAR_MARGIN` 14 for bottom bars.

**Why it might be intentional.** The timeline "wants every pixel". The bar fits three words and two
keys.

**Options**

- *Change the system:* name a `DATA_MARGIN` for full-bleed instruments (timeline 8, week 4), and make
  the month use 22 minus its cell slack.
- *Change the screens:* bring the player onto `BAR_MARGIN`.

**Recommendation**

- Change the system for the timelines.
- Change the screen for the player: align it to 14, so the dock has one edge.

### C21 — Radii that break the shape law

**Status:** Applied: system change + screen change. tag = tiny (4), tray = sheet (24): DayWithRail's tray is now 24, TaskRail rows are radius block, and the share card is 16.

**Pressed things that are not capsules**

- AllDayChip at radius 8: `TimelineView.kt:1063-1084`.
- EventWhenChip at 8: C7.
- MeetingDetails links at 8: C7.
- The calendar-setting link at 8: C4.
- `IconChoice` at 24: C4.
- The capture send key at 16: C10.
- QuickAdd chip and send key at 16: C10.
- Widget keys and chips at the launcher radius: C26.

**Holders not at 16**

- Calendar tray at `hero` 28: `DayWithRail.kt:331`, :359 and :384.
- Appearance wall preview at 24.
- Share card at 24 on all four corners: `share/ShareTargetActivity.kt:172-181`.

**Rail rows, where the system says `block` 8**

- Calendar rail rows at `control` 16: `TaskRail.kt:229`.
- Node list-rail rows at `panel` 16: `NodePageScreen.kt` around :3853.

**Kit-level:** `PropertyChip` is at `tiny` 4, a third shape.

**Options**

- *Change the system:*
  - add a third class, "read-only tag = tiny";
  - allow a tray at `sheet` 24.
- *Change the screens:* everything else.

**Recommendation:** change the system for the tag and the tray (use 24, not 28). Change the rest of
the screens.

### C22 — The accent on controls and links that are not effort

**Status:** Applied: screen change. Archive put-back, the Home view tint, the network word, the smart-list eyebrow mark, Show fewer, Change list, and the meeting links are neutral. FocusWidget is accent while running and neutral when PAUSED. The page band's idle Focus key is neutral; the running readout stays accent.

**Where it happens**

- `SyncBits.Link`.
- MeetingDetails links and Join buttons.
- The PickForRange link.
- The builder's "Show fewer".
- Share "Change list".
- Archive "Put back" (`NavCircle(accent = true)`), a column of accent discs.
- Home view rows' default tint: `HomeScreen.kt:1058`.
- The Home network word "syncing": :991.
- The idle Focus `NavCircle` in the page band.
- The smart-list eyebrow mark.
- The Focus widget's "PAUSED": `FocusWidget.kt:229` and :415.
- The Settings "Add a workspace" lead: `SettingsScreen.kt:491`. This is close to "the add key", so it
  is fair.

**What the system says.** The accent is spent on today, done, a running clock, the add key and the
chosen control.

**Options**

- *Change the system:* "a link is the accent".
- *Change the screens:* links and secondary acts become `textSecondary` words.

**Recommendation:** change the screens. Keep the accent for "add" leads.

### C23 — Selection mode visuals

**Status:** Applied: screen change. The picked-row wash is accentFill. The unticked check is a tileWarm disc with no ring; the ticked one is an accent disc with a 16dp check. The rail marks the current page with neutralChipBg. Not done: the active-block wash stays at accent 5% (judgement — it marks where the handle is, not a choice, and accentFill would be loud on every caret move).

**Where it happens**

- The picked-row wash is `accent@6%`: `NodePageScreen.kt:2239`.
- The active-block wash is `accent@5%`: :2608.
- Both are far fainter than `accentFill`, so a picked row is barely visible.
- `SelectionCheck` (:2276-2306) is a hand-rolled 20dp disc with a 1.5dp ring and a 14dp check.
- The list rail marks the current page with `startedWash`, the same colour that means "in progress":
  about :3853.

**What the system says**

- A chosen thing wears `accentFill`.
- No rings.
- Icons come in three sizes.
- One meaning per colour.

**Options**

- *Change the system:* name `pickedWash`.
- *Change the screen:* use `accentFill` and a `YantraMark.Check` in a filled disc.

**Recommendation:** change the screen to `accentFill`. Give the rail's current page `neutralChipBg`.

### C24 — The task glyph is drawn at five sizes

**Status:** Applied: system change (two sizes, 26 and 20). The list rail's glyph is now 26.

**Where it happens**

| Place | Size |
|---|---|
| List rows | 26 |
| `YantraCheckbox` default | 28 |
| Rail | 23 (`NodePageScreen.kt` around :3870) |
| Stats breakdown | 20 (`StatsScreen.kt:881`) |
| Settings sample | 34 |

**What the system says.** Nothing yet.

**Options**

- *Change the system:* fix two sizes, a row (26) and a compact (20).
- *Change the screens:* bring the rail onto 26.

**Recommendation:** change the system to two sizes, and move the rail onto 26.

### C25 — `NavCircle`'s fill

**Status:** Applied: screen change. NavCircle and NavCircleSurface fill with tileWarm / accentFill. Check on the phone that tileWarm does not read heavy.

**Where it happens**

- `components/Chrome.kt:89` and :119: `textPrimary@5%`, or `accent@12%` when accent. Its size
  (38dp) is in C15.

**What the system says.** A control's fill is `tileWarm` or `accentFill`.

**Options**

- *Change the system:* name the 5% fill as `chromeFill`.
- *Change the component:* use `tileWarm` and `accentFill`.

**Recommendation:** change the component, and look at it on the phone. `tileWarm` may read heavier
on dark.

### C26 — The widgets

**Status:** Applied: screen change + system change. The list widget has no group rules, the widget keys and worded actions are capsules, and the focus clock is the accent while running. Widget settings use SwitchLine with no cards; its Material Slider stays (there is no Yantra slider). The picker has no cards. The frame ring is documented. Not done: the priority colour is still the raw property colour, because mapping it needs the app's priority→token rule shared with Glance.

The widgets are Glance, and their colours come from `yantraColors`, so the palette cannot drift.
Everything else can, and does.

**Outline frames**

- A 10% backdrop with an inset surface: `widget/ListWidget.kt:556-563`, `CalendarWidget.kt:433-440`,
  `FocusWidget.kt:172-178`.
- Below 100% opacity the tint shows through the whole widget.

**Section dividers**

- `ListWidget.kt:670-678`.

**Pressed things at the launcher radius instead of a capsule**

- `ListWidget.kt:628`, :729.
- `FocusWidget.kt:306`.
- `CalendarWidget.kt:575`.

**Priority frames**

- They use the option's raw stored colour, not `overdue` or `warning`, and are not adjusted for
  dark: `ListWidget.kt:271` and :375-377.

**The running clock**

- It is text-coloured in one place (`FocusWidget.kt:371`) and accent in two others
  (`BhupuraWidget.kt:241`, `FocusWidget.kt:488`).

**Type**

- Off the ramp: C18.

**Crimson and accent**

- The OVERDUE heading: C3.
- PAUSED in accent: C22.

**Widget settings and picker (Compose)**

- Material `Slider` and `Switch`, and rows on `cardBg` cards: `widget/WidgetSettingsActivity.kt:265`,
  :292-304, :364 and :378-385.
- Cards and a 44dp accent-washed tile at 16: `widget/WidgetPickerUi.kt:64-76`.

**Options**

- *Change the system:* write a widget appendix with a sub-ramp, launcher-radius containers, keys
  still capsules, and the frame allowed (Glance has no shadow).
- *Change the widgets:* the dividers, priority colours, the clock colour and the settings screens.

**Recommendation:** both. Widgets need a short appendix of their own. Fix the priority colour and
the clock colour regardless.

### C27 — Splash: two splashes, and OLED doesn't open black

**Status:** Applied: screen change. windowSplashScreenBackground is the page colour and windowSplashScreenAnimatedIcon is a blank drawable, so the system splash is blank paper. Not done: OLED's first frame is still #101216 (MainActivity sets it before the first frame).

**Where it happens**

- No `windowSplashScreen*` attributes, so Android 12+ shows its own icon splash before the Compose
  `SplashScreen`. The mark jumps from a tile to an outline.
- `res/values-night/themes.xml:6` hard-codes `#101216`, so OLED's first frame is not black.

**Options**

- *Change the system:* none.
- *Change the screen:* set `windowSplashScreenBackground` and `windowSplashScreenAnimatedIcon` to
  the outline mark, so the hand-off is seamless.

**Recommendation:** change the screen.

### C28 — Ink: the bottom fade ends on the page, not the paper

**Status:** Applied: screen change (the fade ends on inkPaper).

**Where it happens**

- `ink/InkScreen.kt:728-735`: a 112dp fade to `y.page` over `y.inkPaper`.
- On dark, `#101216` over `#0C0E11` shows a lighter band.

**Options**

- *Change the system:* none.
- *Change the screen:* fade to `inkPaper`.

**Recommendation:** change the screen. This looks like an oversight.

### C29 — The notification accent follows the app's mode, not the shade's

**Status:** Applied: system change. Notifications take the accent ink from the system's night mode.

**Where it happens**

- `domain/SessionNotification.kt:175`, `ReminderReceiver.kt:113-116`.
- An app forced to dark on a light phone puts the pale dark-theme accent on a light shade.

**Options**

- *Change the system:* "notifications follow the system theme".
- *Keep as is:* the app's mode wins.

**Recommendation:** change the system. The shade is the system's surface.

### C30 — The image block uses Material's `Surface`

**Status:** Applied: screen change. The image block is a Box on tileWarm at radius 16.

**Where it happens**

- `NodePageScreen.kt:3480-3486`: `MaterialTheme.colorScheme.surfaceVariant`, which maps to
  `tileWarm2` = `cardBg`.
- It shows while an image loads and around transparent images.

**Options**

- *Change the system:* none.
- *Change the screen:* a plain `Box` on `tileWarm` at radius 16.

**Recommendation:** change the screen. This is minor.

### C31 — Home rows have three rhythms

**Status:** Applied: screen change. ViewRow and the group header are 48, and the week line's 54 is documented.

**Where it happens**

- `ViewRow` is about 44dp: `home/HomeScreen.kt:1064`.
- `HomeRow` is 48: :1134.
- Week lines are 54 (`home/WeekHome.kt:617`), against `Line`'s 48/56.
- The group header is hand-rolled, about 40: :1205-1210.
- The view icon is 22dp: :1075.
- `HappeningLine` marks an event with an outlined ring: `WeekHome.kt:1246`.

**What the system says.** `Line`: 48, or 56 with a note.

**Options**

- *Change the system:* make 54 the "week line" height.
- *Change the screen:* `ViewRow` and the group header to 48.

**Recommendation:** change the screen for `ViewRow` and the group header. Keep 54 on the week
(it is the page the system was drawn from), and write it down.

---

## Hygiene (same look, token-level)

### C32 — Spacing off the scale

**Status:** Not done: hygiene, no visible change. Token-equal swaps only, in touched files (see below).

There are **345 spacing literals off the scale, in 49 files**. A literal is any `padding`,
`spacedBy` or `Spacer` dp value that is not 4, 8, 12, 16, 22, 28 or 48.

For comparison, the app has 104 `YantraSpace.` uses, and 282 literals whose value equals a token.

The commonest stray values:

| Value | Count |
|---|---|
| 10 | about 95 |
| 6 | about 40 |
| 2 | about 35 |
| 14 | about 30 |

The 126 in the earlier audit counted a narrower pattern.

**By file:**

| File | Off-scale | Commonest values |
|---|---|---|
| `ui/node/NodePageScreen.kt` | 41 | 10×13, 6×6, 2×5, 7×2 |
| `ui/sync/SignInScreen.kt` | 25 | 10×8, 26×7, 2×3, 14×2 |
| `ui/focus/FocusScreen.kt` | 24 | 6×7, 10×7, 24×4 |
| `ui/node/MeetingDetails.kt` | 18 | 10×5, 3×3, 2×3, 14×2 |
| `ui/home/HomeScreen.kt` | 16 | 10×5, 14×3, 6×2, 7×2 |
| `ui/node/EventBlockRow.kt` | 14 | 10×6, 3×2, 9×2, 2×2 |
| `ui/settings/SettingsScreen.kt` | 14 | 2×6, 10×4 |
| `ui/smart/SmartListBuilder.kt` | 12 | 10×4, 14×2, 6×2 |
| `ui/sync/AddWorkspaceScreen.kt` | 12 | 24×3, 2×3, 10×3 |
| `ui/settings/Appearance.kt` | 12 | 10×11 |
| `ui/settings/DeviceCalendarSetting.kt` | 10 | 10×5 |
| `ui/node/PropertyPills.kt` | 8 | 10×3, 5×2, 6×2 |
| `ui/components/Page.kt` | 8 | 10×3, 2×2, 5×2 |
| `widget/QuickAddActivity.kt` | 8 | 18×2, 7×2, 6×2 |
| `widget/WidgetSettingsActivity.kt` | 8 | 14×3, 2×3 |
| `ui/calendar/TimelineView.kt` | 7 | 2×3, 1×2 |
| `ui/focus/StatsScreen.kt` | 7 | 10×2, 24, 72 |
| `ui/components/Chrome.kt` | 7 | 14×2, 6×2, 40, 20 |
| `widget/CalendarWidget.kt` | 7 | 2×2, 9×2, 3×2 |
| `ui/calendar/DayWithRail.kt`, `CalendarScreen.kt`, `ui/smart/SmartListScreen.kt`, `ui/components/Running.kt`, `ui/home/WeekHome.kt` | 6 each | 10, 14, 11 |
| `ui/components/ListSurface.kt`, `widget/WidgetPickerUi.kt`, `widget/ListWidget.kt` | 5 each | 6, 14 |
| `ui/calendar/TaskRail.kt`, `ui/search/SearchScreen.kt` | 4 each | 6, 2 |
| Seven component files (`LabelSuggestions`, `PullToSync`, `LinkSuggestions`, `ListSuggestions`, `InkDock`, `DueSheet`, `Common`) | 2–3 each | 6, 14 |
| Twelve more files | 1–2 each | |

The script that produced this is in the audit notes. It matches `padding(…)`, `spacedBy(N.dp` and
`Spacer(Modifier.height|width|size(N.dp`.

**Options**

- *Change the system:* add `xxs` = 2, and either 6 or 10 as a step.
- *Change the screens:* snap to the nearest token, one screen at a time, on the phone.

**Recommendation:** change the system by adding 2 (hairline gaps are real). Snap 6, 10 and 14
screen by screen. Over 130 of the off-scale values are 10 or 6, so the screen work is mostly in
those two values.

### C33 — 282 literals that already equal a token

**Status:** Applied in part: swaps in touched lines only (see below).

**What it is.** Values like `16.dp` that could be written `YantraSpace.l` with no visual change.

**What was done.** None were changed in this pass. Several of the files are being edited by other
work at the same time, and a mechanical sweep across 49 files would collide.

**Recommendation:** do the sweep per file, together with C32.

### C34 — Icon sizes off the three

**Status:** Applied in part: touched sites snapped (rail open 18→20, search 18→20, view 22→20, smart-list header). The `iconSize` parameter remains.

**Where it happens**

| Size | Where |
|---|---|
| 23 | `BarKey` (`Page.kt:875`) |
| 22 | Home view icon |
| 18 | Home search, `TaskRail.kt:295` (the rail chevron), smart list |
| 17 | Archive |
| 14 | `NodePageScreen.kt:2303` |

`NavCircle`'s `iconSize` is passed as 17, 18 or 19, and is ignored.

**Recommendation:** snap to 16, 20 or 24, and delete the `iconSize` parameter.

### C35 — Washes written as literal alphas

**Status:** Applied in part: NavCircle and the widget picker now use accentFill. Others not done.

**Where it happens**

- `accent.copy(0.16)` in Focus Done: `FocusScreen.kt:714`.
- 0.45 for the Stats share bar: :956.
- 0.55 for the Focus empty check.
- 0.06 and 0.05: C23.
- Widgets 0.15 and 0.16: `ListWidget.kt:604` and :729, `FocusWidget.kt:287` and :307.
- `cardBg.copy(0.85)` for the ink fold key.

**Recommendation:** map each to `accentFill`, `accentChipBg` or `startedWash`, or name it.

### C36 — Two motion vocabularies and literal durations

**Status:** Not done: no motion was changed (the rule is no motion regressions).

**Where it happens**

- `YantraMotion` (16 uses in `NodePageScreen` and `Running`) sits beside `ARRIVE_MS`, `LEAVE_MS`,
  `SizeSpring` and `PlaceSpring`.
- Literal tweens:
  - `WeekHome.kt:742-743` (200, 200, 90) and :1121 (220);
  - `Running.kt:392` and :399 (130, 170);
  - `Heading`'s 240 and 60;
  - `risesIn`'s 220;
  - the calendar swipe's 140.

**Recommendation:** fold `YantraMotion` into `Motion.kt`'s names, and name the durations.

### C37 — Literal line heights, tracking and picker sizes

**Status:** Not done: hygiene.

**Where it happens**

- `lineHeight` 38 is repeated in `ScreenTitle`, `HomeScreen.kt:914` and `WeekHome.kt:486`.
- Other line heights: 28, 15, 18, 17, 20 and 16 in `NodePageScreen`, `MeetingDetails`,
  `SearchScreen` and `DeviceCalendarSetting`.
- Letter spacing:
  - 1.2 in `Running.kt:203` and :548, and `MeetingDetails`;
  - 0.8 and 0.5;
  - `SectionLabel` uses 1.4 while `titleSmall` uses 1.2.
- The time picker's 22 and 17sp: `Sheets.kt:395`, :408 and :486.

**Recommendation:** pair a line height with each `YantraType` token. Settle on one tracking value
for small capitals: 1.4.

### C38 — Dead parts

**Status:** Applied: GroupDivider and AccentPillButton are deleted (and removed from the catalogue). The builder's MonthGrid is deleted too.

**What they are**

- `GroupDivider` (`Chrome.kt:195`): no callers.
- `AccentPillButton` (`YantraUi.kt:53`): no callers.
- `NavCircle.iconSize`: ignored.

**Recommendation:** delete them.

### C39 — Stale documentation and comments

**Status:** Applied: DESIGN.md staleness fixed in four places (§2.4, §4.4, §4.5, §6).

**DESIGN.md**

| Section | Says | Code |
|---|---|---|
| §4.4 | three accents | four (Firozi / `OCEAN`) |
| §4.5 | `startedWash` 9% / 12% | 11% / 16% |
| §2.4 | `SectionHead` 11sp | 12 |
| §6 | the radius table (13, 8, 10, 14, 18, 5) | the shape law |

**Code comments**

- `Theme.kt:129` and :143 still describe the old 14 and 18 radii.
- `YantraButton` calls Soft "bordered".
- The `AddKey` KDoc says 56dp; it is 52.
- `SelectChip` says "coral".
- `SmartListScreen.kt:321-325` says "two cards".
- `QuickAddActivity` says "as SelectChip draws it".

**Recommendation:** update them after the C-decisions, so they are written once.

### C40 — Hand-rolled copies that look the same as the part

**Status:** Not done: per recommendation.

**Where it happens**

- Search `ResultRow` and recent rows: `SearchScreen.kt:271-391`.
- Focus `SessionRow`: `FocusScreen.kt:774-816`.
- Focus pause key: :618-644.
- Stats `BreakdownRow`: `StatsScreen.kt:860-881`.
- EventSheet title and "Where" fields: `EventSheet.kt:224-351`.
- The `QuickAddBar` field.
- Ink `DockWord`, a copy of `WordKey`: `InkDock.kt:271-293`.

**Recommendation:** leave them unless `Line` or `YantraField` grows the slot each one needed (match
highlighting, `TextFieldValue`).

### C41 — Literal colours outside the palette

**Status:** Not done: hygiene.

**Where it happens**

- `YantraInk.neutral` (`YantraGlyph.kt:45`) duplicates `textMuted`'s values.
- `InkCanvas.kt:219` sets `Color.WHITE`, which may show as a white first frame on dark.
- `InkCanvas.kt:1109` and :1112 keep the old coral `0xFFE06A43` as defaults.
- `PenKit.kt:128` duplicates the amber in `DrawingColors`.
- `res/values*/themes.xml` copies the page colours.
- Widget marks use a 2dp corner, where the system's `tiny` is 4.

**Recommendation:** point each at its token. Check the ink first frame on dark.

### C42 — Material leftovers

**Status:** Applied in part: the Material AlertDialog/TextButton/Switch imports are gone from sign-in and widget settings.

**Where it happens**

- Home uses `Scaffold` only for `bottomBar`: `HomeScreen.kt:301`.
- Unused imports: `HorizontalDivider`, `FilterChip` and `MaterialTheme` in `PropertySheet.kt:12-14`,
  and `IconButton` and `Icon` in `HomeScreen.kt:30-31`.
- `AssigneeSheet` uses a bare `CircularProgressIndicator` (18dp).

**Recommendation:** remove the imports. The rest are harmless.

### C43 — `LargeTitle`'s bottom gap drifts

**Status:** Not done: hygiene.

**Where it happens**

| Gap | Where |
|---|---|
| 20 | the default |
| 28 | SignIn, AddWorkspace |
| 32 | Settings |

**Recommendation:** pick one value, or name two.

### C44 — Ink: the undo dim rule is unclear

**Status:** Not done: DESIGN.md wording; Ink is out of scope.

**Where it happens**

- `PenKit.kt:470-475` dims Undo when there is nothing to undo.
- DESIGN §11 says "Undo and redo never dim", which most likely means they don't dim while the pen is
  down.

**Recommendation:** rewrite the sentence in DESIGN.md. The code is right.

### C45 — Settings' ink legend uses crimson and amber

**Status:** Applied: system change (the legend is a sanctioned place).

**Where it happens**

- `SettingsScreen.kt:376-377`.

**Recommendation:** write it into the system as the one sanctioned place where priority colours
appear off a task row (see C3).

---

## Token-hygiene changes made in this pass

Phase 2 (applying the recommendations): token-equal swaps were made only on lines already being
edited — e.g. `YantraSpace.m/xs/s` for 12/4/8, `BAR_MARGIN` for the player's start, `YantraIcons.Small/Medium`
for literal 16/20, `YantraRadius.surface` for `card`. No file was swept wholesale; the 282-literal sweep
(C33) is still open.
