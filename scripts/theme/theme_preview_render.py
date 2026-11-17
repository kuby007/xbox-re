#!/usr/bin/env python3
"""按 AppTheme.java 里的真实令牌渲染主题总览图（纯程序绘制，不走出图模型）。

用途：在没有安卓设备的情况下，先肉眼核一遍四套主题的
页面渐变 / 卡片层次 / 按钮 / chip 选中对比 / 输入框 / 弹窗 / 宫格 / 文字层级，
确认没有刺眼、字底同色、对比度不足、元素糊在一起。
"""
import re
import subprocess
import sys
from PIL import Image, ImageDraw, ImageFont

SRC = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/java/com/fongmi/android/tv/ui/theme/AppTheme.java"
OUT = sys.argv[2] if len(sys.argv) > 2 else "主题总览.png"
src = open(SRC, encoding="utf-8").read()

FONT = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
FONT_B = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"


def font(size, bold=False):
    try:
        return ImageFont.truetype(FONT_B if bold else FONT, size)
    except Exception:
        return ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", size)


def grab(block, name):
    m = re.search(name + r"\((0x[0-9A-Fa-f]+)((?:,\s*0x[0-9A-Fa-f]+)*)\)", block)
    if not m:
        return None
    return [int(x, 16) for x in [m.group(1)] + re.findall(r"0x[0-9A-Fa-f]+", m.group(2))]


def blocks(text):
    out = []
    for m in re.finditer(r"new Builder\((\d), \"([^\"]+)\"", text):
        start = m.start()
        end = text.find(".build());", start)
        out.append((int(m.group(1)), m.group(2), text[start:end]))
    return out


def rgba(c):
    return ((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, (c >> 24) & 0xFF)


def over(fg, bg):
    """alpha 合成到不透明底上，返回不透明色。"""
    fa = ((fg >> 24) & 0xFF) / 255.0
    r = round(((fg >> 16) & 0xFF) * fa + ((bg >> 16) & 0xFF) * (1 - fa))
    g = round(((fg >> 8) & 0xFF) * fa + ((bg >> 8) & 0xFF) * (1 - fa))
    b = round((fg & 0xFF) * fa + (bg & 0xFF) * (1 - fa))
    return (0xFF << 24) | (r << 16) | (g << 8) | b


W, H = 980, 700
GAP = 18
img = Image.new("RGB", (W * 2 + GAP * 3, H * 2 + GAP * 3), (24, 26, 30))
draw = ImageDraw.Draw(img)


def panel(theme_id, name, b, x, y):
    page = grab(b, "page")
    surf = grab(b, "surface")
    txt = grab(b, "text")
    inp = grab(b, "input")
    btn = grab(b, "btn")
    chip = grab(b, "chip")
    dlg = grab(b, "dialog")
    top, bottom = page[0], page[1]
    s_base, s_alt, s_strong = surf
    title, body, sub, hintc, accent, accent2, on_accent, divider = txt

    # 页面底：竖向渐变
    for i in range(H):
        t = i / (H - 1)
        c = tuple(round(((top >> s) & 0xFF) * (1 - t) + ((bottom >> s) & 0xFF) * t) for s in (16, 8, 0))
        draw.line([(x, y + i), (x + W, y + i)], fill=c)

    # 顶部主题辉光
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gr, gg, gb, ga = rgba(page[2])
    for r in range(430, 0, -6):
        a = int(ga * (1 - r / 430) ** 2 * 0.55)
        gd.ellipse([W // 2 - r, -r // 2 - 60, W // 2 + r, r + 60], fill=(gr, gg, gb, a))
    img.paste(Image.alpha_composite(img.crop((x, y, x + W, y + H)).convert("RGBA"), glow).convert("RGB"), (x, y))

    d = ImageDraw.Draw(img, "RGBA")

    # 标题栏
    d.text((x + 24, y + 18), name, font=font(21, True), fill=rgba(title))
    d.text((x + 24, y + 48), "全局主题 %d / 4" % theme_id, font=font(12), fill=rgba(sub))
    d.rounded_rectangle([x + W - 74, y + 22, x + W - 24, y + 46], 8, fill=rgba(over(chip[0], top)), outline=rgba(chip[1]), width=1)
    d.text((x + W - 66, y + 27), "预览", font=font(11), fill=rgba(chip[2]))

    # 主卡片
    cy = y + 78
    ch = 236
    d.rounded_rectangle([x + 24, cy, x + W - 24, cy + ch], 18, fill=rgba(over(s_base, top)), outline=rgba(over(page[2], top) if False else chip[1]), width=1)
    # 顶部高光
    d.rounded_rectangle([x + 25, cy + 1, x + W - 25, cy + 62], 17, fill=rgba(over((0x66FFFFFF), over(s_base, top))))
    d.text((x + 44, cy + 18), "沙丘 第二季", font=font(23, True), fill=rgba(title))
    d.text((x + 44, cy + 54), "2024 · 科幻 / 剧情 · 全 8 集", font=font(13), fill=rgba(sub))
    d.text((x + 44, cy + 84), "保罗与弗雷曼人结盟，向哈克南家族复仇。", font=font(13), fill=rgba(body))

    # chip 行
    chips = [("线路 1", False), ("线路 2", True), ("1080P", True), ("收藏", False)]
    cx = x + 44
    for label, active in chips:
        fg = chip[4] if active else chip[2]
        bgc = chip[3] if active else over(chip[0], top)
        w = 20 + int(d.textlength(label, font=font(13)))
        d.rounded_rectangle([cx, cy + 112, cx + w, cy + 144], 12, fill=rgba(bgc), outline=rgba(chip[1] if not active else chip[3]), width=1)
        d.text((cx + 10, cy + 118), label, font=font(13), fill=rgba(fg))
        cx += w + 10

    # 宫格
    for i in range(6):
        gx = x + 44 + (i % 3) * 116
        gy = cy + 158 + (i // 3) * 40
        d.rounded_rectangle([gx, gy, gx + 104, gy + 30], 8, fill=rgba(over(s_alt, top)), outline=rgba(chip[1]), width=1)
        d.text((gx + 12, gy + 8), "第 %d 集" % (i + 1), font=font(12), fill=rgba(body if i != 1 else accent))

    # 按钮行
    by = y + 336
    d.rounded_rectangle([x + 24, by, x + 224, by + 46], 14, fill=rgba(btn[0]), outline=rgba(over(btn[0], 0xFFFFFFFF) if False else over(0x33FFFFFF, btn[0])), width=1)
    d.rounded_rectangle([x + 25, by + 1, x + 223, by + 22], 13, fill=rgba(over(0x33FFFFFF, btn[0])))
    d.text((x + 74, by + 12), "立即播放", font=font(15, True), fill=rgba(btn[2]))
    d.rounded_rectangle([x + 240, by, x + 400, by + 46], 14, fill=rgba(over(btn[3], top)), outline=rgba(btn[4]), width=1)
    d.text((x + 286, by + 12), "下载缓存", font=font(15), fill=rgba(btn[5]))

    # 输入框
    iy = by + 66
    d.rounded_rectangle([x + 24, iy, x + W - 24, iy + 44], 12, fill=rgba(over(inp[0], top)), outline=rgba(inp[1]), width=1)
    d.text((x + 40, iy + 12), "搜索影片、演员、导演…", font=font(14), fill=rgba(inp[2]))

    # 弹窗 + 分隔线
    dy = iy + 66
    d.rounded_rectangle([x + 24, dy, x + W - 24, dy + 116], 20, fill=rgba(over(dlg[0], top)), outline=rgba(dlg[1]), width=1)
    d.text((x + 44, dy + 16), "删除这条观看记录？", font=font(16, True), fill=rgba(title))
    d.text((x + 44, dy + 46), "删除后不可恢复，云端记录也会同步移除。", font=font(13), fill=rgba(sub))
    d.line([(x + 44, dy + 78), (x + W - 44, dy + 78)], fill=rgba(divider), width=1)
    d.text((x + W - 140, dy + 86), "取消", font=font(14), fill=rgba(sub))
    d.text((x + W - 78, dy + 86), "删除", font=font(14, True), fill=rgba(accent))
    # 外边阴影示意
    d.text((x + 24, dy + 126), "▲ 卡片/弹窗：半透面 + 半透描边 + 顶部高光 + 底部内阴影 + 外投影",
           font=font(12), fill=rgba(hintc))


idx = 0
for tid, name, b in blocks(src):
    if tid == 0:
        continue
    x = GAP + (idx % 2) * (W + GAP)
    y = GAP + (idx // 2) * (H + GAP)
    panel(tid, name, b, x, y)
    idx += 1

img.save(OUT)
print("saved", OUT, img.size)
