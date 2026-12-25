"""Draws the four nick badges (art/badge_*.png) from the shape of the KitsuTube icon.

    python art/make_badges.py
"""
import os
from PIL import Image, ImageChops, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
SIZE = 192  # the badges are shown at about 20 dp, so this is plenty even on dense screens
SCALE = 4   # drawn large, then reduced, for smooth edges


def shape():
    """The icon's scalloped play button: its mask, and the triangle cut out of it."""
    art = Image.open(os.path.join(HERE, "badge_shape.png")).convert("RGBA")
    solid = art.getchannel("A").point(lambda a: 255 if a > 128 else 0)
    box = solid.getbbox()
    solid = solid.crop(box)
    # what the outside cannot reach is the triangle: fill from the corner and see what is left
    outside = Image.new("L", (solid.width + 2, solid.height + 2), 0)
    outside.paste(solid, (1, 1))
    ImageDraw.floodfill(outside, (0, 0), 128)
    outside = outside.crop((1, 1, solid.width + 1, solid.height + 1))
    whole = outside.point(lambda v: 0 if v == 128 else 255)
    triangle = ImageChops.subtract(whole, solid)
    return whole, triangle


def crown(draw, left, top, width, height):
    """A small gold crown: three points, a band, jewels."""
    x = lambda f: left + width * f
    y = lambda f: top + height * f
    body = [(x(0.00), y(1.00)), (x(0.00), y(0.30)), (x(0.25), y(0.62)), (x(0.50), y(0.00)),
            (x(0.75), y(0.62)), (x(1.00), y(0.30)), (x(1.00), y(1.00))]
    draw.polygon(body, fill=(255, 196, 38, 255), outline=(176, 108, 0, 255), width=int(SCALE * 1.6))
    draw.rectangle([x(0.00), y(0.74), x(1.00), y(1.00)], fill=(255, 168, 0, 255),
                   outline=(176, 108, 0, 255), width=int(SCALE * 1.6))
    for f, c in ((0.0, (255, 255, 255, 255)), (0.5, (255, 255, 255, 255)), (1.0, (255, 255, 255, 255))):
        r = width * 0.075
        draw.ellipse([x(f) - r, y(0.0 if f == 0.5 else 0.30) - r, x(f) + r, y(0.0 if f == 0.5 else 0.30) + r],
                     fill=c, outline=(176, 108, 0, 255), width=SCALE)
    for f, c in ((0.22, (229, 57, 53, 255)), (0.5, (66, 133, 244, 255)), (0.78, (229, 57, 53, 255))):
        r = width * 0.062
        draw.ellipse([x(f) - r, y(0.87) - r, x(f) + r, y(0.87) + r], fill=c)


def badge(colour, crowned, rim):
    mask, triangle = shape()
    big = SIZE * SCALE
    canvas = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    # the shape sits low, so there is room for the crown above it
    width = int(big * (0.78 if crowned else 0.96))
    height = round(width * mask.height / mask.width)
    m = mask.resize((width, height), Image.LANCZOS)
    t = triangle.resize((width, height), Image.LANCZOS)
    left = (big - width) // 2
    top = big - height - int(big * (0.03 if crowned else 0.02)) if crowned else (big - height) // 2

    if rim:  # a pale edge, so a dark badge is not lost on a dark page
        pad = SCALE * 4
        wide = Image.new("L", (m.width + pad * 2, m.height + pad * 2), 0)
        wide.paste(m, (pad, pad))
        edge = wide.filter(ImageFilter.MaxFilter(SCALE * 6 + 1))
        canvas.paste(Image.new("RGBA", edge.size, (255, 255, 255, 235)), (left - pad, top - pad), edge)
    body = Image.new("RGBA", m.size, colour)
    canvas.paste(body, (left, top), m)
    canvas.paste(Image.new("RGBA", m.size, (255, 255, 255, 255)), (left, top), t)

    if crowned:
        d = ImageDraw.Draw(canvas)
        cw = int(width * 0.50)
        crown(d, (big - cw) // 2, int(big * 0.11), cw, int(cw * 0.62))
    return canvas.resize((SIZE, SIZE), Image.LANCZOS)


if __name__ == "__main__":
    out = {
        "creator": badge((29, 29, 29, 255), True, True),
        "friend": badge((229, 57, 53, 255), False, False),
        "supporter": badge((142, 68, 240, 255), False, False),
        "tester": badge((30, 170, 90, 255), False, False),
        "helper": badge((255, 138, 0, 255), False, False),
        "player": badge((30, 136, 229, 255), False, False),
    }
    for name, image in out.items():
        image.save(os.path.join(HERE, "badge_%s.png" % name), optimize=True)
    sheet = Image.new("RGB", (SIZE * 6 + 140, SIZE + 40), (24, 26, 30))
    for i, image in enumerate(out.values()):
        sheet.paste(image, (20 + i * (SIZE + 20), 20), image)
    sheet.save(os.path.join(HERE, "badges_preview.png"))
