#!/usr/bin/env python3
"""全局主题配色体检：抓 AppTheme.java 里的真实色值，按 WCAG 算对比度。

检查项（每一项都是「字和底」的真实搭配，不是拍脑袋）：
  title/body/sub/hint × 页面底（渐变两端）/ 卡片面 / 次级面 / 弹窗面
  按钮文字 × 按钮渐变两端
  次按钮文字 × 半透底面（按页面底合成）
  chip 文字 × chip 底（合成）/ chip 选中文字 × 强调色底
  accent × 页面底 / 卡片面（链接、强调图标）
  hint × 输入框底（合成）
门槛：正文 4.5:1，大字与图形 3.0:1（WCAG AA）。
"""
import re
import sys

SRC = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/java/com/fongmi/android/tv/ui/theme/AppTheme.java"
text = open(SRC, encoding="utf-8").read()

def colors(block, name):
    m = re.search(name + r"\((0x[0-9A-Fa-f]+)((?:,\s*0x[0-9A-Fa-f]+)*)\)", block)
    if not m:
        return None
    return [int(x, 16) for x in [m.group(1)] + re.findall(r"0x[0-9A-Fa-f]+", m.group(2))]

def split_blocks(src):
    out = []
    for m in re.finditer(r"new Builder\((\d), \"([^\"]+)\"", src):
        start = m.start()
        end = src.find(".build());", start)
        out.append((int(m.group(1)), m.group(2), src[start:end]))
    return out

def a(c):
    return (c >> 24) & 0xFF

def over(fg, bg):
    """把带透明度的前景合成到不透明底上。"""
    fa = a(fg) / 255.0
    r = round(((fg >> 16) & 0xFF) * fa + ((bg >> 16) & 0xFF) * (1 - fa))
    g = round(((fg >> 8) & 0xFF) * fa + ((bg >> 8) & 0xFF) * (1 - fa))
    b = round((fg & 0xFF) * fa + (bg & 0xFF) * (1 - fa))
    return (0xFF << 24) | (r << 16) | (g << 8) | b

def rel_lum(c):
    def ch(v):
        v /= 255.0
        return v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4
    return 0.2126 * ch((c >> 16) & 0xFF) + 0.7152 * ch((c >> 8) & 0xFF) + 0.0722 * ch(c & 0xFF)

def ratio(fg, bg):
    fg, bg = over(fg, bg), over(bg, 0xFF000000) if a(bg) else bg
    l1, l2 = rel_lum(fg), rel_lum(bg)
    hi, lo = max(l1, l2), min(l1, l2)
    return (hi + 0.05) / (lo + 0.05)

def hexs(c):
    return "#%08X" % c

fails = []
warns = []
for tid, name, block in split_blocks(text):
    if tid == 0:
        continue
    page = colors(block, "page")
    surf = colors(block, "surface")
    text_c = colors(block, "text")
    inp = colors(block, "input")
    btn = colors(block, "btn")
    chip = colors(block, "chip")
    dlg = colors(block, "dialog")
    if not all([page, surf, text_c, inp, btn, chip, dlg]):
        fails.append((name, "解析失败", "", ""))
        continue
    bg_top, bg_bottom = page[0], page[1]
    s_base, s_alt, s_strong = surf
    title, body, sub, hintc, accent, accent2, on_accent, divider = text_c
    dlg_bg = dlg[0]

    bgs = [("页面顶", bg_top), ("页面底", bg_bottom), ("卡片面", s_base), ("次级面", s_alt), ("弹窗面", dlg_bg)]
    for label, bg in bgs:
        for tname, col, need in (("标题", title, 4.5), ("正文", body, 4.5), ("次要", sub, 4.5), ("提示", hintc, 3.0)):
            r = ratio(col, bg)
            if r < need:
                fails.append((name, "%s × %s" % (tname, label), "%.2f" % r, "需要 %.1f" % need))
            elif r < need + 0.6:
                warns.append((name, "%s × %s" % (tname, label), "%.2f" % r, "余量偏小"))

    for tname, col, need in (("强调色", accent, 3.0), ("副强调", accent2, 3.0)):
        for label, bg in (("页面顶", bg_top), ("卡片面", s_base)):
            r = ratio(col, bg)
            if r < need:
                fails.append((name, "%s × %s" % (tname, label), "%.2f" % r, "需要 %.1f" % need))

    for label, col, need in (("主按钮文字", btn[2], 4.5), ("主按钮文字(顶端)", btn[2], 4.5)):
        pass
    for label, bg in (("主按钮上端", btn[0]), ("主按钮下端", btn[1])):
        r = ratio(btn[2], bg)
        if r < 4.5:
            fails.append((name, "主按钮文字 × %s" % label, "%.2f" % r, "需要 4.5"))
    sec_bg = over(btn[3], bg_top)
    r = ratio(btn[5], sec_bg)
    if r < 4.5:
        fails.append((name, "次按钮文字 × 次按钮底", "%.2f" % r, "需要 4.5"))
    r = ratio(btn[4], sec_bg)
    if r < 1.25:
        warns.append((name, "次按钮描边 × 次按钮底", "%.2f" % r, "描边太淡"))

    chip_bg = over(chip[0], bg_top)
    r = ratio(chip[2], chip_bg)
    if r < 4.5:
        fails.append((name, "chip 文字 × chip 底", "%.2f" % r, "需要 4.5"))
    r = ratio(chip[3], chip_bg)
    if r < 1.15:
        warns.append((name, "chip 描边 × chip 底", "%.2f" % r, "描边太淡"))
    r = ratio(chip[4], chip[3])
    if r < 4.5:
        fails.append((name, "chip 选中文字 × 选中底", "%.2f" % r, "需要 4.5"))

    inp_bg = over(inp[0], bg_top)
    r = ratio(inp[2], inp_bg)
    if r < 3.0:
        fails.append((name, "输入提示 × 输入框底", "%.2f" % r, "需要 3.0"))
    r = ratio(inp[1], inp_bg)
    if r < 1.2:
        warns.append((name, "输入框描边 × 输入框底", "%.2f" % r, "描边太淡"))
    r = ratio(title, inp_bg)
    if r < 4.5:
        fails.append((name, "输入文字 × 输入框底", "%.2f" % r, "需要 4.5"))

print("=" * 72)
for f in fails:
    print("FAIL  %-14s %-24s %6s  %s" % f)
for w in warns:
    print("warn  %-14s %-24s %6s  %s" % w)
print("=" * 72)
print("不通过 %d 项，提示 %d 项" % (len(fails), len(warns)))
sys.exit(1 if fails else 0)
