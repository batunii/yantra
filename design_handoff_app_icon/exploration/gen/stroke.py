from ft import BH, ACC_L, ACC_D
_n = [0]
def uid(p): _n[0] += 1; return f"{p}{_n[0]}"
C = "14 14"
def ring(w_out, w_in, fill, extra=""):
    """Two parallel lines on the exact path: a wide stroke with a transparent knock-out down its middle."""
    if not w_in: return f'<path d="{BH}" fill="none" stroke="{fill}" stroke-width="{w_out}" stroke-linejoin="round" {extra}/>', ""
    m = uid("m")
    d = (f'<mask id="{m}" maskUnits="userSpaceOnUse" x="-6" y="-6" width="40" height="40"><rect x="-6" y="-6" width="40" height="40" fill="#fff"/>'
         f'<path d="{BH}" fill="none" stroke="#000" stroke-width="{w_in}" stroke-linejoin="round"/></mask>')
    return f'<path d="{BH}" fill="none" stroke="{fill}" stroke-width="{w_out}" stroke-linejoin="round" mask="url(#{m})" {extra}/>', d
def echo(w, fill, k=.84, extra=""):
    return f'<path d="{BH}" fill="none" stroke="{fill}" stroke-width="{w/k:.3f}" stroke-linejoin="round" transform="translate(14 14) scale({k}) translate(-14 -14)" {extra}/>'
def lines(kind, ink):
    """kind -> (svg, defs). All on the unchanged bhupura path."""
    if kind == "single": return ring(1.8, 0, ink)
    if kind == "double": return ring(2.7, 1.1, ink)
    if kind == "inline": return ring(2.6, .55, ink)
    if kind == "triple":
        a, d = ring(3.3, 2.1, ink); b, _ = ring(.8, 0, ink); return a + b, d
    if kind == "echo":
        a, d = ring(2.0, 0, ink); return a + echo(.6, ink), d
# ---- filters ----
def f_deboss(dark="#000", dop=.45, light="#fff", lop=.7, dy=.45, blur=.3):
    i = uid("f")
    return i, (f'<filter id="{i}" x="-20%" y="-20%" width="140%" height="140%">'
        f'<feOffset in="SourceAlpha" dy="{dy}" result="o"/><feGaussianBlur in="o" stdDeviation="{blur}" result="b"/>'
        f'<feComposite in="SourceAlpha" in2="b" operator="out" result="in"/><feFlood flood-color="{dark}" flood-opacity="{dop}"/><feComposite in2="in" operator="in" result="sh"/>'
        f'<feOffset in="SourceAlpha" dy="{dy*.8}" result="o2"/><feComposite in="o2" in2="SourceAlpha" operator="out" result="hl0"/><feFlood flood-color="{light}" flood-opacity="{lop}"/><feComposite in2="hl0" operator="in" result="hl"/>'
        f'<feMerge><feMergeNode in="hl"/><feMergeNode in="SourceGraphic"/><feMergeNode in="sh"/></feMerge></filter>')
def f_raise(shadow="#5A3A22", sop=.32, dy=.6, blur=.55, hi="#fff", hop=.55, lo="#000", lop=.12):
    i = uid("f")
    return i, (f'<filter id="{i}" x="-30%" y="-30%" width="160%" height="160%">'
        f'<feOffset in="SourceAlpha" dy="-.35" result="u"/><feComposite in="SourceAlpha" in2="u" operator="out" result="tb"/><feGaussianBlur in="tb" stdDeviation=".12" result="tb2"/>'
        f'<feFlood flood-color="{hi}" flood-opacity="{hop}"/><feComposite in2="tb2" operator="in" result="h"/><feComposite in="h" in2="SourceAlpha" operator="in" result="h2"/>'
        f'<feOffset in="SourceAlpha" dy=".35" result="d"/><feComposite in="SourceAlpha" in2="d" operator="out" result="bb"/>'
        f'<feFlood flood-color="{lo}" flood-opacity="{lop}"/><feComposite in2="bb" operator="in" result="l"/>'
        f'<feDropShadow in="SourceGraphic" dx="0" dy="{dy}" stdDeviation="{blur}" flood-color="{shadow}" flood-opacity="{sop}" result="ds"/>'
        f'<feMerge><feMergeNode in="ds"/><feMergeNode in="h2"/><feMergeNode in="l"/></feMerge></filter>')
def f_glow(col, std=.9, op=.9):
    i = uid("f")
    return i, (f'<filter id="{i}" x="-40%" y="-40%" width="180%" height="180%"><feGaussianBlur in="SourceGraphic" stdDeviation="{std}" result="g"/>'
               f'<feComponentTransfer in="g" result="g2"><feFuncA type="linear" slope="{op*1.6}"/></feComponentTransfer>'
               f'<feMerge><feMergeNode in="g2"/><feMergeNode in="SourceGraphic"/></feMerge></filter>')
def f_grain(a=.35, freq=1.6):
    i = uid("f")
    return i, (f'<filter id="{i}" x="-10%" y="-10%" width="120%" height="120%"><feTurbulence type="fractalNoise" baseFrequency="{freq}" numOctaves="2" seed="4" result="n"/>'
               f'<feColorMatrix in="n" type="matrix" values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  -{a*3.2:.2f} 0 0 0 {1+a*1.6:.2f}" result="m"/>'
               f'<feComposite in="SourceGraphic" in2="m" operator="in"/></filter>')
def lin(c1, c2, x2=1, y2=1, stops=None):
    i = uid("g"); st = stops or [(0, c1), (1, c2)]
    return i, f'<linearGradient id="{i}" x1="0" y1="0" x2="{x2}" y2="{y2}">' + "".join(f'<stop offset="{o}" stop-color="{c}"/>' for o, c in st) + '</linearGradient>'
def rad(c1, c2, cx=.35, cy=.3, r=.8):
    i = uid("g")
    return i, f'<radialGradient id="{i}" cx="{cx}" cy="{cy}" r="{r}"><stop offset="0" stop-color="{c1}"/><stop offset="1" stop-color="{c2}"/></radialGradient>'

def tile(size, ground, defs, body, edge, rx="23%", over="", s=2.2, label="Yantra app icon"):
    t = 54 - 14 * s
    return (f'<div style="width: {size}px; height: {size}px; border-radius: {rx}; overflow: hidden; flex: none; box-shadow: inset 0 0 0 1px {edge}">'
            f'<svg width="{size}" height="{size}" viewBox="18 18 72 72" role="img" aria-label="{label}" style="display: block"><defs>{defs}</defs>'
            f'<rect width="108" height="108" fill="{ground}"/><g transform="translate({t:.3f} {t:.3f}) scale({s})">{body}</g>{over}</svg></div>')
def dot(col, r=3.6, extra=""): return f'<circle cx="14" cy="14" r="{r}" fill="{col}" {extra}/>'
def halo(col, op): return f'<circle cx="14" cy="14" r="7.2" fill="{col}" fill-opacity="{op}"/>' if op else ""

# ---------------- media ----------------
def flat(size, kind="double", dark=False, bindu=None, **k):
    g, ink, e = ("#241B16", "#E6D5BA", "#3A3029") if dark else ("#F6EEE2", "#4A3226", "#E2D5C5")
    b = bindu or (ACC_D if dark else ACC_L)["coral"]
    ln, d = lines(kind, ink)
    return tile(size, g, d, ln + halo(b, .13 if dark else .16) + dot(b), e, **k)

def letterpress(size, kind="triple", dark=False, bindu=None, **k):
    g, ink, e = ("#241B16", "#E6D5BA", "#3A3029") if dark else ("#F4EBDD", "#4A3226", "#E2D5C5")
    b = bindu or (ACC_D if dark else ACC_L)["coral"]
    f, fd = f_deboss(dop=.6 if dark else .45, lop=.08 if dark else .75, light="#fff")
    ln, d = lines(kind, ink)
    return tile(size, g, d + fd, f'<g filter="url(#{f})">{ln}{dot(b)}</g>' + halo(b, .12 if dark else .14), e, **k)

def emboss(size, kind="double", dark=False, bindu=None, **k):
    g, ink, e = ("#2A211B", "#3B2F27", "#3A3029") if dark else ("#F3E8D9", "#F9F2E8", "#E2D5C5")
    b = bindu or (ACC_D if dark else ACC_L)["coral"]
    f, fd = f_raise(shadow="#000" if dark else "#6B4A2E", sop=.55 if dark else .38, hop=.18 if dark else .9, lop=.25 if dark else .1)
    ln, d = lines(kind, ink)
    return tile(size, g, d + fd, f'<g filter="url(#{f})">{ln}{dot(b)}</g>', e, **k)

def layered(size, kind="echo", dark=False, bindu=None, **k):
    g, a, c, e = ("#2B201A", "#4A3A30", "#3A2E26", "#3A3029") if dark else ("#E9D7C0", "#FCF7F0", "#F4E8D8", "#DCC8AF")
    b = bindu or (ACC_D if dark else ACC_L)["coral"]
    f1, d1 = f_raise(shadow="#000" if dark else "#7A5434", sop=.55 if dark else .4, dy=.7, blur=.6, hop=.12 if dark else .6)
    f2, d2 = f_raise(shadow="#000" if dark else "#7A5434", sop=.45 if dark else .32, dy=.4, blur=.35, hop=.12 if dark else .6)
    f3, d3 = f_raise(shadow="#000" if dark else "#7A5434", sop=.5 if dark else .4, dy=.55, blur=.45, hop=.3)
    outer, d = ring(2.2, 0, a)
    body = (f'<g filter="url(#{f2})">{echo(.9, c)}</g><g filter="url(#{f1})">{outer}</g>'
            f'<circle cx="14" cy="14" r="7.2" fill="{c}" filter="url(#{f2})"/><g filter="url(#{f3})">{dot(b)}</g>')
    return tile(size, g, d + d1 + d2 + d3, body, e, **k)

def riso(size, kind="double", dark=False, bindu=None, **k):
    g, ink, under, e = ("#221A15", "#EFE0C8", "#B5764F", "#3A3029") if dark else ("#F5EEE3", "#3E2A20", "#E2A27C", "#E2D5C5")
    b = bindu or (ACC_D if dark else ACC_L)["coral"]
    f, fd = f_grain(.5 if dark else .6)
    ln, d = lines(kind, ink); ln2, d2 = lines(kind, under)
    blend = "screen" if dark else "multiply"
    body = (f'<g filter="url(#{f})" style="mix-blend-mode: {blend}" transform="translate(.55 .45)">{ln2}</g>'
            f'<g filter="url(#{f})" style="mix-blend-mode: {blend}">{ln}</g>'
            f'<g filter="url(#{f})">{halo(b, .18)}{dot(b)}</g>')
    return tile(size, g, d + d2 + fd, body, e, **k)

def brass(size, kind="triple", dark=False, bindu=None, **k):
    if dark:
        gi, gd = lin("#4B3826", "#24190F"); ink = "#D9B26A"; e = "#3A3029"
        f, fd = f_deboss(dark="#000", dop=.55, light="#fff", lop=.06, dy=.35)
    else:
        gi, gd = lin("#EDD08F", "#B98A3E", stops=[(0, "#F1D79B"), (.55, "#D4AA5C"), (1, "#B4843A")]); ink = "#5B3E1C"; e = "#B98A3E"
        f, fd = f_deboss(dark="#2A1A08", dop=.55, light="#FFF4D6", lop=.8, dy=.4)
    b = bindu or (ACC_D if dark else ACC_L)["coral"]
    ri, rd = lin("#FBE7B0", "#A57A33")
    ln, d = lines(kind, ink)
    body = f'<g filter="url(#{f})">{ln}</g><circle cx="14" cy="14" r="4.3" fill="url(#{ri})"/>{dot(b)}<ellipse cx="13" cy="12.8" rx="1.4" ry=".8" fill="#fff" fill-opacity=".35"/>'
    return tile(size, f"url(#{gi})", d + gd + fd + rd, body, e, **k)

def enamel(size, kind="double", dark=False, bindu=None, **k):
    g, fillc, e = ("#2A1E18", "#EADBC3", "#3A3029") if dark else ("#F5ECDF", "#5A3A2A", "#E2D5C5")
    b = bindu or (ACC_D if dark else ACC_L)["coral"]
    gi, gd = lin("#F6DC97", "#B07F2E", x2=.3, y2=1)
    f, fd = f_raise(shadow="#000" if dark else "#6B4A2E", sop=.5 if dark else .3, dy=.45, blur=.35, hop=.6, lop=.15)
    gold, d = ring(2.9, 0, f"url(#{gi})")
    body = (f'<g filter="url(#{f})">{gold}<circle cx="14" cy="14" r="4.4" fill="url(#{gi})"/></g>'
            f'<path d="{BH}" fill="none" stroke="{fillc}" stroke-width="1.35" stroke-linejoin="round"/>{dot(b)}'
            f'<path d="{BH}" fill="none" stroke="#fff" stroke-opacity=".35" stroke-width=".3" stroke-linejoin="round" transform="translate(-.25 -.3)"/>'
            f'<ellipse cx="12.9" cy="12.7" rx="1.3" ry=".75" fill="#fff" fill-opacity=".4"/>')
    return tile(size, g, d + gd + fd, body, e, **k)

def glaze(size, kind="inline", dark=False, bindu=None, **k):
    g, ink, e = ("#2B201A", "#EADAC0", "#3A3029") if dark else ("#F2E6D4", "#5A3A2A", "#DFCDB6")
    b = bindu or (ACC_D if dark else ACC_L)["coral"]
    f, fd = f_raise(shadow="#000" if dark else "#6B4A2E", sop=.45 if dark else .28, dy=.4, blur=.35, hop=.45, lop=.12)
    ln, d = lines(kind, ink)
    gi, gd = rad("#FFFFFF", "#FFFFFF", .28, .18, .55)
    gd = gd.replace('<stop offset="1" stop-color="#FFFFFF"/>', '<stop offset="1" stop-color="#FFFFFF" stop-opacity="0"/>').replace('<stop offset="0" stop-color="#FFFFFF"/>', f'<stop offset="0" stop-color="#FFFFFF" stop-opacity="{.22 if dark else .55}"/>')
    over = f'<rect x="18" y="18" width="72" height="72" fill="url(#{gi})"/>'
    return tile(size, g, d + fd + gd, f'<g filter="url(#{f})">{ln}{halo(b, .14)}{dot(b)}</g>', e, over=over, **k)

def neon(size, kind="double", dark=False, bindu=None, **k):
    if dark:
        g, tube, e = "#1E1612", "#FFE6CC", "#3A3029"; b = bindu or ACC_D["coral"]
        f, fd = f_glow("#FFB98A", .8, .55); fb, fbd = f_glow(b, 1.1, .7)
    else:
        g, tube, e = "#F4ECE2", "#7A5A44", "#E2D5C5"; b = bindu or ACC_L["coral"]
        f, fd = f_raise(shadow="#6B4A2E", sop=.3, dy=.8, blur=.5, hop=.5, lop=.1); fb = f
        fbd = ""
    ln, d = lines("double", tube)
    ln = ln.replace(f'stroke-width="2.7"', 'stroke-width="2.5" stroke-linecap="round"')
    return tile(size, g, d + fd + fbd, f'<g filter="url(#{f})">{ln}</g><g filter="url(#{fb})">{dot(b)}</g>', e, **k)
