"""Ikon launcher aplikasi Surat Jalan SK (dipanggil workflow build APK).
Logo SK di atas lingkaran biru navy — beda dari ikon Absensi SK yang berlatar putih."""
import os
from PIL import Image, ImageDraw

HERE = os.path.dirname(__file__)
RES = os.path.join(HERE, "..", "android", "app", "src", "main", "res")


def icon(size):
    s = size * 4
    im = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse([0, 0, s - 1, s - 1], fill=(31, 47, 122, 255))
    w = int(s * 0.07)
    d.ellipse([w, w, s - 1 - w, s - 1 - w], fill=(255, 255, 255, 255))
    logo = Image.open(os.path.join(HERE, "logo_sk.png")).convert("RGBA")
    m = int(s * 0.17)
    logo = logo.resize((s - 2 * m, s - 2 * m), Image.LANCZOS)
    im.alpha_composite(logo, (m, m))
    return im.resize((size, size), Image.LANCZOS)


for name, sz in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
    d = os.path.join(RES, "mipmap-" + name)
    os.makedirs(d, exist_ok=True)
    icon(sz).save(os.path.join(d, "ic_launcher.png"))
print("ikon Surat Jalan SK dibuat")
