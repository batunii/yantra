import sys; sys.path.insert(0, sys.argv[1])
from soft import gate
from rebuild import tile, mix, uid
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
out = sys.argv[2]
BLACK="#15171C"; PURE="#FFFFFF"
RANI="#DE1F84"; TURMERIC="#F6B100"; PEACOCK="#008E9B"; COBALT="#2456E6"; VIOLET="#6A3DE8"; EMERALD="#0E9F6E"; MINT="#3EDDA6"; LIME="#B4E23A"; INDIGO="#24206E"; SKY="#38B6FF"; LILAC="#9C86FF"; PINK="#FF5CA8"
def t(z, tile_=COBALT, gate_=PURE, circle=PURE, dot=None, grad=False, R=13.5, r=4.2, **k):
    defs = ""; g = tile_
    if grad:
        i = uid("tg"); top = mix(tile_, "#FFFFFF", .2 if tile_ != BLACK else .14); bot = mix(tile_, "#000000", .16 if tile_ != BLACK else .35)
        defs = f'<linearGradient id="{i}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{top}"/><stop offset="1" stop-color="{bot}"/></linearGradient>'; g = f"url(#{i})"
    b = gate(gate_, 1.95, 5.2, 1) + f'<circle cx="36" cy="36" r="{R}" fill="{circle}"/><circle cx="36" cy="36" r="{r}" fill="{dot or tile_}"/>'
    return tile(z, g, b, defs, **k)
def cell(sp, name, note=""):
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{t(108, **sp)}{t(36, **sp)}</div>
<div><div style="font-size: 14.5px; font-weight: 800; color: #F1F3F6">{name}</div><div style="font-size: 12.5px; line-height: 1.4; color: #A7ADB8; margin-top: 3px">{note}</div></div></div>'''
def pair(day, night, name, note=""):
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{t(74, **day)}{t(74, **night)}</div>
<div><div style="font-size: 14.5px; font-weight: 800; color: #F1F3F6">{name}</div><div style="font-size: 12.5px; line-height: 1.4; color: #A7ADB8; margin-top: 3px">{note}</div></div></div>'''
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 30px; padding: 24px 0; border-top: 1px solid #3A3E47">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #9DB2FF; letter-spacing: .1em">{num}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: #F5F6F8">{title}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: #BFC4CE">{note}</p></div>
<div style="display: flex; gap: 20px">{"".join(cells)}</div></section>'''
D = lambda **k: k
ALLWHITE = [("Rani pink", RANI), ("Cobalt", COBALT), ("Violet", VIOLET), ("Peacock", PEACOCK), ("Emerald", EMERALD)]
TWO = [("Indigo + turmeric", D(tile_=INDIGO, circle=TURMERIC)), ("Violet + mint", D(tile_=VIOLET, circle=MINT)), ("Peacock + turmeric", D(tile_=PEACOCK, circle=TURMERIC)),
       ("Rani + turmeric", D(tile_=RANI, circle=TURMERIC)), ("Cobalt + mint", D(tile_=COBALT, circle=MINT))]
BL = [("Rani pink", PINK), ("Turmeric", TURMERIC), ("Mint", MINT), ("Sky", SKY), ("Lime", LIME)]
rows = [
 row("01", "Coloured tile, all white", "One colour and white. The dot shows the tile through the circle.", [cell(D(tile_=c), n) for n, c in ALLWHITE]),
 row("02", "Coloured tile, bright circle", "A second colour in the circle.", [cell(sp, n) for n, sp in TWO]),
 row("03", "Black tile, white gate", "As you liked it: white gate, one bright circle.", [cell(D(tile_=BLACK, circle=c), n) for n, c in BL]),
 row("04", "Black tile, coloured gate", "The other way round: the gate carries the colour, the circle is white.", [cell(D(tile_=BLACK, gate_=c), n) for n, c in BL]),
 row("05", "Black tile, two colours", "Gate and circle in different hues.", [
   cell(D(tile_=BLACK, gate_=LILAC, circle=MINT), "Lilac + mint"), cell(D(tile_=BLACK, gate_=SKY, circle=PINK), "Sky + pink"), cell(D(tile_=BLACK, gate_=TURMERIC, circle=PINK), "Turmeric + pink"),
   cell(D(tile_=BLACK, gate_=MINT, circle=TURMERIC), "Mint + turmeric"), cell(D(tile_=BLACK, gate_=LIME, circle=SKY), "Lime + sky")]),
 row("06", "With a soft gradient", "The tile lightens slightly towards the top. Still flat shapes on it; just a little depth.", [
   cell(D(tile_=RANI, grad=True), "Rani pink"), cell(D(tile_=INDIGO, circle=TURMERIC, grad=True), "Indigo + turmeric"), cell(D(tile_=VIOLET, circle=MINT, grad=True), "Violet + mint"),
   cell(D(tile_=COBALT, grad=True), "Cobalt"), cell(D(tile_=BLACK, circle=MINT, grad=True), "Black + mint")]),
 row("07", "Day and night pairs", "A coloured tile and a black tile that belong together: the black one keeps the same bright colour in its circle.", [
   pair(D(tile_=RANI), D(tile_=BLACK, circle=PINK), "Rani pink"), pair(D(tile_=INDIGO, circle=TURMERIC), D(tile_=BLACK, circle=TURMERIC), "Indigo + turmeric"),
   pair(D(tile_=VIOLET, circle=MINT), D(tile_=BLACK, circle=MINT), "Violet + mint"), pair(D(tile_=COBALT), D(tile_=BLACK, circle=SKY), "Cobalt"),
   pair(D(tile_=EMERALD), D(tile_=BLACK, circle=LIME), "Emerald")]),
]
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #1F2228; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #9DB2FF">YANTRA · APP ICON · MANDALA</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: #F5F6F8; letter-spacing: -0.02em">Coloured tiles and black tiles</h1>
<p style="margin: 12px 0 28px; max-width: 900px; font-size: 18px; line-height: 1.5; color: #CDD1D9">The two rows you picked, taken further. Same soft Mandala throughout; the tile carries the colour or goes black, and the gate turns white.</p>
{"".join(rows)}
</div>'''
open(f"{out}/Tiles.dc.html","w").write(doc("Coloured tiles and black tiles", main, 1400, 1582))

PICKS = [("Rani pink", D(tile_=RANI)), ("Indigo + turmeric", D(tile_=INDIGO, circle=TURMERIC)), ("Violet + mint", D(tile_=VIOLET, circle=MINT)),
         ("Black + pink", D(tile_=BLACK, circle=PINK)), ("Black + turmeric", D(tile_=BLACK, circle=TURMERIC)), ("Black + mint", D(tile_=BLACK, circle=MINT))]
def searched(name, sp):
    sizes = "".join(t(z, **sp) for z in (48, 36, 28, 20))
    return f'''<div style="display: flex; flex-direction: column; gap: 14px"><div style="width: 300px; height: 300px; border-radius: 40px; background: linear-gradient(160deg, #555451, #3E3D3A); padding: 32px 0 0 34px; box-sizing: border-box">
<div style="font-size: 26px; font-weight: 800; color: #FFFFFF">Searched apps</div>
<div style="display: flex; flex-direction: column; align-items: center; gap: 10px; width: 120px; margin-top: 28px">{t(118, **sp)}<span style="font-size: 22px; font-weight: 800; color: #93A9F0">Yantra</span></div></div>
<div style="display: flex; align-items: flex-end; gap: 12px">{sizes}<span style="font-size: 14px; font-weight: 800; color: #F1F3F6; margin-left: 6px">{name}</span></div></div>'''
launch = f'''<div style="width: 1100px; box-sizing: border-box; padding: 56px 64px; background: #1F2228; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #9DB2FF">YANTRA · APP ICON · MANDALA</div>
<h1 style="margin: 8px 0 6px; font-size: 44px; line-height: 1.05; font-weight: 900; color: #F5F6F8; letter-spacing: -0.02em">In your launcher</h1>
<p style="margin: 0 0 28px; max-width: 760px; font-size: 16.5px; line-height: 1.5; color: #CDD1D9">Six from the study at the size of your screenshots, with 48, 36, 28 and 20 dp below each.</p>
<div style="display: grid; grid-template-columns: repeat(3, 300px); gap: 36px 36px">{"".join(searched(n, sp) for n, sp in PICKS)}</div>
</div>'''
open(f"{out}/TilesLauncher.dc.html","w").write(doc("Tiles in your launcher", launch, 1100, 1005))

HOME = [("Rani", D(tile_=RANI)), ("Indigo", D(tile_=INDIGO, circle=TURMERIC)), ("Violet", D(tile_=VIOLET, circle=MINT)), ("Cobalt", D(tile_=COBALT)),
        ("Black, pink", D(tile_=BLACK, circle=PINK)), ("Black, turmeric", D(tile_=BLACK, circle=TURMERIC)), ("Black, mint", D(tile_=BLACK, circle=MINT)), ("Black, sky", D(tile_=BLACK, circle=SKY))]
def home(dark):
    wall = "#22252B" if dark else "#DFE3EA"; band = "#30343C" if dark else "#CDD3DC"; lc = "#F1F3F6" if dark else "#1E2127"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 88px">{ic}' + (f'<span style="font-size: 11.5px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(t(58, **sp), n) for n, sp in HOME]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:4] + ours + gen[4:8])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/TilesHomeLight.dc.html","w").write(doc("Tiles on a light home screen", home(False), 390, 844))
open(f"{out}/TilesHomeDark.dc.html","w").write(doc("Tiles on a dark home screen", home(True), 390, 844))
