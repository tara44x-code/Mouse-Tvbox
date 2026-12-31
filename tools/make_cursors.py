"""Generates the original cursors shown in the app's gallery (cursors/ folder).
Run:  python3 tools/make_cursors.py
Every design here is drawn from scratch by this script."""
import colorsys, io, json, math, os, struct
from PIL import Image, ImageDraw, ImageFilter, ImageChops

OUT = os.path.join(os.path.dirname(__file__), '..', 'cursors')
S = 4            # supersampling
SIZE = 64        # final cursor size (px)
BIG = SIZE * S

# Arrow outline on a 20-unit-tall grid (same shape the app draws).
ARROW = [(0, 0), (0, 17), (4.2, 13.2), (6.9, 19.4), (9.4, 18.3), (6.7, 12.3), (12.2, 12.3)]
OX, OY, SC = 7, 5, 2.55          # offset and scale in final pixels -> tip at (7,5)


def arrow_pts(dx=0, dy=0):
    return [((OX + x * SC + dx) * S, (OY + y * SC + dy) * S) for x, y in ARROW]


def mask_of(draw_fn):
    m = Image.new('L', (BIG, BIG), 0)
    draw_fn(ImageDraw.Draw(m))
    return m


def vgradient(top, bottom):
    g = Image.new('RGBA', (BIG, BIG))
    px = g.load()
    for y in range(BIG):
        t = y / (BIG - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(4))
        for x in range(BIG):
            px[x, y] = c
    return g


def solid(color):
    return Image.new('RGBA', (BIG, BIG), color)


def layer(color_img, mask):
    out = Image.new('RGBA', (BIG, BIG), (0, 0, 0, 0))
    out.paste(color_img, (0, 0), mask)
    return out


def glow(mask, color, radius, strength=1.0):
    m = mask.filter(ImageFilter.GaussianBlur(radius * S))
    if strength != 1.0:
        m = m.point(lambda v: min(255, int(v * strength)))
    return layer(solid(color), m)


def finish(img):
    return img.resize((SIZE, SIZE), Image.LANCZOS)


def arrow_3d(top, bottom, outline, glow_color=None, alpha=255, rim=(255, 255, 255, 170)):
    body = mask_of(lambda d: d.polygon(arrow_pts(), fill=255))
    img = Image.new('RGBA', (BIG, BIG), (0, 0, 0, 0))
    shadow = mask_of(lambda d: d.polygon(arrow_pts(2.2, 2.6), fill=255)).filter(ImageFilter.GaussianBlur(2 * S))
    img = Image.alpha_composite(img, layer(solid((0, 0, 0, 120)), shadow))
    if glow_color:
        img = Image.alpha_composite(img, glow(body, glow_color, 3.2, 1.6))
    fill = vgradient(top, bottom)
    if alpha < 255:
        fill.putalpha(ImageChops.multiply(fill.getchannel('A'), Image.new('L', (BIG, BIG), alpha)))
    img = Image.alpha_composite(img, layer(fill, body))
    # inner highlight along the left edge (3D bevel)
    hl = mask_of(lambda d: d.line(arrow_pts(1.1, 2.0)[0:2], fill=255, width=int(1.3 * S)))
    hl = ImageChops.multiply(hl, body)
    img = Image.alpha_composite(img, layer(solid(rim), hl))
    # outline
    ol = mask_of(lambda d: d.polygon(arrow_pts(), outline=255, width=int(1.6 * S)))
    img = Image.alpha_composite(img, layer(solid(outline), ol))
    return finish(img), (OX, OY)


def ring_frame(t, color):
    img = Image.new('RGBA', (BIG, BIG), (0, 0, 0, 0))
    c = BIG / 2
    r = 20 * S
    arc = mask_of(lambda d: d.arc([c - r, c - r, c + r, c + r], start=t * 360, end=t * 360 + 250, fill=255, width=int(5 * S)))
    img = Image.alpha_composite(img, glow(arc, color, 3, 1.5))
    img = Image.alpha_composite(img, layer(solid(color), arc))
    dot = mask_of(lambda d: d.ellipse([c - 4 * S, c - 4 * S, c + 4 * S, c + 4 * S], fill=255))
    img = Image.alpha_composite(img, layer(solid((255, 255, 255, 255)), dot))
    return finish(img)


def pulse_frame(t, color):
    img = Image.new('RGBA', (BIG, BIG), (0, 0, 0, 0))
    c = BIG / 2
    k = 0.5 - 0.5 * math.cos(t * 2 * math.pi)
    rr = (16 + 10 * k) * S
    halo = mask_of(lambda d: d.ellipse([c - rr, c - rr, c + rr, c + rr], outline=255, width=int(2.5 * S)))
    halo = halo.point(lambda v: int(v * (1 - 0.7 * k)))
    img = Image.alpha_composite(img, glow(halo, color, 3, 1.2))
    img = Image.alpha_composite(img, layer(solid(color), halo))
    r = 7 * S
    dot = mask_of(lambda d: d.ellipse([c - r, c - r, c + r, c + r], fill=255))
    img = Image.alpha_composite(img, glow(dot, color, 4, 1.8))
    img = Image.alpha_composite(img, layer(solid((255, 255, 255, 255)), dot))
    return finish(img)


def hand():
    # Stylised pointing hand built from rounded shapes, neon outline.
    def shape(d, fill=None, outline=None, width=0):
        u = S
        parts = [
            ('r', [22, 4, 31, 34], 5),      # index finger
            ('r', [31, 20, 39, 38], 4),     # middle finger
            ('r', [38, 23, 46, 40], 4),     # ring finger
            ('r', [45, 27, 52, 42], 3.5),   # little finger
            ('r', [20, 30, 52, 56], 9),     # palm
            ('r', [11, 30, 24, 45], 6),     # thumb
        ]
        for _, box, rad in parts:
            b = [v * u for v in box]
            d.rounded_rectangle(b, radius=rad * u, fill=fill, outline=outline, width=width)
    body = mask_of(lambda d: shape(d, fill=255))
    img = Image.new('RGBA', (BIG, BIG), (0, 0, 0, 0))
    sh = body.filter(ImageFilter.GaussianBlur(2 * S)).transform((BIG, BIG), Image.AFFINE, (1, 0, -2 * S, 0, 1, -2.5 * S))
    img = Image.alpha_composite(img, layer(solid((0, 0, 0, 110)), sh))
    img = Image.alpha_composite(img, glow(body, (0, 229, 255, 255), 2.5, 1.3))
    img = Image.alpha_composite(img, layer(vgradient((255, 255, 255, 255), (200, 236, 255, 255)), body))
    ol = ImageChops.subtract(body.filter(ImageFilter.MaxFilter(7)), body)   # outline of the whole hand
    img = Image.alpha_composite(img, layer(solid((10, 40, 70, 255)), ol))
    # light creases between the fingers
    crease = mask_of(lambda d: [d.line([(x * S, 24 * S), (x * S, 36 * S)], fill=255, width=int(1.2 * S)) for x in (31, 38.5, 45.5)])
    img = Image.alpha_composite(img, layer(solid((70, 120, 160, 200)), ImageChops.multiply(crease, body)))
    return finish(img), (26, 5)


def hue_arrow(t):
    r, g, b = colorsys.hsv_to_rgb(t, 0.85, 1.0)
    c = (int(r * 255), int(g * 255), int(b * 255), 255)
    r2, g2, b2 = colorsys.hsv_to_rgb((t + 0.12) % 1, 0.95, 0.75)
    c2 = (int(r2 * 255), int(g2 * 255), int(b2 * 255), 255)
    return arrow_3d(c, c2, (20, 20, 30, 255), glow_color=c)[0]


# ---------------------------------------------------------------- file writers

def png_bytes(img):
    b = io.BytesIO()
    img.save(b, 'PNG')
    return b.getvalue()


def cur_bytes(img, hot):
    data = png_bytes(img)
    head = struct.pack('<HHH', 0, 2, 1)
    entry = struct.pack('<BBBBHHII', SIZE % 256, SIZE % 256, 0, 0, hot[0], hot[1], len(data), 6 + 16)
    return head + entry + data


def chunk(cid, data):
    return cid + struct.pack('<I', len(data)) + data + (b'\0' if len(data) % 2 else b'')


def ani_bytes(frames, hot, jiffies):
    anih = struct.pack('<9I', 36, len(frames), len(frames), 0, 0, 0, 0, jiffies, 1)
    fram = b'fram' + b''.join(chunk(b'icon', cur_bytes(f, hot)) for f in frames)
    body = b'ACON' + chunk(b'anih', anih) + chunk(b'LIST', fram)
    return b'RIFF' + struct.pack('<I', len(body)) + body


def main():
    os.makedirs(OUT, exist_ok=True)
    items = []

    def add_static(cid, name, img_hot):
        img, hot = img_hot
        open(os.path.join(OUT, cid + '.cur'), 'wb').write(cur_bytes(img, hot))
        img.save(os.path.join(OUT, cid + '.png'))
        items.append({'id': cid, 'name': name, 'file': cid + '.cur', 'preview': cid + '.png', 'animated': False})

    def add_anim(cid, name, frames, hot, jiffies):
        open(os.path.join(OUT, cid + '.ani'), 'wb').write(ani_bytes(frames, hot, jiffies))
        frames[0].save(os.path.join(OUT, cid + '.png'))
        items.append({'id': cid, 'name': name, 'file': cid + '.ani', 'preview': cid + '.png', 'animated': True})

    add_static('neon_cyan_3d', 'نيون أزرق 3D', arrow_3d((150, 250, 255, 255), (0, 150, 210, 255), (0, 30, 60, 255), (0, 229, 255, 255)))
    add_static('ice_3d', 'ثلجي 3D', arrow_3d((255, 255, 255, 255), (185, 215, 240, 255), (20, 30, 50, 255)))
    add_static('gold_3d', 'ذهبي 3D', arrow_3d((255, 240, 160, 255), (200, 130, 10, 255), (70, 40, 0, 255), (255, 200, 40, 255)))
    add_static('fire_3d', 'ناري 3D', arrow_3d((255, 220, 80, 255), (230, 30, 20, 255), (60, 0, 0, 255), (255, 80, 0, 255)))
    add_static('emerald_3d', 'زمردي 3D', arrow_3d((170, 255, 170, 255), (0, 150, 70, 255), (0, 40, 15, 255), (57, 255, 20, 255)))
    add_static('violet_3d', 'بنفسجي 3D', arrow_3d((255, 150, 240, 255), (120, 30, 220, 255), (30, 0, 50, 255), (200, 60, 255, 255)))
    add_static('carbon_3d', 'كاربون', arrow_3d((80, 85, 100, 255), (10, 10, 15, 255), (0, 229, 255, 255), (0, 229, 255, 255), rim=(150, 230, 255, 160)))
    add_static('glass', 'زجاجي', arrow_3d((255, 255, 255, 255), (220, 240, 255, 255), (255, 255, 255, 255), (120, 200, 255, 255), alpha=90))
    add_static('hand', 'يد تأشير', hand())
    add_anim('spinner', 'حلقة دوّارة', [ring_frame(i / 12, (0, 229, 255, 255)) for i in range(12)], (32, 32), 3)
    add_anim('pulse', 'نقطة نابضة', [pulse_frame(i / 12, (255, 0, 229, 255)) for i in range(12)], (32, 32), 4)
    add_anim('rainbow', 'سهم ملوّن', [hue_arrow(i / 16) for i in range(16)], (OX, OY), 5)

    old = os.path.join(OUT, 'index.json')          # keep cursors added by hand ("extra": true)
    if os.path.exists(old):
        items += [c for c in json.load(open(old, encoding='utf-8'))['cursors'] if c.get('extra')]
    with open(os.path.join(OUT, 'index.json'), 'w', encoding='utf-8') as f:
        json.dump({'version': 1, 'cursors': items}, f, ensure_ascii=False, indent=1)
    print(len(items), 'cursors written')


if __name__ == '__main__':
    main()
