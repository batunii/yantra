import sys; sys.path.insert(0, sys.argv[1])
from crisp import *
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
out = sys.argv[2]
NAVY = "#27367A"; UMB = "#4A3226"; NIGHT = "#211C19"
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
SOFT = dict(gw=13, gd=4.2, rj=2.6, CR=8.5, h=17, sw=5.6, R=11.5)
rows = [
 row("01", "The push", "Left to right: last round’s Mandala, then each step. Squarer walls and crisp gates are what stop it reading as a gear.", [
   c(mandala, "Last round", "Rounded line. A little cog-like."),
   c(crisp, "Crisp gates", "Square gates with only the edge taken off.", None, centre="solid", dot=CREAM, zoom=1, ro=.2),
   c(crisp, "Bigger, balanced", "Fills more of the tile; wall and centre weigh the same.", None, centre="solid", dot=CREAM),
   c(crisp, "Own dot", "The app’s coral dot in its soft glow.", "PICK"),
   c(crisp, "Sharper still", "Fully square corners. Harder, more technical.", None, ro=0)]),
 row("02", "Tried and dropped", "Other pushes that made it worse.", [
   c(icon2, "Rounded gates", "A settings cog.", "NO", **SOFT),
   c(icon2, "Tilted", "A turning cog.", "NO", **SOFT, tilt=-9),
   c(icon2, "Orbit ring", "Too busy; a camera lens.", "NO", kind="orbit", dot=CORAL, R=9.5, sw=5, osw=4.5),
   c(icon3, "T-shaped gates", "Traditional, but fiddly, like pixel art.", "NO", gates="t", sw=4.2, R=8.5, r=3),
   c(icon2, "Sun behind", "Fills in and becomes a solid gear.", "NO", kind="sun", R=21, dot=INK)]),
 row("03", "The centre", "What sits inside the walls.", [
   c(crisp, "Glow", "Coral dot, soft halo.", "PICK"),
   c(crisp, "Big dot", "More coral, thinner halo.", None, R=12.5, r=7.8),
   c(crisp, "Mandala", "Coral circle, light bindu.", "PICK", centre="solid", dot=CREAM),
   c(crisp, "Sunrise", "The circle warms from coral to amber.", None, centre="solid", dot=CREAM, gradient=True, R=11.5),
   c(crisp, "Dark bindu", "Ink centre. Reads like an eye.", None, centre="solid", dot=INK)]),
 row("04", "Walls and tile", "The wall colour, and what happens when the tile takes the colour.", [
   c(crisp, "Umber walls", "Warmer than ink.", None, line=UMB),
   c(crisp, "Navy walls", "Blue against coral, as TickTick pairs blue and yellow.", None, line=NAVY),
   c(f_tile, "Coral tile", "Light walls on colour. Loudest.", "PICK"),
   c(crisp, "Night", "Dark tile, light walls, glowing dot.", None, ground=NIGHT, line=CREAM, acc=ACC_D["coral"], halo="#5A3223"),
   c(crisp, "Seal", "Last round’s Seal with the crisp gate.", None, zoom=.78, seal=CORAL, line=CREAM, acc=CREAM, centre="solid", dot=CORAL, sw=5.4)]),
]
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · THE PUSH</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Crisp walls, warm centre</h1>
<p style="margin: 12px 0 28px; max-width: 900px; font-size: 18px; line-height: 1.5; color: #D6CFC7">Last round’s Mandala, pushed. The risk was that it read as a gear, so the walls are now square and the gates crisp, like the plan of a walled yantra. It fills more of the tile, and the centre can be the app’s own coral dot in its glow.</p>
{"".join(rows)}
</div>'''
open(f"{out}/Crisp.dc.html","w").write(doc("Crisp walls, warm centre", main, 1400, 1235))

def th_glow(g, cc): return dict(ground=g, line=cc, acc=cc, halo=mix(cc, g, .72))
def th_solid(g, cc): return dict(ground=g, line=cc, acc=cc, centre="solid", dot=g)
PICKS = [("Glow", "Ink walls, and the app’s own coral dot in its glow. The in-app mark, made bold. Softest and friendliest.", f_glow, th_glow),
         ("Mandala", "Ink walls, a solid coral circle, a light bindu. More colour and more contrast.", f_mandala, th_solid),
         ("Coral tile", "The whole tile takes the colour, with light walls. Loudest on a home screen, like Todoist’s red.", f_tile, th_solid)]
def searched(fn):
    return f'''<div style="width: 300px; height: 300px; border-radius: 40px; background: linear-gradient(160deg, #555451, #3E3D3A); padding: 32px 0 0 34px; box-sizing: border-box">
<div style="font-size: 26px; font-weight: 800; color: #FFFFFF">Searched apps</div>
<div style="display: flex; flex-direction: column; align-items: center; gap: 10px; width: 120px; margin-top: 28px">{fn(118)}<span style="font-size: 22px; font-weight: 800; color: #93A9F0">Yantra</span></div></div>'''
def pick(name, note, fn, th):
    acc = "".join(fn(44, ACC_L[k]) for k in ACC_L)
    sizes = "".join(fn(z) for z in (64, 48, 36, 28, 20))
    themed = crisp(56, **th("#DCE6F2", "#22384F")) + crisp(56, **th("#2E3133", "#C4DBF2"))
    lab = lambda t: f'<div style="font-size: 11px; font-weight: 900; letter-spacing: .1em; color: #9C958E; text-transform: uppercase">{t}</div>'
    return f'''<div style="width: 440px; display: flex; flex-direction: column; gap: 16px; background: #363432; border-radius: 28px; padding: 26px; box-sizing: border-box">
<div><div style="font-size: 26px; font-weight: 900; color: #F7F3EE">{name}</div><div style="font-size: 14px; line-height: 1.45; color: #D6CFC7; margin-top: 4px; min-height: 62px">{note}</div></div>
{searched(fn)}{lab("As in your launcher search")}
<div style="display: flex; gap: 9px">{acc}</div>{lab("With each accent")}
<div style="display: flex; gap: 12px; align-items: flex-end">{sizes}</div>{lab("64 · 48 · 36 · 28 · 20 dp")}
<div style="display: flex; gap: 12px">{themed}</div>{lab("Android themed icons, light and dark")}
</div>'''
picks = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 56px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · THE PUSH</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Three to choose from</h1>
<p style="margin: 12px 0 30px; max-width: 900px; font-size: 17px; line-height: 1.5; color: #D6CFC7">Same walls in all three; the centre and the tile differ. Each is three flat shapes, so each ships as a plain vector, and the colour follows the accent the person picks.</p>
<div style="display: flex; gap: 22px">{"".join(pick(*p) for p in PICKS)}</div>
</div>'''
open(f"{out}/CrispPicks.dc.html","w").write(doc("The push: three to choose from", picks, 1500, 1100))

def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(fn(58), n) for n, _, fn, _ in PICKS]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:8] + ours + gen[8:12])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/CrispHomeLight.dc.html","w").write(doc("The push on a light home screen", home(False), 390, 844))
open(f"{out}/CrispHomeDark.dc.html","w").write(doc("The push on a dark home screen", home(True), 390, 844))
