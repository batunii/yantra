import math
from ft import ACC_L, ACC_D
from rebuild import tile, mix, uid, CORAL, INK, WARM, CREAM
def rpoly(vs):
    """Rounded polygon: vs = [(x, y, r)], clockwise. Quadratic corner at each vertex."""
    n = len(vs); out = []
    for i, (x, y, r) in enumerate(vs):
        px, py, _ = vs[i - 1]; nx, ny, _ = vs[(i + 1) % n]
        l1 = math.hypot(px - x, py - y); l2 = math.hypot(nx - x, ny - y)
        r1 = min(r, l1 / 2); r2 = min(r, l2 / 2); rr = min(r1, r2)
        a = (x + (px - x) / l1 * rr, y + (py - y) / l1 * rr); b = (x + (nx - x) / l2 * rr, y + (ny - y) / l2 * rr)
        out.append(("M" if i == 0 else "L") + f"{a[0]:.2f} {a[1]:.2f} Q{x:.2f} {y:.2f} {b[0]:.2f} {b[1]:.2f}")
    return " ".join(out) + " Z"
def bhu_path(cx=36, cy=36, h=17, gw=11, gd=4.5, R=7, rj=2):
    g = gw / 2; d = gd
    pts = [(-h,-h,R), (-g,-h,rj), (-g,-h-d,rj), (g,-h-d,rj), (g,-h,rj), (h,-h,R), (h,-g,rj), (h+d,-g,rj), (h+d,g,rj), (h,g,rj),
           (h,h,R), (g,h,rj), (g,h+d,rj), (-g,h+d,rj), (-g,h,rj), (-h,h,R), (-h,g,rj), (-h-d,g,rj), (-h-d,-g,rj), (-h,-g,rj)]
    return rpoly([(cx + x, cy + y, r) for x, y, r in pts])
def gate(col, sw=5.5, fill="none", tilt=0, **k):
    t = f' transform="rotate({tilt} 36 36)"' if tilt else ""
    return f'<path d="{bhu_path(**k)}" fill="{fill}" stroke="{col}" stroke-width="{sw}" stroke-linejoin="round"{t}/>'
def arc(col, R, sw, a0, a1, cx=36, cy=36):
    p = lambda a: (cx + R * math.cos(math.radians(a)), cy + R * math.sin(math.radians(a)))
    (x0, y0), (x1, y1) = p(a0), p(a1); big = 1 if (a1 - a0) % 360 > 180 else 0
    return f'<path d="M{x0:.2f} {y0:.2f} A{R} {R} 0 {big} 1 {x1:.2f} {y1:.2f}" fill="none" stroke="{col}" stroke-width="{sw}" stroke-linecap="round"/>'
def grad(c1, c2):
    i = uid("lg"); return i, f'<linearGradient id="{i}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{c1}"/><stop offset="1" stop-color="{c2}"/></linearGradient>'

def icon2(size, kind="mandala", ground=WARM, line=INK, disc=CORAL, dot=CREAM, sw=5.5, R=11.5, r=3.8, tilt=0, h=17, gw=11, gd=4.5, CR=7, rj=2,
          gradient=False, fill=None, orbit=(-50, 250), osw=None, **tk):
    defs = ""; dfill = disc
    if gradient:
        gi, gd_ = grad(mix(disc, "#FFC46B", .38), disc); defs += gd_; dfill = f"url(#{gi})"
    G = dict(h=h, gw=gw, gd=gd, R=CR, rj=rj)
    if kind == "mandala":      # gate outside, disc inside, bindu
        b = gate(line, sw, tilt=tilt, **G) + f'<circle cx="36" cy="36" r="{R}" fill="{dfill}"/><circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    elif kind == "sun":        # disc behind the gate, larger than it
        b = f'<circle cx="36" cy="36" r="{R}" fill="{dfill}"/>' + gate(line, sw, tilt=tilt, **G) + f'<circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    elif kind == "filled":     # gate filled with colour, ink outline
        b = gate(line, sw, fill=dfill, tilt=tilt, **G) + f'<circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    elif kind == "orbit":      # an open ring around the bindu
        b = gate(line, sw, tilt=tilt, **G) + arc(disc, R, osw or sw, orbit[0], orbit[1]) + f'<circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    elif kind == "seal":       # disc, gate drawn inside it
        b = f'<circle cx="36" cy="36" r="{R}" fill="{dfill}"/>' + gate(line, sw, tilt=tilt, **G) + f'<circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    return tile(size, ground, b, defs, **tk)

def tgate_path(cx=36, cy=36, h=15, n=4, c=8.5, d1=3.2, d2=3.6, R=5, rj=0.6):
    side = [(-h,-h,R), (-n,-h,rj), (-n,-h-d1,rj), (-c,-h-d1,rj), (-c,-h-d1-d2,rj), (c,-h-d1-d2,rj), (c,-h-d1,rj), (n,-h-d1,rj), (n,-h,rj)]
    pts = []
    for k in range(4):
        co, si = [(1,0),(0,1),(-1,0),(0,-1)][k]
        pts += [(x*co - y*si, x*si + y*co, r) for x, y, r in side]
    return rpoly([(cx + x, cy + y, r) for x, y, r in pts])
def icon3(size, ground=WARM, line=INK, disc=CORAL, dot=CREAM, sw=5, R=10.5, r=3.6, join="miter", gates="notch", fillbody=None, gradient=False,
          h=17, gw=11, gd=4.5, CR=6, rj=0, tg=None, halo=None, zoom=1.0, seal=None, sealR=27, **tk):
    defs = ""; dfill = disc
    if gradient:
        gi, g_ = grad(mix(disc, "#FFC46B", .4), disc); defs += g_; dfill = f"url(#{gi})"
    d = bhu_path(h=h, gw=gw, gd=gd, R=CR, rj=rj) if gates == "notch" else tgate_path(**(tg or {}))
    b = f'<path d="{d}" fill="{fillbody or "none"}" stroke="{line}" stroke-width="{sw}" stroke-linejoin="{join}"/>'
    if halo: b += f'<circle cx="36" cy="36" r="{R}" fill="{halo}"/><circle cx="36" cy="36" r="{r}" fill="{disc}"/>'
    else: b += f'<circle cx="36" cy="36" r="{R}" fill="{dfill}"/><circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    if zoom != 1: b = f'<g transform="translate(36 36) scale({zoom}) translate(-36 -36)">{b}</g>'
    if seal: b = f'<circle cx="36" cy="36" r="{sealR}" fill="{seal}"/>' + b
    return tile(size, ground, b, defs, **tk)
