import math, random
BH = "M8 4H11V2H17V4H20Q24 4 24 8V11H26V17H24V20Q24 24 20 24H17V26H11V24H8Q4 24 4 20V17H2V11H4V8Q4 4 8 4Z"
# Yantra's real inks
CORAL_L, CORAL_D = "#D85A30", "#E8865F"
CRIM_L, CRIM_D = "#A32D2D", "#E24B4A"
AMB_L, AMB_D = "#BA7517", "#EF9F27"

# Each solid mark: (shapes drawn in currentColor, knockouts cut out of them, extras drawn on top in currentColor)
S = {
"today":   ('', '', f'FRAME<text x="14" y="17.6" text-anchor="middle" font-size="9.6" font-weight="900" font-family="Nunito, sans-serif" fill="currentColor">17</text>'),
"tasks":   ('', '', 'FRAME<circle cx="14" cy="14" r="3.6"/>'),
"inbox":   ('<rect x="3.5" y="4.5" width="21" height="19" rx="5.5"/>', '<path d="M7.5 8h13v6.5h-4.3l-1.5 2.6h-3.4l-1.5-2.6H7.5z" fill="#000" stroke="#000" stroke-width="1" stroke-linejoin="round"/>', ''),
"upcoming":('<rect x="3.5" y="6" width="21" height="18.5" rx="5.5"/>', '<path d="M3 11.5h22" stroke="#000" stroke-width="1.6"/><path d="M10.5 18h7M15.3 15.6l2.4 2.4-2.4 2.4" fill="none" stroke="#000" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>', '<path d="M10 3v5M18 3v5" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/>'),
"calendar":('<rect x="3.5" y="6" width="21" height="18.5" rx="5.5"/>', '<path d="M3 11.5h22" stroke="#000" stroke-width="1.6"/><circle cx="14" cy="18" r="2.6" fill="#000"/>', '<path d="M10 3v5M18 3v5" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/>'),
"focus":   ('<circle cx="14" cy="14" r="10.5"/>', '<circle cx="14" cy="14" r="6.6" fill="#000"/><path d="M14 1.5v4" stroke="#000" stroke-width="2.4"/>', '<circle cx="14" cy="14" r="2.7"/><path d="M14 3.5a10.5 10.5 0 0 1 10.5 10.5H20.6A6.6 6.6 0 0 0 14 7.4z" opacity=".45"/>'),
"smart":   ('<path d="M5 6.5h18l-9 12.5z" stroke="#fff" stroke-width="2.4" stroke-linejoin="round"/>', '', '<circle cx="14" cy="24.2" r="2.3"/>'),
"lists":   ('<rect x="4" y="5" width="20" height="4.6" rx="2.3"/><rect x="4" y="11.7" width="20" height="4.6" rx="2.3"/><rect x="4" y="18.4" width="13" height="4.6" rx="2.3"/>', '', ''),
"tag":     ('<path d="M14.5 4H23a1 1 0 0 1 1 1v8.5L12.5 25 3 15.5z" stroke="#fff" stroke-width="2" stroke-linejoin="round"/>', '<circle cx="19" cy="9" r="2.1" fill="#000"/>', ''),
"stats":   ('<rect x="4.5" y="15" width="5.4" height="9.5" rx="2.4"/><rect x="11.3" y="9.5" width="5.4" height="15" rx="2.4"/><rect x="18.1" y="4" width="5.4" height="20.5" rx="2.4"/>', '', ''),
"sessions":('<circle cx="14" cy="14" r="10.5"/>', '<path d="M10.4 11.6h7.2L14 17.8z" fill="#000" stroke="#000" stroke-width="1.2" stroke-linejoin="round"/><circle cx="14" cy="14" r="7.4" fill="none" stroke="#000" stroke-width="1.4"/>', ''),
"search":  ('<circle cx="12.5" cy="12.5" r="8.5"/>', '<circle cx="12.5" cy="12.5" r="5" fill="#000"/>', '<path d="M19 19l5 5" stroke="currentColor" stroke-width="3.4" stroke-linecap="round"/>'),
"settings":('', '', '<path d="M4.5 8h19M4.5 14h19M4.5 20h19" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" opacity=".55"/><circle cx="18" cy="8" r="3.4"/><circle cx="10" cy="14" r="3.4"/><circle cx="19" cy="20" r="3.4"/>'),
"bhupura": ('', '', 'FRAME'),
"bell":    ('<path d="M7.5 18.5v-5.5c0-4.3 2.7-6.8 6.5-6.8s6.5 2.5 6.5 6.8v5.5l2 2.5h-17z" stroke="#fff" stroke-width="1" stroke-linejoin="round"/>', '', '<circle cx="14" cy="24.3" r="2"/><circle cx="14" cy="4.2" r="1.6"/>'),
"flag":    ('<path d="M8.5 4.5h14l-4 5.2 4 5.3h-14z" stroke="#fff" stroke-width="1.6" stroke-linejoin="round"/>', '', '<path d="M7 4v21" stroke="currentColor" stroke-width="2.8" stroke-linecap="round"/>'),
"ink":     ('<path d="M19 3.5l5.5 5.5L11 22.5l-6.5 2 2-6.5z" stroke="#fff" stroke-width="1.6" stroke-linejoin="round"/>', '<path d="M7.6 18l2.4 2.4" stroke="#000" stroke-width="2" stroke-linecap="round"/><path d="M16.5 6l5.5 5.5" stroke="#000" stroke-width="1.6"/>', ''),
"image":   ('<rect x="3.5" y="5" width="21" height="18.5" rx="5"/>', '<path d="M6 21l6-7.5 4.2 4.2 3-3 4 4.3V22H6z" fill="#000"/><circle cx="10" cy="10.5" r="2.2" fill="#000"/>', ''),
"note":    ('<path d="M7.5 3h8.5l6.5 6.5V22a3 3 0 0 1-3 3h-12a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3z"/>', '<path d="M16 3v6.5h6.5" fill="#000" stroke="#000" stroke-width="1.4" stroke-linejoin="round"/><path d="M9 15h10M9 19.5h6" stroke="#000" stroke-width="2.2" stroke-linecap="round"/>', ''),
"add":     ('', '', '<path d="M14 5v18M5 14h18" stroke="currentColor" stroke-width="3.2" stroke-linecap="round"/>'),
"more":    ('', '', '<circle cx="5.5" cy="14" r="2.6"/><circle cx="14" cy="14" r="2.6"/><circle cx="22.5" cy="14" r="2.6"/>'),
"close":   ('', '', '<path d="M7.5 7.5l13 13M20.5 7.5l-13 13" stroke="currentColor" stroke-width="3" stroke-linecap="round"/>'),
"back":    ('', '', '<path d="M17 5.5 8.5 14l8.5 8.5" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>'),
"delete":  ('', '', '<path d="M6 9h16M6 19h16M4.5 23.5 23.5 4.5" stroke="currentColor" stroke-width="2.8" stroke-linecap="round"/>'),
"play":    ('<path d="M9.5 5.5 23 14 9.5 22.5z" stroke="#fff" stroke-width="2.4" stroke-linejoin="round"/>', '', ''),
"bulb":    ('<path d="M14 3.5a7.5 7.5 0 0 0-4.5 13.5V20h9v-3A7.5 7.5 0 0 0 14 3.5z"/>', '<circle cx="14" cy="11" r="2.4" fill="#000"/>', '<rect x="10" y="22" width="8" height="2.8" rx="1.4"/>'),
}

def sicon(name, size, color, title=None):
    shapes, knock, extra = S[name]
    extra = extra.replace('FRAME', f'<path d="{BH}" fill="none" stroke="currentColor" stroke-width="2.7" stroke-linejoin="round"/>')
    mid = f"k-{name}"
    aria = f'role="img" aria-label="{title}"' if title else 'aria-hidden="true"'
    m = f'<mask id="{mid}" maskUnits="userSpaceOnUse" x="0" y="0" width="28" height="28"><rect width="28" height="28" fill="#fff"/>{knock}</mask>' if knock else ''
    body = f'<g mask="url(#{mid})" fill="currentColor">{shapes.replace("#fff","currentColor")}</g>' if knock else f'<g fill="currentColor">{shapes.replace("#fff","currentColor")}</g>'
    if not shapes: body = ''
    return f'<svg width="{size}" height="{size}" viewBox="0 0 28 28" {aria} style="color: {color}; flex: none; display: block">{m}{body}<g fill="currentColor">{extra}</g></svg>'

def glyph(state, size, frame, coral, ground, pri=None, done_style="bindu"):
    """Task glyph. state open|progress|done. frame = neutral outline colour."""
    if state == "done":
        if done_style == "sealed":
            inner = f'<path d="{BH}" fill="{coral}" stroke="{coral}" stroke-width="1.4" stroke-linejoin="round"/><circle cx="14" cy="14" r="3.4" fill="{ground}"/>'
        else:
            inner = f'<circle cx="14" cy="14" r="8.6" fill="{coral}" fill-opacity=".16"/><circle cx="14" cy="14" r="4" fill="{coral}"/>'
    else:
        fc = pri or frame
        inner = f'<path d="{BH}" fill="{fc}" fill-opacity="{0.14 if pri else 0}" stroke="{fc}" stroke-width="2.3" stroke-linejoin="round"/>'
        if state == "progress":
            inner += f'<circle cx="14" cy="14" r="6.2" fill="{coral}"/>'
    return f'<svg width="{size}" height="{size}" viewBox="0 0 28 28" aria-hidden="true" style="flex: none; display: block">{inner}</svg>'

def ink_d(seed):
    rnd = random.Random(seed)
    n = 26
    top, bot = [], []
    ph = rnd.uniform(0, 6)
    for i in range(n + 1):
        t = i / n
        x = t * 100
        y = 10 + 2.2 * math.sin(ph + t * 7.5) + rnd.uniform(-.5, .5) - 1.5 * t
        w = 0.9 + 3.6 * (math.sin(math.pi * min(1, t * 1.15)) ** 0.55) if t < .87 else 0.9 + 3.6 * (math.sin(math.pi * .99) ** .55) * (1 - (t - .87) / .13) + .4
        top.append((x, y - w)); bot.append((x, y + w * .8))
    pts = top + bot[::-1]
    return "M" + " L".join(f"{x:.1f} {y:.1f}" for x, y in pts) + "Z"

def strike(title, coral, textcol, seed=1):
    return (f'<span style="position: relative; display: inline-block; color: {textcol}">{title}'
            f'<svg viewBox="0 0 100 20" preserveAspectRatio="none" aria-hidden="true" style="position: absolute; left: -4px; top: 50%; width: calc(100% + 10px); height: 14px; margin-top: -6px; overflow: visible">'
            f'<path d="{ink_d(seed)}" fill="{coral}"/></svg></span>')

def appicon(kind, s):
    if kind == "a":
        bg, body = CORAL_L, f'<path d="{BH}" fill="#fff" fill-opacity=".16" stroke="#fff" stroke-width="3" stroke-linejoin="round"/><circle cx="14" cy="14" r="4" fill="#fff"/>'
    elif kind == "b":
        bg, body = "#FFFFFF", f'<path d="{BH}" fill="{CORAL_L}" fill-opacity=".12" stroke="{CORAL_L}" stroke-width="3" stroke-linejoin="round"/><circle cx="14" cy="14" r="4" fill="{CORAL_L}"/>'
    else:
        bg, body = "#1F1C19", f'<path d="{BH}" fill="none" stroke="#F2EFEA" stroke-width="3" stroke-linejoin="round"/><circle cx="14" cy="14" r="4" fill="{CORAL_D}"/>'
    sh = 'filter: drop-shadow(0 2px 6px rgba(0,0,0,.18));' if s >= 48 else ''
    return (f'<svg width="{s}" height="{s}" viewBox="0 0 100 100" role="img" aria-label="Yantra app icon" style="flex: none; display: block; {sh}">'
            f'<rect width="100" height="100" rx="27" fill="{bg}"/><g transform="translate(16 16) scale(2.428)">{body}</g></svg>')

def strata(size, frame, faint, coral):
    return f'''<svg width="{size}" height="{size}" viewBox="0 0 28 28" role="img" aria-label="Focus glyph: two days, five sessions, one running" style="display: block">
<path d="{BH}" fill="{frame}" fill-opacity=".07" stroke="{frame}" stroke-width=".9" stroke-linejoin="round"/>
<g fill="none" stroke="{faint}" stroke-width=".6" stroke-linejoin="round"><path d="M11.2 12.4h5.6L14 17.3z"/><circle cx="14" cy="14" r="4.2"/><circle cx="14" cy="14" r="4.9"/><circle cx="14" cy="14" r="5.6"/><path d="M14 7.9l5.3 9.2H8.7z"/><circle cx="14" cy="14" r="6.6"/><circle cx="14" cy="14" r="7.2"/></g>
<circle cx="14" cy="14" r="8.5" fill="none" stroke="{coral}" stroke-opacity=".2" stroke-width="1.5"/>
<path d="M14 5.5a8.5 8.5 0 0 1 8.15 10.9" fill="none" stroke="{coral}" stroke-width="1.5" stroke-linecap="round"/>
<circle cx="14" cy="14" r="1.7" fill="{coral}"/></svg>'''

DARK = dict(page="#141210", surf="#1F1C19", high="#2A2622", text="#F2EFEA", sec="#C4BCB2", muted="#9C948B", line="#2E2A26", idle="#8C847C", coral=CORAL_D, crim=CRIM_D, amb=AMB_D, pill="#3A251B")
LIGHT = dict(page="#F7F4F0", surf="#FFFFFF", high="#F1ECE6", text="#26221F", sec="#4F4842", muted="#6E665F", line="#ECE6DF", idle="#8A8178", coral=CORAL_L, crim=CRIM_L, amb=AMB_L, pill="#FBE5DB")
