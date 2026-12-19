# App icon: Day and Night, and the UI that goes with it

Handoff from the cloud session that explored the app icon and the UI revamp, to continue on the
computer where `feature/week-on-a-page` lives.

## Where things stand

**The icon: decided in shape, open in colour.** It is the soft Mandala:
- a rounded bhupura line;
- a filled circle inside it;
- the bindu at the centre;
- all on a full-bleed tile.

The Day/Night concept is chosen:
- **Day** is a colour tile with a white gate and circle.
- **Night** is a black tile (`#15171C`) with a white gate and a bright circle.

The user picks Day or Night **separately from the theme**. A dark theme does not force a Night
icon.

**The UI revamp: a demo only, not built.** The demo is `day-night-demo.html`, also at
https://claude.ai/artifact/QqM7hLsWvbFDdYRd5om8Vr.
- It starts from the approved quieter "Yantra Week Scroll" demo
  (https://claude.ai/artifact/QzLiBai8YaUXqMM4Zdwtb7), which is the Tweek-inspired Home.
- It applies the icon to that Home screen.
- The cloud session could not see `feature/week-on-a-page`, which was uncommitted on the computer.
  So nothing here touches app code.

**The icon exploration board** has every round, newest at the top:
https://claude.ai/artifact/5g6szJEFkpT7x5UnVXEppP. Its sources are in `exploration/`.

## What the user decided along the way

- **Kept:** the bhupura identity, meaning the gate, the ink strike through done tasks and the bindu.
- **Rejected finishes:** pen, broken strokes, the hand-drawn marker, and paper and other material
  finishes.
- **Rejected walls:** crisp, squared, angular walls. "This is the element we don't like."
  Stay soft and rounded.
- **Rejected colours:** coral, cream and umber, as "Claude colours". The user wants distinct
  colours.
- **Liked:** coloured tiles and black tiles, then Day and Night pairs. Day and Night is a user
  choice, not a theme side-effect.

## Colours, checked against the colour law (`AccentColor.kt`)

The accent must:
- stay out of the priority band, which is crimson around H 25 and amber around H 67 in OKLCH;
- stay clear of the label hues at H 140, 190, 240, 290 and 335.

| Colour  | Day tile  | Night circle | Ink, light theme | Ink, dark theme | OKLCH H | Verdict |
|---------|-----------|--------------|------------------|-----------------|---------|---------|
| Rani    | `#DE1F84` | `#FF5CA8`    | `#C4166F`        | `#FF70B4`       | 356     | OK, 21° from label 335 |
| Cobalt  | `#2456E6` | `#5B8CFF`    | `#2456E6`        | `#86A8FF`       | 265     | OK, 25° from the labels |
| Emerald | `#0E9F6E` | `#3EDDA6`    | `#067A55`        | `#3ED6A0`       | 162     | OK, 22° from label 140 |
| Turmeric | —        | `#F6B100`    | —                | —               | 80      | Too close to amber priority |
| Violet  | `#6A3DE8` | —            | —                | —               | 287     | Sits on label 290 |
| Sky     | —         | `#38B6FF`    | —                | —               | 240     | Sits on label 240 |

Violet + mint and indigo + turmeric work as icons, but not as the app's accent. Contrast:
- Every ink in the table is at least 4.5:1 on its page: white, or `#101216` in the dark theme.
- White on the emerald tile is 3.4:1. That is fine for the plus on the add key, a large icon, but
  not for text.

The six icons are in `icons/` as 72×72 SVGs: `yantra-{rani,cobalt,emerald}-{day,night}.svg`.
They use the same geometry as the demo.

## The UI changes in the demo

The changes follow the ui-ux-pro-max-skill recommendation for a productivity tool:
flat design, small animations, Plus Jakarta Sans.
- **Neutral ground:** light `#FFFFFF`, dark `#101216`. This replaces the warm cream.
- **Text greys:** light `#5B616C` and `#6E7480`, dark `#A6ACB7` and `#8A909B`. All are at least
  4.5:1.
- **One typeface:** Plus Jakarta Sans with tabular numbers. It replaces Space Grotesk, Bricolage
  Grotesque and Space Mono.
- **48dp rows and touch targets,** up from 44.
- **Today:** a filled accent pill on the date strip. The scrolled-to day keeps the soft tile.
  The today heading and its rule are in the accent.
- **Add key:** it is the icon's tile. It has a white plus on Day; on Night it is black with the
  plus in the circle colour.
- **Done:** the bindu pops in over 0.22s, with a short vibration where allowed. Buttons press-scale.
  All motion is off under reduced motion.
- **Appearance sheet:** Theme (System, Light, Dark), App icon (Day, Night) and Colour. It also
  previews the icon on a light and a dark wallpaper.

## Plan for the Android build (not started)

1. **`AccentColor`:** replace CORAL, JADE, AZURE, INDIGO and ORCHID with RANI, COBALT and EMERALD,
   using the inks above. Map old persisted names to a new default, so nobody falls through to an
   unknown accent. Cobalt is the demo's default.
2. **New `IconStyle` (DAY, NIGHT) preference,** stored next to theme and accent, and independent of
   both.
3. **`LauncherIcon`:** aliases become colour × style. That is six `<activity-alias>` entries, each
   still opening `LauncherTrampoline`.
   - Keep the enable-before-disable and the no-op-when-live rules.
   - `apply()` takes both the colour and the style.
   - Handle the old five alias names on upgrade. Either keep them declared and disabled, or have
     the first `apply()` switch off whichever one is live.
4. **Drawables:** six adaptive icons from `icons/`. Each has a 108dp viewport with the art inside
   the 66dp safe zone. Each keeps a `<monochrome>` layer, the gate and circle, for themed icons.
5. **Theme tokens:** the neutral ground and greys above, and Plus Jakarta Sans. Do this on top of
   `feature/week-on-a-page`, so the Home it styles is the new week screen.
6. **Add key:** draw it as the icon tile, reading `IconStyle` and the colour.

## Files

- `day-night-demo.html` is the interactive demo. Open it in a phone-width browser.
- `icons/` holds the six chosen icons as SVG.
- `exploration/boards/` holds the canvas boards (`*.dc.html`) and `canvas.json` from the
  exploration artifact. They are source material, best viewed at the artifact link.
- `exploration/gen/` holds the Python generators that wrote the boards:
  - `tiles.py` is the latest round;
  - `soft.py` has the Mandala geometry;
  - `shot.js` and `prev.py` render previews.

  They were run from a scratch folder as `python3 gen/<name>.py gen <out-dir>`.
