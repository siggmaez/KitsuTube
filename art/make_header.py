"""The KitsuTube header of the home page: the mod's icon and its name, for the "Change header" patch."""
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
SIZES = {"hdpi": (121, 36), "xhdpi": (160, 48), "xxhdpi": (240, 72), "xxxhdpi": (320, 96)}
INK = {"dark": (255, 255, 255, 255), "light": (15, 15, 15, 255)}  # named after the theme it is shown on


def font():
    for name in ("C:/Windows/Fonts/segoeuib.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"):
        if os.path.exists(name):
            return name
    raise SystemExit("no bold font found")


def icon(side, ink):
    """The mod's shape in the colour of the text, so it shows on a light and on a dark bar."""
    shape = Image.open(os.path.join(HERE, "foreground.png")).convert("RGBA").getchannel("A")
    shape = shape.crop(shape.getbbox())
    shape = shape.resize((side * shape.width // shape.height, side), Image.LANCZOS)
    mark = Image.new("RGBA", shape.size, ink)
    mark.putalpha(shape)
    return mark


def header(ink):
    width, height = 320 * 4, 96 * 4
    image = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    mark = icon(58 * 4, ink)
    left = 14 * 4  # room from the edge of the screen
    image.alpha_composite(mark, (left, (height - mark.height) // 2))
    size = 60 * 4
    while ImageDraw.Draw(image).textlength("KitsuTube", ImageFont.truetype(font(), size)) > width - left - mark.width - 40:
        size -= 4
    ImageDraw.Draw(image).text((left + mark.width + 32, height // 2), "KitsuTube", ink,
                               ImageFont.truetype(font(), size), anchor="lm")
    return image


if __name__ == "__main__":
    for theme, ink in INK.items():
        big = header(ink)
        for dpi, size in SIZES.items():
            folder = os.path.join(HERE, "header", "drawable-" + dpi)
            os.makedirs(folder, exist_ok=True)
            big.resize(size, Image.LANCZOS).save(os.path.join(folder, "morphe_header_custom_%s.png" % theme))
