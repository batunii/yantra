import sys; sys.path.insert(0, sys.argv[1])
from soft import *
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
out = sys.argv[2]
UMB = "#4A3226"
SE = dict(softness=1, scale=1.32, sw=4.4, r=4.8, R=27)
MA = dict(R=13.5, softness=1, scale=1.95, sw=5.2, r=4.2, order="gate-disc")
def f_seal(z, a=CORAL, **k): return soft(z, **{**dict(disc=a), **SE, **k})
def f_coin(z, a=CORAL, **k): return soft(z, **{**dict(ground=a, disc=CREAM, line=a, dot=a), **SE, **k})
def f_mandala(z, a=CORAL, **k): return soft(z, **{**dict(disc=a, line=UMB, dot=CREAM), **MA, **k})
def cell(big, small, name, note, tag=None):
    t = f'<span style="font-size: 10.5px; font-weight: 900; letter-spacing: .08em; color: #FFFFFF; background: {"#B54A24" if tag == "PICK" else "#6B6560"}; border-radius: 6px; padding: 2px 7px">{tag}</span>' if tag else ''
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{big}{small}</div>
<div><div style="display: flex; align-items: center; gap: 8px"><span style="font-size: 14.5px; font-weight: 800; color: #F2EEE9">{name}</span>{t}</div><div style="font-size: 12.5px; line-height: 1.4; color: #B3ACA5; margin-top: 3px">{note}</div></div></div>'''
def c(fn, name, note, tag=None, **k): return cell(fn(108, **k), fn(36, **k), name, note, tag)
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 30px; padding: 24px 0; border-top: 1px solid #4A4642">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #F0A07E; letter-spacing: .1em">{num}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: #F7F3EE">{title}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: #C9C2BA">{note}</p></div>
<div style="display: flex; gap: 20px">{"".join(cells)}</div></section>'''
PEACH = tint(CORAL, .62)
rows = [
 row("01", "Seal", "The coral disc with the bhupura inside. The line gets heavier so it holds at small sizes, and the corners soften.", [
   c(seal, "Last round", "Where we were.", "BEFORE"),
   c(soft, "Heavier", "Same line, bolder and larger.", None, scale=1.32, sw=4.4, r=4.8, R=27),
   c(f_seal, "Softer", "Rounder corners, gentler gates.", "PICK"),
   c(f_seal, "Softest", "Almost a pillow.", None, softness=2, sw=4.6),
   c(f_seal, "Sunrise", "The disc warms from amber to coral.", None, gradient=True)]),
 row("02", "Coin", "The coral tile with a light disc. The black line goes; everything is coral and cream.", [
   c(seal, "Last round", "Where we were.", "BEFORE", ground=CORAL, disc=CREAM, line=INK, dot=CORAL),
   c(soft, "No black", "The line takes the tile’s colour.", None, ground=CORAL, disc=CREAM, line=CORAL, dot=CORAL, scale=1.32, sw=4.4, r=4.8, R=27),
   c(f_coin, "Softer", "Rounder corners, gentler gates.", "PICK"),
   c(soft, "Filled", "The bhupura as a solid shape.", None, ground=CORAL, disc=CREAM, line=CORAL, fill=CORAL, dot=CREAM, softness=1, scale=1.3, sw=2.5, r=5, R=27),
   c(f_coin, "Umber line", "A warm brown line instead.", None, line=UMB)]),
 row("03", "Mandala", "The gate outside, the coral circle inside. The line softens and warms from black to umber.", [
   c(mandala, "Last round", "Where we were.", "BEFORE"),
   c(f_mandala, "Softer, ink", "Rounder, still black.", None, line=INK),
   c(f_mandala, "Softer, umber", "Rounder and warmer.", "PICK"),
   c(f_mandala, "Softest", "Almost a pillow.", None, softness=2, sw=5.4, r=4.4),
   c(f_mandala, "Sunrise", "The circle warms from amber to coral.", None, gradient=True, line=INK)]),
 row("04", "Quieter still", "No outline at all, or no dark colour at all. The softest versions of each.", [
   c(soft, "Tonal seal", "A pale coral shape on the disc, coral dot.", None, line=PEACH, fill=PEACH, sw=2.5, scale=1.3, softness=1, R=27, r=4.8, dot=CORAL),
   c(soft, "Tonal coin", "The same, on the light disc.", None, ground=CORAL, disc=CREAM, line=PEACH, fill=PEACH, dot=CORAL, softness=1, scale=1.3, sw=2.5, r=5.4, R=27),
   c(soft, "All coral", "Coral gate, pale halo, coral dot.", None, disc=PEACH, line=CORAL, dot=CORAL, **{**MA, "r": 6}),
   c(soft, "Ink and glow", "Ink gate, the app’s dot and halo.", None, disc=PEACH, line=INK, dot=CORAL, **{**MA, "r": 6.4}),
   c(soft, "Coral tile", "Light gate and dot on colour.", None, ground=CORAL, disc=None, line=CREAM, dot=CREAM, softness=1, scale=1.9, sw=5.4, r=6)]),
]
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · SOFTER</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Back to what worked, pushed softer</h1>
<p style="margin: 12px 0 28px; max-width: 900px; font-size: 18px; line-height: 1.5; color: #D6CFC7">The crisp, squared walls were a step the wrong way. This starts again from Seal, Coin and Mandala and moves away from hard edges: rounder corners, gentler gates, heavier lines, less black, warmer colour.</p>
{"".join(rows)}
</div>'''
open(f"{out}/Softer.dc.html","w").write(doc("Back to what worked, pushed softer", main, 1400, 1180))

PICKS = [("Seal", "Coral disc, soft light bhupura. Bolder and rounder than last round, so it holds at small sizes.", f_seal, lambda z: seal(z), lambda g, cc: dict(ground=g, disc=cc, line=g, dot=g, **SE)),
         ("Coin", "Coral tile, cream disc, coral bhupura. Two colours only, no black. Loudest on a home screen.", f_coin, lambda z: seal(z, ground=CORAL, disc=CREAM, line=INK, dot=CORAL), lambda g, cc: dict(ground=g, disc=cc, line=g, dot=g, **SE)),
         ("Mandala", "Soft umber gate around a coral circle. Closest to the in-app mark, with the warmest line.", f_mandala, lambda z: mandala(z), lambda g, cc: dict(ground=g, disc=cc, line=cc, dot=g, **MA))]
def searched(fn):
    return f'''<div style="width: 300px; height: 300px; border-radius: 40px; background: linear-gradient(160deg, #555451, #3E3D3A); padding: 32px 0 0 34px; box-sizing: border-box">
<div style="font-size: 26px; font-weight: 800; color: #FFFFFF">Searched apps</div>
<div style="display: flex; flex-direction: column; align-items: center; gap: 10px; width: 120px; margin-top: 28px">{fn(118)}<span style="font-size: 22px; font-weight: 800; color: #93A9F0">Yantra</span></div></div>'''
def pick(name, note, fn, before, th):
    acc = "".join(fn(44, ACC_L[k]) for k in ACC_L)
    sizes = "".join(fn(z) for z in (64, 48, 36, 28, 20))
    themed = soft(56, **th("#DCE6F2", "#22384F")) + soft(56, **th("#2E3133", "#C4DBF2"))
    lab = lambda t: f'<div style="font-size: 11px; font-weight: 900; letter-spacing: .1em; color: #9C958E; text-transform: uppercase">{t}</div>'
    ba = f'<div style="display: flex; align-items: center; gap: 12px">{before(52)}<span style="font-size: 22px; color: #9C958E" aria-hidden="true">→</span>{fn(52)}</div>'
    return f'''<div style="width: 440px; display: flex; flex-direction: column; gap: 16px; background: #363432; border-radius: 28px; padding: 26px; box-sizing: border-box">
<div><div style="font-size: 26px; font-weight: 900; color: #F7F3EE">{name}</div><div style="font-size: 14px; line-height: 1.45; color: #D6CFC7; margin-top: 4px; min-height: 62px">{note}</div></div>
{searched(fn)}{lab("As in your launcher search")}
{ba}{lab("Last round, and now")}
<div style="display: flex; gap: 9px">{acc}</div>{lab("With each accent")}
<div style="display: flex; gap: 12px; align-items: flex-end">{sizes}</div>{lab("64 · 48 · 36 · 28 · 20 dp")}
<div style="display: flex; gap: 12px">{themed}</div>{lab("Android themed icons, light and dark")}
</div>'''
picks = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 56px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · SOFTER</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">The same three, softer</h1>
<p style="margin: 12px 0 30px; max-width: 900px; font-size: 17px; line-height: 1.5; color: #D6CFC7">Seal, Coin and Mandala from last round, each pushed the same way: rounder, bolder, warmer. Flat shapes throughout, so each ships as a plain vector, and the colour follows the accent the person picks.</p>
<div style="display: flex; gap: 22px">{"".join(pick(*p) for p in PICKS)}</div>
</div>'''
open(f"{out}/SofterPicks.dc.html","w").write(doc("Softer: the same three", picks, 1500, 1200))

def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(fn(58), n) for n, _, fn, _, _ in PICKS]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:8] + ours + gen[8:12])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/SofterHomeLight.dc.html","w").write(doc("Softer picks on a light home screen", home(False), 390, 844))
open(f"{out}/SofterHomeDark.dc.html","w").write(doc("Softer picks on a dark home screen", home(True), 390, 844))
