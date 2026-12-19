from flat import frac, GO, BH, ACC_L
from pen import _L
LEN = _L[-1]
CORN = {k: frac(*p) for k, p in {"tr": (23, 5), "br": (23, 23), "bl": (5, 23), "tl": (5, 5)}.items()}
def keeps(cuts):
    cuts = sorted(cuts)
    out, cur = [], cuts[-1][1] - 1
    for a, b in cuts: out.append((cur, a)); cur = b
    return out
def dash(a, b, col, sw, extra=""):
    base = f'fill="none" stroke="{col}" stroke-width="{sw}" stroke-linejoin="round" stroke-linecap="round" {extra}'
    a2 = a % 1; L = b - a
    if a2 + L > 1.0005:
        return dash(a2, 1, col, sw, extra) + dash(0, a2 + L - 1, col, sw, extra)
    return f'<path d="{BH}" pathLength="100" {base} stroke-dasharray="{L*100:.3f} 300" stroke-dashoffset="{-a2*100:.3f}"/>'
def cuts_for(breaks, sw, gap):
    g = (sw + gap) / LEN
    c = []
    for k in breaks:
        if k in GO: c.append(GO[k])
        else: f = CORN[k]; c.append((f - g / 2, f + g / 2))
    return c
def strokey(size, breaks=("top",), sw=2.6, gap=1.8, ink="#1E1A17", bindu=ACC_L["coral"], ground="#F3F1EE",
            coral=None, double=False, s=1.95, rx="34%", r=3.6, label="Yantra app icon"):
    """breaks: gate bars ('top','right','bottom','left') or corners ('tl','tr','br','bl') to leave open.
       coral: index of a kept stroke to draw in the dot's colour, or ('tail', f) to colour the last f of a single stroke."""
    t = 54 - 14 * s
    ks = keeps(cuts_for(breaks, sw, gap)) if breaks else [(0, 1)]
    defs, body = "", ""
    for i, (a, b) in enumerate(ks):
        col = bindu if (coral == i) else ink
        if isinstance(coral, tuple) and coral[0] == "tail":
            m = b - (b - a) * coral[1] - (sw + gap) / LEN
            body += dash(a, m, ink, sw) + dash(m + (sw + gap) / LEN, b, bindu, sw)
            continue
        if double:
            body += dash(a, b, col, sw) + dash(a, b, ground, sw * .34)
        else:
            body += dash(a, b, col, sw)
    body += f'<circle cx="14" cy="14" r="{r}" fill="{bindu}"/>'
    return (f'<div style="width: {size}px; height: {size}px; border-radius: {rx}; overflow: hidden; flex: none">'
            f'<svg width="{size}" height="{size}" viewBox="18 18 72 72" role="img" aria-label="{label}" style="display: block">'
            f'<rect width="108" height="108" fill="{ground}"/><g transform="translate({t:.3f} {t:.3f}) scale({s})">{body}</g></svg></div>')
