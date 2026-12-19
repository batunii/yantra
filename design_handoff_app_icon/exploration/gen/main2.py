import sys, json; sys.path.insert(0, sys.argv[1])
from bh import *
out = sys.argv[2]
card = 'background: #FFFFFF; border-radius: 28px; padding: 30px 34px; display: flex; flex-direction: column; gap: 22px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 8px 24px rgba(60,40,20,.05)'
h2 = 'margin: 0; font-size: 22px; font-weight: 800; color: #2B2724'
sub = 'margin: 4px 0 0; font-size: 14.5px; line-height: 1.45; color: #6E665F'
cap = 'font-size: 13px; font-weight: 700; color: #6E665F'

views = [("today","Today"),("inbox","Inbox"),("upcoming","Upcoming"),("focus","Focus"),("smart","Smart list"),("lists","Lists"),("ink","Sketches"),("stats","Stats")]
def vt(i,n,l):
    return f'''<div style="display: flex; flex-direction: column; align-items: center; gap: 10px">
<div style="width: 76px; height: 76px; border-radius: 24px; background: {{{{w{i}}}}}; display: flex; align-items: center; justify-content: center"><svg class="ic" width="38" height="38" viewBox="0 0 28 28" aria-hidden="true" style="color: {{{{v{i}}}}}">{M[n]}</svg></div>
<div style="font-size: 14px; font-weight: 700; color: #2B2724">{l}</div></div>'''

acts = [("add","Add"),("check","Done"),("close","Close"),("more","More"),("calendar","Date"),("alarm","Reminder"),("priority","Priority"),("label","Label"),("clock","Time"),("ring","Taken up"),("image","Image"),("ink","Ink"),("undo","Undo"),("settings","Settings"),("search","Search"),("delete","Delete")]
def act(n,l):
    return f'''<div style="display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 15px 0 13px; border-radius: 16px; background: #F7F4F0">{ic(n,28,INK)}<div style="font-size: 12.5px; font-weight: 600; color: #6E665F">{l}</div></div>'''

def trow(g, title, meta, metacol="#6E665F", last=False):
    bd = "" if last else "border-bottom: 1px solid #F1ECE6;"
    return f'''<div style="display: flex; align-items: center; gap: 14px; padding: 12px 4px; {bd}">{g}<div style="flex: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-size: 16px; font-weight: 600; color: #2B2724">{title}</span><span style="font-size: 13px; font-weight: 600; color: {metacol}">{meta}</span></div></div>'''

def apptile(k, t, n):
    return f'''<div style="display: flex; flex-direction: column; gap: 12px; flex: 1"><div style="display: flex; align-items: flex-end; gap: 14px">{appicon(k,96)}{appicon(k,48)}{appicon(k,28)}</div><div><div style="font-size: 16px; font-weight: 800; color: #2B2724">{t}</div><div style="font-size: 13.5px; color: #6E665F; margin-top: 3px; line-height: 1.4">{n}</div></div></div>'''

pal = ["#3B7CF0","#6A5AE0","#13979C",CORAL,"#D9447F","#5E6E82","#9A5BD0","#7A6E64"]
strict = [CORAL,INK,INK,CORAL,INK,INK,INK,INK]

html = f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Bhupura, softened</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Nunito:wght@400;600;700;800;900&amp;display=swap">
<style>
body{{margin:0}}
a{{color:#D85A30}}a:hover{{color:#A8401E}}
{STYLE}
</style>
</helmet>
<div style="--fo: {{{{fo}}}}; width: 1400px; min-height: 1560px; box-sizing: border-box; padding: 56px 64px; background: #FBF9F6; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 26px">
<header style="display: flex; justify-content: space-between; align-items: flex-end; gap: 40px">
<div>
<div style="font-size: 13px; font-weight: 800; letter-spacing: .12em; color: #B54A24">YANTRA · ICON DIRECTION 2</div>
<h1 style="margin: 8px 0 0; font-size: 52px; line-height: 1.05; font-weight: 900; color: #2B2724; letter-spacing: -0.02em">Bhupura, softened</h1>
<p style="margin: 12px 0 0; max-width: 700px; font-size: 18px; line-height: 1.5; color: #5E5750">The same marks: the gated square, the bindu, the ink strike and the strata. Each gets a fuller, rounder stroke, a soft wash inside and a tile to sit on, so the language stays Yantra’s and the feel moves toward TickTick.</p>
</div>
<div style="display: flex; flex-direction: column; gap: 8px; flex: none; align-items: flex-end">
<div style="padding: 9px 16px; border-radius: 999px; background: #FFFFFF; font-size: 14px; font-weight: 700; color: #2B2724; box-shadow: 0 1px 3px rgba(60,40,20,.08)">Same paths, same 28-unit space</div>
<div style="padding: 9px 16px; border-radius: 999px; background: #FFFFFF; font-size: 14px; font-weight: 700; color: #2B2724; box-shadow: 0 1px 3px rgba(60,40,20,.08)">Stroke 1.6 → 2.4, round joins</div>
<div style="padding: 9px 16px; border-radius: 999px; background: #FFFFFF; font-size: 14px; font-weight: 700; color: #2B2724; box-shadow: 0 1px 3px rgba(60,40,20,.08)">Soft washes and tiles</div>
</div>
</header>

<div style="display: flex; gap: 26px">
<section style="{card}; flex: 1">
<div><h2 style="{h2}">The mark</h2><p style="{sub}">Today’s hairline beside the softened mark, at the same sizes.</p></div>
<div style="display: flex; gap: 20px">
<div style="flex: 1; border-radius: 20px; background: #F7F4F0; padding: 20px; display: flex; flex-direction: column; gap: 14px"><div style="display: flex; align-items: flex-end; gap: 18px">{hair(88)}{hair(44)}{hair(24)}</div><span style="{cap}">Now · 1.6 hairline, mitred gates</span></div>
<div style="flex: 1; border-radius: 20px; background: #FDF0EA; padding: 20px; display: flex; flex-direction: column; gap: 14px"><div style="display: flex; align-items: flex-end; gap: 18px">{ic("bhupura",88,CORAL)}{ic("bhupura",44,CORAL)}{ic("bhupura",24,CORAL)}</div><span style="font-size: 13px; font-weight: 700; color: #9A3F1E">Softened · 2.4 stroke, rounded gates, wash</span></div>
</div>
</section>
<section style="{card}; flex: 1.15">
<div><h2 style="{h2}">App icon</h2><p style="{sub}">The bhupura holding its bindu, at launcher, notification and widget sizes.</p></div>
<div style="display: flex; gap: 28px">
{apptile("a","A · Coral tile","White frame, white bindu. Loudest on a home screen.")}
{apptile("b","B · Cream tile","Coral on cream. The warmest of the three.")}
{apptile("c","C · Night tile","For dark launchers; the bindu keeps the accent.")}
</div>
</section>
</div>

<div style="display: flex; gap: 26px">
<section style="{card}; flex: 1.35">
<div><h2 style="{h2}">The task glyph and the crossing</h2><p style="{sub}">Same three states. Larger glyph, filled progress, a bigger bindu and a thicker coral strike, so finishing a task feels like a reward.</p></div>
<div style="display: flex; flex-direction: column">
{trow(glyph("open",30),"Call the plumber about the boiler","Open · tomorrow")}
{trow(glyph("open",30,CRIMSON),"Renew passport","High priority · due Friday",CRIMSON)}
{trow(glyph("open",30,AMBER),"Book flights for March","Medium priority",AMBER)}
{trow(glyph("progress",30),"Draft chapter three","In progress · 2 sessions",CORAL)}
<div style="display: flex; align-items: center; gap: 14px; padding: 12px 4px">{glyph("done",30)}<div style="flex: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-size: 16px; font-weight: 600">{strike("Water the plants")}</span><span style="font-size: 13px; font-weight: 600; color: #6E665F">Done · 7:40</span></div></div>
</div>
<div style="display: flex; gap: 22px; align-items: center; padding: 14px 18px; border-radius: 18px; background: #F7F4F0">
<div style="display: flex; flex-direction: column; align-items: center; gap: 6px">{glyph("open",44)}<span style="{cap}">Open</span></div>
<svg width="20" height="12" viewBox="0 0 20 12" aria-hidden="true"><path d="M1 6h16M13 2l4 4-4 4" fill="none" stroke="#B9AFA5" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>
<div style="display: flex; flex-direction: column; align-items: center; gap: 6px">{glyph("progress",44)}<span style="{cap}">In progress</span></div>
<svg width="20" height="12" viewBox="0 0 20 12" aria-hidden="true"><path d="M1 6h16M13 2l4 4-4 4" fill="none" stroke="#B9AFA5" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>
<div style="display: flex; flex-direction: column; align-items: center; gap: 6px">{glyph("done",44)}<span style="{cap}">Done</span></div>
<p style="margin: 0 0 0 10px; flex: 1; font-size: 13.5px; line-height: 1.45; color: #5E5750">Priority still draws only the frame. Done is still coral, never green. The frame un-draws and the bindu lands with the thud, as it does now.</p>
</div>
</section>
<section style="{card}; flex: 1">
<div><h2 style="{h2}">Focus glyph</h2><p style="{sub}">The strata, unchanged in meaning: a trikona opens each day, one ring per session. A softer track and a fuller live arc.</p></div>
<div style="display: flex; justify-content: center; padding: 6px 0">{strata(236)}</div>
<div style="display: flex; align-items: center; justify-content: space-between; gap: 16px">
<div><div style="font-size: 34px; font-weight: 900; color: #2B2724; letter-spacing: -0.02em">18:24</div><div style="font-size: 14px; font-weight: 600; color: #6E665F">Draft chapter three · session 3 today</div></div>
<button aria-label="Pause session" style="all: unset; width: 64px; height: 64px; border-radius: 50%; background: {CORAL}; display: flex; align-items: center; justify-content: center; box-shadow: 0 8px 20px rgba(216,90,48,.32); cursor: pointer"><svg width="26" height="26" viewBox="0 0 28 28" aria-hidden="true"><rect x="9" y="7" width="3.6" height="14" rx="1.4" fill="#fff"/><rect x="15.4" y="7" width="3.6" height="14" rx="1.4" fill="#fff"/></svg></button>
</div>
</section>
</div>

<section style="{card}">
<div><h2 style="{h2}">Views</h2><p style="{sub}">Each view on its own tile. Switch between a colour per view and accent only in Tweaks. Neither option uses green, so done keeps coral to itself.</p></div>
<div style="display: grid; grid-template-columns: repeat(8, minmax(0, 1fr)); gap: 16px">
{"".join(vt(i,n,l) for i,(n,l) in enumerate(views))}
</div>
</section>

<section style="{card}">
<div><h2 style="{h2}">Everyday marks</h2><p style="{sub}">The existing set, redrawn at the new weight. Bindus stay filled: the hole in Label, the dots in More, the knob dots in Settings.</p></div>
<div style="display: grid; grid-template-columns: repeat(16, minmax(0, 1fr)); gap: 10px">
{"".join(act(n,l) for n,l in acts)}
</div>
</section>
</div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"viewColour":{{"editor":"enum","options":["Colour per view","Accent only"],"default":"Colour per view"}},"wash":{{"editor":"enum","options":["Soft wash","Outline only","Strong wash"],"default":"Soft wash"}},"$preview":{{"width":1400,"height":1560}}}}'>
class Component extends DCLogic {{
renderVals() {{
const pal = {json.dumps(pal)};
const strict = {json.dumps(strict)};
const cols = (this.props.viewColour ?? 'Colour per view') === 'Accent only' ? strict : pal;
const w = this.props.wash ?? 'Soft wash';
const out = {{ fo: w === 'Outline only' ? 0 : w === 'Strong wash' ? 0.3 : 0.16 }};
cols.forEach((c, i) => {{ out['v' + i] = c; out['w' + i] = c + '1F'; }});
return out;
}}
}}
</script>
</body>
</html>
'''
open(out,"w").write(html)
