BH = "M8,4 L11,4 L11,2 L17,2 L17,4 L20,4 Q24,4 24,8 L24,11 L26,11 L26,17 L24,17 L24,20 Q24,24 20,24 L17,24 L17,26 L11,26 L11,24 L8,24 Q4,24 4,20 L4,17 L2,17 L2,11 L4,11 L4,8 Q4,4 8,4 Z"
ACC_D = dict(coral="#E8865F", jade="#3BBE8F", azure="#00B8D6", indigo="#7BA1F7", orchid="#C08BE0")
ACC_L = dict(coral="#D85A30", jade="#00A072", azure="#0097B1", indigo="#5480EB", orchid="#A864CF")
TODAY = dict(ground="#15150F", frame="#B4B2A9", bindu=ACC_D["coral"], sw=1.5, s=2.357)

def icon(size=120, ground="#15150F", frame="#B4B2A9", bindu="#E8865F", sw=1.5, s=2.357, wash=0, halo=0, halo_col=None,
         lift=0, lift_col="#000000", edge=None, label="Yantra app icon", rx="23%"):
    t = 54 - 14 * s
    fid = f"l{abs(hash((lift, lift_col))) % 99999}"
    flt = (f'<filter id="{fid}" x="-30%" y="-30%" width="160%" height="160%"><feDropShadow dx="0" dy="{lift}" stdDeviation="{lift*.9:.2f}" flood-color="{lift_col}" flood-opacity=".45"/></filter>') if lift else ""
    g = f'filter="url(#{fid})"' if lift else ""
    halo_el = f'<circle cx="14" cy="14" r="7.2" fill="{halo_col or bindu}" fill-opacity="{halo}"/>' if halo else ""
    edge_el = f'<rect x="18.5" y="18.5" width="71" height="71" rx="16" fill="none" stroke="{edge}" stroke-width="1"/>' if edge else ""
    return (f'<div style="width: {size}px; height: {size}px; border-radius: {rx}; overflow: hidden; flex: none">'
            f'<svg width="{size}" height="{size}" viewBox="18 18 72 72" role="img" aria-label="{label}" style="display: block">{flt}'
            f'<rect x="0" y="0" width="108" height="108" fill="{ground}"/>{edge_el}'
            f'<g transform="translate({t:.3f} {t:.3f}) scale({s})"><g {g}>'
            f'<path d="{BH}" fill="{frame}" fill-opacity="{wash}" stroke="{frame}" stroke-width="{sw}" stroke-linecap="round" stroke-linejoin="round"/>'
            f'{halo_el}<circle cx="14" cy="14" r="3.6" fill="{bindu}"/></g></g></svg></div>')

def mono(size, bg, fg, sw=1.5, rx="50%"):
    return icon(size, bg, fg, fg, sw, label="Themed icon", rx=rx)
