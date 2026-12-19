import math, re
from ft import BH, ACC_L, ACC_D

# ---- sample the bhupura path so the pen can start and stop on it ----
def _segs():
    toks = re.findall(r"[MLQZ]|-?\d+\.?\d*", BH)
    pts = []; i = 0; cur = None; start = None; segs = []
    while i < len(toks):
        c = toks[i]; i += 1
        if c == "M": cur = (float(toks[i]), float(toks[i+1])); start = cur; i += 2
        elif c == "L": p = (float(toks[i]), float(toks[i+1])); segs.append(("L", cur, p)); cur = p; i += 2
        elif c == "Q": q = (float(toks[i]), float(toks[i+1])); p = (float(toks[i+2]), float(toks[i+3])); segs.append(("Q", cur, q, p)); cur = p; i += 4
        elif c == "Z": segs.append(("L", cur, start)); cur = start
    poly = []
    for s in segs:
        if s[0] == "L":
            for k in range(8): t = k / 8; poly.append((s[1][0] + (s[2][0]-s[1][0])*t, s[1][1] + (s[2][1]-s[1][1])*t))
        else:
            a, q, b = s[1], s[2], s[3]
            for k in range(16):
                t = k / 16; poly.append(((1-t)**2*a[0] + 2*(1-t)*t*q[0] + t*t*b[0], (1-t)**2*a[1] + 2*(1-t)*t*q[1] + t*t*b[1]))
    poly.append(poly[0]); return poly
POLY = _segs()
_L = [0]
for a, b in zip(POLY, POLY[1:]): _L.append(_L[-1] + math.hypot(b[0]-a[0], b[1]-a[1]))
def at(f):
    f %= 1; d = f * _L[-1]
    for i in range(1, len(_L)):
        if _L[i] >= d:
            t = (d - _L[i-1]) / ((_L[i] - _L[i-1]) or 1); a, b = POLY[i-1], POLY[i]
            return a[0] + (b[0]-a[0])*t, a[1] + (b[1]-a[1])*t
    return POLY[0]

def seg(col, a, b, w, dx=0, dy=0, op=1):
    """Draw the path between fractions a..b (may wrap past 1) with a hairline, offset by (dx,dy)."""
    a, b = a % 1, a % 1 + (b - a)
    if b > 1.0005:
        return seg(col, a, 1, w, dx, dy, op) + seg(col, 0, b - 1, w, dx, dy, op)
    a100, b100 = a * 100, b * 100
    return (f'<path d="{BH}" pathLength="100" fill="none" stroke="{col}" stroke-opacity="{op}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" '
            f'stroke-dasharray="0 {a100:.3f} {b100-a100:.3f} 200" transform="translate({dx:.3f} {dy:.3f})"/>')

def nib_stroke(col, a, b, angle=30, width=2.2, hair=.45, n=11, op=1):
    out = ""
    ca, sa = math.cos(math.radians(angle)), math.sin(math.radians(angle))
    for i in range(n):
        t = (i / (n - 1) - .5) * width
        out += seg(col, a, b, hair, t * ca, -t * sa, op)
    return out

def drop(cx, cy, r, col, seed=2, wob=.07):
    pts = []
    for k in range(60):
        th = 2 * math.pi * k / 60
        rr = r * (1 + wob * math.sin(3 * th + seed) + wob * .6 * math.sin(5 * th + seed * 2) + wob * .3 * math.sin(2 * th))
        pts.append((cx + rr * math.cos(th), cy + rr * math.sin(th)))
    return f'<path d="M{" L".join(f"{x:.2f} {y:.2f}" for x, y in pts)}Z" fill="{col}"/>'

PAPER = "#F8F2E8"
def pen(size=120, ink="#4E3426", ground=PAPER, bindu=ACC_L["coral"], angle=30, width=2.2, gap=0.0, gap_at=0.0,
        fade=0.0, fade_col=None, fstr=.45, pool=False, bstyle="round", halo=.16, bleed=False, s=2.2, rx="23%", edge="#E2D5C5",
        label="Yantra app icon", dark=False):
    t = 54 - 14 * s
    a, b = gap_at + gap / 2, gap_at + 1 - gap / 2
    if fade:
        fc = fade_col or ground
        f0 = b - (b - a) * fade
        body = nib_stroke(ink, a, f0 + .002, angle, width)
        steps = 8
        for k in range(steps):
            s0 = f0 + (b - f0) * k / steps; s1 = f0 + (b - f0) * (k + 1) / steps + .002
            body += nib_stroke(mix(ink, fc, fstr * (k + 1) / steps), s0, s1, angle, width)
    else:
        body = nib_stroke(ink, a, b, angle, width)
    if pool:
        x, y = at(a + .004)
        body += f'<ellipse cx="{x:.2f}" cy="{y:.2f}" rx="{width*.5:.2f}" ry="{width*.4:.2f}" transform="rotate({-angle} {x:.2f} {y:.2f})" fill="{ink}"/>'
    if bstyle == "round":
        bi = (f'<circle cx="14" cy="14" r="7.2" fill="{bindu}" fill-opacity="{halo}"/>' if halo else "") + f'<circle cx="14" cy="14" r="3.6" fill="{bindu}"/>'
    else:
        bi = ""
        if bleed:
            o1, o2 = (".09", ".16") if dark else (".14", ".22")
            bi += drop(14, 14, 5.2, bindu, 5, .03).replace('fill=', f'fill-opacity="{o1}" fill=') + drop(14, 14, 4.3, bindu, 3, .03).replace('fill=', f'fill-opacity="{o2}" fill=')
        elif halo:
            bi += f'<circle cx="14" cy="14" r="7.2" fill="{bindu}" fill-opacity="{halo}"/>'
        bi += drop(14.05, 13.95, 3.6, bindu, 2, .010)
    return (f'<div style="width: {size}px; height: {size}px; border-radius: {rx}; overflow: hidden; flex: none; box-shadow: inset 0 0 0 1px {edge}">'
            f'<svg width="{size}" height="{size}" viewBox="18 18 72 72" role="img" aria-label="{label}" style="display: block">'
            f'<rect width="108" height="108" fill="{ground}"/><g transform="translate({t:.3f} {t:.3f}) scale({s})">{body}{bi}</g></svg></div>')
def mix(c1, c2, t):
    a = [int(c1[i:i+2], 16) for i in (1, 3, 5)]; b = [int(c2[i:i+2], 16) for i in (1, 3, 5)]
    return "#" + "".join(f"{round(x + (y - x) * t):02X}" for x, y in zip(a, b))

DARKG = "#251C16"; DARKI = "#E8D8BE"
def pen_dark(size=120, **k):
    k.setdefault("bindu", ACC_D["coral"]); k.setdefault("halo", .12)
    return pen(size, ink=k.pop("ink", DARKI), ground=DARKG, edge="#3A322B", dark=True, **k)
