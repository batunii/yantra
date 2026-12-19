import sys; sys.path.insert(0, sys.argv[1])
from soft import *
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
out = sys.argv[2]
MA = dict(R=13.5, softness=1, scale=1.95, sw=5.2, r=4.2, order="gate-disc")
UMB="#4A3226"; NAVY="#27367A"; FOREST="#1F4D3A"; PLUM="#4A2545"; TEAL="#0E5C63"; NIGHT="#211C19"
def m(z, gate=UMB, circle=CORAL, tile_=WARM, dot=None, **k):
    return soft(z, **{**dict(ground=tile_, line=gate, disc=circle, dot=dot or tile_), **MA, **k})
def deep(c, t=.58): return mix(c, "#1E1A17", t)
def cell(sp, name, note):
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{m(108, **sp)}{m(36, **sp)}</div>
<div><div style="font-size: 14.5px; font-weight: 800; color: #F2EEE9">{name}</div><div style="font-size: 12.5px; line-height: 1.4; color: #B3ACA5; margin-top: 3px">{note}</div></div></div>'''
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 30px; padding: 24px 0; border-top: 1px solid #4A4642">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #F0A07E; letter-spacing: .1em">{num}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: #F7F3EE">{title}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: #C9C2BA">{note}</p></div>
<div style="display: flex; gap: 20px">{"".join(cells)}</div></section>'''
A = ACC_L
ROWS = [
 ("01", "The five accents", "The app’s own accent colours in the circle, with the umber gate. This is what each person would see after picking an accent.", [
   (dict(circle=A["coral"]), "Coral", "The default."), (dict(circle=A["jade"]), "Jade", ""), (dict(circle=A["azure"]), "Azure", ""), (dict(circle=A["indigo"]), "Indigo", ""), (dict(circle=A["orchid"]), "Orchid", "")]),
 ("02", "Gate colour", "The coral circle stays; the gate changes.", [
   (dict(gate=UMB), "Umber", "Last round’s pick."), (dict(gate=INK), "Ink", "Strongest contrast."), (dict(gate=NAVY), "Navy", "Cool against warm."),
   (dict(gate=FOREST), "Forest", "Earthy."), (dict(gate=PLUM), "Plum", "Rich, slightly formal.")]),
 ("03", "Two-colour pairs", "Gate and circle chosen together, the way TickTick pairs blue with yellow.", [
   (dict(gate=NAVY, circle="#F0A21E"), "Navy + amber", "Closest to TickTick’s pairing."), (dict(gate=TEAL, circle=CORAL), "Teal + coral", "Fresh, complementary."),
   (dict(gate="#3B4CC0", circle="#F5B82E"), "Indigo + sun", "Brightest."), (dict(gate=PLUM, circle="#E8718D"), "Plum + rose", "Soft and warm."),
   (dict(gate=FOREST, circle="#E0A526"), "Forest + mustard", "Earthy.")]),
 ("04", "Tone on tone", "The gate is a deep shade of the circle’s own colour. One hue per icon, so it follows any accent.", [
   (dict(gate=deep(A["coral"]), circle=A["coral"]), "Coral", ""), (dict(gate=deep(A["jade"]), circle=A["jade"]), "Jade", ""), (dict(gate=deep(A["azure"]), circle=A["azure"]), "Azure", ""),
   (dict(gate=deep(A["indigo"]), circle=A["indigo"]), "Indigo", ""), (dict(gate=deep(A["orchid"]), circle=A["orchid"]), "Orchid", "")]),
 ("05", "Light gate, same hue", "The gate in the circle’s colour and the centre a pale halo with a solid dot. No dark colour at all.", [
   (dict(gate=A[k], circle=tint(A[k], .62), dot=A[k], r=6), k.capitalize(), "") for k in A]),
 ("06", "Coloured tiles", "The tile takes a colour and the gate turns light.", [
   (dict(tile_=CORAL, gate=CREAM, circle=CREAM, dot=CORAL), "Coral", "Loudest."), (dict(tile_=NAVY, gate=CREAM, circle=CORAL, dot=CREAM), "Navy", "Coral circle on blue."),
   (dict(tile_=NIGHT, gate=CREAM, circle=ACC_D["coral"], dot=NIGHT), "Night", "For dark themes."), (dict(tile_=FOREST, gate=CREAM, circle="#F0A21E", dot=CREAM), "Forest", "Amber circle on green."),
   (dict(tile_="#F8DCCF", gate=deep(CORAL, .35), circle=CORAL, dot=CREAM), "Peach", "Soft coral on pale coral.")]),
]
rows = "".join(row(n, t, note, [cell(sp, nm, nt) for sp, nm, nt in cs]) for n, t, note, cs in ROWS)
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · MANDALA</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Mandala in colour</h1>
<p style="margin: 12px 0 28px; max-width: 900px; font-size: 18px; line-height: 1.5; color: #D6CFC7">The soft Mandala from last round, unchanged in shape. Only the three colours move: the gate, the circle and the tile.</p>
{rows}
</div>'''
open(f"{out}/MandalaColours.dc.html","w").write(doc("Mandala in colour", main, 1400, 1505))

HOME = [(dict(), "Coral"), (dict(gate=NAVY, circle="#F0A21E"), "Navy + amber"), (dict(gate=TEAL, circle=CORAL), "Teal + coral"), (dict(gate=deep(A["indigo"]), circle=A["indigo"]), "Indigo"),
        (dict(gate=A["jade"], circle=tint(A["jade"], .62), dot=A["jade"], r=6), "Jade, light"), (dict(tile_=CORAL, gate=CREAM, circle=CREAM, dot=CORAL), "Coral tile"),
        (dict(tile_=NAVY, gate=CREAM, circle=CORAL, dot=CREAM), "Navy tile"), (dict(gate=PLUM, circle="#E8718D"), "Plum + rose")]
def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 84px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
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
open(f"{out}/MandalaColoursHomeLight.dc.html","w").write(doc("Mandala colours on a light home screen", home(False), 390, 844))
open(f"{out}/MandalaColoursHomeDark.dc.html","w").write(doc("Mandala colours on a dark home screen", home(True), 390, 844))
