import sys; sys.path.insert(0, sys.argv[1])
from paper import *
from ft import icon, ACC_D, ACC_L, TODAY, mono
exec(open(sys.argv[1] + "/paperboards.py").read().split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])  # doc() + FONT
out = sys.argv[2]
INK="#26221F"; MUTED="#6E665F"; SEC="#4F4842"
# dark grounds and light inks
PAIRS = [("Charcoal + bone","#1C1915","#EDE3D3"),("Espresso + parchment","#251C16","#E8D8BE"),("Walnut + sand","#2E2219","#DCC4A0"),("Today’s ground + bone","#15150F","#EDE3D3")]
def dk(size, tr, ground, ink, bindu=None, grain=False, seed=3, **k):
    return picon(size, tr, ink, ground=ground, bindu=bindu or ACC_D["coral"], halo=.13, grain=grain, seed=seed,
                 edge="#3A322B", lift_col="#000000", lift_op=.55, grain_rgb=(0.95, 0.88, 0.76), grain_a=0.22, **k)
TRS = [("solid","Solid","One even line in light ink."),
       ("double","Double line","The wall drawn twice; the dark ground shows between the lines."),
       ("inline","Bold and fine","Bold outer line, fine inner companion."),
       ("nib","Broad nib","Pen at 30°, uprights swell."),
       ("hand","Hand-drawn","A slight tremor, like white ink on dark card."),
       ("sketch","Two passes","Drawn twice, a hair apart.")]
head = "".join(f'<div style="width: 150px"><div style="display: flex; align-items: center; gap: 6px"><span style="width: 14px; height: 14px; border-radius: 50%; background: {g}; box-shadow: inset 0 0 0 1px #8C7F72"></span><span style="width: 14px; height: 14px; border-radius: 50%; background: {i}; box-shadow: inset 0 0 0 1px #8C7F72"></span></div><div style="font-size: 14px; font-weight: 800; color: {INK}; margin-top: 4px">{n}</div></div>' for n, g, i in PAIRS)
head += f'<div style="width: 150px"><div style="font-size: 14px; font-weight: 800; color: {INK}; margin-top: 22px">Espresso, on grain</div></div>'
rows = ""
for r, (tr, name, note) in enumerate(TRS):
    cells = "".join(f'<div style="width: 150px; display: flex; align-items: flex-end; gap: 8px">{dk(104, tr, g, i, seed=r+2)}{dk(32, tr, g, i, seed=r+2)}</div>' for _, g, i in PAIRS)
    cells += f'<div style="width: 150px; display: flex; align-items: flex-end; gap: 8px">{dk(104, tr, "#251C16", "#E8D8BE", grain=True, seed=r+2)}{dk(32, tr, "#251C16", "#E8D8BE", grain=True, seed=r+2)}</div>'
    rows += f'''<section style="display: flex; gap: 30px; padding: 22px 0; border-top: 1px solid #D8CCBF; align-items: center">
<div style="width: 240px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #B54A24; letter-spacing: .1em">{r+1:02d}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: {INK}">{name}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: {SEC}">{note}</p></div>
<div style="display: flex; gap: 22px">{cells}</div></section>'''
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #E9E0D5; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON · DARK</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Dark paper, light ink</h1>
<p style="margin: 12px 0 0; max-width: 800px; font-size: 18px; line-height: 1.5; color: {SEC}">The paper icon’s night twin. Same path, bindu, halo and line treatments, inverted: light ink on a warm dark ground, with the bindu in the accent’s dark-theme ink. Across: four ground and ink pairs, then espresso on a faint grain.</p>
<div style="display: flex; gap: 30px; padding: 30px 0 14px"><div style="width: 240px; flex: none"></div><div style="display: flex; gap: 22px">{head}</div></div>
{rows}
</div>'''
open(f"{out}/Dark.dc.html","w").write(doc("Dark paper, light ink", main, 1400, 1260))

PAIRS_P = [("Pen", dict(tr="nib", ink="#4E3426"), dict(tr="nib", ground="#251C16", ink="#E8D8BE")),
           ("Wall", dict(tr="double", ink="#3D2C22"), dict(tr="double", ground="#251C16", ink="#E8D8BE")),
           ("Tooth", dict(tr="inline", ink="#4E3426", grain=True), dict(tr="inline", ground="#251C16", ink="#E8D8BE", grain=True))]
def col(inner, t):
    return f'<div style="display: flex; flex-direction: column; align-items: center; gap: 8px">{inner}<span style="font-size: 11.5px; font-weight: 800; color: {MUTED}">{t}</span></div>'
def pair(name, lp, dp):
    accs = "".join(col(dk(56, bindu=ACC_D[a], **dp), a.capitalize()) for a in ACC_D)
    sizes = "".join(col(dk(z, **dp), str(z)) for z in (48, 32, 24))
    return f'''<section style="background: #FFFFFF; border-radius: 28px; padding: 28px; display: flex; flex-direction: column; gap: 20px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 8px 24px rgba(60,40,20,.06)">
<h2 style="margin: 0; font-size: 28px; font-weight: 900; color: {INK}">{name}</h2>
<div style="display: flex; border-radius: 22px; overflow: hidden">
<div style="flex: 1; background: #E9DFD3; padding: 22px; display: flex; flex-direction: column; align-items: center; gap: 10px">{picon(132, **lp)}<span style="font-size: 12.5px; font-weight: 800; color: #4F4842">Light · paper</span></div>
<div style="flex: 1; background: #2B2A2E; padding: 22px; display: flex; flex-direction: column; align-items: center; gap: 10px">{dk(132, **dp)}<span style="font-size: 12.5px; font-weight: 800; color: #D9D2C9">Dark · espresso</span></div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="margin: 0; font-size: 12.5px; font-weight: 900; letter-spacing: .08em; color: {MUTED}">DARK, IN YOUR FIVE ACCENTS</h3><div style="display: flex; justify-content: space-between; padding: 14px 16px; background: #2B2A2E; border-radius: 18px">{accs.replace("color: " + MUTED, "color: #C9C1B7")}</div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="margin: 0; font-size: 12.5px; font-weight: 900; letter-spacing: .08em; color: {MUTED}">DARK, SMALL</h3><div style="display: flex; gap: 14px; align-items: flex-end; padding: 14px 16px; background: #2B2A2E; border-radius: 18px">{sizes.replace("color: " + MUTED, "color: #C9C1B7")}</div></div>
</section>'''
pp = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 64px; background: #F7F2EC; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 26px">
<div><div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON · DARK</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Each paper, with its night twin</h1>
<p style="margin: 12px 0 0; max-width: 900px; font-size: 17px; line-height: 1.5; color: {SEC}">Android lets an app ship a night version of its icon. Some launchers switch to it in dark mode and others keep the light one, so the paper icon also has to hold up on a dark wallpaper, and it does (see the home screens). Phones set to themed icons use the one-colour version instead.</p></div>
<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 24px">{"".join(pair(*p) for p in PAIRS_P)}</div>
</div>'''
open(f"{out}/DarkPairs.dc.html","w").write(doc("Paper and its night twin", pp, 1500, 960))
