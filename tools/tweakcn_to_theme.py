#!/usr/bin/env python3
"""tweakcn 主题 → 本项目静态主题草稿转换器（G 批工具）。

用法:
    python3 tools/tweakcn_to_theme.py claude
    python3 tools/tweakcn_to_theme.py cmnfctquu000204ju3w9rg608
    python3 tools/tweakcn_to_theme.py https://tweakcn.com/r/themes/claude.json
    python3 tools/tweakcn_to_theme.py ./some-theme.json --prefix zkxx

输出为「草稿」：theme_colors.xml 令牌块 + Theme_Global / 弹窗样式骨架，打印到 stdout。
人工复核（尤其对比度与派生色）后再粘贴，并同步 ThemeEngine 路由、AppTheme 条目与门禁断言。

映射（shadcn 变量 → 本项目 M3 角色）:
    background→colorBackground  card/popover→colorSurface  foreground→colorOnSurface
    muted→colorSurfaceVariant   muted-foreground→colorOnSurfaceVariant
    primary→colorPrimary        secondary→colorSecondary    border→colorOutlineVariant
    input→colorOutline          ring/primary→colorPrimary   chart-1→colorPrimaryContainer(建议)
    --radius 阶梯→webhtvRadiusCard(md) / webhtvRadiusDialog·Popup(lg+2)（1rem=16dp）
派生色（源里没有的角色）: colorSurfaceContainer=colorSurfaceVariant（与现行主题同构）；
    colorOnPrimary 在「白 / 背景墨色」之间按对 primary 的对比度择优（白字压亮色主色过不了
    4.5 门禁，Muse·深即此例）；colorControlHighlight=primary 的 20% alpha。
"""
import argparse
import json
import math
import re
import sys
import urllib.request

# ---------- 颜色工具 ----------

def oklch_to_hex(l, c, h_deg):
    """OKLCH -> sRGB hex（标准 OKLab 变换）。"""
    h = math.radians(h_deg)
    a, b = c * math.cos(h), c * math.sin(h)
    l_ = l + 0.3963377774 * a + 0.2158037573 * b
    m_ = l - 0.1055613458 * a - 0.0638541728 * b
    s_ = l - 0.0894841775 * a - 1.2914855480 * b
    ll, mm, ss = l_ ** 3, m_ ** 3, s_ ** 3
    r = +4.0767416621 * ll - 3.3077115913 * mm + 0.2309699292 * ss
    g = -1.2684380046 * ll + 2.6097574011 * mm - 0.3413193965 * ss
    bl = -0.0041960863 * ll - 0.7034186147 * mm + 1.7076147010 * ss

    def enc(x):
        x = min(max(x, 0.0), 1.0)
        v = 1.055 * (x ** (1 / 2.4)) - 0.055 if x > 0.0031308 else 12.92 * x
        return round(min(max(v, 0.0), 1.0) * 255)

    return '#%02X%02X%02X' % (enc(r), enc(g), enc(bl))


def to_hex(value):
    """cssVars 值（hex / oklch(...) / rgb(...)）-> #RRGGBB；非颜色返回 None。"""
    if not value:
        return None
    v = value.strip()
    if re.fullmatch(r'#[0-9A-Fa-f]{6}', v):
        return v.upper()
    if re.fullmatch(r'#[0-9A-Fa-f]{3}', v):
        return '#' + ''.join(ch * 2 for ch in v[1:]).upper()
    m = re.fullmatch(r'oklch\(\s*([\d.]+)\s+([\d.]+)\s+([\d.]+)(?:deg)?\s*\)', v)
    if m:
        return oklch_to_hex(float(m.group(1)), float(m.group(2)), float(m.group(3)))
    m = re.fullmatch(r'rgb\(\s*(\d+)[ ,]+(\d+)[ ,]+(\d+)\s*\)', v)
    if m:
        return '#%02X%02X%02X' % tuple(int(x) for x in m.groups())
    return None


def _lum(hex_color):
    def lin(c):
        c = c / 255.0
        return c ** 2.2 if c > 0.04045 else c / 12.92
    r, g, b = (int(hex_color[i:i + 2], 16) for i in (1, 3, 5))
    return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)


def contrast(fg, bg):
    l1, l2 = sorted((_lum(fg), _lum(bg)), reverse=True)
    return (l1 + 0.05) / (l2 + 0.05)


def rem_to_dp(value):
    if not value:
        return None
    m = re.fullmatch(r'([\d.]+)rem', value.strip())
    return round(float(m.group(1)) * 16) if m else None


# ---------- 输入 ----------

def load_theme(source):
    if source.endswith('.json') and ('/' in source or source.startswith('.')):
        with open(source, encoding='utf-8') as fh:
            return json.load(fh)
    url = source
    if 'tweakcn.com' not in source:
        url = 'https://tweakcn.com/r/themes/%s.json' % source
    elif '/themes/' in source and '/r/' not in source:
        url = 'https://tweakcn.com/r/themes/%s.json' % source.rstrip('/').split('/')[-1]
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.load(resp)


# ---------- 映射与输出 ----------

ROLE_MAP = [
    # (本项目令牌后缀, cssVars 键候选, 备注)
    ('colorBackground', ['background'], ''),
    ('colorPrimary', ['primary'], ''),
    ('colorPrimaryContainer', ['chart-1', 'primary'], '源无 container 角色：优先 chart-1，否则主色，务必人工复核'),
    ('colorOnPrimaryContainer', ['card-foreground', 'background'], '与 container 配对的字色，人工复核'),
    ('colorSecondary', ['muted-foreground', 'secondary-foreground'], ''),
    ('colorOnSecondary', ['muted', 'background'], ''),
    ('colorSurface', ['popover', 'card'], '抬升面取 popover，回退 card'),
    ('colorOnSurface', ['foreground'], ''),
    ('colorSurfaceVariant', ['muted'], '回沉容器（与现行主题同构）'),
    ('colorOnSurfaceVariant', ['muted-foreground'], ''),
    ('colorOutline', ['input', 'border'], ''),
    ('colorOutlineVariant', ['border'], ''),
]


def emit_variant(label, vars_, prefix):
    got = {}
    lines = ['    <!-- %s（草稿，人工复核后使用） -->' % label]
    for suffix, keys, note in ROLE_MAP:
        hexv = next((to_hex(vars_.get(k)) for k in keys if to_hex(vars_.get(k))), None)
        if hexv is None:
            lines.append('    <!-- 缺 %s（源键 %s 未提供） -->' % (suffix, '/'.join(keys)))
            continue
        got[suffix] = hexv
        lines.append('    <color name="%s_%s">%s</color>%s'
                     % (prefix, suffix, hexv, ('  <!-- ' + note + ' -->') if note else ''))
    # 派生：onPrimary 按对比度择优；controlHighlight = primary 20%
    primary, bg = got.get('colorPrimary'), got.get('colorBackground')
    if primary and bg:
        white_r, ink_r = contrast('#FFFFFF', primary), contrast(bg, primary)
        on_primary = '#FFFFFF' if white_r >= ink_r else bg
        lines.append('    <color name="%s_colorOnPrimary">%s</color>  <!-- 白 %.2f:1 vs 墨色 %.2f:1，择优 -->'
                     % (prefix, on_primary, white_r, ink_r))
        lines.append('    <color name="%s_colorControlHighlight">#33%s</color>  <!-- primary 20%% -->'
                     % (prefix, primary[1:]))
    # 对比度自检（门禁三对）
    for fg_k, bg_k in (('colorOnSurface', 'colorSurface'),
                       ('colorOnSurfaceVariant', 'colorSurfaceVariant'),
                       ('colorOnPrimary', 'colorPrimary')):
        if fg_k in got and bg_k in got:
            r = contrast(got[fg_k], got[bg_k])
            lines.append('    <!-- 对比度 %s/%s = %.2f:1 %s -->' % (fg_k, bg_k, r, 'OK' if r >= 4.5 else '★ 不达 4.5，须调整'))
    # 圆角阶梯
    base = rem_to_dp(vars_.get('radius'))
    if base:
        lines.append('    <!-- 圆角：源 --radius %s ≈ %ddp；建议 card=%d dialog=%d popup=%d -->'
                     % (vars_.get('radius'), base, max(base - 2, 0), base + 2, base + 2))
    return '\n'.join(lines)


def main():
    ap = argparse.ArgumentParser(description='tweakcn 主题 -> 静态主题草稿')
    ap.add_argument('source', help='主题 id / tweakcn 分享链接 / /r/themes URL / 本地 JSON 路径')
    ap.add_argument('--prefix', default='zkxx', help='令牌前缀（默认 zkxx，落地时改）')
    args = ap.parse_args()
    data = load_theme(args.source)
    css = data.get('cssVars') or data.get('css') or {}
    name = data.get('name') or data.get('title') or args.source
    print('<!-- tweakcn 主题「%s」转换草稿：粘贴前人工复核派生色与对比度 -->' % name)
    for variant in ('light', 'dark'):
        vars_ = css.get(variant)
        if vars_:
            print(emit_variant(variant, vars_, args.prefix + ('d' if variant == 'dark' else '')))
    return 0


if __name__ == '__main__':
    sys.exit(main())
