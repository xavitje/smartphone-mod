"""Concept v2: smooth 128px textures (8 px per model unit), drawn at 4x and downsampled."""
import random, sys, math
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops
OUT = sys.argv[1]; FD = sys.argv[2]
SS = 4; N = 128; W = N * SS          # supersampled canvas
U = 8 * SS                            # one model unit on the supersampled canvas
random.seed(3)
def font(w, size): return ImageFont.truetype(f"{FD}/fonts/figtree-{w}.ttf", int(size * SS))
def rgb(h, a=255): h = h.lstrip('#'); return (int(h[:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)
def canvas(c=(0, 0, 0, 0)): return Image.new('RGBA', (W, W), c)
def vgrad(w, h, top, bot):
    g = Image.new('RGBA', (w, h)); d = ImageDraw.Draw(g)
    for y in range(h):
        t = y / max(1, h - 1); d.line([(0, y), (w, y)], fill=tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(4)))
    return g
def hgrad(w, h, l, r):
    return vgrad(h, w, l, r).rotate(90, expand=True).transpose(Image.FLIP_TOP_BOTTOM)
def brushed(base, amp=6, vertical=True):
    im = Image.new('RGBA', (W, W), base); px = im.load()
    line = [random.gauss(0, amp) for _ in range(W)]
    for a in range(W):
        for b in range(0, W, 1):
            x, y = (a, b) if vertical else (b, a)
            n = line[a] + random.gauss(0, 1.2)
            c = px[x, y]; px[x, y] = tuple(max(0, min(255, int(c[i] + n))) for i in range(3)) + (255,)
    return im.filter(ImageFilter.GaussianBlur(1.2 * SS if not vertical else 0.6 * SS))
class Blend:
    """Draws each shape on its own layer and alpha-composites it, so translucent fills blend."""
    def __init__(self, im): self.im = im
    def __getattr__(self, name):
        def call(*a, **k):
            layer = Image.new('RGBA', self.im.size, (0, 0, 0, 0))
            getattr(ImageDraw.Draw(layer), name)(*a, **k)
            self.im.alpha_composite(layer)
        return call
def rr(d, box, r, **kw): d.rounded_rectangle([v * U if isinstance(v, (int, float)) else v for v in box], radius=r * U, **kw)
def shadowed(base, box, r, depth=0.25, fill=None):
    """Inset (recessed) rounded rect with soft inner shadow."""
    x0, y0, x1, y1 = [v * U for v in box]
    m = Image.new('L', (W, W), 0); ImageDraw.Draw(m).rounded_rectangle([x0, y0, x1, y1], radius=r * U, fill=255)
    if fill is not None:
        layer = Image.new('RGBA', (W, W), fill); base.paste(layer, (0, 0), m)
    sh = Image.new('L', (W, W), 0); ImageDraw.Draw(sh).rounded_rectangle([x0, y0 + depth * U, x1, y1 + depth * U], radius=r * U, fill=255)
    inner = ImageChops.subtract(m, sh).filter(ImageFilter.GaussianBlur(0.25 * U))
    base.paste(Image.new('RGBA', (W, W), (0, 0, 0, 200)), (0, 0), inner)
    hl = ImageChops.subtract(m, ImageChops.offset(m, 0, -int(0.12 * U))).filter(ImageFilter.GaussianBlur(0.06 * U))
    base.paste(Image.new('RGBA', (W, W), (255, 255, 255, 40)), (0, 0), ImageChops.subtract(ImageChops.offset(m, 0, int(0.1 * U)), m).filter(ImageFilter.GaussianBlur(0.05 * U)))
    return base
def glow(base, box, color, r=0.2, radius=0.5):
    g = Image.new('RGBA', (W, W), (0, 0, 0, 0)); ImageDraw.Draw(g).rounded_rectangle([v * U for v in box], radius=r * U, fill=color)
    base.alpha_composite(g.filter(ImageFilter.GaussianBlur(radius * U))); base.alpha_composite(g)
def text(d, xy, s, f, fill, anchor='la'): d.text((xy[0] * U, xy[1] * U), s, font=f, fill=fill, anchor=anchor)
def diamond(d, cx, cy, r, fill):
    d.polygon([(cx * U, (cy - r) * U), ((cx + r * .8) * U, cy * U), (cx * U, (cy + r) * U), ((cx - r * .8) * U, cy * U)], fill=fill)
def save(im, n): im.resize((N, N), Image.LANCZOS).save(f"{OUT}/{n}.png")


ORANGE = rgb('#ff9f0a'); ORANGE_HI = rgb('#ffc34d')

def frame_base(col='#30353e'):
    fr = brushed(rgb(col), amp=3); fr.alpha_composite(vgrad(W, W, (255, 255, 255, 22), (0, 0, 0, 30))); return fr

# ---------- side: anthracite with soft vents, an orange light strip near the front and the redstone contacts
def side(on):
    sd = frame_base('#2b2f36'); d = Blend(sd)
    for i in range(5):
        y = 2.2 + i * 1.0
        shadowed(sd, (7.0, y, 13.6, y + 0.45), 0.22, fill=rgb('#0d0f12'))
    strip = ORANGE if on else rgb('#4a3a22')
    if on: glow(sd, (1.0, 1.2, 1.6, 14.8), strip, r=0.3, radius=0.45)
    else: rr(d, (1.0, 1.2, 1.6, 14.8), 0.3, fill=strip)
    for x in (5.4, 9.0):
        shadowed(sd, (x, 11.6, x + 2.4, 13.8), 0.45, fill=rgb('#7a4a2a'))
        rr(d, (x + 0.55, 12.15, x + 1.85, 13.25), 0.3, fill=rgb('#ff3b30') if on else rgb('#6e1a16'))
    return sd

# ---------- top: brushed plate with a recessed ring LED in the middle
def top(on):
    tp = brushed(rgb('#2a2e35'), amp=3)
    shadowed(tp, (4.6, 4.6, 11.4, 11.4), 3.4, fill=rgb('#121418'))
    d = Blend(tp)
    if on:
        g = Image.new('RGBA', (W, W), (0, 0, 0, 0)); gd = ImageDraw.Draw(g)
        gd.ellipse([5.4 * U, 5.4 * U, 10.6 * U, 10.6 * U], outline=ORANGE, width=int(0.6 * U))
        tp.alpha_composite(g.filter(ImageFilter.GaussianBlur(0.5 * U))); tp.alpha_composite(g)
    else:
        d.ellipse([5.4 * U, 5.4 * U, 10.6 * U, 10.6 * U], outline=rgb('#3a3f47'), width=int(0.6 * U))
    return tp

# ---------- front display (14 x 14): dark glass, Home header, a big iOS-style switch; name + state are drawn live
def front(on, name):
    dp = canvas(); dp.alpha_composite(vgrad(W, W, rgb('#1d1710') if on else rgb('#14161a'), rgb('#0a0b0d')))
    d = Blend(dp)
    hx, hy = 1.0, 0.9
    d.polygon([((hx - 0.15) * U, (hy + 0.85) * U), ((hx + 0.85) * U, (hy - 0.05) * U), ((hx + 1.85) * U, (hy + 0.85) * U)], fill=ORANGE)
    rr(d, (hx + 0.2, hy + 0.75, hx + 1.5, hy + 1.75), 0.1, fill=ORANGE)
    rr(d, (hx + 0.65, hy + 1.15, hx + 1.05, hy + 1.75), 0.05, fill=rgb('#1d1710') if on else rgb('#14161a'))
    text(d, (3.1, 1.25), "Home", font('700', 6.5), (255, 255, 255, 235), 'lm')
    for i, rad in enumerate((0.4, 0.75, 1.1)):
        cx, cy = 12.6 * U, 1.9 * U
        d.arc([cx - rad * U, cy - rad * U, cx + rad * U, cy + rad * U], 225, 315,
              fill=(255, 255, 255, 200 if on or i == 0 else 90), width=int(0.18 * U))
    x0, y0, x1, y1 = 2.6, 4.2, 11.4, 8.4
    track = ORANGE if on else rgb('#3a3d44')
    if on: glow(dp, (x0, y0, x1, y1), (255, 159, 10, 120), r=2.1, radius=0.9)
    rr(d, (x0, y0, x1, y1), 2.1, fill=track)
    kx = x1 - 4.0 if on else x0 + 0.2
    sh = Image.new('RGBA', (W, W), (0, 0, 0, 0)); ImageDraw.Draw(sh).ellipse([kx * U, (y0 + 0.35) * U, (kx + 3.8) * U, (y1 - 0.05) * U], fill=(0, 0, 0, 110))
    dp.alpha_composite(sh.filter(ImageFilter.GaussianBlur(0.3 * U)))
    d.ellipse([kx * U, (y0 + 0.2) * U, (kx + 3.8) * U, (y1 - 0.2) * U], fill=(255, 255, 255, 255))
    cx, cy = (kx + 1.9) * U, (y0 + y1) / 2 * U
    pc = ORANGE if on else rgb('#8e8e93')
    d.arc([cx - 0.9 * U, cy - 0.9 * U, cx + 0.9 * U, cy + 0.9 * U], -60, 240, fill=pc, width=int(0.28 * U))
    d.line([(cx, cy - 1.15 * U), (cx, cy - 0.15 * U)], fill=pc, width=int(0.3 * U))
    # a faint line where the live name sits
    d.rectangle([2.0 * U, 12.9 * U, 12.0 * U, 12.95 * U], fill=(255, 255, 255, 18))
    if name:
        text(d, (7.0, 10.6), name, font('700', 6.2), (255, 255, 255, 240), 'mm')
    ref = Image.new('L', (W, W), 0); ImageDraw.Draw(ref).polygon([(0, 0), (7 * U, 0), (3 * U, 14 * U), (0, 14 * U)], fill=14)
    dp.paste(Image.new('RGBA', (W, W), (255, 255, 255, 255)), (0, 0), ref)
    return dp

NAME = sys.argv[3] if len(sys.argv) > 3 else ''
for on in (False, True):
    sfx = 'on' if on else 'off'
    save(side(on), f'smart_side_{sfx}')
    save(top(on), f'smart_top_{sfx}')
    save(front(on, NAME), f'smart_front_{sfx}')
fr = frame_base(); d = Blend(fr); d.rectangle([0, 0, W, int(0.25 * U)], fill=(255, 255, 255, 40)); save(fr, 'smart_frame')
print('ok')
