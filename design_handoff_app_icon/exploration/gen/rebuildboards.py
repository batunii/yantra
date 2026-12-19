import sys; sys.path.insert(0, sys.argv[1])
from rebuild import *
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
out = sys.argv[2]
NAVY = "#26345E"
def cell(ic_big, ic_small, name, note, tag=None):
    t = f'<span style="font-size: 10.5px; font-weight: 900; letter-spacing: .08em; color: #FFFFFF; background: {"#B54A24" if tag == "PICK" else "#6B6560"}; border-radius: 6px; padding: 2px 7px">{tag}</span>' if tag else ''
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{ic_big}{ic_small}</div>
<div><div style="display: flex; align-items: center; gap: 8px"><span style="font-size: 14.5px; font-weight: 800; color: #F2EEE9">{name}</span>{t}</div><div style="font-size: 12.5px; line-height: 1.4; color: #B3ACA5; margin-top: 3px">{note}</div></div></div>'''
def c(fn, name, note, tag=None, **k): return cell(fn(108, **k), fn(36, **k), name, note, tag)
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 30px; padding: 24px 0; border-top: 1px solid #4A4642">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #F0A07E; letter-spacing: .1em">{num}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: #F7F3EE">{title}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: #C9C2BA">{note}</p></div>
<div style="display: flex; gap: 20px">{"".join(cells)}</div></section>'''
def finding(n, t, body):
    return f'<div style="flex: 1; background: #363432; border-radius: 18px; padding: 18px 20px"><div style="font-size: 12px; font-weight: 900; color: #F0A07E; letter-spacing: .1em">{n}</div><div style="font-size: 17px; font-weight: 900; color: #F7F3EE; margin-top: 4px">{t}</div><div style="font-size: 13.5px; line-height: 1.45; color: #C9C2BA; margin-top: 6px">{body}</div></div>'
findings = "".join([
 finding("01", "It was an outline", "Apple: base an icon on “filled, overlapping shapes” and avoid thin lines. Every round so far was a line around empty paper."),
 finding("02", "A box in a box", "A square frame inside a square tile repeats the container. TickTick puts a circle in the square; Tweek, a creature."),
 finding("03", "Almost no colour", "The coral dot was about 4% of the icon. TickTick and Todoist give most of the tile to colour."),
 finding("04", "Static, four-way symmetric", "A filled, four-gated square reads as a gear or a settings icon. It needs a second shape to play against."),
])
A = ACC_L
rows = [
 row("00", "What didn’t work", "Tried first, kept here so the reasons are visible.", [
   c(simple, "Solid bhupura", "Reads as a gear or a flower.", "NO"),
   c(rise, "Overlapping dot", "The overlap goes muddy; a blob.", "NO", body=NAVY, ov=mix(CORAL, "#FFFFFF", .35)),
   c(horizon, "Horizon", "Sun over a gate, but reads as a pawn or a landscape.", "NO"),
   c(act, "Struck out", "A strike across a solid shape: a disabled setting.", "NO", r=6),
   c(simple, "One gate", "Less gear-like, but becomes a jar.", "NO", gates="t")]),
 row("01", "Seal", "The bhupura sits inside a coloured circle, like a stamp. A circle in the square tile, and most of it is colour.", [
   c(seal, "Seal", "Coral disc, light bhupura, light dot.", "PICK"),
   c(seal, "Large seal", "Bigger disc and heavier line.", None, R=27, scale=1.25, sw=4.4, r=5),
   c(seal, "Ink seal", "Dark disc, coral dot. Calmer.", None, disc=INK, line=CREAM, dot=CORAL),
   c(seal, "Coin", "The tile turns coral; the disc is light.", "PICK", ground=CORAL, disc=CREAM, line=INK, dot=CORAL),
   c(seal, "Stamped", "A faint inner ring, like a rubber stamp.", None, R=27, scale=1.15, sw=4.2, r=5, ring=True)]),
 row("02", "Mandala", "The traditional order of a yantra: the square gate outside, a circle inside, the bindu at the centre. The circle carries the colour.", [
   c(mandala, "Mandala", "Ink gate, coral circle, light bindu.", "PICK"),
   c(mandala, "Larger circle", "More colour, less paper.", None, R=15, r=4.5),
   c(mandala, "Dark bindu", "The centre in ink.", None, dot=INK),
   c(mandala, "Umber gate", "Warmer line.", None, line="#4A3226"),
   c(mandala, "Navy tile", "Coloured tile, light gate.", None, ground=NAVY, line=CREAM)]),
 row("03", "With your accent", "Because the colour is now a large shape, changing the accent changes the whole icon.", [
   cell(seal(108, disc=A["jade"]), seal(36, disc=A["indigo"]), "Seal", "Jade, with indigo beside it."),
   cell(seal(108, ground=A["azure"], disc=CREAM, line=INK, dot=A["azure"]), seal(36, ground=A["orchid"], disc=CREAM, line=INK, dot=A["orchid"]), "Coin", "Azure, with orchid beside it."),
   cell(mandala(108, disc=A["indigo"]), mandala(36, disc=A["jade"]), "Mandala", "Indigo, with jade beside it."),
   cell(seal(108, disc=A["orchid"]), seal(36, disc=A["azure"]), "Seal", "Orchid, with azure beside it."),
   cell(mandala(108, disc=A["azure"]), mandala(36, disc=A["orchid"]), "Mandala", "Azure, with orchid beside it.")]),
]
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · REBUILT</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Same pieces, new figure</h1>
<p style="margin: 12px 0 22px; max-width: 900px; font-size: 18px; line-height: 1.5; color: #D6CFC7">Every earlier round changed how the mark was drawn and kept the figure. The research says the figure was the problem. Here the app icon is rebuilt from the same pieces: bhupura, circle, bindu. The mark inside the app stays as it is.</p>
<div style="display: flex; gap: 16px; margin-bottom: 26px">{findings}</div>
{"".join(rows)}
</div>'''
open(f"{out}/Rebuilt.dc.html","w").write(doc("Same pieces, new figure", main, 1400, 1355))

PICKS = [("Seal", "A coral disc with the bhupura inside, on a light tile. Closest to TickTick: a circle in the square, mostly colour.", seal, {},
          lambda g, cc: dict(ground=g, disc=cc, line=g, dot=g), lambda a: dict(disc=a)),
         ("Coin", "The whole tile is coral, with a light disc and an ink bhupura. Loudest on a home screen, like Todoist’s red.", seal, dict(ground=CORAL, disc=CREAM, line=INK, dot=CORAL),
          lambda g, cc: dict(ground=g, disc=cc, line=g, dot=g), lambda a: dict(ground=a, dot=a)),
         ("Mandala", "Ink gate, coral circle, light bindu. The traditional yantra order, and the closest to the in-app mark.", mandala, {},
          lambda g, cc: dict(ground=g, line=cc, disc=cc, dot=g), lambda a: dict(disc=a))]
def searched(fn, sp):
    return f'''<div style="width: 300px; height: 300px; border-radius: 40px; background: linear-gradient(160deg, #555451, #3E3D3A); padding: 32px 0 0 34px; box-sizing: border-box">
<div style="font-size: 26px; font-weight: 800; color: #FFFFFF">Searched apps</div>
<div style="display: flex; flex-direction: column; align-items: center; gap: 10px; width: 120px; margin-top: 28px">{fn(118, **sp)}<span style="font-size: 22px; font-weight: 800; color: #93A9F0">Yantra</span></div></div>'''
def pick(name, note, fn, sp, th, ac):
    acc = "".join(fn(44, **{**sp, **ac(ACC_L[k])}) for k in ACC_L)
    sizes = "".join(fn(z, **sp) for z in (64, 48, 36, 28, 20))
    themed = fn(56, **th("#DCE6F2", "#22384F")) + fn(56, **th("#2E3133", "#C4DBF2"))
    lab = lambda t: f'<div style="font-size: 11px; font-weight: 900; letter-spacing: .1em; color: #9C958E; text-transform: uppercase">{t}</div>'
    return f'''<div style="width: 440px; display: flex; flex-direction: column; gap: 16px; background: #363432; border-radius: 28px; padding: 26px; box-sizing: border-box">
<div><div style="font-size: 26px; font-weight: 900; color: #F7F3EE">{name}</div><div style="font-size: 14px; line-height: 1.45; color: #D6CFC7; margin-top: 4px; min-height: 62px">{note}</div></div>
{searched(fn, sp)}{lab("As in your launcher search")}
<div style="display: flex; gap: 9px">{acc}</div>{lab("With each accent")}
<div style="display: flex; gap: 12px; align-items: flex-end">{sizes}</div>{lab("64 · 48 · 36 · 28 · 20 dp")}
<div style="display: flex; gap: 12px">{themed}</div>{lab("Android themed icons, light and dark")}
</div>'''
picks = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 56px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · REBUILT</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Three to choose from</h1>
<p style="margin: 12px 0 30px; max-width: 900px; font-size: 17px; line-height: 1.5; color: #D6CFC7">Each is two or three flat shapes, so each ships as a plain vector. The colour shape follows the accent the person picks, so the icon changes colour with the app.</p>
<div style="display: flex; gap: 22px">{"".join(pick(*p) for p in PICKS)}</div>
</div>'''
open(f"{out}/RebuiltPicks.dc.html","w").write(doc("Rebuilt: three to choose from", picks, 1500, 1100))

def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(fn(58, **sp), n) for n, _, fn, sp, _, _ in PICKS]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:8] + ours + gen[8:12])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/RebuiltHomeLight.dc.html","w").write(doc("Rebuilt picks on a light home screen", home(False), 390, 844))
open(f"{out}/RebuiltHomeDark.dc.html","w").write(doc("Rebuilt picks on a dark home screen", home(True), 390, 844))
