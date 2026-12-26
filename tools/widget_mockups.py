#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Mockups: three widget designs on a realistic home screen (app style, Arabic, blue)."""
import math
import os
from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 1080, 2340
FONT_DIR = "/workspace/ps/app/src/main/res/font"
BLUE = (37, 99, 235)
BLUE_SOFT = (234, 242, 255)
INK = (15, 23, 42)
MUTED = (100, 116, 139)
WHITE = (255, 255, 255)
NAVY = (16, 26, 46)

_font_cache = {}


def font(name, size):
    key = (name, size)
    if key not in _font_cache:
        _font_cache[key] = ImageFont.truetype(
            os.path.join(FONT_DIR, name), size, layout_engine=ImageFont.Layout.RAQM
        )
    return _font_cache[key]


def draw_text(draw, xy, text, f, fill, anchor="ra"):
    draw.text(xy, text, font=f, fill=fill, anchor=anchor, direction="rtl", language="ar")


def rounded(draw, box, r, fill, outline=None, width=1):
    draw.rounded_rectangle(box, radius=r, fill=fill, outline=outline, width=width)


def shadow(base, box, r, blur=20, alpha=75, offset=(0, 12)):
    layer = Image.new("RGBA", base.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    x0, y0, x1, y1 = box
    d.rounded_rectangle((x0 + offset[0], y0 + offset[1], x1 + offset[0], y1 + offset[1]),
                        radius=r, fill=(2, 8, 23, alpha))
    layer = layer.filter(ImageFilter.GaussianBlur(blur))
    base.alpha_composite(layer)


def wallpaper():
    img = Image.new("RGB", (W, H), (10, 18, 33))
    d = ImageDraw.Draw(img)
    for y in range(H):
        t = y / H
        d.line([(0, y), (W, y)], fill=(int(9 + 14 * t), int(17 + 26 * t), int(33 + 46 * t)))
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse((-300, 120, 760, 1180), fill=(37, 99, 235, 58))
    gd.ellipse((520, 1400, 1520, 2400), fill=(14, 165, 233, 34))
    glow = glow.filter(ImageFilter.GaussianBlur(240))
    return Image.alpha_composite(img.convert("RGBA"), glow).convert("RGBA")


def status_bar(draw):
    f = font("alexandria_medium.ttf", 30)
    draw.text((54, 36), "٩:٤١", font=f, fill=WHITE)
    for i in range(4):
        h = 12 + i * 8
        draw.rounded_rectangle((880 + i * 15, 66 - h, 891 + i * 15, 66), radius=3, fill=WHITE)
    draw.arc((942, 40, 1002, 80), start=200, end=340, fill=WHITE, width=4)
    draw.rounded_rectangle((1016, 44, 1062, 70), radius=6, outline=WHITE, width=3)
    draw.rounded_rectangle((1020, 48, 1048, 66), radius=3, fill=WHITE)


def header(draw):
    draw_text(draw, (W - 60, 128), "السبت ٢٦ ديسمبر", font("alexandria_bold.ttf", 46), WHITE)
    draw_text(draw, (W - 60, 196), "٣ مهام النهارده · ٤٠ دقيقة تركيز",
              font("alexandria_regular.ttf", 26), (203, 213, 225))


def icon_square(draw, box, color, glyph="dot"):
    rounded(draw, box, 26, color)
    cx = (box[0] + box[2]) // 2
    cy = (box[1] + box[3]) // 2
    if glyph == "book":
        draw.rounded_rectangle((cx - 26, cy - 20, cx + 26, cy + 22), radius=6, outline=WHITE, width=5)
        draw.line((cx, cy - 18, cx, cy + 20), fill=WHITE, width=5)
    elif glyph == "chat":
        draw.rounded_rectangle((cx - 26, cy - 22, cx + 26, cy + 12), radius=12, outline=WHITE, width=5)
        draw.polygon([(cx - 8, cy + 12), (cx + 2, cy + 12), (cx - 6, cy + 26)], fill=WHITE)
    elif glyph == "star":
        pts = []
        for i in range(10):
            ang = -math.pi / 2 + i * math.pi / 5
            r = 26 if i % 2 == 0 else 11
            pts.append((cx + r * math.cos(ang), cy + r * math.sin(ang)))
        draw.polygon(pts, outline=WHITE, width=4)
    else:
        draw.ellipse((cx - 22, cy - 22, cx + 22, cy + 22), outline=WHITE, width=5)


ICON_DIR = "/downloads/icons"
APP_ICONS = ["mushaf", "dofaaty", "tasks", "fahim", "games", "azkar", "chat", "tools"]
APP_NAMES = ["المصحف", "دفعاتي", "المهام", "فهيم", "الألعاب", "الأذكار", "الشات", "أدوات"]


def paste_icon(img, name, cx, cy, size):
    icon = Image.open(os.path.join(ICON_DIR, name + ".png")).convert("RGBA")
    icon = icon.resize((size, size), Image.LANCZOS)
    # الأيقونات المقطوعة من صورة المرجع جواها خلفية غامقة في الأركان — بنقصّها بشكل الأيقونة.
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size - 1, size - 1),
                                           radius=int(size * 0.29), fill=255)
    icon.putalpha(mask)
    img.alpha_composite(icon, (int(cx - size / 2), int(cy - size / 2)))


def app_grid(img, start_y):
    cols = 4
    step_x = 246
    right = W - 118
    f = font("alexandria_medium.ttf", 23)
    d = ImageDraw.Draw(img)
    for i in range(8):
        row, col = divmod(i, cols)
        x = right - col * step_x
        y = start_y + row * 250
        paste_icon(img, APP_ICONS[i], x, y, 112)
        draw_text(d, (x, y + 74), APP_NAMES[i], f, (226, 232, 240), anchor="ma")


def dock(img):
    d = ImageDraw.Draw(img)
    rounded(d, (54, H - 262, W - 54, H - 128), 68, (255, 255, 255, 46))
    names = ["chat", "mushaf", "tasks", "games"]
    for i in range(4):
        x = W - 190 - i * 200
        paste_icon(img, names[i], x, H - 196, 92)
    cy = H - 84
    d = ImageDraw.Draw(img)
    d.ellipse((W // 2 - 8, cy - 8, W // 2 + 8, cy + 8), fill=(226, 232, 240))
    d.ellipse((W // 2 - 44, cy - 8, W // 2 - 28, cy + 8), fill=(120, 134, 156))
    d.ellipse((W // 2 + 28, cy - 8, W // 2 + 44, cy + 8), fill=(120, 134, 156))


def icon_timer(d, cx, cy, s, color, w=4):
    d.ellipse((cx - s, cy - s, cx + s, cy + s), outline=color, width=w)
    d.line((cx, cy, cx, cy - s * 0.55), fill=color, width=w)
    d.line((cx, cy, cx + s * 0.45, cy + s * 0.25), fill=color, width=w)


def icon_spark(d, cx, cy, s, color, w=4):
    d.polygon([(cx, cy - s), (cx + s * 0.3, cy - s * 0.3), (cx + s, cy),
               (cx + s * 0.3, cy + s * 0.3), (cx, cy + s),
               (cx - s * 0.3, cy + s * 0.3), (cx - s, cy),
               (cx - s * 0.3, cy - s * 0.3)], outline=color, width=w)


def icon_mic(d, cx, cy, s, color, w=4):
    d.rounded_rectangle((cx - s * 0.35, cy - s, cx + s * 0.35, cy + s * 0.25),
                        radius=int(s * 0.35), outline=color, width=w)
    d.arc((cx - s * 0.8, cy - s * 0.5, cx + s * 0.8, cy + s * 0.8), start=0, end=180, fill=color, width=w)
    d.line((cx, cy + s * 0.8, cx, cy + s * 1.15), fill=color, width=w)


def icon_camera(d, cx, cy, s, color, w=4):
    d.rounded_rectangle((cx - s, cy - s * 0.65, cx + s, cy + s * 0.75), radius=int(s * 0.28),
                        outline=color, width=w)
    d.ellipse((cx - s * 0.38, cy - s * 0.18, cx + s * 0.38, cy + s * 0.58), outline=color, width=w)
    d.rounded_rectangle((cx - s * 0.3, cy - s * 0.98, cx + s * 0.3, cy - s * 0.62),
                        radius=4, outline=color, width=w)


def widget_a(img, top):
    """أبيض هادي: عنوان + أربع بطاقات أدوات."""
    box = (48, top, W - 48, top + 352)
    shadow(img, box, 44)
    d = ImageDraw.Draw(img)
    rounded(d, box, 44, WHITE)
    draw_text(d, (W - 92, top + 40), "أدواتي اليومية", font("alexandria_bold.ttf", 36), INK)
    draw_text(d, (W - 92, top + 94), "أداة واحدة بضغطة", font("alexandria_regular.ttf", 25), MUTED)

    items = [("ركز", icon_timer), ("اسأل فهيم", icon_spark),
             ("فرع محاضرة", icon_mic), ("صور واشرح", icon_camera)]
    left, right = 92, W - 92
    step = (right - left) / 4
    for i, (label, icon) in enumerate(items):
        cx = right - step * (i + 0.5)
        ty = top + 146
        rounded(d, (cx - 66, ty, cx + 66, ty + 132), 34, BLUE_SOFT)
        icon(d, cx, ty + 66, 32, BLUE, 5)
        draw_text(d, (cx, ty + 156), label, font("alexandria_semibold.ttf", 26), INK, anchor="ma")
    return box


def widget_b(img, top):
    """النهارده: تقدّم دائري + مهمة حالية + زر تركيز + صف أدوات بأيقونات 3D."""
    box = (48, top, W - 48, top + 404)
    shadow(img, box, 44)
    d = ImageDraw.Draw(img)
    rounded(d, box, 44, WHITE)

    # الحلقة على الشمال، والنص والزر على اليمين (RTL)
    cx, cy, r = 208, top + 148, 80
    d.ellipse((cx - r, cy - r, cx + r, cy + r), outline=(228, 236, 248), width=20)
    d.arc((cx - r, cy - r, cx + r, cy + r), start=-90, end=-90 + int(360 * 3 / 8), fill=BLUE, width=20)
    draw_text(d, (cx, cy - 14), "٣/٨", font("alexandria_bold.ttf", 40), INK, anchor="mm")
    draw_text(d, (cx, cy + 38), "النهارده", font("alexandria_regular.ttf", 22), MUTED, anchor="mm")

    draw_text(d, (W - 92, top + 36), "دلوقتي", font("alexandria_bold.ttf", 24), BLUE)
    draw_text(d, (W - 92, top + 78), "حل تمارين الفيزياء", font("alexandria_bold.ttf", 34), INK)
    draw_text(d, (W - 92, top + 130), "فاضل ٤٠ دقيقة", font("alexandria_regular.ttf", 24), MUTED)
    rounded(d, (W - 344, top + 176, W - 92, top + 240), 32, BLUE)
    draw_text(d, (W - 218, top + 208), "ابدأ التركيز", font("alexandria_bold.ttf", 26), WHITE, anchor="mm")

    row = [("ركز", "focus"), ("فهيم", "fahim"), ("محاضرة", "lecture"), ("صور واشرح", "photo")]
    for i, (label, icon_name) in enumerate(row):
        cx2 = W - 132 - i * 152
        paste_icon(img, icon_name, cx2, top + 318, 74)
        draw_text(d, (cx2, top + 372), label, font("alexandria_medium.ttf", 21), MUTED, anchor="ma")
    return box


def widget_c(img, top):
    """مهام النهارده: كارت أبيض، قائمة بمربعات إتمام وشريط تقدم."""
    box = (48, top, W - 48, top + 440)
    shadow(img, box, 44)
    d = ImageDraw.Draw(img)
    rounded(d, box, 44, WHITE)

    draw_text(d, (W - 92, top + 38), "مهام النهارده", font("alexandria_bold.ttf", 36), INK)
    draw_text(d, (W - 92, top + 92), "٣ من ٨ خلصوا", font("alexandria_regular.ttf", 24), MUTED)
    bar_w = W - 184
    rounded(d, (W - 92 - bar_w, top + 138, W - 92, top + 152), 8, (226, 235, 248))
    rounded(d, (W - 92 - int(bar_w * 3 / 8), top + 138, W - 92, top + 152), 8, BLUE)

    tasks = [("حل تمارين الفيزياء", "٤:٣٠ م", False),
             ("مراجعة كيمياء الباب الثالث", "٦:٠٠ م", False),
             ("ملخص الأحياء", "٨:١٥ م", True)]
    for i, (title, time, done) in enumerate(tasks):
        y = top + 206 + i * 78
        cx = W - 122
        if done:
            d.ellipse((cx - 18, y - 18, cx + 18, y + 18), fill=BLUE)
            d.line((cx - 8, y, cx - 2, y + 8), fill=WHITE, width=5)
            d.line((cx - 2, y + 8, cx + 10, y - 7), fill=WHITE, width=5)
        else:
            d.ellipse((cx - 18, y - 18, cx + 18, y + 18), outline=(148, 163, 184), width=4)
        draw_text(d, (W - 164, y), title, font("alexandria_semibold.ttf", 28),
                  (148, 163, 184) if done else INK)
        draw_text(d, (100, y), time, font("alexandria_regular.ttf", 21), MUTED, anchor="la")
    return box


def build(kind, out):
    img = wallpaper()
    d = ImageDraw.Draw(img)
    status_bar(d)
    header(d)
    if kind == "a":
        box = widget_a(img, 288)
    elif kind == "b":
        box = widget_b(img, 288)
    else:
        box = widget_c(img, 288)
    app_grid(img, box[3] + 120)
    dock(img)
    img.convert("RGB").save(out)
    print("wrote", out)


if __name__ == "__main__":
    os.makedirs("/downloads/mockups", exist_ok=True)
    build("a", "/downloads/mockups/widget-a.png")
    build("b", "/downloads/mockups/widget-b.png")
    build("c", "/downloads/mockups/widget-c.png")
