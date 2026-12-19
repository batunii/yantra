import sys; sys.path.insert(0, sys.argv[1])
from solid import *
out = sys.argv[2]
L, D = LIGHT, DARK
card = 'background: #FFFFFF; border-radius: 28px; padding: 30px 34px; display: flex; flex-direction: column; gap: 22px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 8px 24px rgba(60,40,20,.05)'
h2 = 'margin: 0; font-size: 22px; font-weight: 800; color: #26221F'
sub = 'margin: 4px 0 0; font-size: 14.5px; line-height: 1.45; color: #6E665F'
cap = 'font-size: 13px; font-weight: 700; color: #6E665F; text-align: center'
names = [("today","Today"),("inbox","Inbox"),("upcoming","Upcoming"),("calendar","Calendar"),("tasks","Tasks"),("focus","Focus"),("sessions","Sessions"),("stats","Stats"),("smart","Smart list"),("lists","List"),("note","Note"),("ink","Ink"),("image","Image"),("tag","Label"),("flag","Priority"),("bell","Reminder"),("search","Search"),("settings","Settings"),("bulb","Idea"),("play","Start"),("add","Add"),("more","More"),("back","Back"),("delete","Delete")]
def grid(t):
    cells = ''.join(f'<div style="display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 12px 0 10px"><div style="display: flex; gap: 10px">{sicon(n,26,t["idle"])}{sicon(n,26,t["coral"])}</div><span style="font-size: 12px; font-weight: 700; color: {t["muted"]}">{l}</span></div>' for n,l in names)
    return f'<div style="flex: 1; background: {"#F7F4F0" if t is L else t["surf"]}; border-radius: 22px; padding: 10px 14px; display: grid; grid-template-columns: repeat(6, minmax(0, 1fr)); gap: 2px">{cells}</div>'

def stage(svg, label):
    return f'<div style="display: flex; flex-direction: column; align-items: center; gap: 10px; flex: none; width: 128px; white-space: nowrap">{svg}<span style="{cap}">{label}</span></div>'
arrow = '<svg width="22" height="12" viewBox="0 0 22 12" aria-hidden="true" style="flex: none; margin-bottom: 26px"><path d="M1 6h18M15 2l4 4-4 4" fill="none" stroke="#C9C0B6" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>'
def g(inner): return f'<svg width="64" height="64" viewBox="0 0 28 28" aria-hidden="true">{inner}</svg>'
fr = lambda dash="": f'<path d="{BH}" pathLength="100" fill="none" stroke="{L["idle"]}" stroke-width="2.3" stroke-linejoin="round" stroke-linecap="round" {dash}/>'
seq = (stage(g(fr()),"Open") + arrow +
       stage(g(fr('stroke-dasharray="46 100" stroke-dashoffset="-54"')),"Frame un-draws") + arrow +
       stage(g(f'<circle cx="14" cy="14" r="8.6" fill="{L["coral"]}" fill-opacity=".16"/><circle cx="14" cy="14" r="5.4" fill="{L["coral"]}"/>'),"Bindu lands") + arrow +
       stage(g(f'<circle cx="14" cy="14" r="8.6" fill="{L["coral"]}" fill-opacity=".16"/><circle cx="14" cy="14" r="4" fill="{L["coral"]}"/>'),"Settles"))

def trow(t, gl, title, meta, metacol=None, done=False, seed=2, last=False):
    bd = "" if last else f"border-bottom: 1px solid {t['line']};"
    ttl = strike(title, t["coral"], t["muted"], seed) if done else f'<span style="color: {t["text"]}">{title}</span>'
    return f'<div style="display: flex; align-items: center; gap: 12px; padding: 11px 14px; {bd}">{gl}<div style="flex: 1; display: flex; flex-direction: column; gap: 1px"><span style="font-size: 15.5px; font-weight: 600">{ttl}</span><span style="font-size: 12.5px; font-weight: 700; color: {metacol or t["muted"]}">{meta}</span></div></div>'
def rows(t):
    G = lambda s, pri=None: glyph(s, 26, t["idle"], t["coral"], t["surf"], pri)
    return f'''<div style="flex: 1; background: {t["surf"]}; border-radius: 20px; padding: 4px 0">
{trow(t,G("open",t["crim"]),"Renew passport","High priority",t["crim"])}
{trow(t,G("open",t["amb"]),"Book flights for March","Medium priority",t["amb"])}
{trow(t,G("open"),"Call the plumber","16:00")}
{trow(t,G("progress"),"Draft chapter three","In progress",t["coral"])}
{trow(t,G("done"),"Water the plants","Done 08:05",done=True,seed=9,last=True)}</div>'''

def appcol(k, title, note, bg):
    return f'''<div style="flex: 1; display: flex; flex-direction: column; gap: 14px"><div style="border-radius: 22px; background: {bg}; padding: 22px; display: flex; align-items: flex-end; gap: 18px">{appicon(k,104)}{appicon(k,56)}{appicon(k,32)}</div><div><div style="font-size: 16px; font-weight: 800; color: #26221F">{title}</div><div style="font-size: 13.5px; color: #6E665F; margin-top: 3px; line-height: 1.4">{note}</div></div></div>'''

bad = f'<svg width="56" height="56" viewBox="0 0 28 28" aria-hidden="true"><path d="{BH}" fill="#8A8178" stroke="#8A8178" stroke-width="1.2" stroke-linejoin="round"/><circle cx="14" cy="14" r="3.4" fill="#F7F4F0"/></svg>'
good = f'<svg width="56" height="56" viewBox="0 0 28 28" aria-hidden="true"><path d="{BH}" fill="none" stroke="{L["coral"]}" stroke-width="2.7" stroke-linejoin="round"/><circle cx="14" cy="14" r="3.6" fill="{L["coral"]}"/></svg>'

html = f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Bhupura, softened: icon sheet</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Nunito:wght@400;600;700;800;900&amp;display=swap">
<style>
body{{margin:0}}
a{{color:#D85A30}}a:hover{{color:#A8401E}}
</style>
</helmet>
<div style="width: 1400px; box-sizing: border-box; padding: 56px 64px 64px; background: #F7F4F0; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 26px">
<header style="display: flex; justify-content: space-between; align-items: flex-end; gap: 40px">
<div>
<div style="font-size: 13px; font-weight: 800; letter-spacing: .12em; color: #B54A24">YANTRA · ICON DIRECTION · ROUND 3</div>
<h1 style="margin: 8px 0 0; font-size: 52px; line-height: 1.05; font-weight: 900; color: #26221F; letter-spacing: -0.02em">Bhupura, softened</h1>
<p style="margin: 12px 0 0; max-width: 660px; font-size: 18px; line-height: 1.5; color: #4F4842">Solid marks in one accent: grey at rest, coral when they are yours. The bhupura stays an outline, made bold. The bindu and the ink strike are where finishing a task feels good.</p>
</div>
<div style="display: flex; gap: 16px; align-items: center; background: #FFFFFF; border-radius: 22px; padding: 16px 22px; flex: none">
<div style="display: flex; flex-direction: column; align-items: center; gap: 6px">{bad}<span style="font-size: 12px; font-weight: 800; color: #6E665F">Filled reads as a gear</span></div>
<div style="display: flex; flex-direction: column; align-items: center; gap: 6px">{good}<span style="font-size: 12px; font-weight: 800; color: #B54A24">Bold outline stays a yantra</span></div>
</div>
</header>

<section style="{card}">
<div><h2 style="{h2}">Marks</h2><p style="{sub}">Each pair is at rest, then active. Solid shapes with cut-outs, like TickTick’s. Wherever a dot appears, it is a bindu.</p></div>
<div style="display: flex; gap: 20px">{grid(L)}{grid(D)}</div>
</section>

<div style="display: flex; gap: 26px">
<section style="{card}; flex: 1.25">
<div><h2 style="{h2}">The task glyph and the crossing</h2><p style="{sub}">Same three states and the same law: priority draws only the frame, and done is coral. The strike is now real tapered ink, and the bindu lands with a soft halo.</p></div>
<div style="display: flex; gap: 16px">{rows(L)}{rows(D)}</div>
<div style="display: flex; align-items: flex-end; justify-content: center; gap: 14px; padding: 18px 0 4px; border-radius: 20px; background: #F7F4F0">{seq}</div>
</section>
<section style="{card}; flex: 1">
<div><h2 style="{h2}">Focus glyph</h2><p style="{sub}">The strata, unchanged in meaning. It also sits small in the now player, so a running session is visible on every screen.</p></div>
<div style="display: flex; gap: 16px">
<div style="flex: 1; background: #FFFFFF; border: 1px solid #ECE6DF; border-radius: 20px; padding: 18px; display: flex; justify-content: center">{strata(210,L["idle"],"#C9C0B6",L["coral"])}</div>
<div style="flex: 1; background: {D["surf"]}; border-radius: 20px; padding: 18px; display: flex; justify-content: center">{strata(210,D["idle"],"#5E5750",D["coral"])}</div>
</div>
<div style="display: flex; gap: 10px">
<div style="flex: 1; background: #F7F4F0; border-radius: 16px; padding: 12px 14px"><div style="font-size: 22px; font-weight: 900; color: #26221F">2h 05m</div><div style="font-size: 12.5px; font-weight: 700; color: #6E665F">Focused today</div></div>
<div style="flex: 1; background: #F7F4F0; border-radius: 16px; padding: 12px 14px"><div style="font-size: 22px; font-weight: 900; color: #26221F">5</div><div style="font-size: 12.5px; font-weight: 700; color: #6E665F">Sessions, 2 days</div></div>
<div style="flex: 1; background: #F7F4F0; border-radius: 16px; padding: 12px 14px"><div style="font-size: 22px; font-weight: 900; color: #B54A24">3</div><div style="font-size: 12.5px; font-weight: 700; color: #6E665F">Rings today</div></div>
</div>
<div style="display: flex; align-items: center; gap: 12px; background: {D["high"]}; border-radius: 20px; padding: 8px 8px 8px 12px">{strata(40,D["idle"],D["muted"],D["coral"])}<div style="flex: 1"><div style="font-size: 14px; font-weight: 800; color: {D["text"]}">Draft chapter three</div><div style="font-size: 12.5px; font-weight: 700; color: {D["coral"]}">18:24 left · session 3</div></div><button aria-label="Pause session" style="all: unset; width: 44px; height: 44px; border-radius: 50%; background: {D["coral"]}; display: flex; align-items: center; justify-content: center"><svg width="20" height="20" viewBox="0 0 28 28" aria-hidden="true"><rect x="8.5" y="6.5" width="4" height="15" rx="1.6" fill="#fff"/><rect x="15.5" y="6.5" width="4" height="15" rx="1.6" fill="#fff"/></svg></button></div>
</section>
</div>

<section style="{card}">
<div><h2 style="{h2}">App icon</h2><p style="{sub}">A bold bhupura holding its bindu. It is the same mark as an open task, so the icon is the first task you see.</p></div>
<div style="display: flex; gap: 26px">
{appcol("a","A · Coral","White frame and bindu on coral. Loudest in a dock, closest to TickTick’s confidence.","#E9E3DC")}
{appcol("b","B · Paper","Coral on white. The calmest, and it matches the light theme.","#2A2622")}
{appcol("c","C · Night","Cream frame with a coral bindu, for dark launchers and the OLED theme.","#E9E3DC")}
</div>
</section>
</div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":1400,"height":1840}}}}'>
class Component extends DCLogic {{
renderVals() {{ return {{}}; }}
}}
</script>
</body>
</html>
'''
open(out,"w").write(html)
