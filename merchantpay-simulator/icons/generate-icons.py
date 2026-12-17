"""Génère les icônes PWA MerchantPay (PNG) sans dépendance externe."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent
BLUE = (11, 37, 69, 255)
ORANGE = (249, 115, 22, 255)
WHITE = (255, 255, 255, 255)


def make(size: int):
    img = Image.new("RGBA", (size, size), BLUE)
    draw = ImageDraw.Draw(img)
    pad = int(size * 0.18)
    draw.rounded_rectangle((pad, pad, size - pad, size - pad), radius=int(size * 0.12), fill=ORANGE)
    text = "M"
    font = None
    for candidate in (
        "C:\\Windows\\Fonts\\segoeuib.ttf",
        "C:\\Windows\\Fonts\\arialbd.ttf",
        "DejaVuSans-Bold.ttf",
    ):
        try:
            font = ImageFont.truetype(candidate, int(size * 0.38))
            break
        except OSError:
            continue
    if font is None:
        font = ImageFont.load_default()
    box = draw.textbbox((0, 0), text, font=font)
    w, h = box[2] - box[0], box[3] - box[1]
    draw.text(((size - w) / 2 - box[0], (size - h) / 2 - box[1]), text, font=font, fill=WHITE)
    img.save(OUT / f"merchantpay-{size}.png")


if __name__ == "__main__":
    make(192)
    make(512)
    print("OK")
