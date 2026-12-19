import sys; sys.path.insert(0, sys.argv[1])
from stroke import *
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
from ft import icon, TODAY
out = sys.argv[2]
INK="#26221F"; MUTED="#6E665F"; SEC="#4F4842"
KINDS = [("single","One line","Today’s line."),("double","Double","Two fine lines."),("triple","Triple","Three lines, as a bhupura is traditionally drawn."),("inline","Inline","A bold line split by a hairline."),("echo","Echo","One line, and a fine echo inside it.")]
MEDIA = [
 ("letterpress", letterpress, "triple", "Letterpress", "Triple line pressed into thick paper. Light catches the lower edge of each groove."),
 ("emboss", emboss, "double", "Blind emboss", "Tone on tone: the lines are raised paper, with no ink. Only the dot has colour."),
 ("layered", layered, "echo", "Layered paper", "A cut-paper frame with its echo on a lower sheet. Soft shadows, like a paper-craft card."),
 ("riso", riso, "double", "Risograph", "Two inks printed slightly out of register: umber over a warm peach, with print grain."),
 ("brass", brass, "triple", "Engraved brass", "Yantras are traditionally engraved on metal plates. Triple grooves, an enamelled dot."),
 ("enamel", enamel, "double", "Enamel pin", "Gold lines with enamel poured between them. Glossy, like a badge."),
 ("glaze", glaze, "inline", "Glazed tile", "Inline stroke under a ceramic glaze with a soft shine."),
 ("neon", neon, "double", "Warm neon", "Double tube, glowing. Made for the night icon; by day it is unlit glass."),
]
def lab(t): return f'<div style="font-size: 11px; font-weight: 900; letter-spacing: .1em; color: #8A7F75; text-transform: uppercase">{t}</div>'
kinds = "".join(f'''<div style="display: flex; flex-direction: column; gap: 8px; width: 150px"><div style="display: flex; gap: 8px; align-items: flex-end">{flat(96, kd)}{flat(96, kd, dark=True) if False else flat(40, kd)}</div>
<div><div style="font-size: 14.5px; font-weight: 800; color: {INK}">{n}</div><div style="font-size: 12.5px; color: {MUTED}; margin-top: 2px; line-height: 1.4">{t}</div></div></div>''' for kd, n, t in KINDS)
def card(fn, kd, name, note):
    sm = "".join(fn(z, kd) for z in (48, 32)) + "".join(fn(z, kd, dark=True) for z in (48, 32))
    return f'''<div style="width: 318px; display: flex; flex-direction: column; gap: 14px; background: #F4ECE2; border-radius: 26px; padding: 22px; box-sizing: border-box">
<div style="display: flex; gap: 12px">{fn(131, kd)}{fn(131, kd, dark=True)}</div>
<div style="display: flex; gap: 12px; align-items: flex-end">{sm}</div>
<div><div style="font-size: 20px; font-weight: 900; color: {INK}">{name}</div><div style="font-size: 13.5px; line-height: 1.45; color: {SEC}; margin-top: 3px">{note}</div></div></div>'''
cards = "".join(card(fn, kd, n, t) for _, fn, kd, n, t in MEDIA)
main = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 56px; background: #E9E0D5; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON · STROKES</div>
<h1 style="margin: 8px 0 0; font-size: 52px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Strokes, without the pen</h1>
<p style="margin: 12px 0 26px; max-width: 900px; font-size: 18px; line-height: 1.5; color: {SEC}">Keep the strokes, drop the handwriting. Every line here sits exactly on today’s bhupura path, and the dot is the same 3.6 circle. What changes is how many lines, and what they are made of.</p>
{lab("The strokes, printed flat")}
<div style="display: flex; gap: 26px; margin: 14px 0 34px">{kinds}</div>
{lab("Eight materials · day and night · 48 and 32 dp")}
<div style="display: grid; grid-template-columns: repeat(4, 318px); gap: 22px; margin-top: 14px">{cards}</div>
</div>'''
open(f"{out}/Strokes.dc.html","w").write(doc("Strokes, without the pen", main, 1500, 1210))

def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(fn(58, kd, dark=dark, rx="30%"), n.split()[-1] if len(n) > 10 else n) for _, fn, kd, n, _ in MEDIA]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:4] + ours + gen[4:8])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/StrokesHomeLight.dc.html","w").write(doc("Strokes on a light home screen", home(False), 390, 844))
open(f"{out}/StrokesHomeDark.dc.html","w").write(doc("Strokes on a dark home screen", home(True), 390, 844))
