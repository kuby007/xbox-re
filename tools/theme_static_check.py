# -*- coding: utf-8 -*-
"""Step 2 静态门禁：三套主题、静态完整链、无 applyStyle / 无 framework textColor 字面、对比度 >=4.5。
只读源码，不依赖 Android SDK。CI 可挂，也可本地跑：python3 tools/theme_static_check.py <repo_root>
"""
import os, re, sys, xml.etree.ElementTree as ET

root = sys.argv[1] if len(sys.argv) > 1 else '.'
def rd(p): return open(os.path.join(root, p), encoding='utf-8').read()

fails = []
def ck(cond, msg):
    print(('  OK   ' if cond else '  FAIL ') + msg)
    if not cond: fails.append(msg)

print('== 三套主题 ==')
app = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/AppTheme.java')
ids = [('0' if i == 'DEFAULT' else i, n) for i, n in
       re.findall(r'new Builder\((DEFAULT|\d+), "([^"]+)"', app)]
ck(len(ids) == 3, 'AppTheme.ALL 恰好 3 套，实际 %s' % (ids,))
ck([i for i, _ in ids] == ['0', '1', '2'], 'id 连续 0/1/2')
ck('玻璃 · 紧凑' in app and '霜白 · 浮雕' in app, '保留霜白浮雕与玻璃紧凑')
ck('琉璃 · 晨雾' not in app and '霓虹 · 极夜' not in app and '玻璃 · 深潜' not in app, '已删另外三套')

print('\n== 编译期静态链 ==')
tg = rd('app/src/main/res/values/theme_global.xml')
ET.fromstring(tg)
styles = re.findall(r'<style name="([^"]+)" parent="([^"]*)"', tg)
ck(len(styles) == 2, '恰好 2 个非默认静态 style，实际 %s' % (styles,))
ck(all(parent == 'Theme.App' for _, parent in styles), 'parent 均为 Theme.App 完整链，不是 parent=""')
ck('applyStyle' not in rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java'), 'ThemeEngine 不再 applyStyle')
ck('setTheme(STATIC_THEMES[id])' in rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java'), 'ThemeEngine 改用 setTheme')
ck('overlayWall' not in rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java'), '不再往 content 插覆盖 View（重影根因）')
for pat in ['android:textColorPrimary', 'android:textColorSecondary', 'android:textColorHint']:
    ck(pat not in tg, '静态主题不写 framework %s' % pat)

print('\n== 入口 ==')
ad = rd('app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java')
sp = rd('app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingPersonalFragment.java')
ck('setting_app_theme' in ad and 'chooseAppTheme' in ad, '全局主题入口在外观与语言')
ck('appTheme' not in sp and 'pickAppTheme' not in sp, '个性设置里旧入口已删')
ck('setting_theme_color' in ad and 'getWall' not in ad, '主题色彩覆盖项保留')

print('\n== 对比度（WCAG >= 4.5） ==')
def lum(h):
    h = h.lstrip('#')
    if len(h) == 8: h = h[2:]
    c = [int(h[i:i+2], 16) / 255 for i in (0, 2, 4)]
    c = [v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4 for v in c]
    return .2126 * c[0] + .7152 * c[1] + .0722 * c[2]
def ratio(a, b):
    x, y = sorted([lum(a), lum(b)], reverse=True)
    return (x + .05) / (y + .05)
pairs = [
    ('霜白 主文字/底', '#FAFCFE', '#1A242B'),
    ('霜白 次文字/面', '#E9EEF4', '#525F69'),
    ('霜白 强调/前景', '#2A7361', '#FFFFFF'),
    ('玻璃紧凑 主文字/底', '#101418', '#F2F6FF'),
    ('玻璃紧凑 次文字/面', '#161B21', '#9FAAB8'),
    ('玻璃紧凑 选中胶囊', '#8FB8FF', '#0A1A33'),
]
for name, a, b in pairs:
    r = ratio(a, b)
    ck(r >= 4.5, '%s = %.2f:1' % (name, r))

print('\n== 签名链未被改动 ==')
wf = rd('.github/workflows/android-release.yml')
ck('--v1-signing-enabled false' in wf and '--v3-signing-enabled false' in wf, '仍为只签 V2')

print('\nRESULT:', 'PASS' if not fails else 'FAIL %d' % len(fails))
sys.exit(1 if fails else 0)
