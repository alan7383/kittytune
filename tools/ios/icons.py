"""Draws every launcher icon once, as iOS wants them: `python tools/ios/icons.py` (needs Pillow and resvg-py).

Writes ios/icons/<name>.webp for the settings screen, and an app icon set per icon in ios/app/Assets.xcassets.
"""
import io, json, pathlib, re, xml.etree.ElementTree as ET
from PIL import Image, ImageDraw
import resvg_py

RES = pathlib.Path('app/src/main/res')
A = '{http://schemas.android.com/apk/res/android}'
AAPT = '{http://schemas.android.com/aapt}attr'
SIZE = 1536  # the whole 108 dp canvas; its middle 72 dp are what a launcher shows
colors = {e.get('name'): e.text for f in RES.glob('values/*.xml') for e in ET.parse(f).getroot().iter('color')}

def color(v):
    v = v.strip()
    if v.startswith('@android:color/'): v = {'white': '#FFFFFFFF', 'black': '#FF000000', 'transparent': '#00000000'}[v.split('/')[1]]
    if v.startswith('@color/'): return color(colors[v.split('/')[1]])
    h = v[1:]
    if len(h) in (3, 4): h = ''.join(c * 2 for c in h)
    a, rgb = (h[:2], h[2:]) if len(h) == 8 else ('ff', h)
    return '#' + rgb, int(a, 16) / 255

def gradient(g, name, defs):
    stops = [(i.get(A + 'offset'), i.get(A + 'color')) for i in g.findall('item')]
    if not stops:
        parts = [g.get(A + k) for k in ('startColor', 'centerColor', 'endColor') if g.get(A + k)]
        stops = [(i / (len(parts) - 1), c) for i, c in enumerate(parts)]
    body = ''.join('<stop offset="%s" stop-color="%s" stop-opacity="%s"/>' % (o, *color(c)) for o, c in stops)
    n = lambda k, d=0: g.get(A + k, d)
    if g.get(A + 'type') == 'radial': defs.append(f'<radialGradient id="{name}" gradientUnits="userSpaceOnUse" cx="{n("centerX")}" cy="{n("centerY")}" r="{n("gradientRadius")}">{body}</radialGradient>')
    else: defs.append(f'<linearGradient id="{name}" gradientUnits="userSpaceOnUse" x1="{n("startX")}" y1="{n("startY")}" x2="{n("endX")}" y2="{n("endY")}">{body}</linearGradient>')
    return f'url(#{name})'

def svg(root):
    defs = []
    def paint(e, attr, alpha):
        for x in e.findall(AAPT):
            if x.get('name') == 'android:' + attr: return gradient(x[0], f'g{len(defs)}', defs), float(e.get(A + alpha, 1))
        v = e.get(A + attr)
        if not v: return 'none', 1
        c, a = color(v); return c, a * float(e.get(A + alpha, 1))
    def walk(e):
        out = []; clip = None
        for c in e:
            g = lambda k, d=0: float(c.get(A + k, d))
            if c.tag == 'clip-path': clip = f'c{len(defs)}'; defs.append(f'<clipPath id="{clip}"><path d="{c.get(A + "pathData")}"/></clipPath>')
            elif c.tag == 'group':
                px, py = g('pivotX'), g('pivotY')
                out.append(f'<g transform="translate({g("translateX") + px} {g("translateY") + py}) rotate({g("rotation")}) scale({g("scaleX", 1)} {g("scaleY", 1)}) translate({-px} {-py})">{walk(c)}</g>')
            elif c.tag == 'path':
                f, fa = paint(c, 'fillColor', 'fillAlpha'); s, sa = paint(c, 'strokeColor', 'strokeAlpha')
                rule = 'evenodd' if c.get(A + 'fillType') == 'evenOdd' else 'nonzero'
                out.append(f'<path d="{c.get(A + "pathData")}" fill="{f}" fill-opacity="{fa}" fill-rule="{rule}" stroke="{s}" stroke-opacity="{sa}" stroke-width="{g("strokeWidth")}" stroke-linecap="{c.get(A + "strokeLineCap", "butt")}" stroke-linejoin="{c.get(A + "strokeLineJoin", "miter")}"/>')
        t = ''.join(out)
        return f'<g clip-path="url(#{clip})">{t}</g>' if clip else t
    body = walk(root); w, h = root.get(A + 'viewportWidth'), root.get(A + 'viewportHeight')
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" width="{SIZE}" height="{SIZE}"><defs>{"".join(defs)}</defs>{body}</svg>'

def layer(ref):
    if ref.startswith('#') or 'color/' in ref:
        c, a = color(ref); return Image.new('RGBA', (SIZE, SIZE), tuple(int(c[i:i + 2], 16) for i in (1, 3, 5)) + (round(a * 255),))
    kind, name = ref[1:].split('/')
    found = [f for d in ('xxxhdpi', 'nodpi', '', 'xxhdpi') for f in (RES / (kind + ('-' + d if d else ''))).glob(name + '.*')]
    if not found: raise FileNotFoundError(ref)
    f = found[0]
    if f.suffix != '.xml': return Image.open(f).convert('RGBA').resize((SIZE, SIZE), Image.LANCZOS)
    root = ET.parse(f).getroot()
    if root.tag == 'vector': return Image.open(io.BytesIO(bytes(resvg_py.svg_to_bytes(svg_string=svg(root))))).convert('RGBA')
    if root.tag == 'bitmap': return layer(root.get(A + 'src'))
    if root.tag == 'inset': return layer(root.get(A + 'drawable'))
    if root.tag == 'shape':
        solid = root.find('solid')
        if solid is not None: return layer(solid.get(A + 'color'))
        g = root.find('gradient'); parts = [color(g.get(A + k)) for k in ('startColor', 'centerColor', 'endColor') if g.get(A + k)]
        angle = int(float(g.get(A + 'angle', 0))) % 360
        x, y = {0: (1, 0), 45: (1, -1), 90: (0, -1), 135: (-1, -1), 180: (-1, 0), 225: (-1, 1), 270: (0, 1), 315: (1, 1)}[angle]
        b = ['0', '1']; ends = lambda v: ('0', '1') if v > 0 else ('1', '0') if v < 0 else ('0', '0')
        (x1, x2), (y1, y2) = ends(x), ends(y)
        stops = ''.join(f'<stop offset="{i / (len(parts) - 1)}" stop-color="{c}" stop-opacity="{a}"/>' for i, (c, a) in enumerate(parts))
        text = f'<svg xmlns="http://www.w3.org/2000/svg" width="{SIZE}" height="{SIZE}"><linearGradient id="g" x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}">{stops}</linearGradient><rect width="{SIZE}" height="{SIZE}" fill="url(#g)"/></svg>'
        return Image.open(io.BytesIO(bytes(resvg_py.svg_to_bytes(svg_string=text)))).convert('RGBA')
    if root.tag == 'layer-list':
        out = Image.new('RGBA', (SIZE, SIZE))
        for item in root: out.alpha_composite(layer(item.get(A + 'drawable')) if item.get(A + 'drawable') else shape(item[0]))
        return out
    raise ValueError(f'{f}: {root.tag}')

def main():
    icons = pathlib.Path('ios/icons'); icons.mkdir(exist_ok=True)
    for f in sorted((RES / 'mipmap-anydpi-v26').glob('*.xml')):
        if f.stem.endswith('_round'): continue
        root = ET.parse(f).getroot(); out = Image.new('RGBA', (SIZE, SIZE), 'white')
        for part in ('background', 'foreground'): out.alpha_composite(layer(root.find(part).get(A + 'drawable')))
        edge = SIZE // 6; icon = out.crop((edge, edge, SIZE - edge, SIZE - edge)).convert('RGB')
        small = icon.resize((216, 216), Image.LANCZOS); mask = Image.new('L', (864, 864)); ImageDraw.Draw(mask).rounded_rectangle((0, 0, 863, 863), 194, fill=255)
        small.putalpha(mask.resize((216, 216), Image.LANCZOS)); small.save(icons / f'{f.stem}.webp', quality=88)
        if f.stem == 'ic_launcher': continue
        target = pathlib.Path(f'ios/app/Assets.xcassets/{f.stem}.appiconset'); target.mkdir(exist_ok=True)
        icon.quantize(256, dither=Image.Dither.NONE).save(target / 'icon.png', optimize=True)
        (target / 'Contents.json').write_text(json.dumps({'images': [{'filename': 'icon.png', 'idiom': 'universal', 'platform': 'ios', 'size': '1024x1024'}], 'info': {'author': 'xcode', 'version': 1}}, indent=2) + '\n')

if __name__ == '__main__': main()
