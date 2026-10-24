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

GRAPH = rgb('#2a2f37'); ALU = rgb('#b9c1cc'); BLUE = rgb('#3d7bff'); TEAL = rgb('#2ee6c8')

# ---------- ATM side / body: satin anthracite, soft top light, rounded front edge highlight
side = brushed(GRAPH, amp=3)
side.alpha_composite(vgrad(W, W, (255, 255, 255, 18), (0, 0, 0, 30)))
d = Blend(side)
d.rectangle([0, 0, int(0.18 * U), W], fill=(255, 255, 255, 34))
d.rectangle([W - int(0.12 * U), 0, W, W], fill=(0, 0, 0, 60))
save(side, 'atm_side')

trim = brushed(ALU, amp=4, vertical=False)
trim.alpha_composite(vgrad(W, W, (255, 255, 255, 60), (0, 0, 0, 40)))
save(trim, 'atm_trim')

# ---------- ATM lower front (uv 1..15 x 0..15): dispenser, card reader, contactless, brand
lf = brushed(GRAPH, amp=3); lf.alpha_composite(vgrad(W, W, (255, 255, 255, 14), (0, 0, 0, 36)))
d = Blend(lf)
shadowed(lf, (3.2, 1.6, 12.8, 4.4), 0.6, fill=rgb('#14171c'))                         # cash dispenser
rr(d, (3.6, 2.7, 12.4, 3.1), 0.2, fill=rgb('#050608'))
rr(d, (3.2, 4.0, 12.8, 4.4), 0.2, fill=rgb('#9aa3af'))
shadowed(lf, (9.4, 6.0, 13.2, 9.2), 0.5, fill=rgb('#1a1e24'))                          # card reader
rr(d, (9.9, 7.3, 12.7, 7.7), 0.15, fill=rgb('#050608'))
glow(lf, (12.2, 6.4, 12.8, 6.9), rgb('#39d98a'), r=0.25, radius=0.35)
for i, rad in enumerate((0.55, 0.9, 1.25)):                                             # contactless arcs
    cx, cy = 5.0 * U, 7.6 * U
    d.arc([cx - rad * U, cy - rad * U, cx + rad * U, cy + rad * U], -50, 50, fill=(200, 210, 225, 200), width=int(0.16 * U))
shadowed(lf, (2.6, 9.6, 7.4, 10.2), 0.25, fill=rgb('#0b0d10'))                          # receipt slot
diamond(d, 3.4, 12.6, 0.45, (120, 200, 255, 230)); text(d, (8.3, 12.6), "Smartphone Bank", font('600', 6.5), (205, 215, 230, 230), 'mm')
save(lf, 'atm_lower')

# ---------- keypad (12 x 4)
kp = canvas(rgb('#1b1f25')); d = Blend(kp)
kp.alpha_composite(vgrad(W, W, (255, 255, 255, 10), (0, 0, 0, 30)))
for r in range(3):
    for c in range(4):
        x, y = 0.5 + c * 1.9, 0.35 + r * 1.15
        rr(d, (x, y, x + 1.6, y + 0.9), 0.22, fill=rgb('#d9dee6'))
        rr(d, (x, y + 0.7, x + 1.6, y + 0.9), 0.15, fill=rgb('#9ea6b2'))
for i, col in enumerate(('#39d98a', '#f2c94c', '#ff5d5d')):
    x, y = 8.3, 0.35 + i * 1.15
    rr(d, (x, y, x + 3.2, y + 0.9), 0.22, fill=rgb(col)); rr(d, (x, y + 0.7, x + 3.2, y + 0.9), 0.15, fill=tuple(int(v * .78) for v in rgb(col)[:3]) + (255,))
save(kp, 'atm_keypad')

# ---------- screen (12 x 9), same look as the Bank app
sc = canvas(rgb('#0b1020')); d = Blend(sc)
sc.alpha_composite(vgrad(W, W, rgb('#121a33'), rgb('#070a14')))
text(d, (0.6, 0.55), "Bank", font('700', 9), (255, 255, 255, 255))
card = hgrad(int(10.8 * U), int(3.6 * U), rgb('#2f62e0'), rgb('#7a3fd0'))
cm = Image.new('L', card.size, 0); ImageDraw.Draw(cm).rounded_rectangle([0, 0, card.size[0] - 1, card.size[1] - 1], radius=int(0.7 * U), fill=255)
sc.paste(card, (int(0.6 * U), int(2.1 * U)), cm)
diamond(d, 1.75, 4.55, 0.6, (140, 230, 255, 255))  # the amount is drawn live by AtmRenderer
for i, (lbl, fg, bg) in enumerate((("Storten", (20, 30, 60, 255), (255, 255, 255, 255)), ("Opnemen", (255, 255, 255, 255), (255, 255, 255, 50)))):
    x = 0.6 + i * 5.5
    rr(d, (x, 6.4, x + 5.3, 8.1), 0.8, fill=bg)  # labels drawn live (translated)
# glass reflection
ref = Image.new('L', (W, W), 0); ImageDraw.Draw(ref).polygon([(0, 0), (6 * U, 0), (2.5 * U, 9 * U), (0, 9 * U)], fill=22)
sc.paste(Image.new('RGBA', (W, W), (255, 255, 255, 255)), (0, 0), ref)
save(sc, 'atm_screen')

# ---------- header band (14 x 2) emissive
hd = canvas(); hd.alpha_composite(hgrad(W, W, rgb('#2a5be0'), rgb('#4d8bff')))
hd.alpha_composite(vgrad(W, W, (255, 255, 255, 50), (0, 0, 0, 30)))
d = Blend(hd)
diamond(d, 5.4, 1.0, 0.55, (255, 255, 255, 255)); text(d, (7.6, 1.0), "BANK", font('700', 9), (255, 255, 255, 255), 'mm')
save(hd, 'atm_header')

acc = canvas(BLUE); acc.alpha_composite(hgrad(W, W, (255, 255, 255, 0), (255, 255, 255, 90))); save(acc, 'atm_accent')

# ---------- Storage hub
fr = brushed(rgb('#30353e'), amp=3); fr.alpha_composite(vgrad(W, W, (255, 255, 255, 22), (0, 0, 0, 30)))
d = Blend(fr); d.rectangle([0, 0, W, int(0.25 * U)], fill=(255, 255, 255, 40))
save(fr, 'hub_frame')

hs = canvas(rgb('#262a31')); d = Blend(hs)
for i in range(10):                                         # smooth heatsink fins
    y = (0.9 + i * 1.45) * U
    fin = vgrad(W, int(0.9 * U), rgb('#4a515c'), rgb('#22262c'))
    hs.alpha_composite(fin, (0, int(y)))
    d.line([(0, y + 0.9 * U), (W, y + 0.9 * U)], fill=(0, 0, 0, 120), width=int(0.15 * U))
for i in range(3): glow(hs, (13.6, 2 + i * 0.9, 14.2, 2.4 + i * 0.9), TEAL if i < 2 else rgb('#1b5a51'), r=0.2, radius=0.2)
save(hs, 'hub_side')

tp = brushed(rgb('#2a2e35'), amp=3); d = Blend(tp)
for i in range(6):
    y = 1.4 + i * 2.3
    for x0, x1 in ((1.4, 5.2), (10.8, 14.6)):
        shadowed(tp, (x0, y, x1, y + 0.9), 0.45, fill=rgb('#0c0e11'))
shadowed(tp, (5.6, 5.6, 10.4, 10.4), 0.9, fill=rgb('#16191e'))
save(tp, 'hub_top')

# display (14 x 14): dark glass, 3x3 tiles with real item icons and counts, capacity bar
dp = canvas(); dp.alpha_composite(vgrad(W, W, rgb('#0f1a1f'), rgb('#070b0e'))); d = Blend(dp)
items = [('diamond', '1,2k'), ('gold_ingot', '873'), ('emerald', '642'), ('iron_ingot', '3,4k'), ('redstone', '2,1k'), ('lapis_lazuli', '388'),
         ('coal', '5,0k'), ('copper_ingot', '1,9k'), ('ender_pearl', '96')]
for i, (it, n) in enumerate(items):
    x, y = 0.8 + (i % 3) * 4.2, 2.0 + (i // 3) * 3.55
    rr(d, (x, y, x + 3.9, y + 3.25), 0.55, fill=(255, 255, 255, 18))
    pass  # items and counts are drawn live by StorageHubRenderer
rr(d, (0.8, 12.9, 13.2, 13.45), 0.27, fill=(46, 230, 200, 50))
ref = Image.new('L', (W, W), 0); ImageDraw.Draw(ref).polygon([(0, 0), (7 * U, 0), (3 * U, 14 * U), (0, 14 * U)], fill=16)
dp.paste(Image.new('RGBA', (W, W), (255, 255, 255, 255)), (0, 0), ref)
save(dp, 'hub_display')

bc = canvas(); bc.alpha_composite(vgrad(W, W, rgb('#bafff3'), TEAL)); save(bc, 'hub_beacon')
print('ok')
