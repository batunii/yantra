import math
from ft import BH, ACC_L, ACC_D
from pen import POLY, _L
def frac(x, y):
    best = min(range(len(POLY)), key=lambda i: (POLY[i][0]-x)**2 + (POLY[i][1]-y)**2)
    return _L[best] / _L[-1]
# outer bars of the four gates
GATE = {"top": ((17, 2), (11, 2)), "right": ((26, 17), (26, 11)), "bottom": ((11, 26), (17, 26)), "left": ((2, 11), (2, 17))}
GATE = {k: (frac(*a), frac(*b)) for k, (a, b) in GATE.items()}
def _ord():  # path order of gate bars: (start, end) fractions, increasing along the path
    out = {}
    for k, (a, b) in GATE.items(): out[k] = (min(a, b), max(a, b))
    return out
GO = _ord()
def frame(col, sw, open_=()):
    base = f'fill="none" stroke="{col}" stroke-width="{sw}" stroke-linejoin="round" stroke-linecap="round"'
    if not open_: return f'<path d="{BH}" {base}/>'
    cuts = sorted(GO[k] for k in open_)
    pieces, cur = [], cuts[-1][1] - 1
    for a, b in cuts: pieces.append((cur, a)); cur = b
    out = ""
    for a, b in pieces:
        a2 = a % 1; L = b - a
        if a2 + L > 1.0005:
            out += f'<path d="{BH}" pathLength="100" {base} stroke-dasharray="0 {a2*100:.3f} {(1-a2)*100:.3f} 200"/>'
            out += f'<path d="{BH}" pathLength="100" {base} stroke-dasharray="{(a2+L-1)*100:.3f} 200"/>'
        else:
            out += f'<path d="{BH}" pathLength="100" {base} stroke-dasharray="0 {a2*100:.3f} {L*100:.3f} 200"/>'
    return out
def flat(size, ink="#1E1A17", bindu=ACC_L["coral"], ground="#F3F1EE", sw=2.8, gesture="none", s=1.95, rx="34%",
         r=3.6, edge="none", label="Yantra app icon"):
    t = 54 - 14 * s
    op = {"none": (), "gate": ("top",), "cross": ("left", "right"), "leave": ("right",)}[gesture]
    body = frame(ink, sw, op)
    if gesture == "cross":
        body += f'<path d="M-1.5 14 L29.5 14" stroke="{bindu}" stroke-width="{sw}" stroke-linecap="round"/>'
    if gesture == "leave":
        body += f'<path d="M14 14 L30 14" stroke="{bindu}" stroke-width="{sw}" stroke-linecap="round"/>'
    body += f'<circle cx="14" cy="14" r="{r}" fill="{bindu}"/>'
    sh = f"box-shadow: inset 0 0 0 1px {edge};" if edge != "none" else ""
    return (f'<div style="width: {size}px; height: {size}px; border-radius: {rx}; overflow: hidden; flex: none; {sh}">'
            f'<svg width="{size}" height="{size}" viewBox="18 18 72 72" role="img" aria-label="{label}" style="display: block">'
            f'<rect width="108" height="108" fill="{ground}"/><g transform="translate({t:.3f} {t:.3f}) scale({s})">{body}</g></svg></div>')
