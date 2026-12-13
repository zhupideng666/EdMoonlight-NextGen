import math, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops
OUT = sys.argv[1]
TILT = math.radians(-14)
SS = 4

def rot(p):
    u, v = p
    c, s = math.cos(TILT), math.sin(TILT)
    return (u * c - v * s, u * s + v * c)

def bez(p0, p1, p2, p3, n=40):
    return [tuple((1-t)**3*a + 3*(1-t)**2*t*b + 3*(1-t)*t*t*c + t**3*d for a, b, c, d in zip(p0, p1, p2, p3))
            for t in (i / n for i in range(n + 1))]

# ---- hat geometry in moon-radius units, origin = moon centre, y down ----
L, R = (-0.62, -0.80), (0.62, -0.80)
peak = (0.10, -1.66)
tipc = (0.84, -1.17)
outer = bez(L, (-0.48, -1.18), (-0.25, -1.62), peak) + bez(peak, (0.42, -1.72), (0.70, -1.50), (0.80, -1.28))[1:]
inner = bez((0.70, -1.24), (0.58, -1.42), (0.42, -1.44), (0.30, -1.30)) + bez((0.30, -1.30), (0.40, -1.10), (0.56, -0.95), R)[1:]
body = outer + inner + [(0.62, -0.70), (-0.62, -0.70)]
fold = bez((0.30, -1.30), (0.36, -1.50), (0.55, -1.52), (0.80, -1.28)) + bez((0.70, -1.24), (0.58, -1.42), (0.42, -1.44), (0.30, -1.30))
band = bez((-0.72, -0.76), (-0.30, -0.86), (0.30, -0.86), (0.72, -0.76))
FUR_R = 0.13
POM_R = 0.16

pts = [rot(p) for p in body + band] + [rot(tipc)]
pad = 0.22
x0 = min(p[0] for p in pts) - pad; x1 = max(p[0] for p in pts) + pad
y0 = min(p[1] for p in pts) - pad; y1 = max(p[1] for p in pts) + pad
size = max(x1 - x0, y1 - y0)
print("HAT box (r units): x0=%.4f y0=%.4f size=%.4f" % (x0, y0, size))

def make_hat(px):
    W = px * SS
    k = W / size
    P = lambda p: ((rot(p)[0] - x0) * k, (rot(p)[1] - y0) * k)
    def mask_poly(poly):
        m = Image.new("L", (W, W), 0); ImageDraw.Draw(m).polygon([P(p) for p in poly], fill=255); return m
    def mask_circles(cs, r):
        m = Image.new("L", (W, W), 0); d = ImageDraw.Draw(m)
        for c in cs:
            x, y = P(c); rr = r * k; d.ellipse((x - rr, y - rr, x + rr, y + rr), fill=255)
        return m
    def grad(c0, c1, a=(0, 0), b=(1, 0)):
        # linear gradient between two points in hat-local space
        g = Image.new("RGBA", (W, W))
        ax, ay = P(a); bx, by = P(b); dx, dy = bx - ax, by - ay; ll = dx * dx + dy * dy
        small = 128; gs = Image.new("RGBA", (small, small)); px_ = gs.load()
        for j in range(small):
            for i in range(small):
                X = (i + 0.5) / small * W; Y = (j + 0.5) / small * W
                t = max(0.0, min(1.0, ((X - ax) * dx + (Y - ay) * dy) / ll))
                px_[i, j] = tuple(int(c0[n] + (c1[n] - c0[n]) * t) for n in range(4))
        return gs.resize((W, W), Image.BILINEAR)
    img = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    def paint(layer, mask):
        img.paste(Image.alpha_composite(Image.new("RGBA", (W, W)), layer), (0, 0), mask)
    # soft contact shadow of the fur on the moon
    sh = mask_circles(bez((-0.66, -0.68), (-0.3, -0.76), (0.3, -0.76), (0.66, -0.68)), FUR_R * 0.9).filter(ImageFilter.GaussianBlur(0.06 * k))
    shadow = Image.new("RGBA", (W, W), (40, 30, 60, 0)); shadow.putalpha(sh.point(lambda a: a * 0.45))
    img = Image.alpha_composite(img, shadow)
    # body: red, lit from upper left
    paint(grad((236, 70, 78, 255), (150, 22, 40, 255), (-0.6, -1.5), (0.6, -0.9)), mask_poly(body))
    paint(grad((150, 22, 40, 255), (110, 14, 30, 255), (0.3, -1.4), (0.8, -1.2)), mask_poly(fold))
    # highlight streak on the left of the cone
    hl = mask_poly(bez((-0.50, -0.86), (-0.38, -1.20), (-0.20, -1.50), (0.02, -1.60)) + bez((0.02, -1.60), (-0.12, -1.42), (-0.28, -1.15), (-0.34, -0.86))).filter(ImageFilter.GaussianBlur(0.05 * k))
    hlL = Image.new("RGBA", (W, W), (255, 170, 170, 0)); hlL.putalpha(hl.point(lambda a: a * 0.35)); img = Image.alpha_composite(img, hlL)
    # fur band: fluffy capsule
    fur = mask_circles(band, FUR_R)
    fluff = [(band[i][0] + 0.03 * math.sin(i * 2.3), band[i][1] + 0.03 * math.cos(i * 1.7)) for i in range(0, len(band), 3)]
    fur = ImageChops.lighter(fur, mask_circles(fluff, FUR_R * 0.92))
    furc = grad((255, 253, 248, 255), (214, 210, 222, 255), (0, -0.92), (0, -0.66))
    img.paste(furc, (0, 0), fur)
    # pompom
    pomm = mask_circles([tipc], POM_R)
    pomm = ImageChops.lighter(pomm, mask_circles([(tipc[0] + POM_R * 0.8 * math.cos(a), tipc[1] + POM_R * 0.8 * math.sin(a)) for a in [i * math.pi / 4 for i in range(8)]], POM_R * 0.32))
    img.paste(grad((255, 254, 250, 255), (205, 200, 215, 255), (tipc[0] - 0.12, tipc[1] - 0.12), (tipc[0] + 0.14, tipc[1] + 0.14)), (0, 0), pomm)
    return img.resize((px, px), Image.LANCZOS)

for px in (512, 256, 128):
    make_hat(px).save(f"{OUT}/hat_{px}.png")

def snowflake(px):
    W = px * SS; c = W / 2; R = W * 0.44; w = max(1, int(W * 0.07))
    img = Image.new("RGBA", (W, W), (0, 0, 0, 0)); d = ImageDraw.Draw(img); col = (255, 255, 255, 255)
    for i in range(6):
        a = i * math.pi / 3 - math.pi / 2
        ex, ey = c + R * math.cos(a), c + R * math.sin(a)
        d.line((c, c, ex, ey), fill=col, width=w)
        d.ellipse((ex - w / 2, ey - w / 2, ex + w / 2, ey + w / 2), fill=col)
        for f, bl in ((0.55, 0.30), (0.78, 0.2)):
            bx, by = c + R * f * math.cos(a), c + R * f * math.sin(a)
            for s in (-1, 1):
                b = a + s * math.pi / 4
                d.line((bx, by, bx + R * bl * math.cos(b), by + R * bl * math.sin(b)), fill=col, width=w)
    d.ellipse((c - w, c - w, c + w, c + w), fill=col)
    return img.resize((px, px), Image.LANCZOS)
for px in (64, 32):
    snowflake(px).save(f"{OUT}/snowflake_{px}.png")
