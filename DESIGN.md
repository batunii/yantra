# Yantra — the design language

A specification, written so that someone who has never seen the app can design a new screen for it
and have it look like it was always there.

Two things to know before anything else. **Every rule here has a reason**, and the reason is given,
because a rule without one gets broken the first time it is inconvenient. And **the code is the
truth** — every value below is quoted from a named file, so anything ambiguous can be settled by
reading it rather than by guessing.

This file is the *why*. The *what* — every token's value and every component's anatomy, states and
source — is [docs/design-system.md](docs/design-system.md), and every place a screen departs from it
is listed for decision in [docs/design-system-conflicts.md](docs/design-system-conflicts.md). Debug
and fast builds draw the whole system at Settings → Debug → Design system.

---

## 1. What the app is, in one paragraph

Yantra is a to-do app whose notes are as good as a notes app's. Three pillars: **tasks**, **notes**
(typed, drawn, photographed — all first class), and **focus** (time given to a task, kept as a
ledger). Its files are plain Markdown in a git repository the user owns, which is a promise to them
rather than an implementation detail. The core loop is **capture → triage → do**, and capture is
never allowed to be blocked by anything.

Design consequence: the app is a *document* you work in, not a dashboard you monitor. Nothing
should feel like telemetry.

---

## 2. The two laws

### 2.1 The colour law

> `YantraGlyph.kt`, `YantraColors.kt`

Each hue lives on exactly one layer, and never appears on another:

| Layer | Hue | What it means |
|---|---|---|
| Structure | warm neutral | frames, tracks, grounds, text, rules |
| **Your own effort** | the accent (cobalt by default) | engagement, sessions, the bindu, the ink strike, **done** |
| **The world asking** | crimson / amber | priority — **task rows only** |
| Rest | grey | the break arc |

Three consequences that look like mistakes if you don't know the law:

- **Completion is the accent, never a separate "success" green.** Finishing is your effort, not a
  system status. A status green would open a fifth hue layer the law has no room for, and would
  disagree with the bindu. (Emerald, when it is the accent, is green *because* it is the accent.)
- **Priority never enters the focus view.** A crimson enclosure you stare at for twenty-five minutes
  is ambient alarm. Priority survives there as a text label, never on the glyph.
- **The accent is choosable; crimson and amber are not.** The world does not take requests.
- **The accent is spent, not spread.** On the week Home it marks one thing, today, plus what was
  always its own: a finished task and a running clock. A screen where the accent is on every row
  has no way left to say where you are.

The law is why there is no hue engine. An earlier palette derived everything from one user-picked
hue, every role rotating together — which meant effort could be painted in the priority hue and the
layers stopped being readable.

### 2.2 The motion law

> `YantraGlyph.kt`

**Motion is punctuation, never texture.** One-shot transitions only. *Nothing on screen moves at
rest.*

One sanctioned exception: the live session arc, one revolution per session. One sanctioned rotation:
a trikona settling 12° → 0° as it is laid down.

No pulsing, no breathing, no shimmer, no glow. `accentGlow` exists in the palette and is deliberately
just the flat accent — a lit accent is texture.

### 2.3 The page law

> first drawn on the week Home (`ui/home/WeekHome.kt`); carried to the rest of the app screen by screen

The week Home was rebuilt until it read as a page and not as furniture, and what made the difference
there is the rule everywhere. Four parts, and each is a thing to take away rather than to add.

**Everything sits on the page.** One ground. A header is not a band of its own colour; a row is not a
card; a setting is not a box with a line of text in it. A surface gets a fill of its own only when it
floats above the page — a sheet, a dialog, the dock, a task being carried — or when the fill is
*state*: the wash on a task you are on, a selected chip.

**Nothing is drawn round or under anything.** No rule under a header, no hairline between rows, no
outline on a field, a chip or a button. A control is found by its fill — the raised surface
(`tileWarm`), which shows on the page and on a sheet alike — and a group is found by the space above
its label. The exceptions are lines that are the content: the hours of a timeline, ink, the ring of a
running session, a repository's spine.

**One large word a screen.** A screen's name is its large word — 32sp, 800, the display face, set the
way Home's greeting is — against small quiet text. A second landmark, where a screen has one, is
24sp/800 (Today, a week, a finished session). Everything else is the size of a task or smaller, and
800 is used for nothing but those words. Section labels are the small tracked capitals of
`SectionLabel`, on every screen.

**Only what there is.** An empty day, an empty week, a count of zero, a section with nothing in it:
not drawn. The way to something that is not there is a control, never a row saying it is empty.

### 2.4 The parts

> `ui/components/Page.kt`, `ui/theme/Space.kt`, and the controls beside them

A screen is an arrangement of these and not a fresh drawing. To design a new feature, say which of
these each thing on its screen is; if something is none of them, add a part here, once, with its
reason — never draw it in place on the screen that wanted it.

| Part | What it is for | Look |
|---|---|---|
| `PageHeader` | the top of every screen but Home: back, the name, actions; folds to one row on scroll | name via `ScreenTitle`; actions are `NavCircle` or `WordKey` |
| `ScreenTitle` | the one large word: the screen's name | 32sp / 800 / −0.8, display face; optional `note` (a year, a count) beside it, dim |
| `Heading` | a landmark under the name: a day, a week, a group worth a name | 24sp / 800 when `large`, else 15.5sp / 700; `highlighted` = the accent band behind it, meaning *now*; `note` at the far edge |
| `SectionHead` | a small tracked label over a group, with the group's space above it | 12sp capitals (`YantraType.section`), 28dp above (`YantraSpace.group`) |
| `Line` | a row: lead, words, note, meta, trailing control | 48dp (56dp with a note), no fill, no rule; meta dim at the far edge |
| `WordKey` | a secondary action that is a word: Today, Someday | 13.5sp / 600; a fill only when it is *on* |
| `WordTabs` | a choice between a few views: Week/Lists, Month/3 days/Day | 15.5sp words, the chosen one full ink and heavier, no track |
| `DayCell` | a date you can press, everywhere a date is pressed | today solid accent, chosen faint disc, landing accent wash, a dot if something is on it |
| `Stat` | one of the two or three numbers a screen exists to show | 24sp / 800 figure, small label under |
| `Note` | a sentence of explanation | 12.5sp, muted |
| `YantraSheet` | a decision that needs room: a date, a person, an event | one fill (`cardBg`), 24dp top corners (`YantraRadius.sheet`), a short handle, 19sp name (`SheetTitle`); content rises in; lifted over the keyboard; optional pinned `footer` |
| `YantraDialog` | a question too small for a sheet: a name, a yes or no | `cardBg` at the surface corner (16dp), `SheetTitle`, `SheetActions` at the foot |
| `SheetActions` | the foot of a sheet or dialog | the way out is a `WordKey`; the act is the one solid `YantraButton`. **A destructive act is its word on the raised surface (`ButtonTone.Quiet`), never crimson** — crimson is task rows only; "Clear" is a bare `WordKey` |
| `YantraDatePicker` / `YantraTimePicker` | a day; an hour and minute | six weeks of `DayCell`, paged by arrow or swipe; two snapping wheels on a `tileWarm` band (AM/PM as `SelectChip`s on a 12-hour phone) |
| `YantraMenu` | a short list dropping from what was pressed | `cardBg`, surface corner, shadow, no outline; `YantraMenuItem` rows at row size, chosen = the accent tick |
| `YantraSwitch` / `SwitchLine` | something simply on or off | a key-shaped track: `tileWarm` off, accent wash on. **The rule:** on/off is a switch at the end of a line; a choice between named things, even two, is `SelectChip`s |
| `Swatch` / `SwatchRow` | a colour to pick | chosen grows to fill its target and carries a tick; nothing drawn round it |
| `YantraField`, `SelectChip`, `NeutralChip`, `YantraButton`, `AddKey`, `NavCircle` | taking a value; acting | a fill (`tileWarm`, or the accent's wash when on), never an outline |

**Space** (`YantraSpace`): xs 4 · s 8 · m 12 · l 16 · page 22 · group 28 · part 48. A screen picks
one of these; it does not invent a distance.

**Colour** is spent on: today, done, a running clock, the add key, the chosen control, and a
workspace's own colour on its spine. Nothing else is coloured.

**Motion**: one-shot, under 250ms, never at rest (§2.2).

| Where it stands | |
|---|---|
| built from the parts | the week Home; the ink editor's chrome (§11); Home's lists; a list's page and a smart view; Settings; Archive; the calendar (title, month grid, agenda, view switch, task tray, timeline dates); every `PageHeader` screen's title; fields, chips and buttons; every sheet, dialog and menu (`ui/components/Sheets.kt`) |
| not yet | Focus; Stats; the smart-list builder; sign-in; the widgets |

---

## 3. The mark

> `YantraGlyph.kt` — `bhupuraPath()`

The brand is the **bhupura**: a gated square, drawn from a 28-unit design space and scaled. Four
gates (one per side), four rounded corners.

**It is one path and nothing may redefine it.** The checkbox, the focus glyph, the day seal, the
widgets, the notification icon and the launcher icon all draw *this* path. If a new surface needs the
mark, it scales the same path.

The centre point is the **bindu**. In the focus glyph it is constant at 1.6 units — it is the centre,
not a gauge.

### 3.1 The app icon

> `design_handoff_app_icon/icons/` · `res/drawable/ic_launcher_*` · `AppIconMark` in `YantraUi.kt`

The icon is the same idea drawn for a different job. The glyph is a hairline you tick; the icon is a
mark you find on a home screen, so it is the **soft Mandala**: a rounded bhupura line, a filled
circle inside it, and the bindu as a hole in that circle, on a full-bleed tile. Crisp, squared walls
were tried and rejected by name — "this is the element we don't like" — as were pen, broken-stroke,
marker and paper finishes.

It comes in two styles, and **the style is the user's choice, separate from the theme**:

| | Tile | Gate | Circle |
|---|---|---|---|
| **Day** | the accent's tile colour | white | white |
| **Night** | `#15171C` | white | the accent's bright ("glow") colour |

Three colours × two styles is six launcher icons, switched by activity-alias (`LauncherIcon.kt`). A
dark theme does not force a Night icon: the icon is chosen against a wallpaper, the theme against a
room.

The one place the icon appears inside the app is the **add key**, which is drawn as the icon's own
tile — a white plus on Day, a plus in the glow colour on the black Night tile (`AddKey`). It is flat
like everything else: a solid tile of colour on a neutral page does not need a shadow to be found.

---

## 4. Colour values

### 4.1 Grounds — neutral

> `YantraColors.kt`

White, and a blue-black. The ground was a warm cream with a coral ink on it, and both were retired
together: the pair read as a house style borrowed from somewhere else, and a tinted page argues with
whichever of three colours the user picked. A neutral ground holds any of them.

| Role | Light | Dark | OLED |
|---|---|---|---|
| page | `#FFFFFF` | `#101216` | black |
| surface (card, band) | `#F5F6F8` | `#181B20` | `#14161A` |
| surface-high | `#ECEEF2` | `#20242A` | `#1C1F24` |
| rail | `#F3F4F6` | `#0C0E11` | `#08090B` |

A card on a white page is the *darker* of the two, or it has no edge; on a dark page it is the
lighter. Same role, opposite direction.

Three modes are offered — `SYSTEM`, `LIGHT`, `DARK`. `OLED` is still honoured for anyone already on
it and is no longer offered: the dark page is near enough to black that the two were one choice
asked twice.

### 4.2 Text inks

| Role | Light | Dark |
|---|---|---|
| primary | `#15171C` | `#F2F3F6` |
| secondary | `#3D424B` | `#CDD1D8` |
| muted | `#5B616C` | `#A6ACB7` |
| dim | `#6E7480` | `#8A909B` |

Fixed values rather than steps of a formula, because each was chosen against a floor: **muted and
dim are both at least 4.5:1 on the page in each theme**, so nothing set in either is below what small
text needs.

Hairline `= primary @ 10%`. Tile border `= primary @ 12%`. The soft tile (a chosen-but-not-accented
ground, such as the date you have scrolled to) `= primary @ 6% / 9%`.

### 4.3 The fixed inks

> `YantraGlyph.kt` — `YantraInk`. Dark values are lightened steps of the same hue so hairline strokes
> clear 3:1 non-text contrast.

| | Light | Dark |
|---|---|---|
| crimson (high priority) | `#A32D2D` | `#E24B4A` |
| amber (medium priority) | `#B06C10` | `#EF9F27` |
| neutral (frame ink) | `#5B616C` | `#A6ACB7` |

The frame ink is the muted text grey of each theme, so a bhupura and the words beside it are the same
colour. Amber's light value is deeper than it was: the page is white now rather than cream, and the
old value fell under 3:1 against it as a hairline.

### 4.4 The accents — a closed set of three

> `AccentColor.kt`

The user chooses which colour owns the *effort* layer, and the same choice is the colour of the app
icon. Each option is therefore four values, because one colour cannot be a tile, a glow and readable
text at once:

| | Ink, light | Ink, dark | Day tile | Night circle | OKLCH hue |
|---|---|---|---|---|---|
| Rani | `#C4166F` | `#FF70B4` | `#DE1F84` | `#FF5CA8` | 356° |
| Cobalt (default) | `#2456E6` | `#86A8FF` | `#2456E6` | `#5B8CFF` | 265° |
| Emerald | `#067A55` | `#3ED6A0` | `#0E9F6E` | `#3EDDA6` | 162° |
| Firozi (`OCEAN`) | `#007A92` | `#00C5EA` | `#00829C` | `#00B7DA` | ≈210° |

Three constraints every option satisfies, and any new one must (`AccentColorTest` asserts each):

1. **Outside the priority band.** Crimson (H≈25) and amber (H≈67) sit on the same task row. Every
   value above is far outside 20°–75°. This is the rule that cannot bend.
2. **Off the label hues.** Labels occupy 140/190/240/290/335; every value above is at least 18° from
   all of them. A teal tag and a teal progress arc would say two different things in one colour.
3. **Readable.** Each ink is at least 4.5:1 on its theme's page. White on a Day tile and the circle
   on the Night tile are at least 3:1 — enough for a mark, which is all they are used for. Emerald's
   tile is the tight one at about 3.4:1, which is why the tile is never used behind text.

Tried and left out by the same rules: turmeric (beside amber), violet (on label 290), sky (on label
240). They work as icons and not as accents, and here the icon and the accent are one choice. Coral,
and the cream it sat on, were rejected as a look rather than by a rule.

The five accents this replaced (Coral, Jade, Azure, Indigo, Orchid) are still written in people's
preferences. `AccentColor.from` maps each to its nearest neighbour — Jade to Emerald, Azure and
Indigo to Cobalt, Orchid to Rani — and Coral, which has none, to the default.

### 4.5 Derived accent surfaces

`accentFill` = accent @ 11% light / 18% dark · `accentBorder` = @ 45% · `accentChipBg` = @ 15%/20% ·
`startedWash` = @ 11%/16% · `dueChipBg` = @ 14% · `onAccent` = white on light, the page on dark.

`startedWash` is stronger than the 5% touch wash on an active block, because the touch wash is
transient and this one is a claim the user made and can leave standing for days.

### 4.6 Label palette

> `LabelPalette.kt` — OKLCH L=0.600 C=0.104 (light), L=0.730 C=0.125 (dark). Hues 140/190/240/290/335,
> every one clear of the reserved 24°–71° arc.

| | Light | Dark |
|---|---|---|
| Moss | `#5D8F52` | `#7CBB6E` |
| Teal | `#00948E` | `#0AC0B9` |
| Blue | `#3D88B8` | `#54B1EE` |
| Violet | `#8075BA` | `#A799F1` |
| Plum | `#A66799` | `#D889C7` |

A label with no chosen colour gets one **derived from its name**, not assigned in order — so the same
tag is the same colour on every device and after a reinstall, and a handful of new labels come out
different colours instead of all landing on the first swatch.

### 4.7 Three things wear a colour, and each has one place to wear it

> `LabelPalette.kt` seeds all three · `AppContainer.workspaceColours()` is the only resolver for a
> workspace · `Modifier.spine` is the mark

Labels, lists and workspaces all draw from the five swatches above, and all three seed from the same
hash of their own name. That is not a redundancy to remove — it is one palette doing one job three
times — but it does mean **five swatches have to answer three questions**, and a hue alone cannot.
Teal is a label, a list and a repository all at once.

So the questions were separated by **place**, never by hue, and one law holds the whole thing up:

> **A colour is never more than a glance from its name.**

| surface | spine (the edge) | fill / mark | word |
|---|---|---|---|
| Home row | — | the **list**, on its mark | the **workspace**, under the title |
| Week Home line | a **dot** for the workspace, beside the list | — | the **list**, at the end of the line |
| Player | the **workspace** | — | the **list**, in the eyebrow |
| Widget row | the **workspace** | — | the **list**, on the meta line |
| Calendar block | the **workspace** | its own `col:`, or a sitting's task's **list** | — |
| Event line on a page | the **workspace** | its own `col:`, as a wash | — |
| Label | — | — | always `#name`, in its hue |

Read it as one sentence: **the edge is the repository, the fill is the thing, the word is the fact.**
A label never needs a place in that table because a label is *always* written out — `#urgent` is its
own name — which is why labels were never the crowded part of this.

Every workspace hue is gated on **more than one workspace being open**. With one there is nothing to
tell apart, and a stripe that always means the same thing is decoration; the spine falls back to
frame ink, or to the accent where it is saying "this is live".

Two designs were considered and rejected by name:

- **Drop list colours.** It would leave one colour system and no ambiguity. Rejected because the
  list mark on Home is the only colour on that screen that comes from the user's own data, and the
  screen went grey without it — and because the player then had no way to answer "which list is
  this?" at a glance.
- **Let lists inherit their workspace's hue.** Rejected on a fact rather than a principle: a list
  always has a colour of its own, seeded from its name, so the inherited case never arises. An
  inheritance rule that never fires is a rule to remember for nothing.

The workspace won the spine over the list on two counts: there are two or three repositories and
dozens of lists, so the spine is a coarse mark asked a coarse question; and the workspace is the one
fact with **nowhere else to go** — a widget row is two lines of text with no spare word, and an hour
on a day has less. A list has a word on every surface it appears on.

---

## 5. Type — three voices, one face

> `Theme.kt`

| Voice | Weight | Used for |
|---|---|---|
| Display | 700–800 | every big title, tight tracking |
| Text | 400–700 | rows, labels, meta, buttons — the UI body |
| Instrument | 700, tabular figures | the focus countdown, times, counts |

All three are **Plus Jakarta Sans**. The app used to speak in three faces — Bricolage Grotesque,
Space Grotesk and Space Mono — and the three *names* survive in the code (`YantraDisplay`,
`YantraText`, `YantraMono`) because what they name is a role, and the roles are still real. One
family now plays all of them.

**Tabular figures are on for the whole ramp**, not only for the instrument voice. That is the
property the monospace was there for — a clock that does not reflow as it ticks — and a column of
counts that does not line up is the same fault.

Scale: page hero 32 · screen title 24 · smart-list/focus title 22 · sheet title 19 · card title
15.5/W700 · row title 15/W500 (line-height 20) · section label 12/W700 uppercase with extra tracking
at the call site.

A number that is being *watched* is set heavier than one that is merely reported; it is no longer a
different typeface.

---

## 6. Shape and reach

One law, two shapes, and two exceptions (`YantraRadius`):

| | Radius |
|---|---|
| Anything pressed — buttons (all tones), chips, keys, the capture bar | capsule (`key`, 999) |
| Anything that holds things — surfaces, cards, panels, controls, rows that fill | 16 dp (`surface`) |
| A sheet or tray rising from the edge | 24 dp (`sheet`) |
| A read-only tag (property chip, the event's time tag) | 4 dp (`tiny`) |
| A timeline block | 8 dp (`block`) |

The full table, and the places that still disagree, are in `docs/design-system.md` and
`docs/design-system-conflicts.md` (C21).

Buttons have three tones — `Solid`, `Soft`, `Quiet` — and one shape. A chip declines focus
(`canFocus = false`): it is a switch, not a stop on the way through a form, and taking focus would
pull the caret out of the field it is configuring.

### The two-line row

> `NodePageScreen.kt` — `TextualBlockRow`

A task row on a list is **a title of up to two lines, and at most one line under it**. That line is
mostly words, because **shape means something**: a round pill is a thing you tap to change, so a row
never wears one; a small square chip means *this needs you*, and only three things earn it — an
overdue date (crimson), a date that is today (the accent), and "You" on a task assigned to you in a
shared workspace. Everything else is coloured text: the list as a dot in its colour and its name,
another date, somebody else's "@login", and the tags as words in their label's soft tint — enough
colour to tell them apart, never enough to shout.

**Chips lead, then the list, then the words, then the tags**, and when the line runs out of room the
tags give way and a dim "+N" says how many. A row with nothing to say is just its title. One pure
function, `rowMetaParts`, makes this decision for every surface — app rows, widgets, notifications.

**Who added a task is not on the row.** It is history, not something you act on, and it is said on
the task's own page. In Personal, a task assigned to you says nothing: it could only ever be you.

**What a row does not carry, and what changed.** Session count and the workspace stay off the row:
the first changes nothing you do next, and the second is a hue at the edge with nowhere else to go.
**The assignee came back, conditionally.** The sentence this replaces was written for Today, where
every task is yours and the name would be the same word on every row — and it was wrong on a list
page in a shared repository, where a task assigned to somebody else showed nothing whatsoever.

So a row now asks the view. A field earns its place only when the view has not already implied it,
and the view is a `Filter`, so the ranking is a walk of that rule rather than a recipe
(`data/filter/Salience.kt`, `ui/components/RowContext.kt`). Your own name reads "You"; somebody
else's reads as their login. A tag the rule pins stops printing on every row; a tag the rule branched on leads
the line, by position alone. On Today a task that is due today leaves its date slot empty, because
"due today" on a row in Today is a sentence that ends where it began.

Three things the engine may never do, and cannot: print the workspace as a word (it resolves to
nothing, structurally); print the word *unassigned* (`@?`, and only where the view's question **is**
who has this); or reserve room for a value that is absent.

**The workspace is a hue, not a word.** Written on every row it is the same word five times, taking
the space the tags needed. Grouping by it is the textbook fix and it costs too much here: a view like
Today is ordered by what is most pressing, and cutting it into per-repository runs puts an urgent
task in one below a quiet one in another — the ordering is the point of the view. So the repository
rides on the list name the row already prints, tinted by `LabelPalette.defaultFor(name)`: one piece
of text carrying two facts at the width of one, which is what Reminders does with a list's colour.
Neutral when only one repository is open, because a colour that always means the same thing means
nothing.

Character comes from colour, not from a box drawn round every value. The chips went because five of
them read as five buttons and wrapped into a second row; the hues survived them.

### One margin

> `Panes.kt` — `PAGE_MARGIN`

**22dp down both sides of a phone**, and every list of tasks is that wide. It had drifted to four
values — 14dp on a list and a smart list, 18dp on Home, 20dp on stats and the archive — which is the
same row drawn four widths, and walking between those screens made the content appear to breathe.
The large title keeps the same edge, so a screen's name and its first row line up.

The document on a task's page is the one exception, and deliberately: its text sits inside the drag
gutter that belongs to the blocks, and that gutter *is* the margin there.

### Reach — where a control may sit

> `Chrome.kt` — `PageHeader`

A phone this size cannot be worked one-handed at the top. The thumb covers the bottom two thirds and
the top corner not at all, so the screen has two zones and they are not interchangeable:

| Zone | Holds | Never holds |
|---|---|---|
| Top third | the screen's name, and nothing else | anything you have to hit |
| Bottom third | every control that matters | the thing you are reading |

Three rules follow, and they are the whole of it:

1. **A screen opens with its name set large, and the name is not a control.** It spends the
   unreachable band on the one thing you only ever read. It folds into the bar on scroll — a
   one-shot transition, so nothing is mid-fold at rest.
2. **No *chrome* in the expanded band is tappable** except the back circle, which is a courtesy —
   the real way back is the system gesture, which needs no target at all. The distinction is
   between chrome and content: a page band carries the page's own title, glyph, properties and
   links, and those are the thing you came for, not navigation furniture put where it fits. What
   the rule forbids is a *control* parked up there because there was room — a settings cog in the
   top-right corner is the clearest case, being the one pixel a thumb cannot reach.
3. **Actions go to the bottom** — the block bar, the capture bar, the tab bar, the now player, a
   row's own play key. If a new control has nowhere at the bottom to live, that is a question about
   the control, not about the bottom.

`PageHeader` is this pattern for an ordinary screen. The node page keeps `PageBand` instead, which
is the same shape carrying a document's furniture — an editable title, a task glyph, a breadcrumb,
property pills, a linked row — and folds all of it. Home and the smart list have their own hero
bands for the same reason. Everything else uses `PageHeader`, and a new screen should.

This is why the focus stats page has no chart at the top and a column of play keys down the right:
the diagram is read and the keys are pressed, so the diagram is where the thumb is not.

---

### The week Home

> `ui/home/WeekHome.kt` · `ui/calendar/WeekModel.kt`

Home opens on **the week**: the days that have something on them, under the name of their week, with
a strip of seven dates above that follows wherever you have scrolled to. The lists are Home's other
side, one word away in the bar.

It is a paper planner's page, and the reasons it is this shape are the reasons paper still works.
**Many days at once**, so moving something to Thursday does not begin with going to Thursday. **No
hours**, because most of what a week holds has a day and not a time — the calendar is still where a
task is given an hour. **A line left to write on** under a day, so the way to add a thing to
Wednesday is to write it under Wednesday.

**What has nothing on it is not on the page — not a day, and not a week.** Paper prints all seven
days whether you use them or not, and on a phone that was most of the page: a week with two things in
it was seven headings and seven empty lines to scroll through to find them. So the list is only what
there is:

| | In the list |
|---|---|
| a day with a task or an event on it (a finished task counts) | yes |
| today | always, even empty |
| a day you asked for by its date on the strip | yes, until you ask for another or go back to today |
| any other day | no |
| a week with at least one of those days in it | its name, above them |
| any other week | no |

An empty week was a line of its own for one build — "In 2 weeks", "In 3 weeks", down to seventeen —
and that was a list of nothing. A page that is today and tomorrow is today and tomorrow, and then it
ends.

**The strip is where the rest is, and it turns on its own.** It always holds all seven dates of a
week. It follows the list as you scroll; swiped sideways it turns a week at a time, and that is the
one time it leads. A week that is on the page is scrolled to. A week that is not — an empty one — is
shown on the strip alone, the list staying where it is, until a date is tapped or the list is
scrolled. **Tapping a date with nothing under it opens that day** — heading, and its line to write
on — which is the same thing a tap on a date has always done: taken you to that day. One opened day
at a time, so empty days do not gather again on a page that was cleared of them. A task carried to
an empty day is dropped on its date in the strip, for the same reason.

**A week is called what anybody calls it, or it is its dates.** This week, Next week and Last week
are the three anybody says, and they carry their dates small at the far edge. A week further off is
its dates and nothing else, large: "4 – 10 Jan". Counting weeks ("In 7 weeks") has to be worked back
into a date before it means anything, and the date was already on the line.

**The list ends with room for its last day to reach the top** (the list's height, less the shortest
a day can be, 88dp). On a page that is only what there is, that room is often the only reason today
can sit at the top at all.

**Space does the ruling; nothing is drawn.** The page was ruled like a notebook once — a 2dp bar
under every day's name, a hairline under every row and under every empty line — and on a phone that
is forty lines a screen, each as loud as the words between them. It read as crowded with almost
nothing on it. So there is no rule on this page at all. A day is its name, what is on it, and the
gap before the next day: 32dp above a name and nothing below it, which is what groups a day's tasks
with their day rather than with the one before. The empty line keeps a small plus where the glyph will be, because empty space does not
say it can be written on.

**Large type, in three places and no others.** The page was all large type once (a 32sp greeting,
a 24sp month, a 22sp name on every day) and then, corrected, had none: both read as flat, because a
word is only large beside something small. So the large words are few and each is paired with a
quiet one about a third its size, on the same baseline:

| Large | Size | Set against |
|---|---|---|
| the greeting, on arrival | 32sp, 800 | the date and what is open, above it (15sp, muted) |
| **Today** | 24sp, 800 | what is left of it, at the far edge (12.5sp, dim) |
| a week's name, above its days | 24sp, 800 | the week's dates, at the far edge (12.5sp, dim), when the name is a word |

Everything else is the size of a task or smaller. A day that is not today is named at 15.5sp, 700 —
heavier than its tasks, not larger — so a week of seven days has one name you find without reading
and six you read. The month is a section label over the strip (11sp, capitals, tracked), the same
label every other screen uses, because that is what it is: the caption of the dates under it. The
strip's numbers are 600, not 800: they are the index, not the content.

**Today is highlighted, the way you would on paper.** A band of the accent is drawn through the
lower half of the word — from the middle of the lowercase to just under the baseline, running a
little past the word at each end as a pen does. It is the page's one piece of drawing, it replaces
the rule that used to sit under every day, and it is why today's name is not itself coloured: ink
on a highlight is read; coloured text on nothing is just a link. (55% of the accent on the dark
ground, 30% on white.)

**The words are the personality.** The greeting is said by the hour
("Morning", "Afternoon", "Evening", "Late one"). Today says what is left of it — "2 left", then
"All done" once the last task is ticked, and its plain date on a day with no tasks, since "All
done" about an empty day is praise for nothing. Days are called what you would call them — Today,
Tomorrow, Yesterday, then the weekday — and a day called by what it is to today gets its weekday
back in its date ("Sun 20 Dec"). The weeks beside this one are "This week", "Next week" and "Last
week"; a week further off is its dates. None of it is decoration: each is the shortest true thing
to put there.

| Above the list | |
|---|---|
| first line | the date and what is open, quiet (15sp, muted), and the settings key |
| the greeting | one word, large; **folds away as soon as you scroll** and returns with today |
| label line | the month · the way back to today, only when you are away · Someday |
| the strip | seven dates |

The greeting is for arriving. It is read off the list's own first item (today's heading, not yet
scrolled 24dp) and never off where the content ended up after the header changed size, which would
make the header open and shut on its own.

**The week you are in goes unnamed when today is the first thing in it.** Today is already the
large word there, and "This week" stacked on it is two of them — the crowding this page was rebuilt
to be rid of. With an earlier day of the week still on the page above today, the name has a day to
sit over, and is there.

**One line per thing, 48dp, and that is the deliberate exception to the two-line row above.** A list
page is read for *what a task is*, and gives it a second line to say so. The week is read for *when*,
across many days at once, and a second line on every row halves how much week fits on the screen. So
a line carries only what bears on when: the glyph, the hour if there is one, the words, and — because
this screen draws from every list at once and nothing about a row is implied by where you are — the
list's name at the end, with one small dot for the workspace when more than one is open. Labels stay
on the task.

**The strip is seven dates, fixed.** It is the only place the screen shows a whole week (the list
holds about two days at a time), so the dates worth having are the ones you cannot see. Friday is
always the fifth; only the marks move, and the row changes once a week. Two marks, two meanings:

| Mark | Means |
|---|---|
| filled accent pill | today |
| soft neutral tile | the day you have scrolled to (none, while the strip is turned to a week the list is not on) |
| dot underneath | the day still has something on it |

On today the first two are the same date, and the pill is enough.

**Someday is a word beside the month's label**, not a section and not a bar. It is the answer to "when" that
is not a date, so it sits with the dates: always one tap away, taking no line of its own. A list that
never ends has no end to put a section at.

**The label line gives way before it is cut.** It holds the month, the way back to today and
Someday, and a phone is 360dp wide. The month takes what the keys leave; a month that needs its
year — you have scrolled across New Year — is written short, "JAN 2027".

**Moving is carrying.** Hold a task, then drop it on a date in the strip, on Someday, or on another
day in the list. The strip is what makes a far move short: Friday is a tile, not a scroll.

**Colour is spent on today.** The highlight under its name and the pill on its date are the accent. Beyond that the
accent appears only where it always has — a finished task's bindu and strike, a running clock — and
on the add key. A line has no other colour except priority on the glyph's frame.

**The bar is set quieter than the page.** Its two words are row-sized (15.5sp, 700 for the side you
are on and 500 for the other) and its two marks are Medium. Only the add key is large: it is the one
primary action, and a bar as heavy as the title above it is a second thing to read.

---

## 7. The task glyph — three states

> `YantraCheckbox.kt`

| State | Drawing | Meaning |
|---|---|---|
| **OPEN** | the bhupura, neutral outline | not started |
| **IN PROGRESS** | accent circle inside the neutral frame | *you said you are on this* |
| **DONE** | bare bindu, plus an ink strike through the row title | finished |

The in-progress fill is **constant**. The only motion is the ring drawing in as the state is entered.
No pulsing, ever.

**Priority draws the enclosure and nothing else** — a crimson or amber frame around the glyph. A done
task loses it: there is no urgency left to report, and the law keeps crimson off completion.

### Interaction mapping

**Tap = complete. Tap a done task = undo.** Marking in progress is a *swipe on the row*, not a
gesture on the glyph. So the glyph has one meaning per press, and the two states you can reach by
touching it are the two the pen actually decides: finished, or not.

### Choreography

| | ms |
|---|---|
| frame un-draw | 280 (40 delay) |
| ring trace | 220 |
| ring collapse | 180 |
| strike | 280 (140 delay) |
| bindu lands (THUD haptic) | 300 |
| reduced motion — whole transition | 200 crossfade, alpha/colour only |
| bulk fast path | 200, when within 800 ms of the last completion |

Haptics are the *feel channel* and survive reduced motion: a LOW_TICK when a hold arms, a THUD when
the bindu lands. With animations off, the haptic carries the whole reward.

---

## 8. The focus glyph — a ledger, drawn

> `YantraFocus.kt`

The strata are a **sequential timeline reading outward from the centre**. A **trikona** (triangle)
opens each day; then one **ring** per session that day.

> Day 1: triangle, ring, ring, ring. Day 2: triangle, ring, ring.

One mark per event, no legend needed.

- **Trikonas alternate orientation per day** — day one points *down* (the Shakti trikona, the
  traditional innermost orientation), day two up, and so on, echoing the interlocking convention.
- **The live session** draws an accent arc at the track (radius 8 — the task's own circle, so the
  list glyph and the focus glyph agree). One revolution per session.
- **Breaks drain a neutral arc.** Rest is the ink receding, not a second colour arriving.
- **When a session closes** its ring travels from the track inward and parks on the stack — bright
  while moving, fading to rest weight. The THUD fires when the ring *parks*: the reward is the
  deposit, not the bell.
- **A day's first session lays its trikona first** (fade-in, 12°→0° settle), then its ring follows.
- **Every arrival redistributes the whole stack**, so any number of days and sessions fits forever.
- **A cancelled session deposits nothing.**
- **The frame is always neutral here.** Priority never enters this view.
- **The bindu is constant.** Exact counts belong to the numeral below the glyph — digits over the
  ring band fight the strata.

It renders as a pure function of the session log. There is nothing extra stored to draw it.

### Two instruments, one history

A **committed** session counts down to a target set in advance — a promise, whose value is that
stopping early is visible. An **open** session counts up until stopped, promising nothing and simply
telling the truth about where the time went. Both write the same record.

Outcomes are `RAN_OUT`, `STOPPED`, `INTERRUPTED`, `LOST`, `DISCARDED`. Interrupted time **counts** —
the ledger measures what you gave, not whether you obeyed yourself. Sessions under 60 s are not kept,
so the history is not clogged with noise.

---

## 9. Chips and row furniture

| Chip | Colour |
|---|---|
| Due | accent text on accent @ 14% |
| Overdue | crimson on crimson @ 13%/16% |
| Priority high / medium | crimson / amber |
| Label | its palette colour, tone-adjusted for chip size |
| Focus count | a timer glyph and a numeral |
| Neutral | primary ink @ 5.5%/7% |

A chip's colour is resolved through one function so that the same label cannot be one colour as a
chip and another anywhere else — this has actually drifted before.

### Selection

Several blocks at once, on a list or a task's page. **In:** "Select" in the page's ⋯ menu, or
long-press a task, sketch or picture and let go without moving it (moving it is still the drag;
prose keeps its long-press for selecting words). **Out:** the × where Back was, the system Back, or
any action finishing.

- The bar becomes *N selected* · Select all, at the page bar's own height, cross-faded.
- Each row wears a round check in the drag gutter — ticked is the accent disc with a tick, unticked
  a ring in the frame's ink — and every block takes the full gutter so the checks stand in one
  column. A tap anywhere on a row ticks it; nothing opens, ticks done, or takes a caret.
- The block-type bar becomes Move to… · Copy · Done · Delete, the same chips on the same ground.
  An action that does not apply is dimmed, not removed: Move needs only tasks and events (a list
  draws nothing else), Done needs an open task, Copy needs something that is not a sketch or picture.
- Delete asks first, with the count, in the quiet ink. No crimson: the act is a person's, not the
  world asking.
- **Text across blocks, on a task's page.** Long-press a word and, without lifting, drag out of
  the block: the selection becomes the page's and runs on through the blocks the finger crosses, a
  word at a time, as a document editor's does. It is drawn in the platform's selection colour with
  the platform's two teardrop handles, which drag either end anywhere on the page (the page scrolls
  near its edges). The floating menu offers Copy · Cut · Select all; the bar below offers Copy · Cut
  · Highlight · Underline · Delete. Delete joins the two ends as Backspace would — except into or
  out of a task, whose line is its identity and is only trimmed, or removed when its whole title is
  covered. Sketches and pictures are in or out whole. A tap or Back lets it go; while it is up
  nothing is typed. Dragging the phone's own handles past a block's edge does not start it: those
  handles live in their own window and the page cannot see them.
- Each action is one write per page: the ids are resolved against the file before anything moves,
  a moved block takes what is indented under it, and Copy puts the lines on the clipboard as the
  file would write them (without their ids).

---

## 10. Capture — reading what was typed

> `CaptureParse.kt`, `CaptureHighlight.kt`

Typing `buy milk tomorrow 6pm #home !high ~Groceries` is one line and five decisions. The parse is
**deterministic** — a fixed grammar, no model, no network. It works offline, identically, forever,
and cannot invent a date.

Three rules keep it honest, and the tinting is the whole safety story:

1. **Nothing is consumed silently.** Every match is tinted *in place, as you type*, which is why the
   parser returns positions and not just values. A word that quietly vanished from a task title would
   be far worse than one that was never recognised.
2. **A token is never the whole title.** "Today" is a task called Today, not an empty task due today.
3. **`#label` and `!priority` are the file format's own syntax**, so what you type is what the file
   says.

### The tints

| Token | Ink |
|---|---|
| date, time | `due` (the accent) |
| `!priority` | `overdue` (crimson) |
| `~list` | `accentText` — structure's own ink; a list is *where a task goes*, not something about it |
| `#label` | **the colour it is about to become** |

That last one is the interesting one. If the tag exists it wears its own colour; if it does not, it
wears the one it *will be given* — which is knowable in advance, because the default is derived from
the name. So typing `#home` shows you the chip you are about to make, and typing a tag you already
use shows you that you are adding to it rather than starting something new. A single generic tint
could not say either of those things.

**The text is never rewritten, only coloured** — the transformation is identity-mapped, so the caret
lands exactly where it was put. A transformation that rewrote the string would move the caret under
the user's finger.

### The list mark

`~` names a destination. Matching ignores case *and spacing* — `~worktrips`, `~Work trips` and
`~WORK TRIPS` are one instruction, because the shortcut earns its keep mid-sentence and one-handed.
A name that matches nothing is created. A suggestion strip offers the lists that already match, so a
typo shows you the real list to tap rather than quietly becoming a fourth spelling of it.

Two shapes are deliberately *not* lists: a tilde inside a word, and a tilde before a digit — `~5 mins`
is how people write "about five minutes".

---

## 11. Ink

> `InkScreen.kt`, `InkTheme.kt`

Tools: pen, marker, highlighter, shapes, eraser.

The ink layer follows the **app's** theme, not the phone's. Paper is white on light, black on OLED,
`#0C0E11` on dark — a step under the dark page, because a hand-drawn stroke is the one place a
mismatched ground shows immediately.

Default ink is graphite `#23211C` on light paper and chalk `#F1EEE7` on dark, and the two **swap**
with the theme so a sketch is legible in both. Accent and colour strokes pass through unchanged.

The swatch row leads with **the live accent**, resolved for the current theme, then five colours that
are only colours: blue `#6FA8E4`, green `#4E9478`, amber `#E0A83E`, pink `#C56A94`, purple `#8B6BA8`.

Only the *swatch* follows the accent. A stroke stores the colour it was drawn with, so changing accent
later repaints nothing — a drawing is a drawing, not a themed surface.

### The ink editor

> `InkScreen.kt`, `PenKit.kt`, `InkDock.kt`, `InkParts.kt`

The paper is the screen; everything else floats on it, and is drawn so it does not add a line to a
page made of lines.

- **Floating chrome is `cardBg` with a soft shadow, never an outline** (`inkSurface`). A 1dp border
  round the kit, the panel, the undo keys, the zoom readout and the lasso bar was five more strokes
  on a drawing.
- **Shapes follow the law.** Every key is round (`INK_KEY`, 48dp): tools are circles, a pen is a
  capsule tall enough for its stroke and name. What holds keys — the kit, the undo pair, the dock,
  the zoom readout, the lasso bar — is a capsule one key thick (`RailShape`). The settings panel holds
  words and is the surface corner (16dp). The chosen key is the accent's wash, faded in; no ring.
- **Groups are space, not rules.** Pens and tools are 8dp apart inside the rail; the hairlines that
  divided them are gone.
- **Phone, portrait:** header (one fixed 52dp height: back circle · name · the clock *or* "1 finger
  draws") over the paper. Kit bottom corner under the writing hand, undo pair in the other corner,
  the zoom readout between them — all `PAGE_MARGIN` off the edges. The kit's panel opens beside it,
  lifted clear of the undo pair, and scrolls inside the page rather than running off the top.
- **Phone, landscape (page under 480dp tall):** the kit lies along the bottom edge instead of up the
  side, because the column is taller than the page. Same keys, same order; chosen by the page's
  height from the first frame, so it never flips in front of you.
- **Tablet:** the dock keeps its own strip so the paper ends where it begins, but what stands in the
  strip is a capsule sized to its keys and centred on that edge — never a band ruled across the
  screen. Down a side it is a rail centred on the edge, where the hand rests, not starting in the
  top corner. The default stays the bottom: rotating the device does not move the kit, because a kit
  is found by where it always is.
- **Swatches are `Swatch`** (40dp, chosen grows and ticks), widths a track of the app's own (raised
  track, accent for the set part, the switch's 20dp disc), choices are `SelectChip`s (left/right
  hand, the pen button, shape modes), the colour sheet ends in `SheetActions`.
- **Delete on a lasso is quiet**, its word on the raised surface — crimson is task rows only.
- **Nothing blinks.** The panel, the lasso bar and the zoom readout fade (`appearIn`/`appearOut`) and
  keep their last value while they go; folding the kit travels on `SizeSpring`; dimming while the
  pen is down fades; the header's corner swaps through (`swapThrough`). Undo and redo never dim.

---

## 12. Things that will look like bugs and are not

- Completion is the accent, not a status green — and when the accent is Emerald, it is green.
- The app icon's walls are soft and the task glyph's are squared. Two drawings of one idea, on
  purpose (§3.1).
- A dark theme with a Day icon, or a light one with a Night icon. The icon is not the theme.
- A row on the week Home is one line where a row on a list is two (§6, The week Home).
- The add key is a solid tile of colour where every other control is ink on the page. It is the
  app icon, on purpose (§3.1).
- A crimson frame never appears in the focus view.
- Emphasis (`**bold**`) renders in notes and headings but **not in task titles** — a title is a name,
  and it appears on surfaces that cannot style anything (widget, notification, archive), where
  emphasis could only be dropped or shown raw. So a title is literally its characters, everywhere.
- Markdown markers show **only at the caret** while editing: every `*`, `` ` ``, `==` and `<u>` is
  hidden and its formatting drawn, except on the run the caret is in or touching, whose markers show
  dimmed (live preview). The file keeps every marker; only the drawing hides them, and a caret can
  never sit beside a hidden one, because touching a run is what reveals it.
- Notes, headings, bullets and numbered lines can be **highlighted** (`==words==`) and **underlined**
  (`<u>words</u>`) — select words and tap Highlight or Underline in the block bar. The highlight is
  Today's band, in the same accent at the same strength; the underline is the finishing pen's line,
  in the accent, drawn under the words instead of through them. Task titles take neither, for the
  same reason they take no emphasis.
- The task glyph cannot be tapped to reach *in progress*. That is a swipe.
- Nothing animates at rest, including things that would look nice animating at rest.

---

## 13. Asking for more

Anything not covered here is decided by the two laws first and the file second. If a new element
needs a hue, the question is not "what looks good" but **which layer it belongs to** — and if the
answer is "a new one", the answer is no.
