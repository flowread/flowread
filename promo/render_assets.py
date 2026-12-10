# -*- coding: utf-8 -*-
"""Render static overlay assets for the FlowRead promo video (1080x1920)."""
import os
import math
import random
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops

W, H = 1080, 1920
PHONE = (189, 352, 702, 1521)
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets")
os.makedirs(OUT, exist_ok=True)

TEAL = (11, 110, 114)
TEAL_DARK = (6, 63, 66)
TEAL_LIGHT = (111, 214, 219)
INK = (23, 32, 31)
WHITE = (255, 255, 255)

F_TITLE = "C:/Windows/Fonts/Dengb.ttf"
F_BODY = "C:/Windows/Fonts/msyh.ttc"
F_LATIN = "C:/Windows/Fonts/seguisb.ttf"


def font(path, size):
    return ImageFont.truetype(path, size)


def vgrad(size, top, bottom):
    w, h = size
    grad = Image.new("L", (1, h))
    for y in range(h):
        t = y / max(1, h - 1)
        grad.putpixel((0, y), int(round(t * 255)))
    grad = grad.resize((w, h))
    return Image.composite(Image.new("RGB", size, bottom), Image.new("RGB", size, top), grad)


def radial(size, center, radius, color, strength=1.0, blur=0):
    """Additive soft radial light."""
    w, h = size
    layer = Image.new("L", size, 0)
    d = ImageDraw.Draw(layer)
    cx, cy = center
    # draw concentric ellipses for a smooth falloff
    steps = 60
    for i in range(steps, 0, -1):
        t = i / steps
        r = radius * t
        a = int(255 * strength * (1 - t) ** 2.2)
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=a)
    if blur:
        layer = layer.filter(ImageFilter.GaussianBlur(blur))
    lit = Image.new("RGB", size, color)
    out = Image.new("RGB", size, (0, 0, 0))
    out.paste(ImageChops.multiply(lit, Image.merge("RGB", (layer, layer, layer))))
    return out


def add(base, layer):
    return ImageChops.add(base, layer)


def make_background():
    img = vgrad((W, H), (10, 46, 50), (7, 14, 26))
    img = add(img, radial((W, H), (860, 260), 780, (16, 92, 96), 0.85))
    img = add(img, radial((W, H), (220, 1180), 700, (30, 62, 74), 0.55))
    img = add(img, radial((W, H), (540, 1720), 620, (18, 74, 82), 0.45))
    img = add(img, radial((W, H), (940, 980), 420, (14, 120, 128), 0.22))

    # faint diagonal streak
    streak = Image.new("L", (W, H), 0)
    d = ImageDraw.Draw(streak)
    d.polygon([(0, 1420), (W, 980), (W, 1130), (0, 1580)], fill=26)
    streak = streak.filter(ImageFilter.GaussianBlur(70))
    lit = Image.new("RGB", (W, H), (111, 214, 219))
    img = add(img, ImageChops.multiply(lit, Image.merge("RGB", (streak, streak, streak))))

    # grain
    noise = Image.effect_noise((W, H), 14).convert("L").filter(ImageFilter.GaussianBlur(0.6))
    noise = noise.point(lambda v: int((v - 128) * 0.22 + 128))
    img = Image.blend(img, Image.merge("RGB", (noise, noise, noise)), 0.045)

    # vignette
    vig = Image.new("L", (W, H), 0)
    d = ImageDraw.Draw(vig)
    d.ellipse([-320, -520, W + 320, H + 520], fill=255)
    vig = vig.filter(ImageFilter.GaussianBlur(260))
    dark = Image.new("RGB", (W, H), (2, 6, 10))
    img = Image.composite(img, dark, vig.point(lambda v: 255 - int((255 - v) * 0.72)))
    img.save(os.path.join(OUT, "bg.png"))
    return img


def draw_book_mark(size, fg=WHITE, accent=TEAL):
    """Rounded-square app mark with a simple open-book glyph."""
    s = size
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, s - 1, s - 1], radius=int(s * 0.28), fill=(11, 110, 114, 255))
    # soft inner highlight
    hi = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    dh = ImageDraw.Draw(hi)
    dh.rounded_rectangle([0, 0, s - 1, s - 1], radius=int(s * 0.28), outline=(255, 255, 255, 40), width=max(1, s // 60))
    img = Image.alpha_composite(img, hi)

    pad = s * 0.2
    top = s * 0.30
    bot = s * 0.72
    mid = s * 0.5
    gap = s * 0.035
    left = [(mid - gap, top + s * 0.045), (pad, top), (pad, bot - s * 0.03), (mid - gap, bot)]
    right = [(mid + gap, top + s * 0.045), (s - pad, top), (s - pad, bot - s * 0.03), (mid + gap, bot)]
    d = ImageDraw.Draw(img)
    d.polygon(left, fill=fg + (255,))
    d.polygon(right, fill=fg + (255,))
    # page lines
    lw = max(2, int(s * 0.022))
    for i, y in enumerate([0.46, 0.55]):
        yy = s * y
        d.line([(pad + s * 0.06, yy), (mid - gap - s * 0.06, yy - s * 0.012)], fill=(11, 110, 114, 255), width=lw)
        d.line([(mid + gap + s * 0.06, yy - s * 0.012), (s - pad - s * 0.06, yy)], fill=(11, 110, 114, 255), width=lw)
    return img


def make_phone_frame():
    """Transparent overlay: shadow + bezel ring for the 702x1521 screen at (189,352)."""
    px, py, pw, ph = PHONE
    r = 46
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))

    # shadow
    sh = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(sh)
    d.rounded_rectangle([px - 10, py - 4, px + pw + 10, py + ph + 26], radius=r + 10, fill=(0, 0, 0, 165))
    sh = sh.filter(ImageFilter.GaussianBlur(34))
    img = Image.alpha_composite(img, sh)

    # punch a hole where the screen sits so the shadow does not dim it
    inner = Image.new("L", (W, H), 0)
    ImageDraw.Draw(inner).rounded_rectangle([px, py, px + pw, py + ph], radius=r, fill=255)
    img.putalpha(ImageChops.multiply(img.getchannel("A"), ImageChops.invert(inner)))

    # bezel: ring only, screen is composited underneath
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([px - 9, py - 9, px + pw + 9, py + ph + 9], radius=r + 9,
                        outline=(17, 24, 28, 255), width=9)
    d.rounded_rectangle([px - 2, py - 2, px + pw + 2, py + ph + 2], radius=r + 2,
                        outline=(74, 92, 98, 255), width=2)
    d.rounded_rectangle([px - 9, py - 9, px + pw + 9, py + ph + 9], radius=r + 9,
                        outline=(255, 255, 255, 60), width=1)
    img.save(os.path.join(OUT, "phone_frame.png"))

    # mask for rounded screen
    mask = Image.new("L", (pw, ph), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, pw - 1, ph - 1], radius=r, fill=255)
    mask.save(os.path.join(OUT, "phone_mask.png"))

def text_layer(text, fnt, fill=WHITE, shadow=True, pad=40):
    bbox = fnt.getbbox(text)
    w = bbox[2] - bbox[0]
    h = bbox[3] - bbox[1]
    img = Image.new("RGBA", (w + pad * 2, h + pad * 2), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    x = pad - bbox[0]
    y = pad - bbox[1]
    if shadow:
        sh = Image.new("RGBA", img.size, (0, 0, 0, 0))
        ImageDraw.Draw(sh).text((x, y + 3), text, font=fnt, fill=(0, 0, 0, 170))
        img = Image.alpha_composite(img, sh.filter(ImageFilter.GaussianBlur(6)))
        d = ImageDraw.Draw(img)
    d.text((x, y), text, font=fnt, fill=fill)
    return img


def make_caption(text, name):
    f = font(F_TITLE, 44)
    txt = text_layer(text, f, WHITE, shadow=True, pad=30)
    tw, th = txt.size
    pad_x, pad_y = 34, 16
    pill = Image.new("RGBA", (tw + pad_x * 2, th + pad_y * 2), (0, 0, 0, 0))
    d = ImageDraw.Draw(pill)
    d.rounded_rectangle([0, 0, pill.width - 1, pill.height - 1], radius=(pill.height) // 2, fill=(6, 14, 20, 150))
    d.rounded_rectangle([0, 0, pill.width - 1, pill.height - 1], radius=(pill.height) // 2, outline=(255, 255, 255, 30), width=2)
    pill.alpha_composite(txt, (pad_x, pad_y))
    pill.save(os.path.join(OUT, name))
    return pill.size


def make_topbar():
    """Brand row shown on phone scenes."""
    img = Image.new("RGBA", (W, 150), (0, 0, 0, 0))
    mark = draw_book_mark(58)
    img.alpha_composite(mark, (72, 40))
    d = ImageDraw.Draw(img)
    d.text((144, 42), "流水听读", font=font(F_TITLE, 36), fill=(255, 255, 255, 242))
    d.text((146, 92), "逐句听读 · 跟读评分", font=font(F_BODY, 21), fill=(190, 214, 214, 170))
    img.save(os.path.join(OUT, "topbar.png"))


def make_intro():
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    mark = draw_book_mark(168)
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([W / 2 - 300, 550, W / 2 + 300, 1150], fill=(20, 120, 126, 90))
    glow = glow.filter(ImageFilter.GaussianBlur(120))
    img = Image.alpha_composite(img, glow)
    img.alpha_composite(mark, ((W - 168) // 2, 650))

    d = ImageDraw.Draw(img)
    title = "流水听读"
    f = font(F_TITLE, 108)
    b = d.textbbox((0, 0), title, font=f)
    d.text(((W - (b[2] - b[0])) / 2 - b[0], 890), title, font=f, fill=(255, 255, 255, 255))

    sub = "把英文文章，读成自己的声音"
    f2 = font(F_TITLE, 46)
    b = d.textbbox((0, 0), sub, font=f2)
    d.text(((W - (b[2] - b[0])) / 2 - b[0], 1050), sub, font=f2, fill=(150, 226, 230, 240))

    d.line([(W / 2 - 110, 1160), (W / 2 + 110, 1160)], fill=(111, 214, 219, 120), width=3)

    feats = ["逐句听读", "跟读评分", "足迹统计"]
    f3 = font(F_BODY, 30)
    gap = 26
    widths = [d.textbbox((0, 0), t, font=f3)[2] for t in feats]
    total = sum(widths) + gap * 2 * (len(feats) - 1)
    x = (W - total) / 2
    for t, w in zip(feats, widths):
        d.text((x, 1212), t, font=f3, fill=(198, 224, 224, 200))
        x += w
        if t != feats[-1]:
            d.text((x + gap - 4, 1208), "·", font=f3, fill=(111, 214, 219, 160))
            x += gap * 2
    img.save(os.path.join(OUT, "intro_text.png"))


def make_outro():
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([W / 2 - 340, 610, W / 2 + 340, 1210], fill=(20, 120, 126, 95))
    img = Image.alpha_composite(img, glow.filter(ImageFilter.GaussianBlur(130)))

    mark = draw_book_mark(150)
    img.alpha_composite(mark, ((W - 150) // 2, 700))
    d = ImageDraw.Draw(img)

    t1 = "现在就开口读第一句"
    f1 = font(F_TITLE, 76)
    b = d.textbbox((0, 0), t1, font=f1)
    d.text(((W - (b[2] - b[0])) / 2 - b[0], 920), t1, font=f1, fill=(255, 255, 255, 255))

    t2 = "看懂 ≠ 会说，读出来才算学会"
    f2 = font(F_TITLE, 42)
    b = d.textbbox((0, 0), t2, font=f2)
    d.text(((W - (b[2] - b[0])) / 2 - b[0], 1050), t2, font=f2, fill=(150, 226, 230, 235))

    t3 = "流水听读 · Android"
    f3 = font(F_BODY, 30)
    b = d.textbbox((0, 0), t3, font=f3)
    d.text(((W - (b[2] - b[0])) / 2 - b[0], 1180), t3, font=f3, fill=(170, 196, 196, 170))
    img.save(os.path.join(OUT, "outro_text.png"))


def main():
    make_background()
    make_phone_frame()
    make_topbar()
    make_intro()
    make_outro()

    caps = {
        "cap_list": "导入文章 · 自动分句 · 中英对照",
        "cap_speak": "先听一遍标准发音",
        "cap_listen": "麦克风自动打开，接着你读",
        "cap_score": "读对变绿 · 读错变红 · 实时准确率",
        "cap_done": "一句一句，读完整篇",
        "cap_stats": "每天读了多少、读得怎么样",
        "cap_calendar": "足迹日历，看见自己的坚持",
    }
    for name, text in caps.items():
        print(name, make_caption(text, name + ".png"))


if __name__ == "__main__":
    main()
