# Yantra design system — what the code is

> **What this is.** An inventory of the design system as it exists in the Android code today:
> tokens with their values, and each component with its anatomy, states and source. `DESIGN.md`
> keeps the *why*; this file is the *what*. Where they disagree, this file follows the code, and
> the disagreement is listed in [design-system-conflicts.md](design-system-conflicts.md).
>
> **See it.** Debug and `fast` builds have **Settings → Debug → Design system**, a catalogue screen
> that draws every token and component below with the real composables
> (`ui/debug/DesignCatalogue.kt`). Its Light / Dark tabs and accent chips are a preview only.
>
> Paths are relative to `app/src/main/java/ie/shoonya/yantra/`. Line numbers were taken on
> 2026-12-20.
>
> **Competing** marks a place where the code holds two versions of one thing.

---

## Rules settled by the conflicts review

These came out of `docs/design-system-conflicts.md`, where each conflict now has a status line. They
are part of the system from here on:

- **Colour.** An appointment is the world's time, not effort: timeline blocks, all-day chips and the
  event tag are neutral. The accent stays on a sitting, the selected block and the now line (C1).
  Crimson and amber appear on task rows, the task page's Due pill, and the Settings legend — nowhere
  else; a warning sentence is in the secondary ink (C3, C45). Notifications take the accent ink
  from the **system's** night mode, because the shade is the system's surface (C29).
- **Words that go somewhere** are `WordKey`s, or `Link` on the setup screens: the secondary ink, a
  48dp press, a forward mark instead of a typed `›`. Never an accent link (C6, C7, C22).
- **Lifting.** A carried thing is `Modifier.carried()` (cardBg + 12dp shadow), never an outline
  (C11). The only rings are the chosen ring (2dp accent, previews and swatches), a timeline's ticks,
  and the selected block (C4, C12).
- **A code to copy** sits on `tileWarm`, radius 16, no border (C6).
- **The top band** holds back and at most **one** quiet trailing key (C16).
- **Type.** The 32 and 24 words are W800 and tight. The Stats figure (60, units 28) is a named size
  outside the ramp, and widgets have their own small ramp (C18).
- **Motion.** One-shot brand ceremonies (splash draw, focus completion) may run past 250ms (C19).
- **Margins.** `DATA_MARGIN` for full-bleed instruments: timeline 8, week 4. Floating bars use
  `BAR_MARGIN` (14), the player included (C20).
- **Shape.** Tag = `tiny` (4). A tray from the edge = `sheet` (24). The rail's rows = `block` (8).
  Widget keys are capsules (`KEY_RADIUS`) (C21, C26).
- **The task glyph** comes in two sizes: 26 on a row, 20 in dense lists (C24).
- **Widgets** keep their 1dp frame ring (Glance has no shadow); otherwise they follow the page law:
  no group rules, no cards in their settings (C26).
- **Lists on Home.** The week's lines are 54 by design (C31).
- **Rule builder.** The rule tile (a `tileWarm` surface holding a group) is a sanctioned surface
  (C5). A `NeutralChip` always carries a mark, so it never reads as an unselected `SelectChip` (C9).

### Shape means (decided 2026-12-20; resolves audit R2 and R9)

| Shape | Means | Where, exactly |
|---|---|---|
| Round pill (capsule) | tap to change | task page property pills, filter and rule chips, the type bar, `SelectChip`, `NeutralChip` |
| Square chip (`PropertyChip`, radius 4) | needs you | a row's overdue date (crimson), a date that is today (accent), "You" on a task assigned to you in a shared workspace |
| Coloured text | information | the list (dot in its colour, name in `textSecondary`), any other date, somebody else ("@login"), tags in their label's soft tint |

One function decides which is which for every surface: `rowMetaParts` (`ui/format/RowMeta.kt`).
Widgets and notifications call it too.
The laptop web app follows the same rule: `web/src/format/rowMeta.ts` is a port with the same test cases, drawn by `web/src/ui/TaskRow.tsx`.

## Part 1 — Foundations

### 1.1 Colour

Read in a composable as `Yantra.colors.<role>` (`ui/theme/Theme.kt:33`). Built by
`yantraColors(mode, accent, iconStyle)` (`ui/theme/YantraColors.kt:111`). Material's
`colorScheme` is mapped from these roles (`Theme.kt:75`), so a Material component left at its
defaults picks up the same values.

**The colour law** (DESIGN §2.1): each hue belongs to exactly one layer.

- **Neutral** is structure.
- **The accent** is the user's own effort: today, done, a running clock, the add key, the chosen
  control.
- **Crimson and amber** are the world asking: priority, on task rows only.
- **Grey** is rest.

There is no success green. A destructive act is never crimson.

#### Grounds and surfaces

| Role | Light | Dark | OLED | Use |
|---|---|---|---|---|
| `page` | `#FFFFFF` | `#101216` | `#000000` | the one ground |
| `cardBg` = `band` = `bandTimer` = `tileWarm2` | `#F5F6F8` | `#181B20` | `#14161A` | floating surfaces: sheet, dialog, menu, dock |
| `tileWarm` = `secondaryButton` | `#ECEEF2` | `#20242A` | `#1C1F24` | the raised fill every control is found by |
| `railBg` | `#F3F4F6` | `#0C0E11` | `#08090B` | calendar rail |
| `inkPaper` | `#FFFFFF` | `#0C0E11` | `#000000` | ink editor paper |
| `hairline` | primary @ 10% | primary @ 10% | | lines that are content (timeline) |
| `tileBorder` | primary @ 12% | primary @ 12% | | sheet handle; keyEdge |
| `inkPageSep` | primary @ 9.5% | | | ink page break |
| `neutralChipBg` | primary @ 6% | primary @ 9% | | soft chosen ground (a chosen DayCell, a neutral chip) |

#### Text inks

Muted and dim are each at least 4.5:1 on their page.

| Role | Light | Dark | Use |
|---|---|---|---|
| `textPrimary` | `#15171C` | `#F2F3F6` | titles, rows |
| `textSecondary` | `#3D424B` | `#CDD1D8` | chip and button words |
| `textMuted` | `#5B616C` | `#A6ACB7` | notes, section labels |
| `textDim` | `#6E7480` | `#8A909B` | meta, placeholders, unchosen tabs |
| `checkOutline` | `#5B616C` | `#A6ACB7` | the bhupura frame (= `YantraInk.neutral`, = muted) |

#### The accent (effort layer)

`accent`, `accentText`, `accentGlow`, `accentEyebrow`, `due`, `dueText` and `success` are all the
same value: the chosen accent's `ink`. The washes are derived from it:

| Role | Light α | Dark α |
|---|---|---|
| `accentFill` (chosen chip, Soft button, switch on) | 11% | 18% |
| `accentChipBg` | 15% | 20% |
| `accentBorder` | 45% | 45% |
| `startedWash` (a task you are on) | 11% | 16% |
| `dueChipBg` | 14% | 14% |
| `successChipBg` | 13% | 16% |
| `highlighterInk(y)` (`InlineMarks.kt:66`; Today band and `==highlight==`) | 30% | 55% |

`onAccent` is `#FFFFFF` on light and `#101216` on dark.

**The accent means "yours".** Where you are (today, the selected day), what you are on (the task in
focus), what needs you (due today), and work you asked for and are waiting on. Work the app does by
itself is said in `textSecondary`. The network word ("syncing", "connecting") follows this: accent
after a pull to sync, "Sync now" or linking a workspace (`NetworkActivity.markAsked`), secondary ink
for the syncs the app starts on its own. One style, `networkWordStyle(asked)`, sets it everywhere.

#### Accents: a closed set of four

Source: `ui/theme/AccentColor.kt:43`. `DEFAULT = COBALT`.

| Shown | Stored | Ink light | Ink dark | Day tile | Night glow |
|---|---|---|---|---|---|
| Neel | `COBALT` | `#2456E6` | `#86A8FF` | `#2456E6` | `#5B8CFF` |
| Rani | `RANI` | `#C4166F` | `#FF70B4` | `#DE1F84` | `#FF5CA8` |
| Panna | `EMERALD` | `#067A55` | `#3ED6A0` | `#0E9F6E` | `#3EDDA6` |
| Firozi | `OCEAN` | `#007A92` | `#00C5EA` | `#00829C` | `#00B7DA` |

The add key: `keyTile` is the accent's tile (Day) or `NightTile #15171C` (Night). `keyPlus` is
white (Day) or the glow (Night). `keyEdge` is primary @ 16%, only for a Night icon on a dark page.

#### The world: fixed inks

Source: `components/YantraGlyph.kt:33`, `YantraInk`.

| | Light | Dark | Token | Chip ground |
|---|---|---|---|---|
| crimson (high priority) | `#A32D2D` | `#E24B4A` | `overdue` | `overdueChipBg` 13% / 16% |
| amber (medium priority) | `#B06C10` | `#EF9F27` | `warning` | `warningChipBg` 13% / 16% |

#### Labels, lists and workspaces

Source: `data/label/LabelPalette.kt:40`. A label colour is stored as the light value and shown as
`LabelPalette.display(v, dark)`.

| | Light | Dark |
|---|---|---|
| Moss | `#5D8F52` | `#7CBB6E` |
| Teal | `#00948E` | `#0AC0B9` |
| Blue | `#3D88B8` | `#54B1EE` |
| Violet | `#8075BA` | `#A799F1` |
| Plum | `#A66799` | `#D889C7` |

**The one label lookup** (`theme/YantraColors.kt`, R10): `YantraColors.label(stored)` (the
theme's twin, or the value untouched if not from the palette), `labelText(shown)` (lightened 45%
toward white on dark, darkened 35% toward black on light) and `labelWash(shown)` (14% / 20%).
`chipStyleFor`, `WhereMark`'s list name (`whereInk`) and every screen that shows a label, list or
workspace colour use these; nothing writes `Color(LabelPalette.display(...))` by hand. A list name
beside its dot now wears the same text tint as a chip in that colour (it was lerped from muted).

`DISABLED_ALPHA` (0.4, `YantraColors.kt`) is the one alpha for something drawn but unavailable.

#### Fixed-on-purpose colours

- `HomeScreenPreview` (`AccentColor.kt:125`): launcher stand-ins for the icon preview.
- The ink editor's drawing colours (`ui/ink/InkScreen.kt`).
- A device calendar's own colour.

### 1.2 Type

There is one family, **Plus Jakarta Sans** (400–800, variable). It plays three roles:
`YantraDisplay`, `YantraText` and `YantraMono` (`Theme.kt:59–70`). Tabular figures (`tnum`) are on
for the whole ramp.

#### Size tokens

Source: `YantraType`, `Theme.kt:292`. A call site that wants a whole style takes
`MaterialTheme.typography`; one that wants a size takes the named token below, never a number.

| Token | sp | Ramp role | Weight / tracking where it is set | Used for |
|---|---|---|---|---|
| `wordmark` | 46 | — | W700, −0.5 | splash wordmark only |
| `hero` | 32 | `headlineMedium` | **W800**, −0.8, lh 38 | `ScreenTitle`, the one large word |
| `screen` | 24 | `headlineSmall` | **W800**, −0.6, lh 29 | `Heading(large)`, `Stat` |
| `title` | 22 | `titleLarge` | W700, −0.4 | smart-list / focus title |
| `sheetTitle` | 19 | — | W700, −0.3 | `SheetTitle`, `BarTitle` |
| `card` | 15.5 | `titleMedium` | W700, −0.1 | `Heading` (small), `WordTabs`, date picker month |
| `row` | 15 | `bodyLarge` | W500 (W600 strong), lh 20 | `Line` title, `YantraButton`, field |
| `body` | 14.5 | `bodyMedium` | W400, lh 22 | paragraphs, empty-state sentence |
| `label` | 13.5 | `labelLarge` | W600–700 | `WordKey`, `AccentPillButton`, `NeutralChip` |
| `meta` | 12.5 | `bodySmall` | W400–500, lh 17 | `Note`, `Line` note and meta, `WhereMark` |
| `section` | 12 | `titleSmall` / `labelMedium` | W700, uppercase, +1.4 (SectionLabel) | `SectionLabel`, medium `SelectChip` |
| `caption` | 11 | `labelSmall` | W600 | `PropertyChip`, small `SelectChip`, DayCell letter |
| `dense` | 10 | — | — | timeline hours, rail rows, counts only |

**Instrument styles**, also in `Theme.kt`, all with `tnum`:

- `MonoLarge`: 46, W700, −1 (`Theme.kt:328`).
- `MonoBanner`: 19, W700 (`Theme.kt:332`).
- `MonoBreadcrumb`: 10, W600, +1.4 (`Theme.kt:336`).

**YantraTextStyles** (`Theme.kt`, R11/R12): whole `TextStyle`s for `hero` (32 W800 −0.8 lh 38),
`screen` (24 W800 −0.6 lh 29), `title` (22 W700 −0.3 lh 28), `sheetTitle` (19 W700 −0.3), `card`
(15.5 W700) and `instrument` (mono 11 W700 +1.4, C37). Used by `ScreenTitle`, `Heading`, `Stat`,
`SheetTitle`, `BarTitle`, Home's and the Week's hero, Focus's task name and "Session complete",
the task page's heading blocks, Stats' "No focus yet", the meeting time, the rule builder's count,
the ink and event sheets' title fields, the player's clock and state, the marked-time range and
Focus's session line. Never set those sizes by hand.

**Weight rule.** W800 is kept for the 32 and 24 large words only.

**Competing:**

- `titleSmall` sets letterSpacing 1.2 while `SectionLabel` sets 1.4.
- `DESIGN.md` §2.4 says `SectionHead` is 11sp; the code is 12sp (`section`).

### 1.3 Spacing

Source: `YantraSpace`, `ui/theme/Space.kt:18`.

| Token | dp | Meaning |
|---|---|---|
| `xs` | 4 | a glyph and its own label; inside a control |
| `s` | 8 | two things that are one thing (title and note) |
| `m` | 12 | sibling controls |
| `l` | 16 | a control to the next different thing |
| `page` | 22 | screen edge to content (= `PAGE_MARGIN`, `components/Panes.kt:50`) |
| `group` | 28 | above a group (`SectionHead`) |
| `part` | 48 | above a landmark |

**Fixed dimensions** that are not spacing:

| Constant | dp | Source |
|---|---|---|
| `LINE_HEIGHT` | 48 | `Page.kt:389` |
| `TALL_LINE_HEIGHT` | 56 | `Page.kt:392` |
| `LEAD_WIDTH` | 36 | `Page.kt:395` |
| `TRACK` | 48 (bottom-bar key height) | `Page.kt:839` |
| `BAR_MARGIN` | 14 (bottom-bar side margin) | `Page.kt:845` |
| `SPINE_WIDTH` | 3 | `YantraUi.kt:186` |
| `INK_KEY` | 48 | `ink/InkParts.kt:60` |
| `RAIL_WIDTH` | 340 | `Panes.kt:53` |
| `PAGE_MEASURE` | 720 | `Panes.kt:63` |

**State of use.** 104 `YantraSpace.` references across the app, 282 spacing literals that equal a
token, and 345 that are off the scale (see conflicts C32/C33).

### 1.4 Radius: the shape law

Source: `YantraRadius`, `Theme.kt:147`.

**The law.** Anything you **press** is a `key`: a capsule, or a circle when square. Anything that
**holds** things is a `surface`.

| Token | dp | For |
|---|---|---|
| `key` = `pill` | 999 | buttons, chips, tabs, fields, round keys, switch track |
| `surface` = `control` = `panel` = `card` | 16 | card, tray, panel, dialog, menu, a row's press wash |
| `sheet` | 24 | bottom-sheet top corners; Material `large` |
| `hero` | 28 | Material `extraLarge`; the calendar tray |
| `block` | 8 | timeline blocks, rail rows |
| `tiny` | 4 | swatches, `PropertyChip`; Material `extraSmall` |
| `APP_ICON_CORNER` | 34% | the drawn app icon tile (`YantraUi.kt:250`) |

**Competing:**

- `Theme.kt` comments (lines 129 and 143) still say "card is 14" and "pills 5, chips 10, cards
  16–18"; the code is 16 and 999.
- `DESIGN.md` §6's radius table (13 / 8 / 10 / 14 / 18 / 5) predates the shape law and contradicts
  it.
- `PropertyChip` is a third shape (tiny 4). It is neither key nor surface, because it is not
  pressed.

### 1.5 Elevation

The system is flat: no tonal elevation (`tonalElevation = 0` on sheet and menu), no glow. There are
exactly three shadows in the app:

| Where | Shadow | Source |
|---|---|---|
| `YantraMenu` | 8dp | `Sheets.kt:523` |
| ink chrome (`inkFloat`) | 6dp | `ink/InkParts.kt:71` |
| a block being dragged on a page | 12dp | `node/NodePageScreen.kt:2070` |

A sheet and a dialog are found by their `cardBg` fill alone.

### 1.6 Motion

**The law** (DESIGN §2.2): one-shot, never at rest. The one exception is the live session arc.

| Token | Value | Source |
|---|---|---|
| `ARRIVE_MS` | 180 ms | `Page.kt:833` |
| `LEAVE_MS` | 120 ms | `Page.kt:836` |
| `ScreenMotion.OUT_MS` / `IN_MS` | 90 / 210 ms (in starts after out); slide spring damping 0.9, `StiffnessMediumLow` | `Transitions.kt:52` |
| `ScreenMotion` drill | x-axis, ⅓ width | |
| `ScreenMotion` rise | tool routes `calendar` / `stats` / `search` / `settings` / `focus`; y ⅒ | |
| `SizeSpring` | damping 0.9, `MediumLow` | `Motion.kt:40` |
| `PlaceSpring` | `MediumLow` | `Motion.kt:85` |
| `swapThrough(rise)` | out `LEAVE_MS` linear, then in `ARRIVE_MS` `LinearOutSlowIn` | `Motion.kt:50` |
| `revealIn` / `revealOut` | height spring and fade | `Motion.kt:66–78` |
| `appearIn` / `appearOut` | fade only | `Motion.kt:81–82` |
| `arrives()` | lazy item: fade in `ARRIVE_MS`, out `LEAVE_MS`, place `MediumLow` | `Page.kt:739` |
| `rememberSettled` | suppresses `arrives` on first load | `Page.kt:753` |
| `rememberPulse` | 80 ms up to peak, then spring 0.5 back | `Page.kt:773` |
| `risesIn` | 220 ms fade plus 6dp rise | `Page.kt:791` |
| `pressable` | 0.98 press scale, spring 0.6 | `Page.kt:809` |
| `YantraMotion.fastSpatial` / `spatial` / `effects` | spring 0.6 / 800; spring 0.85 / 380; tween 200 | `Theme.kt:346` |
| Checkbox choreography | frame undraw 280, ring 220, strike 280 (+140 delay), bindu at 300 (THUD), bulk short form 200 within 800 ms | `YantraCheckbox.kt` `Timing` |
| Bar small title fade | 150 ms | `Chrome.kt:276` |

**Competing:** `YantraMotion` (`Theme.kt`; 16 uses, in `NodePageScreen.kt`, `Running.kt` and
`AccentPillButton`) and the `ARRIVE_MS` family (`Page.kt` / `Motion.kt`, used everywhere else) are
two motion vocabularies (C36).

### 1.7 Iconography

- **One set.** `YantraMark` (`YantraIcons.kt:57`) has 49 marks drawn in a 28-unit space at stroke
  1.6. They are drawn by `YantraIcon(mark, size, tint)` (`YantraIcons.kt:180`), or by
  `DrawScope.drawMark` inside an existing Canvas.
- **Three sizes.** `YantraIcons.Small` 16 is for a chip. `Medium` 20 is for a row or circle.
  `Large` 24 is for a key.
- **No Material icons.** `YantraButton`, `SelectChip`, `NeutralChip`, `NavCircle` and `ChipData`
  only accept a `YantraMark`.
- **Hairline by default.** `Play`, `Pause` and `Stop` are filled transport. `Add` stays hairline on
  its filled key.
- **Default tint** is `checkOutline`.
- **The app's identity marks:**
  - `AppMark` (`YantraUi.kt:199`): bhupura and bindu, drawn.
  - `AppIconMark` (`YantraUi.kt:224`): the launcher tile.
  - `ListGlyph` (`ListGlyph.kt:38`): a list's mark or emoji.

**Competing:**

- `NavCircle` still takes an `iconSize` parameter that it ignores; marks always draw at Medium.
- `BarKey` draws at 23dp (`Page.kt:875`), which is off the three sizes.

---

## Part 2 — Components

Each component below gives its purpose, anatomy, variants and states, size and target, do and
don't, and its source.

### Page structure

**PageHeader** (`Chrome.kt:244`)

- **Purpose:** the top of every screen but Home and the node page.
- **Anatomy:** `TopBar` (back `NavCircle` · fading `BarTitle` · `NetworkPulse` · actions), then an
  optional `ScreenTitle` (top 14, bottom 20).
- **States:**
  - `collapsed` fades the bar title in.
  - `largeTitle = false` is for screens that put `LargeTitle` inside their own scroll (the default
    for a scrolling screen).
- **Do:** actions as `NavCircle` or `WordKey`, and few of them (the reach law: the top third holds
  the name).
- **Competing:** the node page's `PageBand`, Home's hero and the smart list's header are their own
  headers.

**TopBar** (`Chrome.kt`) — the one top bar (R13)

- A fixed-height row with `BAR_INSET` (12) / 6 padding: back `NavCircle`, a title slot that fades
  in 150 ms, `NetworkPulse`, then the screen's keys.
- **Used by:** `PageHeader` (eight screens), the task/list page's `PageBar` (its trail and folded
  name in the title slot; it was at `PAGE_MARGIN` 22 / 10, so Back sat 10dp further in), the smart
  list's header (the rule eyebrow and title follow under it), Focus. The ink editor keeps its
  fixed `INK_BAR` height but uses `BAR_INSET`.

**BarTitle** (`Chrome.kt:319`)

- 19sp W700 −0.3, one line.

**LargeTitle** and **TitleScroll** (`Chrome.kt:339`, `363`)

- `LargeTitle` is `ScreenTitle` as the first scrolling item, with top 14 and bottom 20 (callers use
  20–32).
- `rememberTitleScroll(LazyListState | ScrollState)` gives `.past`, which feeds `collapsed`.

**ScreenTitle** (`Page.kt:126`)

- **Purpose:** the one large word.
- **Look:** 32 W800 −0.8 lh 38, display face, max 2 lines; an optional `note` at row size, W500,
  dim, on the baseline 10dp after.
- **Don't:** two on one screen.

**Heading** (`Page.kt:176`)

- **Purpose:** a landmark under the name.
- **Variants:**
  - `large`: 24 W800 −0.6, min height 40.
  - default: 15.5 W700, min height 32.
  - `highlighted`: the accent band (`HighlighterBand`: lower 40% of the line, 3dp lead, +9dp,
    3dp corners), swept once in 240 ms; meaning *now*.
  - `note`: meta, dim, at the far edge.

**SectionHead** (`Page.kt:252`)

- `SectionLabel` with `group` (28) above and `s` below, or `s` above when `spaced = false`.

**SectionLabel** (`Common.kt:171`)

- 12sp W700, uppercase, +1.4, muted.

**Note** (`Page.kt:273`)

- 12.5sp, lh 18, muted. One sentence.

**Stat** (`Page.kt:608`)

- A 24 W800 figure with a 12.5 W500 muted label under it, for the two or three numbers a screen
  exists to show.

**ComposedEmpty** (`Chrome.kt:153`)

- **Anatomy:** a faint `AppMark` at 34dp, a 14.5 muted centred sentence, and an optional Soft
  `YantraButton`. Vertical padding 40, gap 10. Rises in.
- **Don't:** a row that says "empty" inside a list; the page law says don't draw what isn't there.
- **Slot:** `mark` replaces the quiet app mark (Focus passes a 60dp mark).
- **The one exception:** Stats' `NoFocusYet`, a titled "ceremony" empty with the focus glyph (C17).

### Rows

**Line** (`Page.kt:304`)

- **Purpose:** the row nearly every screen is a list of.
- **Anatomy:** `lead` (in a 36dp column) · title (15, W500 / W600 `strong`) · `note` (12.5 muted,
  2 lines) · `meta` (12.5 W500 dim, tabular, 12dp start) · `trailing` (8dp start).
- **States:**
  - `struck`: dim, and struck with the task row's pen (`TitleStrike`, seeded by `opens` or the
    title) — no font line-through anywhere.
  - `quiet`: muted.
  - `ink` override.
  - `onClick` / `onLongClick` give a ripple; with neither there is no ripple and no role.
- **Size:** min 48, or 56 with a note (8dp vertical padding). The `inset` default is `PAGE_MARGIN`.
- **Do:** pass `opens` so the title travels to its page (`sharedTitle`).
- **Don't:** put a card, fill or divider under it.

**Task row**

- **Purpose:** a task on a list. It is *not* a `Line`: it is `TextualBlockRow` in
  `node/NodePageScreen.kt`.
- **Anatomy:** a 26dp `YantraCheckbox` · the title (row type, **up to 2 lines**, then an ellipsis)
  with an `InkStrike` overlay · a trailing `Forward` chevron (with the open-subtask count) · under
  the title, one `MetaLine` (below): square chips for what needs you, then words. Nothing else —
  priority is the glyph's frame, who added a task is on its page ("Added by @x").
- **No parts, no line:** the row is just its title.
- **Chevron:** on a list (read-only rows) only when the task has something inside it (any child
  block); on a task's page (editable rows) always, as it is the only way in there.
- **List header:** one line, "N to go · M done" ("All done" in `accentText`). The progress bar
  that repeated it was removed; the sentence carries both numbers.
- **One component.** The read-only body is `TaskRowBody` (`ui/components/TaskRow.kt`), with
  `TaskGlyph` and `TitleStrike` beside it. Parameters: `taskId`, `title` (AnnotatedString),
  `style`, `done` (drives the per-line strike), `meta` (the line's parts), `titleModifier`,
  `travels` (shared title), `placeholder`, `onTitleLayout`, `lead` (a slot on the title's first
  baseline: the Week's hour or a running clock), `trailing` (the title row's end: elapsed clock,
  chevron), `density` and `below`. What the line says is `rowMetaParts` (below); each screen only
  supplies a `RowMetaContext`.
- **Used by:** list pages and smart lists / Today (`TextualBlockRow`, read-only tasks), the Week
  page (`WeekHome.TaskLine`), the calendar rail (`RailRow`, no glyph: the rail arms, it doesn't
  tick; "planned N×" goes in the `below` slot), Stats' breakdown (`RowDensity.Compact`: 20dp glyph,
  one line, no meta line, the duration in `trailing`) and Search's task hits (struck when finished, no
  glyph). The task page's editable subtask lines keep their text field but share `TaskGlyph`,
  `TitleStrike` and the tail; the page band's own glyph is `TaskGlyph` at 26 (it was 30).
- **`RowDensity`** (`TaskRow.kt`): `Regular` (26dp glyph, 2 lines, meta line) or `Compact` (20dp, 1
  line, no meta line) — the two glyph sizes C24 allows. Both `TaskRowBody` and `TaskGlyph` take it.
- **`TaskGlyph(priority = name)`** takes the priority option's *name*; the frame colour is
  `priorityInk` (below), so no host has a rule of its own.
- **Shared by every host:** the swipe is `swipeToStart` and the band is `startedWash` (both below).
  **Hosts keep their hands** on the glyph's target, the band's inset and the drag. The Week's glyph target is margin-wide, its band is drawn by the line, its rows are
  at least 54 (`LINE_HEIGHT`), its glyph is centred, and its swipe lets a leftward drag reach the
  pager; a list row's glyph sits at the title's top and its wash is `ListGroupRow`'s.
- **The Week** reads its line under its day heading (`listedUnder`): a date-only due on that day is
  the heading's to say; today's time becomes the line's chip and leaves the title line. The Week
  draws no chevron.
- **Still separate, on purpose** (each is not a task row):
  - Search's *list and event* hits: they are pages and appointments, so a plain title; only task
    hits use `TaskRowBody`. "Where" is `WhereMark` (dim, no hue: search knows the name only).
  - The calendar day list's *events* (`DayRow`): appointments, not tasks, so a `Line` with the hour
    in the lead. Its *tasks* are `TaskRowBody` with the hour in the glyph's place, read like the
    Week (the viewed day goes unsaid; a timed task's hour is the slot, not a chip).
  - The archive (`ArchivedRow`) is `TaskRowBody` with no glyph — an archived task can only be
    restored, so the restore key is its trailing. Its line is `history`: the list, then
    "Done 21 Dec" (`RowMetaTask.doneOn`) as words.
- **The strike** (`TitleStrike`, `strikeSpan`) runs through the middle of the lowercase letters
  (half an x-height above each line's baseline, not the line box's middle) and stops at the end
  of the visible text, a cut line's "…" included.
  - Stats' *list, workspace and person* rows: not tasks, so no glyph; the same type as the task rows.
  - The task page's sibling switcher, and the widget row (Glance cannot use Compose UI; it is to
    call the pure functions below — see the audit's widget list).

**rowMetaParts** (`ui/format/RowMeta.kt`) — what a task row says, everywhere

- `fun rowMetaParts(task: RowMetaTask, context: RowMetaContext): List<MetaPart>` — pure Kotlin,
  plain data in, so app rows, widgets and notifications all call it (`rowMetaText(parts)` joins it
  for a notification). `metaTaskOf(chips, …)` and `RowContext.metaContext(…)` (`RowContext.kt`)
  build its inputs from what a row already has.
- **Order:** chips first, then the list, then other words (another date, somebody else), then tags,
  so tags are what give way.
- **Context:** `listedUnder` (the Week's heading, or today on a view whose rule names the due
  date), `showList` (false on the list's own page), `showDate` (false while a clock runs),
  `showPerson` (false where the view pins a person), `me`, `hiddenTagIds` (tags the view pins).

**MetaLine** (`Common.kt`)

- Draws `rowMetaParts`' output on one line: `PropertyChip`s for the chips, 8dp apart, then the
  words at 13.5 W500 — the list in `textSecondary` after a 7dp round dot in the list's colour,
  dates and people in `textDim`, tags in their label's soft tint (`labelText`: the hue lerped
  toward the page ink, never saturated), " · " in a fainter dim.
- Too long: trailing tags drop and a dim "+N" says how many (`tagsToDrop`, fitted on intrinsic
  widths — a plain `Layout`, no recomposition per frame); past that the words ellipsise.

**ListGroupRow** (`ListSurface.kt`)

- A row wrapper whose only fill is `startedWash` (below), when the task is started.

**Modifier.startedWash** and **WashJoin** (`components/ListSurface.kt`) — the one in-progress wash (R5)

- **What:** the `startedWash` band behind a task you are on. Fades in 220ms, out 160ms; follows a
  swipe-to-start as it grows in; squares the corners that meet a started neighbour.
- **Parameters:** `started`, `join: WashJoin = NONE`, `swipe: (() -> Float)?` (from
  `SwipeToStartState.progress`), `insetStart`, `insetEnd`. Corner radius `surface`. Drawn in draw.
- **Used by:** the Week's lines (inset `PAGE_MARGIN − 10`, follows the swipe), `ListGroupRow`
  (smart lists), the list/task page's `Wrapper` (with `WashJoin` runs).

**rememberSwipeToStart** / **Modifier.swipeToStart** (`components/SwipeToStart.kt`) — the one swipe (R4)

- **What:** a rightward swipe puts a task in progress or takes it out. Claims the pointer only once
  the drag is plainly rightward (a leftward one reaches the pager); commits past `SWIPE_COMMIT`
  (72dp) with one haptic tick; travels to 1.25× at most; springs back (0.7) when let go short; on a
  commit that starts the task the ring is handed over (`handOverRing`), never redrawn.
- **Parameters:** `rememberSwipeToStart(key, inProgress, onToggle, commitAt = 72.dp)` →
  `SwipeToStartState` (`progress` for `TaskGlyph` and `startedWash`); `Modifier.swipeToStart(state,
  enabled)`.
- **Used by:** the Week's `TaskLine`, the list/task page's `TextualBlockRow`, and the task page's
  own glyph (`commitAt = 56.dp`: the glyph is all there is to swipe).

**WhereMark** / **WorkspaceDot** / **whereInk** / **appendWhere** (`Page.kt:892–964`)

- **Purpose:** "where a task lives".
- **Anatomy:** a 9dp dot (radius 40% of its box) in the workspace colour, 5dp, then the list name
  at 12.5. The name is W600 and lerped 62% toward the workspace colour; it is W500 muted or dim
  when there is one workspace (`workspace = null`).

**priorityLevel** / **priorityInk** (`components/RowContext.kt`) — the one priority rule (R3)

- **What:** by the option's name, any case: High → crimson (`overdue`), Medium → amber
  (`warning`), anything else → none. The option's stored colour is never used for the frame.
- **Parameters:** `priorityLevel(name): PriorityLevel?` (pure, for the widget);
  `YantraColors.priorityInk(name): Color?`.
- **Used by:** `TaskGlyph` (so the Week, list and page rows); the widget is to switch to it.

**spine** (`YantraUi.kt:169`)

- A 3dp rounded rule at a surface's leading edge, meaning *the workspace* (or the accent when the
  thing is live). Never drawn with only one workspace.

**SwitchLine** (`Sheets.kt:628`)

- A `Line` whose whole row toggles, with a `YantraSwitch` (display-only) trailing.

### Actions

**YantraButton** (`YantraButton.kt:52`)

- **Purpose:** the one button.
- **Anatomy:** a key capsule, padding 20 / 13 (about 46dp tall), an optional Small mark, label at
  15 W700.
- **Tones:**

  | Tone | Fill | Ink | Use |
  |---|---|---|---|
  | `Solid` | accent | onAccent | at most one per screen |
  | `Soft` | accentFill | accentText | an affirmative that isn't the only way out; the empty-state action |
  | `Quiet` | secondaryButton | textSecondary | the alternative; **destructive acts** |

- **States:**
  - `enabled = false`: text dim, and Solid's fill drops to accent @ 35%.
  - `busy`: a 17dp spinner replaces the label and disables the button.
- **Don't:** outline it, or colour a delete.
- `AccentPillButton` (the outlined second soft button) and `GroupDivider` were deleted (C9, C38).

**WordKey** (`Page.kt:409`)

- **Purpose:** an action that is a word (Today, Someday, Clear, the dismiss in `SheetActions`).
- **Anatomy:** a 48dp press, words at 13.5 W600 on an optional `ground` capsule (min height 36,
  12dp horizontal padding); an optional bold `count`.
- **Do:** give it a ground only when it is *on*.

**NavCircle** / **NavCircleSurface** (`Chrome.kt`) — `NavCircle` is now `IconKey(fill = Quiet)`

- **Look:** a 38dp circle filled `tileWarm` (or `accentFill` when `accent`), with a Medium mark in
  `textSecondary` / accent (C25).
- **Target:** 38dp drawn; Compose widens the press toward 48 when nothing else is near. Where a
  neighbour is close, wrap it in a 48dp box (Home's settings disc does).

**IconKey** / **KeyFill** (`components/Chrome.kt`) — the one round key (R14)

- **What:** a mark in a circular press area: every "mark you press".
- **Parameters:** `mark`, `contentDescription`, `onClick` (null: a picture of a key), `fill:
  KeyFill = None | Quiet (tileWarm) | Accent (accentFill)`, `drawn` (the disc, default 38),
  `target` (the press, default 48), `markSize` (one of the three `YantraIcons` sizes, default
  Medium), `tint` (defaults: muted bare, secondary on Quiet, glow on Accent), `onClickLabel`, `on`.
- **Used by:** `NavCircle` (Quiet, drawn = target = 38), `BarKey` (bare, Large), the date picker's
  month arrows (`MonthKey`, Small), the rule builder's remove ×, the due sheet's clear-time ×, the
  rail's open chevron, Stats' play/stop, the player's `TransportKey` (Accent, 48), the capture bar's
  send (Accent, 40 in 48), Home's settings disc (Quiet in a 48 press).
- **Still separate:** Focus's 76dp pause key (its mark turns over with `AnimatedContent`), Home's
  `IconCell` (a radio choice, not an act), the timeline's handles and dots (instruments, not keys),
  the ink kit's keys (`INK_KEY`), and Settings' workspace dot (a swatch).

**BarKey** (`Page.kt`)

- `IconKey` bare at Large (24dp; it was 23, off the three sizes), `textMuted` or the accent when
  `on`, in the 48dp `TRACK`.

**TodayKey** (`Page.kt`) — R19

- The accent `WordKey("Today")` on `accentFill`: the way back to today. Used by the Week and the
  calendar.

**AddKey** (`YantraUi.kt:275`)

- **Look:** a 52dp circle in `keyTile` with a 1dp `keyEdge` and the Large `Add` mark in `keyPlus`.
  0.9 press, spring. No shadow.
- The KDoc says 56dp; the code is 52.

**NeutralChip** (`YantraUi.kt`) — also takes `enabled` (off: `DISABLED_ALPHA`, eased, unpressable);
the selection bar's `SelectionChip` is a plain call to it.

- **Purpose:** a quiet offer.
- **Look:** a `tileWarm` capsule, an optional Small mark, label at 13.5 (caption when `compact`),
  W600, `textSecondary` (`textMuted` when `quiet`). Padding 15 / 9, or 10 / 5 when compact.
- **Competing:** looks identical to an unselected `SelectChip` while meaning "act", not "choose".

### Choosing

**SelectChip** (`SelectChip.kt:40`)

- **Purpose:** the one selectable chip.
- **Look:** a key capsule. Off is `tileWarm` with `textSecondary`; on is `accentFill` with
  `accentText`. Takes no focus.
- **Sizes:**

  | Size | Text | Padding | Height |
  |---|---|---|---|
  | `Medium` | 12sp | 14 / 9 | about 34dp |
  | `Small` | 11sp | 9 / 5 | about 24dp |
  | `stretch` (segmented) | 12sp | 6 / 12 | |

  An optional Small mark sits before the label.
- **Rule:** a choice between named things, even two, is `SelectChip`s. On or off is a switch.

**WordTabs** (`Page.kt:457`)

- **Purpose:** 2–4 views of one thing.
- **Look:** words at 15.5 in the display face. The chosen one is `textPrimary` W700; the others are
  `textDim` W500. There is no track. Each tab is 48 tall with 10dp horizontal padding. The chosen
  word settles with a 1.07 pulse.

**YantraSwitch** (`Sheets.kt:591`)

- **Look:** a 46×28 key track with a 20dp disc and 4dp padding. Off is `tileWarm` with a dim disc;
  on is `accentFill` with an accent disc. The disc travels on spring 0.7. Disabled is 40% alpha.
- `onCheckedChange = null` makes it a picture of the state.

**Swatch** / **SwatchRow** / **LabelSwatchRow** (`Sheets.kt:661`, `703`, `728`)

- **Look:** a 40dp circle target. The dot is size − 8, scaled to 0.7 when unchosen and 1.0 when
  chosen, with a black or white tick.
- `LabelSwatchRow` gives the five label colours, plus "no colour" (dim).
- **Competing:** Settings' workspace dot (14dp), Appearance's `ColourChoice` and `IconChoice`, and
  the ink kit's `InkSwatchGrid` (`InkParts.kt:186`) each draw their own picker.

**DayCell** (`Page.kt:521`)

- **Purpose:** a date you can press.
- **Anatomy:** an optional weekday letter (11 W600) · a number in a disc (min 36×32) · a 4dp
  marked dot.
- **States:**
  - today: solid accent with the number in `onAccent`.
  - `chosen`: `neutralChipBg` disc with a 1.1 pulse.
  - `landing`: `accentFill`.
  - `faded`: dim number.
  - `marked`: dot.
  - `enabled = false`: 40% alpha.
- **Height:** 60 with a letter, 48 without, 44 in the date picker.

### Values and status

**PropertyChip** (`Common.kt`) — the square chip: *this needs you*

- **Look:** a `tiny` (4dp) radius ground, padding 8 / 2, a Small mark (or a 6dp round dot),
  caption 11 W600, colours from `chipStyleFor` (Overdue crimson, Due accent, None neutral).
- **Only** `MetaLine` draws it, and only for an overdue date, a date that is today, or "You" in a
  shared workspace. The task page's `PropertyPill` is the round pill: it is tapped to change.

**FocusCount** (`Common.kt:153`)

- The accent `Focus` mark at Small, then the count at 11 W600.

**YantraCheckbox** (`YantraCheckbox.kt:226`)

- **Purpose:** the three-state task glyph: `OPEN` (bhupura), `IN_PROGRESS` (accent ring in the
  frame) and `DONE` (bindu).
- **Size:** default 28; rows use 26.
- **Ink:**
  - `frameTint` is crimson or amber for priority, on task lists only.
  - `swipeProgress` traces the ring during a swipe-to-start.
- **Tap** completes, or undoes a done task.
- Haptics and tempo come from `LocalYantraHaptics` and `LocalCompletionTempo`.

**InkStrike** (`YantraCheckbox.kt:494`)

- A hand-drawn accent stroke (2.2dp, round caps) through 44% of the title's height, seeded by the
  task id. Underline marks reuse its path.

**RunningGlyph** (`Running.kt:222`)

- A neutral gate with an accent ring, at 20dp, for a task being timed.

### Fields

**YantraField** (`YantraField.kt:41`)

- **Purpose:** the one single-line text field.
- **Look:** a `tileWarm` key capsule, padding 14 / 13, text at 15, accent caret, placeholder dim.
- **Variants:** `secret` (password and no-screenshot keyboard), `mono`, `enabled`, `onDone`.
- **Don't:** outline it.
- **Competing:**
  - `QuickAddBar` (`ListSurface.kt:74`) hand-rolls its own field (`TextFieldValue`, capture
    highlighting) and a 40dp send key with a panel radius and a border (C10).
  - EventSheet's two fields are hand-rolled.

**NodeActionsMenu** and **RenameDialog** (`components/Sheets.kt`) — R18

- **What:** the one long-press menu on a list, view or group, and the one rename dialog ("Rename",
  the name, Save).
- **Parameters:** `NodeActionsMenu(expanded, onDismiss, onRename?, onDelete?, onPin?, pinned,
  onColour?, colourLabel, onMove?, moveLabel, deleteLabel, leading)`; items appear only when given,
  always in the order Pin, Rename, Icon and colour, Move, Delete. `RenameDialog(initial, onDismiss,
  onRename)`.
- **Used by:** Home's view rows, list rows and group banners; the smart list's options menu (with
  "Edit rules" as `leading`).

### Floating surfaces

**YantraSheet** (`Page.kt:656`)

- **Purpose:** a decision that needs room.
- **Anatomy:**
  - `ModalBottomSheet` in `cardBg` with 24dp top corners and no tonal elevation.
  - A 36×4 handle in `tileBorder`, top 10 / bottom 6.
  - A title row (min 40, `SheetTitle` plus an optional `action`).
  - Content inset `PAGE_MARGIN`, spaced `m`, rising in; an optional pinned `footer`.
- **Variants:** `partial` (half height first), `scrollable`, `inset = 0` for edge-to-edge
  children.
- The sheet is lifted over the IME and the navigation bar.

**SheetTitle** (`Sheets.kt:127`)

- 19 W700 −0.3, display face, max 2 lines.

**SheetActions** (`Sheets.kt:150`)

- **Anatomy:** an optional `extra` at the start · spacer · the dismiss as a `WordKey` · 8dp · the
  act as `YantraButton`.
- **Variants:** the act is Solid, or Quiet when `destructive`.

**YantraDialog** (`Sheets.kt:190`)

- **Look:** a centred `cardBg` surface (16dp radius), max width 440, padding 22 / 20, spaced 12.
  `SheetTitle`, then the content, then `SheetActions`. It rises in.
- **Wrappers:**
  - `TextFieldDialog` (`Common.kt:189`): a `YantraField` and an act.
  - `ConfirmDialog` (`Common.kt:211`): a 14.5 secondary body; `destructive` by default.

**YantraMenu** / **YantraMenuItem** (`Sheets.kt:508`, `534`)

- **Menu:** `DropdownMenu` in `cardBg`, 16dp radius, 8dp shadow, min width 184.
- **Items:** 48dp rows, 16dp horizontal padding, words at 15 W500, an optional 28dp lead. The
  chosen item has an accent Check at the far edge. `quiet` items are muted; disabled items are dim.

**YantraDatePicker** (`Sheets.kt:255`)

- **Anatomy:** a month header (15.5 W700) with 40dp arrow keys, narrow weekday letters, and six
  weeks of `DayCell` (44dp). Pages by arrow or by a 56dp swipe; the slide is a spring plus fade.
- The rule builder now uses it too; its own `MonthGrid` is gone (C5).

**YantraTimePicker** (`Sheets.kt:372`)

- **Anatomy:** two snapping wheels, 64dp wide, three 44dp rows. The centre row is a `tileWarm` key
  band at 22 W700; the others are 17 W500 dim.
- On a 12-hour phone, AM and PM are small `SelectChip`s.
- The "22sp" and "17sp" are literals (`Sheets.kt:395`, `408`, `486`).

**DateSheet** (`Sheets.kt:753`)

- A `YantraSheet` holding a date picker, Set, and an optional Clear.

**DueSheet** (`DueSheet.kt:101`)

- Date, an optional time (wheels open inline), and reminders, with a permission reach note.

**Bottom dock**

- `NowDock` / `BottomBar` / `NowPlayer` (`Running.kt:747`, `784`, `265`): the dock under a list.
  It holds the now-player deck (spine, `RunningGlyph`, `TransportKey`) above the capture field.

### Text

**inlineAnnotated** (`InlineText.kt:143`) and **Modifier.inlineMarks** (`InlineMarks.kt:97`)

- **Read-only rendering:** `**bold**`, `*italic*` and `` `code` `` are styles; their markers are
  removed. A link `[[…]]` collapses to its title, in the accent W600, or muted and underlined when
  broken.
- **Marks:**
  - `==highlight==` is the Today band (`highlighterInk`).
  - `<u>underline</u>` is the `InkStrike` path, 2.5dp below the baseline, in the accent.
- Marks travel as `MARK_TAG` annotations and are drawn from the layout, so they wrap.
- **In a field**, `InlineTransformation` (`InlineText.kt:248`) dims the markers. Per the current
  decision they show only at the caret.

### The mark

- **AppMark** (`YantraUi.kt:199`): the frame in `checkOutline` with the bindu in the accent.
- **AppIconMark** (`YantraUi.kt:224`): the Day or Night launcher tile.
- The splash wordmark is at 46.

### Ink editor kit

Source: `ui/ink/InkParts.kt`. Internal to the sketch screen.

- **INK_KEY 48:** every round key.
- **inkFloat / inkSurface:** `cardBg` with a 6dp shadow, the one sanctioned shadowed chrome.
- **inkKeyGround(on):** an `accentFill` wash fading over `ARRIVE_MS`.
- **InkWidthTrack:** a 48dp-tall drag track with a 20dp disc.
- **InkSwatchGrid** with `SWATCH` 40.
- **Shapes:** `KeyShape` / `RailShape` are key; `PanelShape` is surface.
- **DockWord** (`InkDock.kt`): a private copy of `WordKey`.

### Words: dates, times, lengths, progress (`ui/format/`)

Pure Kotlin (no Compose, no Context), so the data layer and the widget call them too. Tested in
`app/src/test/.../ui/format/FormatTest.kt`.

**Dates** (`Dates.kt`, R6) — day first everywhere.

- `relativeDay(d, today)`: the one copy of "Today" / "Tomorrow" / "Yesterday", or null.
- `label(d | epochMillis)`: a row's date — `relativeDay`, else `short`. `labelWithTime(millis)`
  adds `Clock.format`. `short(d)`: "21 Dec", "21 Dec 2027" in another year.
- `withWeekday` "Mon 21 Dec", `withWeekdayAndYear` "Mon 21 Dec 2026", `weekdayLong` "Monday 21
  Dec", `long` "Monday 21 December" (headings, TalkBack), `monthYear` "Dec 2026", `absolute`
  "20 Dec 2026" (a rule's fixed date).
- `dayName` / `besideName`: a day heading's name and the date beside it (the Week, the calendar).
- `weekSpan(week)`: "21 – 27 Dec", "28 Dec – 3 Jan" across a month end (the calendar's week title
  used to say "28 – 3 Jan").
- `ago(d)`: "today", "5 days ago", "Dec 2025" (the archive). `countdown(d)`: "3d left", "Due today",
  "2d over" (deadline chip).
- **Used by:** chips (`Chips.kt`), the property sheet, smart-list rule words, the calendar,
  the Week, Home, the event sheet, meeting details, event rows, the timeline, the date picker,
  focus history, the archive, the rule form.

**Clock** (`Dates.kt`, R7): `Clock.format(time, is24 = Clock.phone24)` — "14:00" or "2:00 PM",
following the phone's 12/24-hour setting; `Clock.range(a, b)` "09:00 – 10:30". `Clock.phone24` is
refreshed in `App.onCreate`, `MainActivity.onStart` and `ReminderReceiver.onReceive`. Used by every
time the app prints: the Week, the calendar, event rows, meeting details, Home's Next, the due and
event sheets, reminders and the summary notification, notification settings.

**Durations** (`Durations.kt`, R8): one spelling, the compact one — `short(minutes)` "45m", "1h
30m", "2h" (never "2h 0m", "2 hours" or "1 h 30 min"); `ofSeconds(secs)` (under a minute "42s");
`of(Duration)`; `spoken(minutes)` "1 hour 30 minutes" for TalkBack. Used by Stats, focus history,
Home/Week "booked", the event sheet's Length (menu and value), meeting details and the rule form.

**Progress** (`Durations.kt`, R20): one verb, "to go" — `words(open, done)` "3 to go · 2 done" /
"All done" (a list's header), `short(open)` "3 to go" / "All done" (the Week's Today note, Home's
top line).

### Ink kit additions

**SlotKey** (`ink/InkParts.kt`, R12): a pen slot as a key — its stroke over its name in the
`instrument` style, lit with `inkKeyGround`. Parameters: `slot`, `on`, `width`, `height`,
`strokeSize`, `labelGap`, `onClick`, `onLongClick?`. Used by the pen kit (`KitSlot`, 48×60) and the
dock (`DockSlot`, along the dock's axis).

### The mark's geometry

`markGatePath` (`YantraGlyph.kt`) is the one gate, from `domain/MarkGate`; the `bhupuraPath` alias
is gone. The widget and launcher drawables carry transcriptions, and
`MarkGateDrawablesTest` fails if any of them drifts from `MarkGate.build` (R22).

---

## Part 3 — Where the system is written down

| | Status |
|---|---|
| `DESIGN.md` | The why. §2 laws, §2.4 parts table, §4 colour values, §5 type, §6 shape and reach, §7–11 glyphs, capture and ink. Stale against code in: §4.4 (three accents, four in code), §4.5 (startedWash 9/12 vs 11/16), §2.4 (SectionHead 11sp vs 12), §6 radius table. |
| This file | The what. |
| `docs/design-system-conflicts.md` | Every departure, with options. |
| `ui/debug/DesignCatalogue.kt` | The catalogue screen. |
