BH = "M8 4H11V2H17V4H20Q24 4 24 8V11H26V17H24V20Q24 24 20 24H17V26H11V24H8Q4 24 4 20V17H2V11H4V8Q4 4 8 4Z"
CORAL="#D85A30"; CRIMSON="#A32D2D"; AMBER="#BA7517"; NEUTRAL="#8A8178"; INK="#4A433D"
M = {
"bhupura": f'<path class="f" d="{BH}"/>',
"today": f'<path class="f" d="{BH}"/><text x="14" y="17.6" text-anchor="middle" font-size="9.5" font-weight="800" font-family="Nunito, sans-serif" fill="currentColor" stroke="none">17</text>',
"inbox": '<rect class="f" x="4" y="5" width="20" height="18" rx="4.5"/><path d="M4 15.5h6l1.6 3h4.8l1.6-3h6"/>',
"upcoming": '<rect class="f" x="4" y="6" width="20" height="18" rx="4.5"/><path d="M10 3v5M18 3v5M4 12h20M12 18h6M16 15.8l2.2 2.2-2.2 2.2"/>',
"calendar": '<rect class="f" x="4" y="6" width="20" height="18" rx="4.5"/><path d="M10 3v5M18 3v5M4 12h20"/><circle class="b" cx="14" cy="18" r="2.2"/>',
"focus": '<circle class="f" cx="14" cy="14" r="9"/><path d="M14 5a9 9 0 0 1 9 9"/><circle class="b" cx="14" cy="14" r="2.4"/>',
"smart": '<path d="M4 8h20M8 14h12M12 20h4"/><circle class="b" cx="14" cy="25" r="2"/>',
"lists": '<path d="M5 8h18M5 14h18M5 20h18"/>',
"priority": '<path class="f" d="M8 5h14l-4 5 4 5H8z"/><path d="M7 4v21"/>',
"add": '<path d="M14 5v18M5 14h18"/>',
"more": '<circle class="b" cx="14" cy="6" r="2.2"/><circle class="b" cx="14" cy="14" r="2.2"/><circle class="b" cx="14" cy="22" r="2.2"/>',
"ink": '<path class="f" d="M19 4l5 5-13 13-6 2 2-6z"/><path d="M7 18l4 4"/>',
"image": '<rect class="f" x="4" y="6" width="20" height="17" rx="4"/><path d="M6.5 20l5.5-7 4 4 3-3 3 3"/><circle class="b" cx="10" cy="11" r="1.8"/>',
"delete": '<path d="M6 9h16M6 19h16M4 23 24 5"/>',
"stats": '<rect class="f" x="5.5" y="16" width="5" height="8" rx="2.2"/><rect class="f" x="11.5" y="11" width="5" height="13" rx="2.2"/><rect class="f" x="17.5" y="6" width="5" height="18" rx="2.2"/>',
"settings": '<path d="M5 8h18M5 14h18M5 20h18"/><circle class="w" cx="18" cy="8" r="2.8"/><circle class="w" cx="10" cy="14" r="2.8"/><circle class="w" cx="19" cy="20" r="2.8"/>',
"label": '<path class="f" d="M14 5h9v9L12 25l-9-9z"/><circle class="b" cx="19" cy="9" r="1.7"/>',
"alarm": '<path class="f" d="M8 18v-5c0-4 2.5-6 6-6s6 2 6 6v5z"/><path d="M6 18h16M12.5 21.5h3"/>',
"clock": '<circle class="f" cx="14" cy="14" r="9"/><path d="M14 8.5V14l4 2.5"/>',
"check": '<path d="M6 15l5.5 5.5L22 8"/>',
"close": '<path d="M7 7l14 14M21 7 7 21"/>',
"undo": '<path d="M9 10l-4 4 4 4M5 14h10a6 6 0 0 1 0 12h-1"/>',
"play": '<path class="s" d="M9 6l14 8-14 8z"/>',
"ring": '<circle class="f" cx="14" cy="14" r="9"/><circle class="b" cx="14" cy="14" r="3"/>',
"search": '<circle class="f" cx="12.5" cy="12.5" r="7.5"/><path d="M18 18l6 6"/>',
}
def ic(name, size, color, extra=""):
    return f'<svg class="ic" width="{size}" height="{size}" viewBox="0 0 28 28" aria-hidden="true" style="color: {color};{extra}">{M[name]}</svg>'

def hair(size, color=INK):
    return f'<svg width="{size}" height="{size}" viewBox="0 0 28 28" aria-hidden="true"><path d="{BH}" fill="none" stroke="{color}" stroke-width="1.6" stroke-linejoin="miter"/></svg>'

def glyph(state, size, pri=None):
    """Task glyph, softened. state: open | progress | done"""
    if state == "done":
        inner = f'<circle cx="14" cy="14" r="3.6" fill="{CORAL}"/>'
    else:
        fc = pri or NEUTRAL
        inner = f'<path d="{BH}" fill="{fc}" fill-opacity="{0.16 if pri else 0.10}" stroke="{fc}" stroke-width="2.4" stroke-linejoin="round"/>'
        if state == "progress":
            inner += f'<circle cx="14" cy="14" r="6" fill="{CORAL}"/>'
    return f'<svg width="{size}" height="{size}" viewBox="0 0 28 28" aria-hidden="true">{inner}</svg>'

def strike(title, color="#9A928A"):
    return (f'<span style="position: relative; display: inline-block; color: {color}">{title}'
            f'<svg viewBox="0 0 100 20" preserveAspectRatio="none" aria-hidden="true" style="position: absolute; left: -3px; right: -3px; top: 50%; width: calc(100% + 6px); height: 10px; margin-top: -4px; overflow: visible">'
            f'<path d="M0 11 C 12 6, 22 14, 34 10 S 58 6, 70 11 S 90 13, 100 8" fill="none" stroke="{CORAL}" stroke-width="2.4" stroke-linecap="round" vector-effect="non-scaling-stroke"/></svg></span>')

def strata(size):
    tri_dn = "M11.2 12.4h5.6L14 17.3z"
    tri_up = "M14 7.9l5.3 9.2H8.7z"
    return f'''<svg width="{size}" height="{size}" viewBox="0 0 28 28" role="img" aria-label="Focus glyph: two days, five sessions, one running">
<path d="{BH}" fill="{NEUTRAL}" fill-opacity="0.08" stroke="{NEUTRAL}" stroke-width="1.1" stroke-linejoin="round"/>
<g fill="none" stroke="#B9AFA5" stroke-width=".55" stroke-linejoin="round">
<path d="{tri_dn}"/><circle cx="14" cy="14" r="4.2"/><circle cx="14" cy="14" r="4.9"/><circle cx="14" cy="14" r="5.6"/><path d="{tri_up}"/><circle cx="14" cy="14" r="6.6"/><circle cx="14" cy="14" r="7.2"/></g>
<circle cx="14" cy="14" r="8.4" fill="none" stroke="{CORAL}" stroke-opacity=".18" stroke-width="1.3"/>
<path d="M14 5.6a8.4 8.4 0 0 1 8.06 10.75" fill="none" stroke="{CORAL}" stroke-width="1.3" stroke-linecap="round"/>
<circle cx="14" cy="14" r="1.6" fill="{CORAL}"/></svg>'''

def appicon(kind, s):
    if kind == "a":
        bg, fg, b = CORAL, "#FFFFFF", "#FFFFFF"
    elif kind == "b":
        bg, fg, b = "#FFF1E8", CORAL, CORAL
    else:
        bg, fg, b = "#24201D", "#F2EDE8", "#E8865F"
    return (f'<svg width="{s}" height="{s}" viewBox="0 0 100 100" role="img" aria-label="App icon option">'
            f'<rect width="100" height="100" rx="24" fill="{bg}"/>'
            f'<g transform="translate(18 18) scale(2.2857)"><path d="{BH}" fill="none" stroke="{fg}" stroke-width="2.6" stroke-linejoin="round"/><circle cx="14" cy="14" r="3.4" fill="{b}"/></g></svg>')

STYLE = """.ic{fill:none;stroke:currentColor;stroke-width:2.4;stroke-linecap:round;stroke-linejoin:round;flex:none}
.ic .f{fill:currentColor;fill-opacity:var(--fo,.16)}
.ic .b{fill:currentColor;stroke:none}
.ic .w{fill:#FFFFFF}
.ic .s{fill:currentColor}"""
