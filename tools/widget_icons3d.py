#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""يولّد أيقونات 3D بنفس إضاءة وزجاج أيقونات المرجع (للأدوات اللي ملهاش أيقونة في المرجع)."""
import math
import os
from PIL import Image, ImageDraw, ImageFilter

SIZE = 512


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def rounded_mask(size, radius):
    m = Image.new('L', (size, size), 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle((0, 0, size - 1, size - 1), radius=radius, fill=255)
    return m


def make_icon(out, top_color, bottom_color, glyph):
    size = SIZE
    r = int(size * 0.30)

    # خلفية متدرجة (إضاءة من فوق)
    grad = Image.new('RGB', (size, size), top_color)
    d = ImageDraw.Draw(grad)
    for y in range(size):
        t = y / size
        d.line([(0, y), (size, y)], fill=lerp(top_color, bottom_color, t ** 0.85))

    # لمعة زجاجية أعلى + ظل داخلي تحت
    gloss = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    gd = ImageDraw.Draw(gloss)
    gd.ellipse((-int(size * 0.35), -int(size * 0.55), int(size * 1.35), int(size * 0.55)),
               fill=(255, 255, 255, 70))
    gd.ellipse((-int(size * 0.1), int(size * 0.62), int(size * 1.1), int(size * 1.25)),
               fill=(0, 0, 0, 40))
    gloss = gloss.filter(ImageFilter.GaussianBlur(size // 22))
    grad = Image.alpha_composite(grad.convert('RGBA'), gloss)

    # حواف: خط فاتح فوق، داكن تحت
    edge = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    ed = ImageDraw.Draw(edge)
    ed.rounded_rectangle((3, 3, size - 4, size - 4), radius=r, outline=(255, 255, 255, 55), width=5)

    icon = Image.alpha_composite(grad, edge)

    # الرمز الأبيض مع ظل ناعم
    glyph_layer = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    gdr = ImageDraw.Draw(glyph_layer)
    glyph(gdr, size)

    shadow = glyph_layer.filter(ImageFilter.GaussianBlur(10))
    black = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    black.paste((0, 0, 0, 120), (0, 0), shadow.split()[3])
    icon = Image.alpha_composite(icon, black)
    icon = Image.alpha_composite(icon, glyph_layer)

    mask = rounded_mask(size, r)
    icon.putalpha(mask)
    icon.save(out)
    print('wrote', out)


def glyph_clock(d, s):
    cx = cy = s // 2
    rr = int(s * 0.23)
    w = int(s * 0.055)
    d.ellipse((cx - rr, cy - rr, cx + rr, cy + rr), outline=(255, 255, 255, 255), width=w)
    d.line((cx, cy, cx, cy - rr * 0.6), fill=(255, 255, 255, 255), width=w)
    d.line((cx, cy, cx + rr * 0.5, cy + rr * 0.28), fill=(255, 255, 255, 255), width=w)
    d.rounded_rectangle((cx - int(s * 0.07), cy - rr - int(s * 0.09), cx + int(s * 0.07), cy - rr + int(s * 0.02)),
                        radius=6, fill=(255, 255, 255, 255))


def glyph_mic(d, s):
    cx = cy = s // 2
    w = int(s * 0.055)
    d.rounded_rectangle((cx - int(s * 0.10), cy - int(s * 0.26), cx + int(s * 0.10), cy + int(s * 0.06)),
                        radius=int(s * 0.10), fill=(255, 255, 255, 255))
    d.arc((cx - int(s * 0.21), cy - int(s * 0.13), cx + int(s * 0.21), cy + int(s * 0.23)),
          start=0, end=180, fill=(255, 255, 255, 255), width=w)
    d.line((cx, cy + int(s * 0.21), cx, cy + int(s * 0.30)), fill=(255, 255, 255, 255), width=w)
    d.line((cx - int(s * 0.09), cy + int(s * 0.30), cx + int(s * 0.09), cy + int(s * 0.30)),
           fill=(255, 255, 255, 255), width=w)


def glyph_camera(d, s):
    cx = cy = s // 2
    w = int(s * 0.055)
    d.rounded_rectangle((cx - int(s * 0.25), cy - int(s * 0.16), cx + int(s * 0.25), cy + int(s * 0.20)),
                        radius=int(s * 0.07), fill=(255, 255, 255, 255))
    d.ellipse((cx - int(s * 0.09), cy - int(s * 0.01), cx + int(s * 0.09), cy + int(s * 0.17)),
              fill=(0, 0, 0, 0), outline=(255, 255, 255, 255), width=w)
    d.rounded_rectangle((cx - int(s * 0.07), cy - int(s * 0.23), cx + int(s * 0.07), cy - int(s * 0.14)),
                        radius=5, fill=(255, 255, 255, 255))


if __name__ == '__main__':
    os.makedirs('/downloads/icons', exist_ok=True)
    make_icon('/downloads/icons/focus.png', (96, 165, 250), (29, 78, 216), glyph_clock)
    make_icon('/downloads/icons/lecture.png', (251, 113, 133), (190, 18, 60), glyph_mic)
    make_icon('/downloads/icons/photo.png', (56, 189, 248), (3, 105, 161), glyph_camera)
