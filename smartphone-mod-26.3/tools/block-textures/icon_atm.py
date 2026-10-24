from PIL import Image, ImageDraw, ImageFilter
import sys
S = 16; W = 64 * S
im = Image.new('RGBA', (W, W), (0, 0, 0, 0))
def layer(fn):
    l = Image.new('RGBA', (W, W), (0, 0, 0, 0)); fn(ImageDraw.Draw(l)); im.alpha_composite(l)
def u(v): return int(v * S)
# soft shadow
sh = Image.new('RGBA', (W, W), (0, 0, 0, 0)); ImageDraw.Draw(sh).rounded_rectangle([u(16), u(56), u(50), u(62)], u(3), fill=(0, 0, 0, 110))
im.alpha_composite(sh.filter(ImageFilter.GaussianBlur(u(1.5))))
layer(lambda d: d.rounded_rectangle([u(15), u(58), u(49), u(62)], u(1.5), fill=(185, 193, 204, 255)))      # plinth
layer(lambda d: d.rounded_rectangle([u(17), u(4), u(47), u(59)], u(3), fill=(42, 47, 55, 255)))           # body
layer(lambda d: d.rounded_rectangle([u(17), u(3), u(47), u(9)], u(2.5), fill=(61, 123, 255, 255)))         # header
layer(lambda d: d.polygon([(u(32), u(4.6)), (u(33.4), u(6)), (u(32), u(7.4)), (u(30.6), u(6))], fill=(255, 255, 255, 255)))
layer(lambda d: d.rounded_rectangle([u(19.5), u(12), u(44.5), u(30)], u(2), fill=(14, 22, 44, 255)))       # screen
def card(d):
    for i in range(int(u(23))):
        t = i / u(23); c = (int(47 + 75 * t), int(98 - 35 * t), int(224 - 16 * t), 255)
        d.line([(u(21) + i, u(15)), (u(21) + i, u(22))], fill=c)
layer(card)
layer(lambda d: d.rounded_rectangle([u(21), u(24.5), u(31.5), u(27.5)], u(1.5), fill=(255, 255, 255, 255)))
layer(lambda d: d.rounded_rectangle([u(32.5), u(24.5), u(43), u(27.5)], u(1.5), fill=(255, 255, 255, 70)))
layer(lambda d: d.rounded_rectangle([u(19), u(32), u(45), u(36)], u(1), fill=(201, 207, 216, 255)))        # keypad
layer(lambda d: d.rounded_rectangle([u(22), u(40), u(42), u(44)], u(1.5), fill=(15, 17, 21, 255)))         # cash slot
layer(lambda d: d.rounded_rectangle([u(36), u(47), u(43), u(52)], u(1.2), fill=(26, 30, 36, 255)))         # card reader
layer(lambda d: d.ellipse([u(41.4), u(47.6), u(42.6), u(48.8)], fill=(57, 217, 138, 255)))
for x in (17, 46):
    layer(lambda d, x=x: d.rectangle([u(x), u(9), u(x + 1), u(57)], fill=(61, 123, 255, 255)))
im.resize((64, 64), Image.LANCZOS).save(sys.argv[1])
