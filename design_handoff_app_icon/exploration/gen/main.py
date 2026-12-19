import sys; sys.path.insert(0, sys.argv[1])
from icons import svg
out = sys.argv[2]
C = dict(coral="#E8603C", green="#1F9D63", blue="#3B7CF0", purple="#8257E6", amber="#D9960F", pink="#D9447F", teal="#13979C", red="#E5484D", ink="#4A433D")

def appicon(kind, s):
    r = round(s*0.24)
    if kind == "a":
        bg, inner = "#E8603C", '<path d="M33 37 50 56 71 30M50 56v17" fill="none" stroke="#fff" stroke-width="10" stroke-linecap="round" stroke-linejoin="round"/>'
    elif kind == "b":
        bg, inner = "#FFF1E8", '<circle cx="50" cy="50" r="30" fill="#E8603C"/><path d="M37 51l9 9 18-19" fill="none" stroke="#fff" stroke-width="8" stroke-linecap="round" stroke-linejoin="round"/>'
    else:
        bg, inner = "#E8603C", '<path d="M43 22h-9a12 12 0 0 0-12 12v9M57 22h9a12 12 0 0 1 12 12v9M43 78h-9a12 12 0 0 1-12-12v-9M57 78h9a12 12 0 0 0 12-12v-9" fill="none" stroke="#fff" stroke-width="7" stroke-linecap="round"/><path d="M38 51l8 8 16-17" fill="none" stroke="#fff" stroke-width="7.5" stroke-linecap="round" stroke-linejoin="round"/>'
    return f'<svg width="{s}" height="{s}" viewBox="0 0 100 100" role="img" aria-label="App icon option"><rect width="100" height="100" rx="{24}" fill="{bg}"/>{inner}</svg>'

def apptile(kind, title, note):
    return f'''<div style="display: flex; flex-direction: column; gap: 14px; align-items: flex-start; flex: 1">
<div style="display: flex; align-items: flex-end; gap: 18px">{appicon(kind,128)}{appicon(kind,56)}{appicon(kind,32)}</div>
<div><div style="font-size: 17px; font-weight: 800; color: #2B2724">{title}</div><div style="font-size: 14px; color: #6E665F; margin-top: 4px; line-height: 1.45">{note}</div></div></div>'''

views = [("today","Today",C["green"]),("inbox","Inbox",C["blue"]),("upcoming","Upcoming",C["purple"]),("focus","Focus",C["coral"]),("smart","Smart list",C["pink"]),("lists","Lists",C["amber"]),("note","Notes",C["teal"]),("ink","Ink",C["coral"])]
def viewtile(n,l,c):
    return f'''<div style="display: flex; flex-direction: column; align-items: center; gap: 10px">
<div style="width: 76px; height: 76px; border-radius: 22px; background: {c}1F; display: flex; align-items: center; justify-content: center">{svg(n,36,c)}</div>
<div style="font-size: 14px; font-weight: 700; color: #2B2724">{l}</div></div>'''

actions = ["add","done","search","calendar","bell","flag","tag","repeat","subtask","heading","image","stats","settings","home","trash","more"]
labels = dict(add="Add",done="Done",search="Search",calendar="Date",bell="Reminder",flag="Priority",tag="Label",repeat="Repeat",subtask="Subtask",heading="Heading",image="Image",stats="Stats",settings="Settings",home="Home",trash="Delete",more="More")
def act(n):
    return f'''<div style="display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 16px 0; border-radius: 16px; background: #F7F4F0">{svg(n,28,C["ink"])}<div style="font-size: 12.5px; font-weight: 600; color: #6E665F">{labels[n]}</div></div>'''

def check(color, label, done=False):
    if done:
        box = f'<svg width="30" height="30" viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="10" fill="{color}"/><path d="M7.8 12.3l2.9 2.9 5.5-5.6" fill="none" stroke="#fff" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/></svg>'
    else:
        box = f'<svg width="30" height="30" viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="9.5" fill="{color}" fill-opacity="0.12" stroke="{color}" stroke-width="2"/></svg>'
    return f'<div style="display: flex; align-items: center; gap: 10px">{box}<span style="font-size: 14px; font-weight: 600; color: #2B2724">{label}</span></div>'

card = 'background: #FFFFFF; border-radius: 28px; padding: 32px 36px; display: flex; flex-direction: column; gap: 24px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 8px 24px rgba(60,40,20,.05)'
h2 = 'margin: 0; font-size: 22px; font-weight: 800; color: #2B2724'
sub = 'margin: 4px 0 0; font-size: 14.5px; color: #6E665F'

html = f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Yantra icon sheet</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Nunito:wght@400;600;700;800;900&amp;display=swap">
<style>
body{{margin:0}}
a{{color:#E8603C}}a:hover{{color:#B8431F}}
.ic{{fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round;flex:none}}
.ic .f{{fill:currentColor;fill-opacity:var(--fo)}}
.ic circle[r=".6"],.ic circle[r=".9"],.ic circle[r="1"],.ic circle[r="1.6"]{{fill:currentColor}}
</style>
</helmet>
<div style="--fo: {{{{fo}}}}; width: 1400px; min-height: 1340px; box-sizing: border-box; padding: 56px 64px; background: #FBF9F6; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 28px">
<header style="display: flex; justify-content: space-between; align-items: flex-end; gap: 40px">
<div>
<div style="font-size: 13px; font-weight: 800; letter-spacing: .12em; color: #C2482A">YANTRA · ICON DIRECTION</div>
<h1 style="margin: 8px 0 0; font-size: 52px; line-height: 1.05; font-weight: 900; color: #2B2724; letter-spacing: -0.02em">Friendlier icons</h1>
<p style="margin: 12px 0 0; max-width: 680px; font-size: 18px; line-height: 1.5; color: #5E5750">Rounded 2px strokes on a 24-unit grid, soft colour fills inside every shape, and one colour per view, so the app greets you instead of briefing you.</p>
</div>
<div style="display: flex; gap: 10px; flex: none">
<div style="padding: 10px 16px; border-radius: 999px; background: #FFFFFF; font-size: 14px; font-weight: 700; color: #2B2724; box-shadow: 0 1px 3px rgba(60,40,20,.08)">2px rounded stroke</div>
<div style="padding: 10px 16px; border-radius: 999px; background: #FFFFFF; font-size: 14px; font-weight: 700; color: #2B2724; box-shadow: 0 1px 3px rgba(60,40,20,.08)">Soft fill</div>
<div style="padding: 10px 16px; border-radius: 999px; background: #FFFFFF; font-size: 14px; font-weight: 700; color: #2B2724; box-shadow: 0 1px 3px rgba(60,40,20,.08)">Colour per view</div>
</div>
</header>

<section style="{card}">
<div><h2 style="{h2}">App icon</h2><p style="{sub}">Three directions, each shown at launcher, notification and widget size.</p></div>
<div style="display: flex; gap: 48px">
{apptile("a","A · Check-Y","The Y’s fork doubles as a tick. Bold, simple, reads at 32px.")}
{apptile("b","B · Soft tick","Warm cream tile with a coral tick-in-circle. The most welcoming.")}
{apptile("c","C · Rounded bhupura","Keeps the gated-square mark, softened, with a tick at its centre.")}
</div>
</section>

<section style="{card}">
<div><h2 style="{h2}">Views</h2><p style="{sub}">Each view gets its own colour on a soft tile, so Home reads as a shelf of distinct places.</p></div>
<div style="display: grid; grid-template-columns: repeat(8, minmax(0, 1fr)); gap: 16px">
{"".join(viewtile(*v) for v in views)}
</div>
</section>

<div style="display: flex; gap: 28px">
<section style="{card}; flex: 1.7">
<div><h2 style="{h2}">Everyday actions</h2><p style="{sub}">One warm ink for tools and toolbars, so the colour stays with your views.</p></div>
<div style="display: grid; grid-template-columns: repeat(8, minmax(0, 1fr)); gap: 10px">
{"".join(act(a) for a in actions)}
</div>
</section>
<section style="{card}; flex: 1">
<div><h2 style="{h2}">Checkboxes &amp; priority</h2><p style="{sub}">Round, tinted by priority, filled when done.</p></div>
<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 18px 20px">
{check(C["red"],"Urgent")}
{check(C["amber"],"High")}
{check(C["blue"],"Medium")}
{check("#A39A91","No priority")}
{check(C["coral"],"Done",True)}
<div style="display: flex; align-items: center; gap: 6px">{svg("flag",26,C["red"])}{svg("flag",26,C["amber"])}{svg("flag",26,C["blue"])}<span style="font-size: 14px; font-weight: 600; color: #2B2724; margin-left: 4px">Flags</span></div>
</div>
</section>
</div>
</div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"fillStyle":{{"editor":"enum","options":["Soft fill","Outline only","Bold fill"],"default":"Soft fill"}},"$preview":{{"width":1400,"height":1340}}}}'>
class Component extends DCLogic {{
renderVals() {{
const s = this.props.fillStyle ?? 'Soft fill';
return {{ fo: s === 'Outline only' ? 0 : s === 'Bold fill' ? 0.32 : 0.16 }};
}}
}}
</script>
</body>
</html>
'''
open(out,"w").write(html)
