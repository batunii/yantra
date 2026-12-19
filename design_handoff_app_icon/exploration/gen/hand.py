import math
from pen import POLY, _L, drop
from ft import ACC_L, ACC_D
LEN = _L[-1]
def _at(d):
    d %= LEN
    lo, hi = 0, len(_L) - 1
    while lo < hi - 1:
        m = (lo + hi) // 2
        if _L[m] <= d: lo = m
        else: hi = m
    t = (d - _L[lo]) / ((_L[hi] - _L[lo]) or 1); a, b = POLY[lo], POLY[hi]
    return a[0] + (b[0]-a[0])*t, a[1] + (b[1]-a[1])*t
def marker(sw=2.6, wob=.2, press=.1, over=.06, drift=.35, seed=1, start_at=.03, taper=.85, N=520, smooth=.7, shift=0):
    rnd = [(seed * 1.37 + k * 2.17) % (2 * math.pi) for k in range(6)]
    T = 1 + over
    pts = []
    for i in range(N + 1):
        t = T * i / N
        d = (start_at + t) * LEN
        x, y = _at(d)
        ax, ay = _at(d - smooth); bx, by = _at(d + smooth)
        tx, ty = bx - ax, by - ay; l = math.hypot(tx, ty) or 1; nx, ny = -ty / l, tx / l
        w = wob * (.55 * math.sin(2 * math.pi * 3 * t + rnd[0]) + .3 * math.sin(2 * math.pi * 7 * t + rnd[1]) + .15 * math.sin(2 * math.pi * 13 * t + rnd[2]))
        ramp = max(0, (t - (1 - .12)) / (.12 + over))
        w += drift * ramp * ramp + shift
        hw = sw / 2 * (1 + press * (.6 * math.sin(2 * math.pi * 2 * t + rnd[3]) + .4 * math.sin(2 * math.pi * 5 * t + rnd[4])))
        if t < .025: hw *= 1 + .08 * (1 - t / .025)
        if t > T - .035: hw *= 1 - (1 - taper) * (t - (T - .035)) / .035
        pts.append((x + nx * w, y + ny * w, nx, ny, hw))
    L = [(x + nx * h, y + ny * h) for x, y, nx, ny, h in pts]
    R = [(x - nx * h, y - ny * h) for x, y, nx, ny, h in pts]
    d = "M" + " L".join(f"{x:.2f} {y:.2f}" for x, y in L + R[::-1]) + "Z"
    (x0, y0, _, _, h0), (x1, y1, _, _, h1) = pts[0], pts[-1]
    return d, (x0, y0, h0), (x1, y1, h1)
def hand(size, ink="#1E1A17", bindu=ACC_L["coral"], ground="#F3F1EE", sw=2.6, wob=.3, press=.15, over=.08, drift=.5, seed=1,
         start_at=.03, dot="hand", dwob=.011, ink_op=1, second=False, s=1.95, rx="34%", label="Yantra app icon"):
    t = 54 - 14 * s
    d, a, b = marker(sw, wob, press, over, drift, seed, start_at)
    op = f'fill-opacity="{ink_op}"' if ink_op < 1 else ""
    body = f'<path d="{d}" fill="{ink}" fill-rule="nonzero" {op}/><circle cx="{a[0]:.2f}" cy="{a[1]:.2f}" r="{a[2]:.2f}" fill="{ink}" {op}/><circle cx="{b[0]:.2f}" cy="{b[1]:.2f}" r="{b[2]:.2f}" fill="{ink}" {op}/>'
    if second:
        d2, a2, b2 = marker(sw * .3, wob * 1.5, press, .05, .3, seed + 3, start_at + .37, shift=sw * 1.05)
        body += f'<path d="{d2}" fill="{ink}"/><circle cx="{a2[0]:.2f}" cy="{a2[1]:.2f}" r="{a2[2]:.2f}" fill="{ink}"/><circle cx="{b2[0]:.2f}" cy="{b2[1]:.2f}" r="{b2[2]:.2f}" fill="{ink}"/>'
    body += drop(14, 14, 3.6, bindu, seed + 1, dwob) if dot == "hand" else f'<circle cx="14" cy="14" r="3.6" fill="{bindu}"/>'
    return (f'<div style="width: {size}px; height: {size}px; border-radius: {rx}; overflow: hidden; flex: none">'
            f'<svg width="{size}" height="{size}" viewBox="18 18 72 72" role="img" aria-label="{label}" style="display: block">'
            f'<rect width="108" height="108" fill="{ground}"/><g transform="translate({t:.3f} {t:.3f}) scale({s})">{body}</g></svg></div>')
