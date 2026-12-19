# The fonts, and why they are smaller than the ones you downloaded

Each file here is a subset of the upstream release, cut to what this app draws. Replacing one means
re-cutting it — dropping a full upstream .ttf in will work and will quietly add back a few hundred
kilobytes to every install.

## What is here

One family: **Plus Jakarta Sans**, as a single variable font (`plus_jakarta_sans.ttf`, weight 200–800,
SIL Open Font License 1.1, https://github.com/tokotype/PlusJakartaSans). It replaced Bricolage
Grotesque, Space Grotesk and Space Mono, whose files are gone; the three voices they were are now
three weights of this one (see `Theme.kt`).

`jakarta_bold.xml` is not a second font. It names the weight-700 instance of the same file, for the
two RemoteViews layouts (the focus notification and the focus clock widget) that cannot ask for a
weight in code.

## What was cut

**Character coverage.** Basic Latin, Latin-1 Supplement, Latin Extended-A, General Punctuation,
currency symbols, arrows, and the few maths signs the UI uses: 373 codepoints. The rest of the
upstream file was Cyrillic and Vietnamese, which this app has no strings in. A task title typed in a
script outside that range still renders: Android falls back to a system font per character, as it
does for the emoji in the seeded workspace. 176 KB to 105 KB.

**No axes were pinned.** The font has one, weight, and the app uses all of it.

## Re-cutting after an upstream update

    pip install fonttools brotli
    UNI="U+0020-007E,U+00A0-00FF,U+0100-017F,U+2000-206F,U+20A0-20BF,U+2190-2193,U+2212,U+2022,U+2026,U+00D7"

    pyftsubset "upstream/PlusJakartaSans[wght].ttf" --unicodes="$UNI" --layout-features='*' \
        --output-file=plus_jakarta_sans.ttf

`--layout-features='*'` is not optional: dropping it would take the kerning with it, and it would
take `tnum` — the tabular figures the whole type ramp switches on, and the reason a countdown in this
face does not jitter.
