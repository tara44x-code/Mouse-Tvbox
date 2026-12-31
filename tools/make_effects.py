"""Builds the effects gallery (effects/ folder): original packs drawn by this script,
plus packaging of packs supplied by the author (Froggy Fly).
Run:  python3 tools/make_effects.py [path/to/Froggy Fly Cursors]"""
import io, json, math, os, random, sys, zipfile
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.join(os.path.dirname(__file__), '..')
OUT = os.path.join(ROOT, 'effects')
SS = 3  # supersampling


class Canvas:
    def __init__(self, size):
        self.size = size
        self.big = Image.new('RGBA', (size * SS, size * SS), (0, 0, 0, 0))

    def layer(self):
        return Image.new('RGBA', self.big.size, (0, 0, 0, 0))

    def add(self, layer, blur=0):
        if blur:
            layer = layer.filter(ImageFilter.GaussianBlur(blur * SS))
        self.big = Image.alpha_composite(self.big, layer)

    def done(self):
        return self.big.resize((self.size, self.size), Image.LANCZOS)


def rgba(c, a):
    return (c[0], c[1], c[2], max(0, min(255, int(a))))


def star_pts(cx, cy, r_out, r_in, n=5, rot=0.0):
    pts = []
    for i in range(n * 2):
        r = r_out if i % 2 == 0 else r_in
        a = rot - math.pi / 2 + i * math.pi / n
        pts.append((cx + math.cos(a) * r, cy + math.sin(a) * r))
    return pts


def glow_dot(cv, x, y, r, color, alpha=255, glow=2.5):
    L = cv.layer(); d = ImageDraw.Draw(L)
    g = r * glow
    d.ellipse([(x - g) * SS, (y - g) * SS, (x + g) * SS, (y + g) * SS], fill=rgba(color, alpha * 0.55))
    cv.add(L, blur=g * 0.6)
    L = cv.layer(); d = ImageDraw.Draw(L)
    d.ellipse([(x - r) * SS, (y - r) * SS, (x + r) * SS, (y + r) * SS], fill=rgba(color, alpha))
    rr = r * 0.5
    d.ellipse([(x - rr) * SS, (y - rr) * SS, (x + rr) * SS, (y + rr) * SS], fill=(255, 255, 255, int(alpha)))
    cv.add(L)


def glint(cv, x, y, length, color, alpha, width=1.2):
    L = cv.layer(); d = ImageDraw.Draw(L)
    for dx, dy in ((1, 0), (0, 1)):
        d.line([((x - dx * length) * SS, (y - dy * length) * SS), ((x + dx * length) * SS, (y + dy * length) * SS)],
               fill=rgba(color, alpha), width=int(width * SS))
    cv.add(L, blur=0.6)
    cv.add(L)


def ring(cv, x, y, r, color, alpha, width):
    L = cv.layer(); d = ImageDraw.Draw(L)
    d.ellipse([(x - r) * SS, (y - r) * SS, (x + r) * SS, (y + r) * SS], outline=rgba(color, alpha), width=max(1, int(width * SS)))
    cv.add(L, blur=width * 1.2)
    cv.add(L)


def star(cv, x, y, r, color, alpha, rot=0.0, outline=(255, 255, 255)):
    L = cv.layer(); d = ImageDraw.Draw(L)
    d.polygon([(px * SS, py * SS) for px, py in star_pts(x, y, r * 1.5, r * 0.7, 5, rot)], fill=rgba(color, alpha * 0.5))
    cv.add(L, blur=r * 0.5)
    L = cv.layer(); d = ImageDraw.Draw(L)
    d.polygon([(px * SS, py * SS) for px, py in star_pts(x, y, r, r * 0.45, 5, rot)], fill=rgba(color, alpha),
              outline=rgba(outline, alpha * 0.8))
    cv.add(L)


CYAN, MAGENTA, GOLD, WHITE, VIOLET = (0, 229, 255), (255, 0, 229), (255, 200, 40), (255, 255, 255), (176, 38, 255)


def ease(t):
    return 1 - (1 - t) ** 3


# ---------------------------------------------------------------- pack 1: neon sparks

def neon_sparks():
    fr = {}
    fr['spark'] = []
    for i in range(12):
        t = i / 11; cv = Canvas(40)
        glow_dot(cv, 20, 20, 3.2 * (1 - 0.7 * t), CYAN, 255 * (1 - t))
        glint(cv, 20, 20, 9 * (1 - t) + 2, WHITE, 230 * (1 - t))
        fr['spark'].append(cv.done())
    fr['ember'] = []
    for i in range(12):
        t = i / 11; cv = Canvas(30)
        glow_dot(cv, 15, 15, 2.6 * (1 - 0.5 * t), MAGENTA, 255 * (1 - t))
        fr['ember'].append(cv.done())
    random.seed(7)
    rays = [(random.uniform(0, 2 * math.pi), random.uniform(0.7, 1.0)) for _ in range(12)]
    fr['burst'] = []
    for i in range(16):
        t = i / 15; e = ease(t); cv = Canvas(160)
        ring(cv, 80, 80, 8 + 52 * e, CYAN, 255 * (1 - t), 3 * (1 - t) + 1)
        for a, s in rays:
            r = 10 + 62 * e * s
            glow_dot(cv, 80 + math.cos(a) * r, 80 + math.sin(a) * r, 2.6 * (1 - t) + 0.6, WHITE if s > 0.9 else CYAN, 255 * (1 - t), 2)
        if i < 4:
            glow_dot(cv, 80, 80, 10 * (1 - i / 4), WHITE, 255, 2)
        fr['burst'].append(cv.done())
    fr['pulse'] = []
    for i in range(16):
        t = i / 15; cv = Canvas(160)
        for k in range(2):
            tt = max(0.0, min(1.0, (t - k * 0.25) / 0.75))
            if 0 < tt < 1:
                ring(cv, 80, 80, 6 + 60 * ease(tt), MAGENTA, 255 * (1 - tt), 4 * (1 - tt) + 1)
        fr['pulse'].append(cv.done())
    fr['nova'] = []
    for i in range(16):
        t = i / 15; e = ease(t); cv = Canvas(160)
        L = cv.layer(); d = ImageDraw.Draw(L)
        for k in range(8):
            a = k * math.pi / 4 + t * 0.6
            r0, r1 = 8 + 20 * e, 14 + 60 * e
            d.line([((80 + math.cos(a) * r0) * SS, (80 + math.sin(a) * r0) * SS),
                    ((80 + math.cos(a) * r1) * SS, (80 + math.sin(a) * r1) * SS)],
                   fill=rgba(GOLD, 255 * (1 - t)), width=int((3 * (1 - t) + 1) * SS))
        cv.add(L, blur=1.5); cv.add(L)
        glow_dot(cv, 80, 80, 6 * (1 - t) + 1, WHITE, 255 * (1 - t))
        fr['nova'].append(cv.done())
    fr['orb'] = []
    for i in range(24):
        t = i / 24; cv = Canvas(90)
        bob = math.sin(t * 2 * math.pi) * 4
        glow_dot(cv, 45, 45 + bob, 9 + math.sin(t * 4 * math.pi), CYAN, 235, 2.2)
        for k in range(3):
            a = t * 2 * math.pi + k * 2 * math.pi / 3
            glow_dot(cv, 45 + math.cos(a) * 24, 45 + bob + math.sin(a) * 10, 2.2, MAGENTA if k else WHITE, 230, 2)
        fr['orb'].append(cv.done())
    pack = {
        'format': 1, 'id': 'neon_sparks', 'name': 'شرار نيون',
        'trail': {'on': True, 'spacing': 12, 'max': 50, 'interval': 35, 'offset': [0, 0], 'jitter': 4, 'size': 100,
                  'pattern': [0, 0, 1],
                  'kinds': [{'frames': 'spark', 'count': 12, 'vx': [-0.8, 0.8], 'vy': [-0.4, 0.4]},
                            {'frames': 'ember', 'count': 12, 'vx': [-0.5, 0.5], 'vy': [0.6, 1.4]}]},
        'click': {'size': 100, 'left': {'frames': 'burst', 'count': 16, 'interval': 28},
                  'right': {'frames': 'pulse', 'count': 16, 'interval': 30},
                  'middle': {'frames': 'nova', 'count': 16, 'interval': 30}},
        'idle': {'on': True, 'seq': {'frames': 'orb', 'count': 24, 'interval': 60}, 'after': 5000,
                 'offset': [42, 34], 'lag': 0.2, 'size': 100},
        'follow': {'on': False, 'slides': []}}
    return pack, fr, 'burst', 6, 'شرارات زرقاء وجمر وردي، وانفجار نيون عند النقر'


# ---------------------------------------------------------------- pack 2: stars

def stars():
    fr = {}
    fr['star'] = []
    for i in range(12):
        t = i / 11; cv = Canvas(40)
        star(cv, 20, 20, 9 * (1 - 0.6 * t), GOLD, 255 * (1 - t), rot=t * 1.6)
        fr['star'].append(cv.done())
    fr['twinkle'] = []
    for i in range(12):
        t = i / 11; cv = Canvas(26)
        s = math.sin(t * math.pi)
        glint(cv, 13, 13, 2 + 8 * s, WHITE, 255 * s, 1.1)
        glow_dot(cv, 13, 13, 1.4 * s + 0.4, WHITE, 255 * s, 2)
        fr['twinkle'].append(cv.done())
    random.seed(3)
    dirs = [(k * 2 * math.pi / 9 + random.uniform(-0.15, 0.15), random.uniform(0.8, 1.0)) for k in range(9)]
    fr['starburst'] = []
    for i in range(16):
        t = i / 15; e = ease(t); cv = Canvas(160)
        for a, s in dirs:
            r = 6 + 60 * e * s
            star(cv, 80 + math.cos(a) * r, 80 + math.sin(a) * r, 7 * (1 - 0.6 * t), GOLD, 255 * (1 - t), rot=a + t * 3)
        fr['starburst'].append(cv.done())
    fr['bigstar'] = []
    for i in range(16):
        t = i / 15; cv = Canvas(160)
        sc = 0.4 + 0.9 * ease(min(1.0, t * 2.2)) - 0.25 * max(0.0, t - 0.5)
        star(cv, 80, 80, 40 * sc, (255, 220, 90), 255 * (1 - max(0.0, t - 0.45) / 0.55), rot=0.3 * t)
        fr['bigstar'].append(cv.done())
    fr['sparkle'] = []
    pts = [(60, 60), (100, 56), (80, 92), (54, 100), (106, 98)]
    for i in range(16):
        t = i / 15; cv = Canvas(160)
        for k, (x, y) in enumerate(pts):
            s = max(0.0, math.sin(min(math.pi, (t * 1.6 - k * 0.12) * math.pi)))
            glint(cv, x, y, 3 + 12 * s, WHITE, 255 * s, 1.4)
            glow_dot(cv, x, y, 2 * s + 0.3, GOLD, 255 * s)
        fr['sparkle'].append(cv.done())
    fr['moon'] = []
    for i in range(32):
        t = i / 32; cv = Canvas(96)
        L = cv.layer(); d = ImageDraw.Draw(L)
        d.ellipse([22 * SS, 22 * SS, 70 * SS, 70 * SS], fill=(255, 230, 140, 255))
        d.ellipse([36 * SS, 14 * SS, 82 * SS, 62 * SS], fill=(0, 0, 0, 0))
        cv.add(L.filter(ImageFilter.GaussianBlur(5 * SS)).point(lambda v: v) if False else L)
        Lg = cv.layer(); dg = ImageDraw.Draw(Lg)
        dg.ellipse([18 * SS, 18 * SS, 74 * SS, 74 * SS], fill=(255, 220, 120, 70))
        dg.ellipse([36 * SS, 14 * SS, 84 * SS, 62 * SS], fill=(0, 0, 0, 0))
        cv.big = Image.alpha_composite(Lg.filter(ImageFilter.GaussianBlur(4 * SS)), cv.big)
        for k, (x, y) in enumerate([(70, 24), (78, 50), (60, 76), (84, 76)]):
            s = 0.5 + 0.5 * math.sin(t * 2 * math.pi * 2 + k * 1.7)
            glint(cv, x, y, 2 + 5 * s, WHITE, 120 + 135 * s, 1)
        fr['moon'].append(cv.done())
    pack = {
        'format': 1, 'id': 'stars', 'name': 'نجوم',
        'trail': {'on': True, 'spacing': 16, 'max': 40, 'interval': 40, 'offset': [4, 6], 'jitter': 5, 'size': 100,
                  'pattern': [0, 1, 1],
                  'kinds': [{'frames': 'star', 'count': 12, 'vx': [-0.6, 0.6], 'vy': [0.2, 0.9]},
                            {'frames': 'twinkle', 'count': 12, 'vx': [-0.3, 0.3], 'vy': [-0.3, 0.3]}]},
        'click': {'size': 100, 'left': {'frames': 'starburst', 'count': 16, 'interval': 30},
                  'right': {'frames': 'bigstar', 'count': 16, 'interval': 32},
                  'middle': {'frames': 'sparkle', 'count': 16, 'interval': 35}},
        'idle': {'on': True, 'seq': {'frames': 'moon', 'count': 32, 'interval': 70}, 'after': 5000,
                 'offset': [46, 30], 'lag': 0.2, 'size': 100},
        'follow': {'on': False, 'slides': []}}
    return pack, fr, 'starburst', 5, 'نجوم ذهبية تتساقط ولمعات، وقمر وقت الوقوف'


def write_pack(pack, frames, preview_seq, preview_idx, desc, items):
    pid = pack['id']
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr(pid + '/pack.json', json.dumps(pack, ensure_ascii=False, indent=1))
        for name, imgs in frames.items():
            for i, im in enumerate(imgs, 1):
                b = io.BytesIO(); im.save(b, 'PNG')
                z.writestr('%s/frames/%s%02d.png' % (pid, name, i), b.getvalue())
    open(os.path.join(OUT, pid + '.zip'), 'wb').write(buf.getvalue())
    prev = Image.new('RGBA', (160, 160), (0, 0, 0, 0))
    prev.alpha_composite(frames[preview_seq][preview_idx])
    prev.save(os.path.join(OUT, pid + '.png'))
    items.append({'id': pid, 'name': pack['name'], 'description': desc, 'zip': pid + '.zip', 'preview': pid + '.png'})


def froggy(src, items):
    fx = os.path.join(src, 'Effects')
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED) as z:
        z.write(os.path.join(fx, 'FrogEffects.ahk'), 'Froggy Fly/Effects/FrogEffects.ahk')
        for f in sorted(os.listdir(os.path.join(fx, 'fx'))):
            z.write(os.path.join(fx, 'fx', f), 'Froggy Fly/Effects/fx/' + f)
    open(os.path.join(OUT, 'froggy_fly.zip'), 'wb').write(buf.getvalue())
    Image.open(os.path.join(fx, 'fx', 'idle07.png')).save(os.path.join(OUT, 'froggy_fly.png'))
    items.insert(0, {'id': 'froggy_fly', 'name': 'Froggy Fly 🐸',
                     'description': 'ذبان وفقاعات خلف الماوس، لسان الضفدع ونقيقه عند النقر، وضفدع يصيد وقت الوقوف',
                     'zip': 'froggy_fly.zip', 'preview': 'froggy_fly.png'})


def main():
    os.makedirs(OUT, exist_ok=True)
    items = []
    for build in (neon_sparks, stars):
        write_pack(*build(), items)
    if len(sys.argv) > 1:
        froggy(sys.argv[1], items)
    else:
        old = os.path.join(OUT, 'index.json')
        if os.path.exists(old):
            for it in json.load(open(old, encoding='utf-8'))['packs']:
                if it['id'] == 'froggy_fly':
                    items.insert(0, it)
    with open(os.path.join(OUT, 'index.json'), 'w', encoding='utf-8') as f:
        json.dump({'version': 1, 'packs': items}, f, ensure_ascii=False, indent=1)
    print(len(items), 'packs')


if __name__ == '__main__':
    main()
