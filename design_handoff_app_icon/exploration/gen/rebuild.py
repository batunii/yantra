import math
from ft import ACC_L, ACC_D
_n = [0]
def uid(p): _n[0] += 1; return f"{p}{_n[0]}"
CORAL = ACC_L["coral"]; INK = "#1E1A17"; WARM = "#F3F1EE"; CREAM = "#FFF6EC"
def bhu(col, cx=36, cy=36, s=40, gw=14, gd=6, r=9, rg=2.5, gates="trbl", extra=""):
    h = s / 2
    o = f'<rect x="{cx-h}" y="{cy-h}" width="{s}" height="{s}" rx="{r}" fill="{col}" {extra}/>'
    if "t" in gates: o += f'<rect x="{cx-gw/2}" y="{cy-h-gd}" width="{gw}" height="{gd+r}" rx="{rg}" fill="{col}" {extra}/>'
    if "b" in gates: o += f'<rect x="{cx-gw/2}" y="{cy+h-r}" width="{gw}" height="{gd+r}" rx="{rg}" fill="{col}" {extra}/>'
    if "l" in gates: o += f'<rect x="{cx-h-gd}" y="{cy-gw/2}" width="{gd+r}" height="{gw}" rx="{rg}" fill="{col}" {extra}/>'
    if "r" in gates: o += f'<rect x="{cx+h-r}" y="{cy-gw/2}" width="{gd+r}" height="{gw}" rx="{rg}" fill="{col}" {extra}/>'
    return o
def tile(size, ground, body, defs="", rx="34%", label="Yantra app icon"):
    return (f'<div style="width: {size}px; height: {size}px; border-radius: {rx}; overflow: hidden; flex: none">'
            f'<svg width="{size}" height="{size}" viewBox="0 0 72 72" role="img" aria-label="{label}" style="display: block"><defs>{defs}</defs>'
            f'<rect width="72" height="72" fill="{ground}"/>{body}</svg></div>')
def mix(c1, c2, t):
    a = [int(c1[i:i+2], 16) for i in (1, 3, 5)]; b = [int(c2[i:i+2], 16) for i in (1, 3, 5)]
    return "#" + "".join(f"{round(x + (y - x) * t):02X}" for x, y in zip(a, b))

# A. Rising: solid bhupura, big dot overlapping it, overlap in a third tone
def rise(size, ground=WARM, body=INK, dot=CORAL, pos="tr", r=11, gates="trbl", s=40, ov=None, cy=38, **k):
    cx = 36
    px, py = {"tr": (cx + 15, cy - 15), "t": (cx, cy - 19), "c": (cx, cy), "tl": (cx - 15, cy - 15)}[pos]
    cid = uid("c")
    ovc = ov or mix(dot, body, .45)
    defs = f'<clipPath id="{cid}">{bhu("#000", cx, cy, s, gates=gates, **k)}</clipPath>'
    b = bhu(body, cx, cy, s, gates=gates, **k) + f'<circle cx="{px}" cy="{py}" r="{r}" fill="{dot}"/>'
    b += f'<g clip-path="url(#{cid})"><circle cx="{px}" cy="{py}" r="{r}" fill="{ovc}"/></g>'
    return tile(size, ground, b, defs)

# B. Colour tile: tile in the accent, solid light bhupura, dot in the accent
def ctile(size, ground=CORAL, body=CREAM, dot=None, r=7.5, gates="trbl", s=40, **k):
    b = bhu(body, 36, 36, s, gates=gates, **k) + f'<circle cx="36" cy="36" r="{r}" fill="{dot or ground}"/>'
    return tile(size, ground, b)

# C. The act: the strike, drawn across the bhupura
def act(size, ground=WARM, body=INK, dot=CORAL, strike=CORAL, style="through", r=7, gates="trbl", s=40, sw=6, **k):
    b = bhu(body, 36, 36, s, gates=gates, **k)
    if style == "through":   # a struck-out bhupura: strike crosses it edge to edge, dot sits above the line
        b += f'<circle cx="36" cy="29" r="{r}" fill="{dot}"/><path d="M9 45 L63 41" stroke="{strike}" stroke-width="{sw}" stroke-linecap="round"/>'
    elif style == "under":
        b += f'<circle cx="36" cy="32" r="{r}" fill="{dot}"/><path d="M24 46 L48 46" stroke="{strike}" stroke-width="{sw*.7}" stroke-linecap="round"/>'
    elif style == "swipe":   # dot is where the strike started; strike runs out of the right gate
        b += f'<path d="M28 38 L64 33" stroke="{strike}" stroke-width="{sw}" stroke-linecap="round"/><circle cx="28" cy="38" r="{r}" fill="{dot}"/>'
    elif style == "row":     # done task: dot, then the struck line
        b += f'<circle cx="25" cy="36" r="{r*.85}" fill="{dot}"/><path d="M36 36 L50 36" stroke="{ground}" stroke-width="{sw*.6}" stroke-linecap="round"/>'
    return tile(size, ground, b)

# D. Simplified bhupura: heavy, soft, solid
def simple(size, ground=WARM, body=INK, dot=CORAL, gates="trbl", r=7.5, hole=False, **k):
    b = bhu(body, 36, 36, gates=gates, **k)
    b += f'<circle cx="36" cy="36" r="{r}" fill="{dot}"/>' if not hole else f'<circle cx="36" cy="36" r="{r}" fill="{ground}"/><circle cx="36" cy="36" r="{r*.55}" fill="{dot}"/>'
    return tile(size, ground, b)

BH28 = "M8,4 L11,4 L11,2 L17,2 L17,4 L20,4 Q24,4 24,8 L24,11 L26,11 L26,17 L24,17 L24,20 Q24,24 20,24 L17,24 L17,26 L11,26 L11,24 L8,24 Q4,24 4,20 L4,17 L2,17 L2,11 L4,11 L4,8 Q4,4 8,4 Z"
def bh_line(col, cx, cy, scale, sw, extra=""):
    return f'<path d="{BH28}" fill="none" stroke="{col}" stroke-width="{sw/scale:.3f}" stroke-linejoin="round" transform="translate({cx-14*scale:.2f} {cy-14*scale:.2f}) scale({scale})" {extra}/>'
# E. Seal: a big disc, the bhupura inside it
def seal(size, ground=WARM, disc=CORAL, line=CREAM, dot=CREAM, R=26, scale=1.2, sw=3.6, r=4.2, ring=False):
    b = f'<circle cx="36" cy="36" r="{R}" fill="{disc}"/>' + bh_line(line, 36, 36, scale, sw) + f'<circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    if ring: b += f'<circle cx="36" cy="36" r="{R-2.2}" fill="none" stroke="{line}" stroke-width="1.2" stroke-opacity=".5"/>'
    return tile(size, ground, b)
# F. Horizon: the bhupura runs off the tile; the dot rises at its gate
def horizon(size, ground=WARM, body=INK, dot=CORAL, top=40, r=10, behind=True, gw=16, gd=7, rg=3, ground2=None, solid=True, sw=5):
    cx = 36; s = 80; cy = top + s / 2
    sun = f'<circle cx="{cx}" cy="{top - gd - 2}" r="{r}" fill="{dot}"/>'
    if solid:
        frame = bhu(body, cx, cy, s, gw, gd, 14, rg, gates="t")
    else:
        h = s / 2
        frame = (f'<path d="M{cx-h+sw/2} {72+10} L{cx-h+sw/2} {top+14} Q{cx-h+sw/2} {top+sw/2} {cx-h+14} {top+sw/2} L{cx-gw/2+sw/2} {top+sw/2} L{cx-gw/2+sw/2} {top-gd+sw/2} '
                 f'L{cx+gw/2-sw/2} {top-gd+sw/2} L{cx+gw/2-sw/2} {top+sw/2} L{cx+h-14} {top+sw/2} Q{cx+h-sw/2} {top+sw/2} {cx+h-sw/2} {top+14} L{cx+h-sw/2} {72+10}" '
                 f'fill="none" stroke="{body}" stroke-width="{sw}" stroke-linejoin="round" stroke-linecap="round"/>')
    return tile(size, ground, (sun + frame) if behind else (frame + sun))

# G. Mandala: bhupura line outside, a big filled circle inside it, the bindu at the centre (square, circle, dot: the yantra itself)
def mandala(size, ground=WARM, line=INK, disc=CORAL, dot=CREAM, scale=1.95, sw=5, R=13, r=4, rot=0):
    g = bh_line(line, 36, 36, scale, sw) + f'<circle cx="36" cy="36" r="{R}" fill="{disc}"/><circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    if rot: g = f'<g transform="rotate({rot} 36 36)">{g}</g>'
    return tile(size, ground, g)
def seal2(size, ground=WARM, disc=CORAL, line=INK, dot=INK, R=21, scale=1.55, sw=4.2, r=4.2, rot=0, inside=None):
    g = f'<circle cx="36" cy="36" r="{R}" fill="{disc}"/>' + bh_line(line, 36, 36, scale, sw)
    if inside: g = f'<circle cx="36" cy="36" r="{R}" fill="{disc}"/>' + bh_line(inside, 36, 36, scale, sw)
    g += f'<circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    if rot: g = f'<g transform="rotate({rot} 36 36)">{g}</g>'
    return tile(size, ground, g)
