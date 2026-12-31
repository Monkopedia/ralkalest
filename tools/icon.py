#!/usr/bin/env python3
"""Draws the app icon: a brushed aluminium shutter with a teal-rimmed hole. Usage: icon.py [out dir] [Sora.ttf]

With the font, which is Google Fonts' Sora, it also draws the name next to the icon.

Needs numpy, scipy and Pillow. The build doesn't run this: its results are checked in
under repack/src/main/resources/icon. The disc is found by marching rays, and its brushed look comes from
smearing the reflection of a few lamps across the grain.
"""
import pathlib, sys
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFont
from scipy.ndimage import gaussian_filter, gaussian_filter1d

N, AA = 768, 2                                   # pixels over the 72 dp that a launcher shows, and oversampling
M, ZOOM = N * AA, 1.22                           # the disc has radius 1
HOLE, RH, CHAMFER = (.24, .20), .22, .10         # the hole: where, how wide, and its sloping rim
RI, BLADES, TWIST, START = RH + CHAMFER, 3, 1.25, np.radians(20)
AL, TEAL = np.array([.90, .925, .95]), np.array([.045, .60, .545])
# The sizes Chromium has its logo in, and those with its name.
DISCS, FLATS = (16, 24, 32, 64, 128, 130, 194, 256, 260, 390), dict(flat=("#26A69A", (24, 36, 48, 72)), grey=("#3C4043", (16, 24, 32, 48)))
WORDS = [(97 * s, 22 * s, *on) for s in (1, 2) for on in (("light", "#3C4043"), ("dark", "#FFFFFF"))] + \
        [(171 * s, 32 * s, *on) for s in (1, 2) for on in (("light", "#5F6368"), ("dark", "#FFFFFF"))] + \
        [(w, h, "light", "#5F6368") for w, h in ((103, 21), (155, 32), (206, 42), (309, 63))]
DENSITIES = dict(mdpi=1, hdpi=1.5, xhdpi=2, xxhdpi=3, xxxhdpi=4)


def unit(v): return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-9)
def smax(a, b, k): h = np.clip(.5 - .5 * (a - b) / k, 0, 1); return a * (1 - h) + b * h + k * h * (1 - h)
def step(a, b, x): t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)


def lane(u, seed, scale):
    """Grain that depends only on which groove a point is in."""
    n = gaussian_filter1d(np.random.default_rng(seed).standard_normal(4096), 1.2); n /= n.std()
    i = (u * scale) % 4095; k = i.astype(int); f = i - k
    return n[k] * (1 - f) + n[(k + 1) % 4096] * f


def lamps():
    """One for each blade's grain, placed where the blade reflects it to the viewer."""
    for angle, power in ((18, .55), (-42, .42), (78, .36)):
        a = np.radians(angle + 90)
        yield unit(np.array([.42 * np.cos(a), .42 * np.sin(a), 1.])), np.cos(np.radians(20)), power


def light(d):
    x, y, z = d[..., 0], d[..., 1], d[..., 2]
    e = .10 + .16 * step(-.4, 1, y) + .05 * step(0, -1, y) + 1.35 * step(.62, .93, x * -.42 + y * .62 + z * .66)
    e = e + .75 * step(.80, .97, x * .86 + y * .08 + z * .50) + .30 * step(.86, .98, x * -.80 + y * -.35 + z * .48) + .22 * step(.55, 1, z)
    for at, edge, power in lamps(): e = e + power * step(edge - .10, min(edge + .10, 1.), d @ at)
    return e


def seams(p):
    """Distance from the hole's middle, distance to the nearest seam, and the blade."""
    x, y = p[..., 0] - HOLE[0], p[..., 1] - HOLE[1]; q = np.hypot(x, y); turn = 2 * np.pi / BLADES
    f = (np.arctan2(y, x) - TWIST * (q - RI) - START) / turn
    g = np.abs(f - np.round(f)) * turn * q / np.sqrt(1 + (q * TWIST) ** 2)
    return q, np.where(q > RI, g, 9.), (np.floor(f) % BLADES).astype(int)


def shape(p):
    q, g, _ = seams(p); e = np.minimum(g, np.abs(q - RI)); z = p[..., 2]
    disc = smax(smax(np.hypot(p[..., 0], p[..., 1]) - 1, (z + .030 * np.exp(-(e / .013) ** 2)) * .62, .035), -z - .12, .02)
    return np.maximum(disc, -np.minimum(q - RH, (q - RI - z) * .707))


def surface(p):
    """Colour, direction of the grain, roughness, grooves and how much plain light it scatters."""
    q, _, blade = seams(p); r = np.hypot(p[:, 0], p[:, 1]); a = np.radians(-20 + 180 * blade / BLADES)
    grain = np.stack([np.cos(a), np.sin(a), 0 * a], -1); across = -np.sin(a) * p[:, 0] + np.cos(a) * p[:, 1] + 3
    edge, teal = r > 1, q < RI + .004
    grain[edge] = np.stack([-p[edge, 1], p[edge, 0], 0 * r[edge]], -1)
    grain[teal] = np.stack([HOLE[1] - p[teal, 1], p[teal, 0] - HOLE[0], 0 * r[teal]], -1)
    tone = np.array([1., .74, .87])[blade]
    col = np.where(teal[:, None], TEAL * 1.5, np.where((q < RI + .02)[:, None], AL * .9, AL * tone[:, None]))
    groove = np.where(teal, .008 * lane(q, 31, 900), .026 * lane(across, 21, 800) + .015 * lane(across, 22, 220))
    return col, grain, np.where(teal, .10, .20), groove, np.where(teal, .55, .10)


def disc():
    """RGBA in linear light, at M x M."""
    g = ((np.arange(M) + .5) / M * 2 - 1) * ZOOM; x, y = np.meshgrid(g, -g)
    o = np.stack([x, y, np.full_like(x, 3.)], -1); down = np.array([0, 0, -1.])
    t = np.ones(x.shape); hit = np.zeros(x.shape, bool); live = np.ones(x.shape, bool)
    for _ in range(300):
        s = shape(o[live] + t[live][:, None] * down); t[live] += s * .5; at = np.where(live); on, off = s < 3e-4, t[live] > 6
        hit[at[0][on], at[1][on]] = True; live[at[0][on | off], at[1][on | off]] = False
        if not live.any(): break
    p = o[hit] + t[hit][:, None] * down; e = 1.2e-3 * np.eye(3)
    n = unit(np.stack([shape(p + i) - shape(p - i) for i in e], -1)); col, grain, rough, groove, matte = surface(p)
    grain = unit(grain - (grain * n).sum(-1, keepdims=True) * n); over = np.cross(n, grain); spec, w = 0, 0
    for s in np.linspace(-2.2, 2.2, 23):
        for q in (-1, 0, 1):
            m = unit(n + over * (s * rough + groove)[:, None] + grain * (q * .05))
            spec = spec + np.exp(-s * s / 2) * light(2 * (m @ -down)[:, None] * m + down); w += np.exp(-s * s / 2)
    plain = .25 + .75 * np.clip(n @ unit(np.array([-.42, .62, .66])), 0, 1); shut = np.clip(shape(p + n * .09) / .09, 0, 1) * .6 + .4
    img = np.zeros((M, M, 4)); img[hit, :3] = col * (spec / w + matte * plain)[:, None] * shut[:, None]; img[hit, 3] = 1
    return img


def plate(size, seed=1):
    """The dark brushed metal behind it, size x size."""
    r = np.random.default_rng(seed); y, x = np.mgrid[0:size, 0:size] / size; grain = 0
    for length, amount in ((9, .5), (60, .8), (260, 1.)):
        n = gaussian_filter1d(r.standard_normal((size, size)), length, axis=1); grain = grain + amount * n / n.std()
    grain /= grain.std(); fine = gaussian_filter1d(r.standard_normal((size, size)), 3, axis=1); fine /= fine.std()
    glow = lambda sx, sy: np.exp(-((x - .42 - .18 * (y - .34) + .012 * grain) / sx) ** 2 - ((y - .34 + .018 * grain) / sy) ** 2)
    spec = glow(.36, .95) + .35 * glow(1.0, 1.4); v = .085 + .36 * spec + (.0125 + .028 * spec) * grain + .006 * fine
    return ((v.mean() + (v - v.mean()) * .42) * .75)[..., None] * np.array([.965, 1., 1.035])


def layer():
    """The disc and its shadow with a clear background, N x N: colour, then how solid."""
    a = disc(); solid = a[..., 3]; x = np.clip(a[..., :3], 0, None); c = np.clip(x * (1 + x / 2.6) / (1 + x * .62), 0, 1) ** (1 / 1.55)
    soft = gaussian_filter(np.roll(np.roll(solid, int(.018 * M), 1), int(.035 * M), 0), .05 * M)
    close = gaussian_filter(np.roll(solid, int(.008 * M), 0), .012 * M)
    alpha = 1 - (1 - .62 * soft) * (1 - .35 * close) * (1 - solid); c = c * solid[..., None]
    small = lambda v: v.reshape(N, AA, N, AA, -1).mean(axis=(1, 3)); c, alpha = small(c), small(alpha)
    return c / np.maximum(alpha, 1e-6), alpha


def picture(a, seed=0):
    a = a + np.random.default_rng(seed).uniform(-.5, .5, a.shape[:2])[..., None] / 255 * (np.arange(a.shape[2]) < 3)  # or dark metal bands
    return Image.fromarray((np.clip(a, 0, 1) * 255 + .5).astype("uint8"))


def outline(cx, cy, size, gap=.075, ring=.13):
    """The one-colour version as path data: the blades, then the ring round the hole."""
    inner, out = RI + gap, []
    at = lambda q, a: np.stack([HOLE[0] + q * np.cos(a), HOLE[1] + q * np.sin(a)], -1)
    def seam(j, side):
        q = np.linspace(inner, 1.6, 400); a = START + TWIST * (q - RI) + 2 * np.pi * j / BLADES; p = at(q, a + side * gap / 2 * np.sqrt(1 + (q * TWIST) ** 2) / q)
        return p[np.hypot(*p.T) <= 1]
    def arc(p, q, mid):
        a, b = np.arctan2(*(p - mid)[::-1]), np.arctan2(*(q - mid)[::-1]); b += 2 * np.pi * (b < a)
        s = np.linspace(a, b, 32)[1:-1]; return mid + np.hypot(*(p - mid)) * np.stack([np.cos(s), np.sin(s)], -1)
    for j in range(BLADES):
        one, two = seam(j, 1), seam(j + 1, -1)
        out.append(np.concatenate([one[::12], one[-1:], arc(one[-1], two[-1], np.zeros(2)), two[::-1][::12], two[:1], arc(one[0], two[0], np.array(HOLE))[::-1]]))
    s = np.linspace(0, 2 * np.pi, 37)[:-1]; out += [at(RI, s), at(RI - ring, s)[::-1]]
    return "".join("M" + "L".join(f"{cx + size * x:.2f},{cy - size * y:.2f}" for x, y in p) + "Z" for p in out)


if __name__ == "__main__":
    to = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else pathlib.Path(__file__).parent.parent / "repack/src/main/resources/icon"); to.mkdir(parents=True, exist_ok=True)
    # A layer is 108 dp, of which the middle 72 show.
    colour, alpha = layer(); side = (N * 3 // 2 - N) // 2; full = N * 3 // 2; back = plate(full); front = np.zeros((full, full, 4))
    front[side:side + N, side:side + N] = np.concatenate([colour, alpha], -1)
    # Pictures blend by how solid they are while shrinking, or a dark edge appears.
    front = picture(front).convert("RGBa"); solid = picture(np.concatenate([back, np.ones((full, full, 1))], -1))
    whole = Image.alpha_composite(solid, front.convert("RGBA")).crop((side, side, side + N, side + N))
    g = np.hypot(*(np.mgrid[0:N, 0:N] + .5 - N / 2)); whole.putalpha(Image.fromarray((np.clip(N * .479 - g, 0, 1) * 255).astype("uint8")))
    for name, scale in DENSITIES.items():
        big, small = round(108 * scale), round(48 * scale)
        front.resize((big, big), Image.LANCZOS).convert("RGBA").save(to / f"foreground-{name}.webp", lossless=True, method=6)
        solid.convert("RGB").resize((big, big), Image.LANCZOS).save(to / f"background-{name}.webp", quality=92, method=6)
        whole.convert("RGBa").resize((small, small), Image.LANCZOS).convert("RGBA").save(to / f"whole-{name}.webp", lossless=True, method=6)
    # Chromium's one-colour layer is 90 units wide, with its logo in the middle 36.
    (to / "outline.txt").write_text(outline(45, 45, 18) + "\n")
    # For the logos inside the app: the disc alone, the one-colour version and the name.
    edge = np.clip(N / ZOOM / 2 - g, 0, 1)[..., None]; bare = picture(np.concatenate([colour, np.minimum(alpha, edge)], -1))
    half = round(N / ZOOM / 2) + 1; bare = bare.crop((N // 2 - half, N // 2 - half, N // 2 + half, N // 2 + half)).convert("RGBa")
    disc_at = lambda size: bare.resize((size, size), Image.LANCZOS).convert("RGBA")
    for size in DISCS: disc_at(size).save(to / f"disc-{size}.png", optimize=True)
    for name, (ink, sizes) in FLATS.items():
        for size in sizes:
            big = Image.new("L", (size * 16, size * 16)); half = size * 8
            for part in outline(half, half, half * 5 / 6).split("Z")[:-1]:
                one = Image.new("L", big.size); ImageDraw.Draw(one).polygon([tuple(map(float, p.split(","))) for p in part[1:].split("L")], fill=255)
                big = ImageChops.difference(big, one)    # the ring's inside is a part of its own
            flat = Image.new("RGBA", (size, size), ink); flat.putalpha(big.resize((size, size), Image.LANCZOS)); flat.save(to / f"{name}-{size}.png", optimize=True)
    for W, H, on, ink in WORDS if len(sys.argv) > 2 else ():
        side, over = round(H * .92), 4; left = side + round(H * .22); font = ImageFont.truetype(sys.argv[2], 100); font.set_variation_by_axes([600])
        font = font.font_variant(size=100 * (W - left - 1) * over / font.getlength("Ralkalest")); font.set_variation_by_axes([600])
        text = Image.new("L", (W * over, H * over)); ImageDraw.Draw(text).text((left * over, H * over * .5), "Ralkalest", 255, font, "lm")
        word = Image.new("RGBA", (W, H), ink); word.putalpha(text.resize((W, H), Image.LANCZOS)); word.alpha_composite(disc_at(side), (0, (H - side) // 2))
        word.save(to / f"name-{W}-{on}.png", optimize=True)
