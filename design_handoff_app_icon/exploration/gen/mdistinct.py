import sys; sys.path.insert(0, sys.argv[1])
from soft import *
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
out = sys.argv[2]
MA = dict(R=13.5, softness=1, scale=1.95, sw=5.2, r=4.2, order="gate-disc")
WHITE="#F5F6F8"; BLACK="#15171C"; PURE="#FFFFFF"
RANI="#DE1F84"; TURMERIC="#F6B100"; PEACOCK="#008E9B"; COBALT="#2456E6"; VIOLET="#6A3DE8"; EMERALD="#0E9F6E"; MINT="#3EDDA6"; LIME="#B4E23A"; INDIGO="#24206E"; SKY="#38B6FF"
def m(z, gate=BLACK, circle=COBALT, tile_=WHITE, dot=None, **k):
    return soft(z, **{**dict(ground=tile_, line=gate, disc=circle, dot=dot or tile_), **MA, **k})
def deep(c, t=.6): return mix(c, "#0B0D12", t)
def pale(c, t=.66): return mix(c, "#FFFFFF", t)
def cell(sp, name, note):
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{m(108, **sp)}{m(36, **sp)}</div>
<div><div style="font-size: 14.5px; font-weight: 800; color: #F1F3F6">{name}</div><div style="font-size: 12.5px; line-height: 1.4; color: #A7ADB8; margin-top: 3px">{note}</div></div></div>'''
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 30px; padding: 24px 0; border-top: 1px solid #3A3E47">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #9DB2FF; letter-spacing: .1em">{num}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: #F5F6F8">{title}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: #BFC4CE">{note}</p></div>
<div style="display: flex; gap: 20px">{"".join(cells)}</div></section>'''
HUES = [("Rani pink", RANI), ("Turmeric", TURMERIC), ("Peacock", PEACOCK), ("Cobalt", COBALT), ("Violet", VIOLET)]
ROWS = [
 ("01", "One vivid colour", "Cool white tile, true-black gate, one saturated circle. The simplest version; any of these could be the default.", [
   (dict(circle=c), n, "") for n, c in HUES]),
 ("02", "Two-colour pairs", "Gate and circle both carry colour. Each pair is two hues far apart on the wheel.", [
   (dict(gate=INDIGO, circle=TURMERIC), "Indigo + turmeric", "Deep blue-violet and yellow."), (dict(gate=PEACOCK, circle=RANI), "Peacock + rani", "Teal and pink."),
   (dict(gate=VIOLET, circle=MINT), "Violet + mint", "Bright and modern."), (dict(gate=COBALT, circle=RANI), "Cobalt + rani", "Blue and pink."),
   (dict(gate=EMERALD, circle=TURMERIC), "Emerald + turmeric", "Green and yellow.")]),
 ("03", "Tone on tone", "The gate is a deep shade of the circle’s colour. One hue per icon.", [
   (dict(gate=deep(c), circle=c), n, "") for n, c in [("Rani pink", RANI), ("Peacock", PEACOCK), ("Cobalt", COBALT), ("Violet", VIOLET), ("Emerald", EMERALD)]]),
 ("04", "No dark colour", "Gate in the hue itself, a pale halo, and a solid dot.", [
   (dict(gate=c, circle=pale(c), dot=c, r=6), n, "") for n, c in [("Rani pink", RANI), ("Peacock", PEACOCK), ("Cobalt", COBALT), ("Violet", VIOLET), ("Emerald", EMERALD)]]),
 ("05", "Coloured tiles", "The tile takes the colour, the gate turns white. Loudest on a home screen.", [
   (dict(tile_=INDIGO, gate=PURE, circle=TURMERIC, dot=INDIGO), "Indigo", "Turmeric circle."), (dict(tile_=RANI, gate=PURE, circle=PURE, dot=RANI), "Rani pink", "All white on pink."),
   (dict(tile_=PEACOCK, gate=PURE, circle=TURMERIC, dot=PEACOCK), "Peacock", "Turmeric circle."), (dict(tile_=VIOLET, gate=PURE, circle=MINT, dot=VIOLET), "Violet", "Mint circle."),
   (dict(tile_=COBALT, gate=PURE, circle=PURE, dot=COBALT), "Cobalt", "All white on blue.")]),
 ("06", "Black tiles", "A black tile with a white gate and one bright circle.", [
   (dict(tile_=BLACK, gate=PURE, circle=c, dot=BLACK), n, "") for n, c in [("Rani pink", RANI), ("Turmeric", TURMERIC), ("Mint", MINT), ("Sky", SKY), ("Lime", LIME)]]),
]
rows = "".join(row(n, t, note, [cell(sp, nm, nt) for sp, nm, nt in cs]) for n, t, note, cs in ROWS)
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #1F2228; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #9DB2FF">YANTRA · APP ICON · MANDALA</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: #F5F6F8; letter-spacing: -0.02em">Mandala in distinct colours</h1>
<p style="margin: 12px 0 28px; max-width: 900px; font-size: 18px; line-height: 1.5; color: #CDD1D9">No coral, cream or warm brown. Cool white and true black for the neutrals, and saturated hues that sit far apart: rani pink, turmeric, peacock, cobalt, violet, emerald. The shape is unchanged.</p>
{rows}
</div>'''
open(f"{out}/MandalaDistinct.dc.html","w").write(doc("Mandala in distinct colours", main, 1400, 1470))

HOME = [(dict(circle=COBALT), "Cobalt"), (dict(circle=RANI), "Rani pink"), (dict(gate=INDIGO, circle=TURMERIC), "Indigo pair"), (dict(gate=PEACOCK, circle=RANI), "Peacock pair"),
        (dict(gate=VIOLET, circle=pale(VIOLET), dot=VIOLET, r=6), "Violet, light"), (dict(tile_=INDIGO, gate=PURE, circle=TURMERIC, dot=INDIGO), "Indigo tile"),
        (dict(tile_=RANI, gate=PURE, circle=PURE, dot=RANI), "Rani tile"), (dict(tile_=BLACK, gate=PURE, circle=MINT, dot=BLACK), "Black + mint")]
def home(dark):
    wall = "#22252B" if dark else "#DFE3EA"; band = "#30343C" if dark else "#CDD3DC"; lc = "#F1F3F6" if dark else "#1E2127"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 88px">{ic}' + (f'<span style="font-size: 11.5px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(m(58, **sp), n) for sp, n in HOME]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:4] + ours + gen[4:8])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/MandalaDistinctHomeLight.dc.html","w").write(doc("Distinct colours on a light home screen", home(False), 390, 844))
open(f"{out}/MandalaDistinctHomeDark.dc.html","w").write(doc("Distinct colours on a dark home screen", home(True), 390, 844))
