# -*- coding: utf-8 -*-
"""Step 2 静态门禁：三套主题、静态完整链、applyStyle 仅限焦点色板叠加（P-90） / 无 framework textColor 字面、
对比度从 theme_colors.xml 真实令牌解析（不写死色值）、Phase B 收尾项（一次性迁移 /
getter 纯读 / Lab 与 Crash 豁免 / leanback 入口）。
只读源码，不依赖 Android SDK。本地跑：python3 tools/theme_static_check.py <repo_root>
缺文件 / 解析失败输出 FAIL 并 exit 1，不抛堆栈。
"""
import os
import re, re, sys, xml.etree.ElementTree as ET

root = sys.argv[1] if len(sys.argv) > 1 else '.'
fails = []

def ck(cond, msg):
    print(('  OK   ' if cond else '  FAIL ') + msg)
    if not cond: fails.append(msg)

def rd(p):
    try:
        return open(os.path.join(root, p), encoding='utf-8').read()
    except OSError:
        ck(False, '文件缺失: ' + p)
        return ''

print('== 四套主题 ==')
app = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/AppTheme.java')
ids = [(i, n) for i, n in
       re.findall(r'new AppTheme\((DEFAULT|\d+), "([^"]+)"', app)]
ck(len(ids) == 4, 'AppTheme.ALL 恰好 4 套（原版已取消），实际 %s' % (ids,))
ck([i for i, _ in ids] == ['1', '2', '3', '4'], 'id 为 1/2/3/4（只追加不重排）')
ck('String hint' not in app and 'hints()' not in app and '"原版"' not in app, 'AppTheme 无描述字段、无原版条目（选择器只显示名字）')
ck('玻璃 · 紧凑' in app and '霜白 · 浮雕' in app and '"Muse"' in app and 'Muse · 深' in app, '保留霜白浮雕、玻璃紧凑、Muse 与 Muse · 深')
ck('琉璃 · 晨雾' not in app and '霓虹 · 极夜' not in app and '玻璃 · 深潜' not in app, '已删另外三套')

print('\n== 编译期静态链 ==')
tg = rd('app/src/main/res/values/theme_global.xml')
try:
    ET.fromstring(tg)
except ET.ParseError as e:
    ck(False, 'theme_global.xml 解析失败: %s' % e)
styles = re.findall(r'<style name="([^"]+)" parent="([^"]*)"', tg)
ck(len(styles) == 4, '恰好 4 个非默认静态 style，实际 %s' % (styles,))
ck(all(parent == 'Theme.App' for _, parent in styles), 'parent 均为 Theme.App 完整链，不是 parent=""')
engine = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java')
# D-5 禁令的本意是禁运行时重绘（遍历视图树染色），不是禁主题套用期叠加静态 overlay。
# P-90 起唯一豁免：applyTheme 内对焦点色板 overlay 的一次 applyStyle 调用，其余出现一律 FAIL。
ck(engine.count('applyStyle') == 1 and 'applyStyle(FOCUS_OVERLAYS[palette], true)' in engine,
   'ThemeEngine 的 applyStyle 只许焦点色板叠加这一处（P-90 豁免），不得新增运行时重绘')
ck('setTheme(STATIC_THEMES[id])' in engine, 'ThemeEngine 改用 setTheme')
ck('overlayWall' not in engine, '不再往 content 插覆盖 View（重影根因）')
for pat in ['android:textColorPrimary', 'android:textColorSecondary', 'android:textColorHint']:
    ck(pat not in tg, '静态主题不写 framework %s' % pat)

print('\n== 豁免名单 ==')
ck('".lab."' not in engine and 'crashactivity' in engine, 'Lab 已收编全局主题（用户 2026-11-20 定），CrashActivity 仍在豁免名单内')

print('\n== 入口 ==')
ad = rd('app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java')
sp = rd('app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingPersonalFragment.java')
ck('setting_app_theme' in ad and 'chooseAppTheme' in ad, '全局主题入口在外观与语言')
ck('appTheme' not in sp and 'pickAppTheme' not in sp, '个性设置里旧入口已删')
ck('setting_theme_color' not in ad, '主题色已下线（用户定：只添麻烦就去掉；原 B 期「保留 + 暂停提示」断言随之作废）')
lb_layout = rd('app/src/leanback/res/layout/activity_setting_personal.xml')
lb_act = rd('app/src/leanback/java/com/fongmi/android/tv/ui/activity/SettingPersonalActivity.java')
ck('@+id/appTheme' in lb_layout and 'pickAppTheme' in lb_act, 'leanback 有全局主题入口（不再锁死）')

print('\n== 偏好迁移（一次性 + getter 纯读） ==')
setting = rd('app/src/main/java/com/fongmi/android/tv/setting/Setting.java')
m = re.search(r'public static int getAppTheme\(\) \{(.*?)\n    \}', setting, re.S)
ck(m is not None and 'Prefers.put' not in m.group(1), 'getAppTheme() 纯读，无写回')
ck('migrateAppThemeOnce' in setting and 'app_theme_migrated_v2' in setting, '一次性迁移带标记位')
ck('id >= 1 && id < 5' in setting, 'getAppTheme() 合法范围 [1,5) 与 AppTheme 4 套同步（0 归 1）')
app_java = rd('app/src/main/java/com/fongmi/android/tv/App.java')
ck('Setting.migrateAppThemeOnce()' in app_java, 'App 启动时执行迁移')

print('\n== 对比度（WCAG >= 4.5，令牌取自 theme_colors.xml） ==')
def lum(h):
    h = h.lstrip('#')
    if len(h) == 8: h = h[2:]
    c = [int(h[i:i+2], 16) / 255 for i in (0, 2, 4)]
    c = [v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4 for v in c]
    return .2126 * c[0] + .7152 * c[1] + .0722 * c[2]
def ratio(a, b):
    x, y = sorted([lum(a), lum(b)], reverse=True)
    return (x + .05) / (y + .05)

colors = {}
tc = rd('app/src/main/res/values/theme_colors.xml')
for name, val in re.findall(r'<color name="([^"]+)">(#[0-9A-Fa-f]+)</color>', tc):
    colors[name] = val
pairs = [
    ('霜白 主文字/面', 'zk2_colorOnSurface', 'zk2_colorSurface'),
    ('霜白 次文字/次面', 'zk2_colorOnSurfaceVariant', 'zk2_colorSurfaceVariant'),
    ('霜白 主按钮字/主色', 'zk2_colorOnPrimary', 'zk2_colorPrimary'),
    ('玻璃紧凑 主文字/面', 'zkg_colorOnSurface', 'zkg_colorSurface'),
    ('玻璃紧凑 次文字/次面', 'zkg_colorOnSurfaceVariant', 'zkg_colorSurfaceVariant'),
    ('玻璃紧凑 主按钮字/主色', 'zkg_colorOnPrimary', 'zkg_colorPrimary'),
    ('Muse 主文字/面', 'zkm_colorOnSurface', 'zkm_colorSurface'),
    ('Muse 次文字/次面', 'zkm_colorOnSurfaceVariant', 'zkm_colorSurfaceVariant'),
    ('Muse 主按钮字/主色', 'zkm_colorOnPrimary', 'zkm_colorPrimary'),
    ('Muse深 主文字/面', 'zkmd_colorOnSurface', 'zkmd_colorSurface'),
    ('Muse深 次文字/次面', 'zkmd_colorOnSurfaceVariant', 'zkmd_colorSurfaceVariant'),
    ('Muse深 主按钮字/主色', 'zkmd_colorOnPrimary', 'zkmd_colorPrimary'),
]
for label, fg_name, bg_name in pairs:
    fg, bg = colors.get(fg_name), colors.get(bg_name)
    if not fg or not bg:
        ck(False, '%s 令牌缺失 (%s / %s)' % (label, fg_name, bg_name))
        continue
    r = ratio(fg, bg)
    ck(r >= 4.5, '%s = %.2f:1 (%s on %s)' % (label, r, fg, bg))

print('\n== 阶段 C 迁移进度（已迁移面不许回退写死色） ==')
lb_settings = ['activity_setting.xml', 'activity_setting_enhance.xml', 'activity_setting_player.xml',
               'activity_setting_danmaku.xml', 'activity_setting_personal.xml', 'dialog_danmaku_setting.xml']
lb_all = ''.join(rd('app/src/leanback/res/layout/' + f) for f in lb_settings)
ck('textColor="@color/white"' not in lb_all and '?attr/colorOnSurface' in lb_all,
   'C-1 leanback 设置家族文字色已 attr 化（?attr/colorOnSurface）')
mb_settings = ['fragment_setting.xml', 'fragment_setting_personal.xml', 'fragment_setting_enhance.xml',
               'fragment_setting_player.xml', 'fragment_setting_danmaku.xml', 'dialog_cache_setting.xml',
               'adapter_cache_episode.xml', 'adapter_search_record.xml', 'adapter_search_word.xml']
mb_all = ''.join(rd('app/src/mobile/res/layout/' + f) for f in mb_settings)
ck('textColor="@color/white"' not in mb_all and '?attr/colorOnSurface' in mb_all,
   'C-2 mobile 设置家族文字色已 attr 化')
sel_item = rd('app/src/mobile/res/color/selector_item.xml')
ck('colorSurfaceContainer' in sel_item and '@color/black' not in sel_item,
   'C-2 卡片底 selector_item 已换主题角色色（不再 15% 黑半透）')
ck(tg.count('colorSurfaceContainer') >= 2, 'C-2 两套静态主题都定义了 colorSurfaceContainer')
ck(not os.path.exists(os.path.join(root, 'app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeStyler.java')),
   'D-5 ThemeStyler 已退役（C-3 的 tag_theme_static 机制随之删除，静态选择器本身保留）')
fs = rd('app/src/mobile/res/layout/fragment_search.xml')
ck('selector_search_scope' in fs and 'selector_filter_glass_chip' not in fs and '@color/yellow' not in fs,
   'C-3 搜索分段控件已换静态成对选择器（S3）')
scope_bg = rd('app/src/main/res/drawable/selector_search_scope.xml')
scope_tx = rd('app/src/main/res/color/selector_search_scope_text.xml')
ck('colorPrimary' in scope_bg and 'colorOnPrimary' in scope_tx, 'C-3 分段选择器颜色全部走主题 attr')
hot = rd('app/src/mobile/res/layout/adapter_search_hot_word.xml')
ck('?attr/colorOnSurface' in hot, 'C-3 热榜 chip 文字已 attr 化（S4）')
hwa = rd('app/src/mobile/java/com/fongmi/android/tv/ui/adapter/HotWordAdapter.java')
ck('tag_theme_static' not in hwa, 'D-5 热榜适配器不再打已退役的 tag_theme_static 标记')
lb_search = rd('app/src/leanback/res/layout/activity_search.xml')
ck('selector_search_scope' in lb_search and 'selector_site_item' not in lb_search,
   'C-4 leanback 搜索三段控件复用静态选择器')
lb_hot = rd('app/src/leanback/res/layout/adapter_search_hot_word.xml')
lb_norm = rd('app/src/leanback/res/drawable/shape_search_hot_word_normal.xml')
ck('?attr/colorOnSurface' in lb_hot and 'colorSurfaceContainer' in lb_norm,
   'C-4 leanback 热榜 chip 底/字成对 attr 化')
lb_act = rd('app/src/leanback/java/com/fongmi/android/tv/ui/activity/SearchActivity.java')
ck('tag_theme_static' not in lb_act, 'D-5 leanback 搜索页不再打已退役的 tag_theme_static 标记')
shape = rd('app/src/main/res/drawable/shape_shell_proxy_dialog.xml')
ck('?attr/webhtvDialogPanel' in shape, 'D-1a 弹窗面板底走 webhtvDialogPanel attr')
main_styles = rd('app/src/main/res/values/styles.xml')
ck(all(n in main_styles for n in ('Theme.WebHTV.Dialog.Frost', 'Theme.WebHTV.Dialog.Glass', 'Theme.WebHTV.Dialog.Muse', 'Theme.WebHTV.Dialog.MuseDark')),
   'D-1a 四套静态主题各有弹窗主题')
engine = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java')
ck('dialogThemeRes' in engine and 'styleDialog' not in engine,
   'D-1a ThemeEngine 提供 dialogThemeRes 且已删除 styleDialog 运行时重绘')
ld = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/LightDialog.java')
ck('themedContext' in ld and 'isPlayerScreen' in ld, 'D-1a LightDialog 按主题包装上下文且豁免界面保持浅色')
import glob as _glob
dlg_sel = ''.join(rd(os.path.relpath(f, root)) for f in _glob.glob(os.path.join(root, 'app/src/main/res/color/dialog_*.xml')))
ck('android:color="#' not in dlg_sel and '?attr/colorPrimary' in dlg_sel,
   'D-1b dialog_* 颜色选择器已全部 attr 化（无写死色值）')
for _f in ('BaseAlertDialog.java', 'BaseSideSheetDialog.java', 'ChoiceDialog.java', 'DanmakuSearchDialog.java'):
    ck('dialogThemeRes' in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/' + _f),
       'D-1b ' + _f + ' 已挂弹窗主题路由')
_bad = []
for _d in ('main', 'mobile', 'leanback'):
    for _p in _glob.glob(os.path.join(root, 'app/src', _d, 'res/layout/*.xml')):
        _s = open(_p, encoding='utf-8').read()
        if 'dialog_player_osd' in _p or 'lab_' in _s or 'selector_control_sheet' in _s:
            continue  # 播放器豁免面 / Lab / 播放控制面不参与弹窗转换
        if ('shape_shell_proxy_dialog' in _s or '/dialog_' in _p) and any(
                h in _s for h in ('textColor="#202124"', 'textColor="#5F6368"', 'textColor="#174EA6"',
                                  'textColor="#303134"', 'textColor="#B3261E"', 'textColor="@color/black"')):
            _bad.append(os.path.basename(_p))
ck(not _bad, 'D-1b-2 弹窗布局写死文字色已清零（残留: %s）' % (_bad[:5],))
appear = rd('app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java')
mbase = rd('app/src/mobile/java/com/fongmi/android/tv/ui/base/BaseActivity.java')
setting_j = rd('app/src/main/java/com/fongmi/android/tv/setting/Setting.java')
ck('setting_theme_color' not in appear and 'ThemeDialog' not in appear,
   '主题色下线：外观弹窗已无主题色行')
ck('DynamicColors' not in mbase and 'getDynamicColor' not in setting_j and 'getThemeColor' not in setting_j,
   '主题色下线：DynamicColors 注入与 Setting 主题色 API 已删除')
ck(not os.path.exists(os.path.join(root, 'app/src/mobile/java/com/fongmi/android/tv/ui/dialog/ThemeDialog.java')),
   '主题色下线：ThemeDialog 已删除')
upd = rd('app/src/main/res/layout/dialog_update_settings.xml')
ck('tabIndicatorColor="?attr/colorPrimary"' in upd and 'tabTextColor="?attr/colorOnSurfaceVariant"' in upd,
   'D-2 更新设置 TabLayout 已 attr 化')
vod = rd('app/src/mobile/res/layout/fragment_vod.xml')
ck('FloatingActionButton' not in vod and vod.count('AppCompatImageButton') == 3, 'D-2/P-78 首页三悬浮钮已换 AppCompatImageButton 无底（FAB 底板/阴影管线在浅色主题留方块模糊，用户令改与漏斗钮同款）')
nav = rd('app/src/mobile/res/color/selector_nav.xml') or rd('app/src/main/res/color/selector_nav.xml')
ck('?attr/colorPrimary' in nav, 'D-2 底部导航选中态走 colorPrimary（未选白字为压壁纸的 B 类设计，存档）')
_d3 = ''.join(rd(p) for p in (
    'app/src/main/res/layout/dialog_custom_csp.xml', 'app/src/main/res/layout/dialog_shell_proxy.xml',
    'app/src/main/res/layout/dialog_playback_webhook.xml', 'app/src/mobile/res/layout/dialog_config.xml'))
ck('boxBackgroundColor="@color/white"' not in _d3 and 'boxBackgroundColor="?attr/' in _d3,
   'D-3 弹窗输入框盒底已 attr 化（具体底色角色由 D-3b 断言锁定为 colorSurfaceContainer）')
ck('textColorHint="#666666"' not in _d3 and 'textColorHint="#8A8F98"' not in _d3,
   'D-3 弹窗输入提示色已 attr 化（输入文字本体走 colorOnSurface）')
ck('boxBackgroundColor="?attr/colorSurfaceContainer"' in _d3 and 'boxBackgroundColor="?attr/colorSurface"' not in _d3,
   'D-3b 输入框底色按 Muse 方案：软底 colorSurfaceContainer（边框 outlineVariant/焦点 colorPrimary 已由 D-1b-1 选择器承载）')

print('\n== 阶段D-4 长尾白字 A/B 分类 ==')
# B 类 = 文字位于媒体/自带深色设计面上（播放器与控制层、弹幕、Lab 豁免页、
# 海报与抓帧条目、玻璃面板弹窗、键盘/站点等自带选择器底的条目、XPopup 深色变体、
# TV 崩溃页）。这些文件保留 @color/white 系文字，属设计豁免；
# （首页压壁纸元素已由 webhtvOnWallpaper attr 接管，不再入 B 类。）
# 清单外任何布局再出现白色文字即判失败，防止长尾回潮。
B_EXEMPT = {
    "leanback/res/layout/activity_crash.xml",
    "leanback/res/layout/activity_video.xml",
    "leanback/res/layout/adapter_keyboard_text.xml",
    "leanback/res/layout/adapter_search.xml",
    "leanback/res/layout/dialog_content.xml",
    "leanback/res/layout/dialog_danmaku.xml",
    "leanback/res/layout/dialog_episode_list.xml",
    "leanback/res/layout/dialog_offset.xml",
    "leanback/res/layout/dialog_pass.xml",
    "leanback/res/layout/dialog_quick_search.xml",
    "leanback/res/layout/dialog_timer.xml",
    "leanback/res/layout/dialog_title.xml",
    "leanback/res/layout/dialog_track.xml",
    "leanback/res/layout/view_control_seek.xml",
    "leanback/res/layout/view_danmaku_appearance.xml",
    "leanback/res/layout/view_danmaku_timing.xml",
    "leanback/res/layout/view_widget_cast.xml",
    "leanback/res/layout/view_widget_live.xml",
    "leanback/res/layout/view_widget_vod.xml",
    "leanback/res/layout/view_progress.xml",
    "mobile/res/layout/view_progress.xml",
    "main/res/layout/activity_lab_detail.xml",
    "main/res/layout/activity_lab_output.xml",
    "main/res/layout/adapter_lab_command_compact.xml",
    "main/res/layout/adapter_lab_package.xml",
    "main/res/layout/dialog_lab_command_sheet.xml",
    "main/res/layout/item_rect_radius2_dark.xml",
    "main/res/layout/item_rect_radius_dark.xml",
    "main/res/layout/pop_custom_center_recycler_view_dark.xml",
    "main/res/layout/pop_open_message.xml",
    "main/res/layout/view_player_osd.xml",
    "mobile/res/layout/activity_live.xml",
    "mobile/res/layout/activity_video.xml",
    "mobile/res/layout/dialog_danmaku.xml",
    "mobile/res/layout/dialog_danmaku_search.xml",
    "mobile/res/layout/item_icon_3_fill.xml",
    "mobile/res/layout/item_movie_tools.xml",
    "mobile/res/layout/item_movie_tools_marquee.xml",
    "mobile/res/layout/item_movie_two_col.xml",
    "mobile/res/layout/item_pic_square.xml",
    "mobile/res/layout/item_pic_square2.xml",
    "mobile/res/layout/item_pic_two_card_col.xml",
    "mobile/res/layout/item_pic_two_col.xml",
    "mobile/res/layout/view_control_live.xml",
    "mobile/res/layout/view_control_seek.xml",
    "mobile/res/layout/view_control_vod.xml",
    "mobile/res/layout/view_widget_live.xml",
    "mobile/res/layout/view_widget_vod.xml",
}
import glob as _glob
_white_now = set()
for _pat in ('app/src/main/res/layout/*.xml', 'app/src/mobile/res/layout/*.xml', 'app/src/leanback/res/layout/*.xml'):
    for _p in _glob.glob(os.path.join(root, _pat)):
        if 'textColor="@color/white' in open(_p, encoding='utf-8', errors='ignore').read():
            _white_now.add(os.path.relpath(_p, os.path.join(root, 'app/src')))
if _white_now != B_EXEMPT:
    print('  D-4 diff: extra=%s missing=%s' % (sorted(_white_now - B_EXEMPT), sorted(B_EXEMPT - _white_now)))
ck(_white_now == B_EXEMPT,
   'D-4 白字布局集合与 B 类豁免登记完全一致（A 类已清零，新增白字必须先分类）')

print('\n== 阶段Q 搜索结果白字漏网（2026-11-20 真机反馈） ==')
# D-4 把搜索结果条目整文件归入 B 类（海报条目）过宽：mobile 条目的名称/备注
# 位于 shape_vod_list（black_20）卡面上、leanback 条目的名称位于海报下方
# shape_vod_name（black_20）条上，浅色主题下白字落在浅灰卡面上看不清；
# leanback 搜索记录/推荐词 chip 与 mobile 同名文件不一致地漏改。
# 海报之上的站点 chip 与备注（leanback）仍为媒体面白字，保留 B 类登记。
_sa_m = rd('app/src/mobile/res/layout/adapter_search.xml')
ck('textColor="@color/white' not in _sa_m and _sa_m.count('?attr/colorOnSurface') >= 2,
   'Q mobile 搜索结果条目名称/备注已 attr 化（卡面文字随主题）')
_sa_l = rd('app/src/leanback/res/layout/adapter_search.xml')
_ni = _sa_l.find('android:id="@+id/name"')
ck(_ni > 0 and '?attr/colorOnSurface' in _sa_l[_ni:_ni + 600],
   'Q leanback 搜索结果条目名称（海报下方条）已 attr 化')
for _f in ('adapter_search_record.xml', 'adapter_search_word.xml'):
    _t = rd('app/src/leanback/res/layout/' + _f)
    ck('textColor="@color/white' not in _t and '?attr/colorOnSurface' in _t,
       'Q leanback ' + _f + ' 已与 mobile 同名文件一致 attr 化')

print('\n== 阶段Q2 播放缓冲层网速文字还原（2026-11-20 真机反馈） ==')
# view_progress 是播放器缓冲浮层（仅 activity_video/live/cast 引用），永远压在
# 黑色视频面上；D-4 曾误判为 A 类把 traffic 文字改 ?attr/colorOnSurface，
# 浅色主题下解析为深色字落在黑面上看不见。已还原白色并归入 B 类媒体面，
# 此断言防止再被主题清理误扫（播放器内部按用户定案不主动改动，本次为还原误改）。
for _f in ('app/src/mobile/res/layout/view_progress.xml',
           'app/src/leanback/res/layout/view_progress.xml'):
    _t = rd(_f)
    _ti = _t.find('android:id="@+id/traffic"')
    ck(_ti > 0 and '@color/white' in _t[_ti:_ti + 400],
       'Q2 ' + _f.split('/')[2] + ' 缓冲层网速文字保持白色（媒体面）')

print('\n== 阶段R 工具栏 chrome 跟随主题（2026-11-20 真机反馈） ==')
# 搜索页顶部在浅色主题下整条消失：标题色住在 ToolbarTextAppearance 样式里
# （写死白色）、返回箭头被 navigationIconTint 写死白色、菜单图标是白色矢量，
# D-4 当年只扫布局里的 textColor 白字，三处全漏。深色主题无此问题。
# 已改：样式去掉白色覆盖（继承 M3 TitleLarge=colorOnSurface，H 区仍守
# 「样式内禁用自定义 attr」防崩溃）、13 个 mobile 布局删白色返回 tint、
# 搜索/结果页工具栏加 iconTint、设置页白色图标加 tint。
import re as _re_r
for _sp2 in ('app/src/main/res/values/styles.xml', 'app/src/mobile/res/values/styles.xml'):
    _m = _re_r.search(r'<style name="ToolbarTextAppearance".*?</style>', rd(_sp2), _re_r.S)
    ck(bool(_m) and '@color/white' not in _m.group(0), 'R 标题样式非写死白色：%s' % _sp2)
_nav_white = [os.path.basename(_f) for _f in sorted(_glob.glob(os.path.join(root, 'app/src/mobile/res/layout/*.xml')))
              if 'navigationIconTint="@android:color/white"' in rd(os.path.relpath(_f, root))]
ck(not _nav_white, 'R mobile 布局无写死白色返回箭头 tint')
ck('app:iconTint="?attr/colorOnSurface"' in rd('app/src/mobile/res/layout/fragment_search.xml'),
   'R 搜索页工具栏菜单图标走 iconTint')
ck('app:iconTint="?attr/colorOnSurface"' in rd('app/src/mobile/res/layout/fragment_collect.xml'),
   'R 搜索结果页工具栏菜单图标走 iconTint')
for _lp, _want in (('app/src/mobile/res/layout/fragment_setting.xml', 6),
                   ('app/src/leanback/res/layout/activity_setting.xml', 6)):
    ck(rd(_lp).count('app:tint="?attr/colorOnSurface"') >= _want, 'R 设置页图标已 tint：%s' % _lp)

print('\n== 阶段S 直播经典列表样式跟随主题（2026-11-20 真机反馈） ==')
# 直播「经典」列表样式原设计是白色 14% 透底 + 白字，预设深色背板；浅色主题下
# 背板变白，白底白字整片消失（玻璃样式是深底白字，不受影响）。已改走
# colorOnSurface（深色主题下即近白色，观感不变），信息卡文字由
# LiveActivity.applyLiveListStyle 按样式在运行时切换（经典=主题色/玻璃=白色系）。
# 2026-11-22 P-89 演进：片子填充已改归甲类百搭蒙版 webhtvMask（浅灰透50%，
# 在黑白背板上均显形，不再复现白底消失）；防消失职责改由文字选择器承担——
# selector_live_text_classic 必须继续跟随 colorOnSurface、不得回退固定白色。
_ct = rd('app/src/mobile/res/color/selector_live_text_classic.xml')
ck('@color/white' not in _ct and '?attr/colorOnSurface' in _ct,
   'S 直播经典样式文字走 colorOnSurface：selector_live_text_classic.xml')
_ct = rd('app/src/mobile/res/color/selector_live_classic.xml')
ck('@color/white' not in _ct and 'webhtvMask' in _ct,
   'S/P-89 直播经典片子填充走百搭蒙版 webhtvMask：selector_live_classic.xml')
_la = rd('app/src/mobile/java/com/fongmi/android/tv/ui/activity/LiveActivity.java')
_als = _la.find('void applyLiveListStyle')
ck(_als > 0 and 'R.attr.colorOnSurface' in _la[_als:_als + 4000] and 'liveLogoFallback' in _la[_als:_als + 4000],
   'S LiveActivity 信息卡文字随列表样式切换')

print('\n== 阶段T 导入加固（2026-11-20 审计后） ==')
# I-1: LAN 上传解压防 Zip Slip + 如实报错；landBytes 唯一临时名 + finally 清理 + 不直写目标
_fu = rd('app/src/main/java/com/fongmi/android/tv/utils/FileUtil.java')
ck('getCanonicalPath().startsWith(root)' in _fu and 'ZIP_MAX_TOTAL_BYTES' in _fu,
   'T zipDecompress 有 containment 与总量上限')
ck('zipDecompress(temp, Path.root(path))) return Nano.error' in rd('app/src/main/java/com/fongmi/android/tv/server/process/Local.java'),
   'T Local.upload 解压失败如实返回错误')
_si = rd('app/src/main/java/com/fongmi/android/tv/utils/ScriptImport.java')
ck('createTempFile' in _si and 'finally' in _si and '.import-staging-' in _si,
   'T landBytes 唯一临时名 + staging 目录')
# I-3: GBK 条目名回退 + 内容嗅探 + 远程文件名 + 显示名不整文件复制
ck('GBK' in _si and 'zipCharset' in _si, 'T landScriptZip 有 GBK 条目名回退')
ck('kindOfContent' in _si, 'T ScriptImport 有内容嗅探兜底')
_dm = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java')
ck('kindOfContent' in _dm and 'Content-Disposition' in _dm and 'downloadRemote' in _dm,
   'T 远程导入用嗅探兜底 + Content-Disposition 文件名')
ck(_dm.count('FileChooser.getPathFromUri') == 1, 'T displayName 不再整文件复制取名字（仅余文件夹选择一处）')
print('\n== 阶段U 深色弹窗家族（审计 dark-dialog-audit） ==')
# U-1: 四套主题的应用主题/弹窗 overlay/完整弹窗主题都必须定义 colorSurfaceContainerHigh，
# 否则 Material 默认面板沿父链回落系统 DayNight 白板（RC-1：导入菜单/缓存视频白板根因）
_sty = rd('app/src/main/res/values/styles.xml')
_tgl = rd('app/src/main/res/values/theme_global.xml')
for _p in ('zk2', 'zkg', 'zkm', 'zkmd'):
    _needle = 'colorSurfaceContainerHigh">@color/%s_colorSurfaceVariant' % _p
    ck(_sty.count(_needle) >= 2 and _tgl.count(_needle) >= 1,
       'U 主题 %s 的 overlay/弹窗主题/应用主题均定义面板色 High' % _p)
# U-2: 弹窗/设置行文字禁止写死深色（RC-3）——面板已主题化时黑字在深色下不可见
for _f in ('app/src/mobile/res/layout/adapter_home_button_config.xml',
           'app/src/main/res/layout/adapter_player_button_config.xml',
           'app/src/mobile/res/layout/adapter_player_osd.xml',
           'app/src/mobile/res/layout/dialog_player_osd.xml',
           'app/src/mobile/res/layout/adapter_restore.xml',
           'app/src/main/res/layout/adapter_shell_proxy_rule.xml'):
    _x = rd(_f)
    ck('textColor="#202124"' not in _x and 'textColor="#5F6368"' not in _x and '"#5F6368"' not in _x,
       'U 布局 %s 无写死深色文字/图标' % _f.split('/')[-1])
_dbg = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/DebugLogDialog.java')
ck('setTextColor(Color.parseColor("#5F6368"))' not in _dbg and 'setTextColor(Color.parseColor("#202124"))' not in _dbg,
   'U DebugLogDialog 正文/标签走主题色')
# U-3: 指定文件内的弹窗构建必须带 dialogOverlayRes（RC-4 裸构建清零，豁免：Crash/播放器/海阔/Lab 旧系）
for _f in ('app/src/mobile/java/com/fongmi/android/tv/ui/dialog/CacheSettingDialog.java',
           'app/src/main/java/com/fongmi/android/tv/ui/dialog/ShortDramaSourceDialog.java',
           'app/src/mobile/java/com/fongmi/android/tv/ui/activity/CacheActivity.java',
           'app/src/mobile/java/com/fongmi/android/tv/ui/activity/CacheDetailActivity.java',
           'app/src/mobile/java/com/fongmi/android/tv/ui/activity/HistoryActivity.java',
           'app/src/mobile/java/com/fongmi/android/tv/ui/activity/KeepActivity.java',
           'app/src/mobile/java/com/fongmi/android/tv/ui/dialog/WebDialog.java',
           'app/src/leanback/java/com/fongmi/android/tv/ui/dialog/WebDialog.java',
           'app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingPersonalFragment.java',
           'app/src/leanback/java/com/fongmi/android/tv/ui/activity/SettingPersonalActivity.java',
           'app/src/leanback/java/com/fongmi/android/tv/ui/dialog/HomeMenuKeyDialog.java'):
    ck('dialogOverlayRes()' in rd(_f), 'U 弹窗构建带主题 overlay: %s' % _f.split('/')[-1])
_dbg2 = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/DebugLogDialog.java')
ck('androidx.appcompat.app.AlertDialog.Builder' not in _dbg2 and 'new android.widget.Button' not in _dbg2,
   'U DebugLogDialog 子弹窗与按钮已主题化构建')
ck('ChoiceDialog.showSingle' in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java'),
   'U 脚本导入菜单主题面板（P-69 起改走 ChoiceDialog 自带主题，取代原 LightDialog.apply(menu) 口径）')
# U-4: 单面写死面板/借壁纸页面（RC-2 布局版 + RC-7）
ck('?attr/webhtvDialogPanel' in rd('app/src/main/res/drawable/shape_one_key_sync_dialog.xml'),
   'U 一键同步 sheet 面板走主题')
ck('background.setColor(Color.WHITE)' not in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/BackupProgressDialog.java'),
   'U BackupProgressDialog 面板走主题色')
ck('selector_git_cloud_card' in rd('app/src/leanback/res/layout/adapter_restore.xml'), 'U 备份条目卡主题化: leanback')
ck('selector_bullet_cell_full' in rd('app/src/mobile/res/layout/adapter_restore.xml'), 'P-65 备份条目卡套用子弹头主题: mobile（ supersede U 的 git cloud 卡口径，用户定版与点播订阅统一）')
ck('?attr/colorSurface' in rd('app/src/main/res/layout/activity_app_branding.xml'),
   'U APP 图标页有自有表面、不再借壁纸当底')
# U-5: 工具栏溢出菜单图标 tint 跟主题弹窗文字色（RC-5），旧浅色 ToolbarPopupTheme 退役
ck('#2D4C55' not in rd('app/src/mobile/res/menu/menu_vod.xml'), 'U menu_vod 无写死深青 tint')
_vf = rd('app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java')
ck('popupTextColorRes()' in _vf and '#2D4C55' not in _vf, 'U VodFragment 菜单 tint 走 ThemeEngine.popupTextColorRes')
ck('ToolbarPopupTheme' not in rd('app/src/mobile/res/values/styles.xml')
   and 'ToolbarPopupTheme' not in rd('app/src/mobile/res/layout/fragment_vod.xml'),
   'U 旧浅色 ToolbarPopupTheme 已退役')
# U-6: 手搭 UI 的颜色漏斗必须走主题（RC-2）——RemoteTrust 的 text/background 两处漏斗
_rt = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/RemoteTrustDialog.java')
ck(_rt.count('MaterialColors.getColor') >= 6 and 'setBoxBackgroundColor(Color.WHITE)' not in _rt
   and 'input.setTextColor(Color.BLACK)' not in _rt,
   'U RemoteTrustDialog 中性色漏斗已主题化（状态语义色保留）')
# U-7: GitCloudDialog 手搭 UI 漏斗走主题（RC-2）
_gc = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/GitCloudDialog.java')
ck('setBoxBackgroundColor(Color.WHITE)' not in _gc and _gc.count('mc(com.google.android.material.R.attr') >= 10
   and 'private int mc(int attr, int fallback)' in _gc,
   'U GitCloudDialog 中性色漏斗已主题化')
# U-8: CSP 行卡/登录态分区卡/下载玻璃面板/AI 预览窗（RC-2 残余面）
ck('?attr/colorSurfaceContainer' in rd('app/src/main/res/drawable/selector_custom_csp_item.xml'),
   'U CSP 行卡走主题容器色')
ck('themedHex' in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/CustomCspDialog.java'),
   'U CustomCspDialog 行卡颜色漏斗已主题化')
_ls = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/LoginStateLearnDialog.java')
ck('0xCC000000' not in _ls and _ls.count('0x99000000') == 0, 'U 登录态分区卡文字走主题色')
for _f in ('app/src/main/res/drawable/shape_dialog_glass_white_panel.xml',
           'app/src/main/res/drawable/shape_dialog_glass_white_sheet.xml'):
    ck('?attr/webhtvDialogPanel' in rd(_f), 'U 下载玻璃面板走主题: %s' % _f.split('/')[-1])
ck('#B3000000' not in rd('app/src/main/res/layout/dialog_download_delete_confirm.xml'),
   'U 下载删除确认文字走主题色')
ck('#F6F8FC' not in rd('app/src/main/res/layout/dialog_ai_group_rule_preview.xml'),
   'U AI 规则预览窗走主题色')
ck('#5F6368' not in rd('app/src/main/res/layout/adapter_custom_csp.xml'),
   'U CSP 条目布局文字/图标走主题色')
# U-9: Lab 收编（用户 2026-11-20 定）——弹窗走全局主题、页面 applyTheme
for _f in ('app/src/main/java/com/fongmi/android/tv/lab/LabActivity.java',
           'app/src/main/java/com/fongmi/android/tv/lab/LabDetailActivity.java',
           'app/src/main/java/com/fongmi/android/tv/lab/LabActions.java',
           'app/src/main/java/com/fongmi/android/tv/lab/LabCommandSheet.java',
           'app/src/main/java/com/fongmi/android/tv/lab/LabCommandEditDialog.java',
           'app/src/main/java/com/fongmi/android/tv/lab/LabFileBrowserDialog.java',
           'app/src/main/java/com/fongmi/android/tv/lab/LabOutputDialog.java',
           'app/src/main/java/com/fongmi/android/tv/lab/LabRunningDialog.java',
           'app/src/main/java/com/fongmi/android/tv/lab/LabVariableDialog.java'):
    _x = rd(_f)
    ck('Theme_App_Lab_Dialog' not in _x and 'Theme_App_Lab_DayNight_Dialog' not in _x,
       'U Lab 弹窗已脱离 Lab 自有主题: %s' % _f.split('/')[-1])
ck('ThemeEngine.applyTheme(this)' in rd('app/src/main/java/com/fongmi/android/tv/lab/LabActivity.java')
   and 'ThemeEngine.applyTheme(this)' in rd('app/src/main/java/com/fongmi/android/tv/lab/LabDetailActivity.java'),
   'U Lab 列表/详情页接入全局静态主题')
# U-10: Lab 页面/卡片/按钮资源主题化（收编第二部分；状态 chip 的饱和色+白字保留）
ck('?attr/colorSurfaceContainer' in rd('app/src/main/res/drawable/shape_lab_card.xml')
   and '?attr/webhtvDialogPanel' in rd('app/src/main/res/drawable/shape_lab_sheet_bg.xml')
   and '?attr/colorPrimary' in rd('app/src/main/res/drawable/shape_lab_run_btn.xml'),
   'U Lab 卡片/sheet/运行按钮走主题色')
ck('lab_text_primary' not in rd('app/src/main/res/layout/dialog_lab_settings.xml'),
   'U Lab 设置弹窗文字走主题色')
# U-11: Java 侧 attr 字段来源纪律——colorPrimary/colorError 在 appcompat R，Material R 无此字段
import glob as _g2
_bad = []
for _p in _g2.glob(os.path.join(root, 'app/src/*/java/**/*.java'), recursive=True):
    _s = open(_p, encoding='utf-8', errors='ignore').read()
    if re.search(r'material\.R\.attr\.colorPrimary\b', _s) or re.search(r'material\.R\.attr\.colorError\b', _s) or 'appcompat.R.attr.colorErrorContainer' in _s or 'appcompat.R.attr.colorPrimaryContainer' in _s or 'tv.com.fongmi' in _s:
        _bad.append(_p)
ck(not _bad, 'U 无错误的 attr 字段来源/双写包名: %s' % _bad)
# ===== W 区：工具栏标题色走主题（2026-11-20 设置页标题看不清的根因）=====
# 根因：ToolbarTextAppearance 的父级 TitleLarge 不带文字色，标题回落 framework
# android:textColorPrimary——它来自 DayNight 基底（跟系统深浅），不跟 app 静态主题；
# 系统浅色 + app 深色主题时标题呈深色压深底。修法：外观内显式钉 ?attr/colorOnSurface
# （静态主题本身仍不写 framework 文字色，维持既有门禁规则）。
print('\n== 阶段W 工具栏标题色 ==')
for _f in ('app/src/main/res/values/styles.xml', 'app/src/mobile/res/values/styles.xml'):
    _s = rd(_f)
    _m = _re.search(r'<style name="ToolbarTextAppearance".*?</style>', _s, _re.S) if '_re' in dir() else None
    import re as _re_w2
    _m = _re_w2.search(r'<style name="ToolbarTextAppearance".*?</style>', _s, _re_w2.S)
    _blk = _m.group(0) if _m else ''
    ck('android:textColor">?attr/colorOnSurface' in _blk, 'W ToolbarTextAppearance 标题色跟主题: ' + _f.split('/')[-2])

_lab = rd('app/src/main/java/com/fongmi/android/tv/lab/LabActivity.java')
ck('getColor(R.color.lab_text_primary)' not in _lab and 'getColor(R.color.lab_text_secondary)' not in _lab, 'W Lab 导入输入框文字走弹窗主题色（不跟系统深浅）')
print('\n== 阶段X: 用户逐条上报修复（同步家族） ==')
for _f in ('ViewingRecordSyncDialog', 'PlaybackRemoteSyncDialog', 'PlaybackWebhookDialog'):
    _c = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/%s.java' % _f)
    ck('parseColor("#F5F6F7")' not in _c and 'parseColor("#FFFFFF")' not in _c and 'Color.BLACK, true' not in _c, 'X %s 卡片/徽章/标题走主题色' % _f)
_whd = rd('app/src/main/res/layout/dialog_web_home_extension_debug.xml')
ck('@color/white' not in _whd and '#FAFAFA' not in _whd, 'X WebHome 调试网络页底色走主题容器')
_whdj = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/WebHomeExtensionDebugDialog.java')
ck('#DCEBFF' not in _whdj and '#202124' not in _whdj and '#174EA6")' not in _whdj.replace('0xFF174EA6', ''), 'X WebHome 调试网络行色走主题角色')
_lsp = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/LoginStatePathDialog.java')
ck('#F8FAFD' not in _lsp and 'return Color.parseColor("#202124")' not in _lsp, 'X 登录态路径编辑器/条目名走主题色')
ck('#F3F5F7' not in rd('app/src/main/res/drawable/shape_sync_device_item_normal.xml'), 'X 登录态分区卡走主题容器')
ck('#EEF3FE' not in rd('app/src/main/res/drawable/shape_login_state_badge.xml'), 'X 登录态徽章走主题容器')
ck('@color/white' not in rd('app/src/main/res/layout/dialog_shell_proxy.xml'), 'X Proxy 模式面板走主题底')
_rs = rd('app/src/mobile/res/layout/adapter_restore.xml')
ck('android:textSize="16sp"' in _rs and 'android:textSize="12sp"' not in _rs, 'X 备份条目字号对齐设置行（16/14）')
ck('shape_shell_proxy_dialog' in rd('app/src/mobile/res/layout/dialog_restore.xml'), 'X 选择备份面板与其他弹窗统一')
for _f, _pat in (('SiteFeatureDialog.java', 'new EditText(activity)'), ('WebHomeThemeDialog.java', 'new EditText(activity)')):
    ck(_pat not in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/' + _f), 'X %s 输入框套弹窗主题' % _f)
ck('new EditText(this)' not in rd('app/src/mobile/java/com/fongmi/android/tv/ui/activity/AdBlockActivity.java'), 'X AdBlock 输入框套弹窗主题')
ck('app:tint="@color/dialog_tonal_button_text"' not in rd('app/src/main/res/layout/adapter_player_button_config.xml'), 'X 播放器按钮眼睛 tint 走主题色')
ck('app:tint="@color/dialog_tonal_button_text"' not in rd('app/src/mobile/res/layout/adapter_player_osd.xml') and 'app:tint="@color/dialog_tonal_button_text"' not in rd('app/src/leanback/res/layout/adapter_player_osd.xml'), 'X 屏显眼睛 tint 走主题色（双 flavor）')
ck('#202124' not in rd('app/src/leanback/res/layout/adapter_player_osd.xml') and '#202124' not in rd('app/src/leanback/res/layout/dialog_player_osd.xml'), 'X leanback 屏显标题/行名走主题色')
ck('@color/white"' not in rd('app/src/leanback/res/layout/dialog_home_button.xml'), 'X leanback 首页按钮标题走主题色')
ck('#202124' not in rd('app/src/mobile/res/layout/adapter_device.xml'), 'X 设备行名走主题色')
ck('Color.rgb(32, 33, 36)' not in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/GroupRuleDialog.java'), 'X AI 规则复选框文字走主题色')
ck('parseColor("#202124")' not in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/CspWarmupDialog.java') and 'parseColor("#202124")' not in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/SliderNumberDialog.java'), 'X 预热/滑杆弹窗文字走主题色')
ck('#FFFFFF' not in rd('app/src/main/res/drawable/selector_update_version_item.xml'), 'X 更新版本卡走主题容器')
ck('@color/white' not in rd('app/src/mobile/res/layout/dialog_apk_push_method.xml'), 'X 推送方式按钮走主题底')
ck('2f / 3f' in rd('app/src/mobile/java/com/fongmi/android/tv/ui/dialog/SiteDialog.java'), 'X 站点弹窗高度固定（底部片屏高 2/3、列表吃满剩余高度，筛选时不跳动；原固定 376dp 口径已被修改点5取代）')
ck('setTint(Color.WHITE)' not in rd('app/src/mobile/java/com/fongmi/android/tv/ui/fragment/CollectFragment.java'), 'X 搜集页列切换图标 tint 走主题色')
ck('liveSetting.setColorFilter' in rd('app/src/mobile/java/com/fongmi/android/tv/ui/activity/LiveActivity.java'), 'X 直播经典样式齿轮随主题取色')
_te = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java')
ck('name.contains(".lab.")' not in _te, 'X Lab 页面跟随全局主题（豁免已解除）')
ck('navigationIconTint="@android:color/white"' not in rd('app/src/main/res/layout/activity_lab.xml') and 'navigationIconTint="@android:color/white"' not in rd('app/src/main/res/layout/activity_lab_detail.xml'), 'X Lab 工具栏返回箭头走主题色')
import re as _re2
for _fn, _styles in (('app/src/main/res/values/theme_global.xml', ('Theme_Global_Frost', 'Theme_Global_GlassCompact', 'Theme_Global_Muse', 'Theme_Global_MuseDark')),
                     ('app/src/main/res/values/styles.xml', ('ThemeOverlay.WebHTV.Dialog.Frost', 'ThemeOverlay.WebHTV.Dialog.Glass', 'ThemeOverlay.WebHTV.Dialog.Muse', 'ThemeOverlay.WebHTV.Dialog.MuseDark', 'Theme.WebHTV.Dialog.Frost', 'Theme.WebHTV.Dialog.Glass', 'Theme.WebHTV.Dialog.Muse', 'Theme.WebHTV.Dialog.MuseDark'))):
    _src = rd(_fn)
    for _sn in _styles:
        _m = _re2.search(r'<style name="' + _sn + r'"[^>]*>(.*?)</style>', _src, _re2.S)
        ck(_m is not None and 'colorErrorContainer' in _m.group(1) and 'colorSecondaryContainer' in _m.group(1) and 'name="colorError">' in _m.group(1), 'X %s 定义 error/secondary 容器（不回落系统 DayNight）' % _sn)
print('\n== 阶段Y: 归集一期（共享取色/状态色表） ==')
ck('public static int color(Context context, int attr, int fallback)' in rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java'), 'Y 共享取色 ThemeEngine.color 存在')
_st = rd('app/src/main/res/values/theme_status_colors.xml')
ck(all(('name="%s"' % _n) in _st for _n in ('status_ok', 'status_warn', 'status_warn_deep', 'status_error')), 'Y 语义状态色表单一来源')
for _f in ('ViewingRecordSyncDialog', 'PlaybackRemoteSyncDialog', 'PlaybackWebhookDialog', 'WebHomeExtensionDebugDialog', 'LoginStatePathDialog'):
    ck('private int mc(' not in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/%s.java' % _f), 'Y %s 已收敛共享取色' % _f)
# Y-1/Y-2 硬规则（归集一期）：防中性色写死与裸输入框回潮。豁免登记（理由见 docs/dialog-token-registry.md）：
_Y_EXEMPT_NEUTRAL = {'GitCloudDialog.java', 'CustomCspDialog.java', 'CodecCapabilityDialog.java', 'PanNetworkDiagnosticDialog.java', 'DanmakuSearchDialog.java', 'LyricsOverlayView.java', 'MiniProgressView.java'}
_Y_EXEMPT_INPUT = {'GitCloudDialog.java', 'CustomCspDialog.java', 'CodecCapabilityDialog.java', 'DanmakuSearchDialog.java', 'DanmakuSearchInputDialog.java', 'WebHomeExtensionDialog.java', 'PanNetworkDiagnosticDialog.java'}
_Y_DIRS = ('app/src/main/java/com/fongmi/android/tv/ui/dialog', 'app/src/main/java/com/fongmi/android/tv/ui/custom', 'app/src/main/java/com/fongmi/android/tv/lab', 'app/src/mobile/java/com/fongmi/android/tv/ui/dialog', 'app/src/leanback/java/com/fongmi/android/tv/ui/dialog')
_Y_NEUTRAL = _re2.compile(r'(setTextColor|setHintTextColor|setColor|setBackgroundColor)\(\s*Color\.parseColor\("#(?:202124|5F6368|3C4043|F5F6F7|FFFFFF|FAFAFA|F8F9FA|F1F3F4|ECEFF1|F8FAFD)"\)\)|(setTextColor|setColor)\(\s*Color\.(?:BLACK|WHITE)\s*\)')
_Y_INPUT = _re2.compile(r'new (?:EditText|TextInputEditText)\((?:activity|this|requireContext\(\))\)')
for _d in _Y_DIRS:
    for _p in sorted(_glob.glob(os.path.join(root, _d, '*.java'))):
        _base = os.path.basename(_p)
        _src = open(_p, encoding='utf-8').read()
        if _base not in _Y_EXEMPT_NEUTRAL:
            _bad = [str(_src[:_m.start()].count('\n') + 1) for _m in _Y_NEUTRAL.finditer(_src)]
            ck(not _bad, 'Y-1 %s 无中性色写死直设（行 %s）' % (_base, ','.join(_bad[:4])))
        if _base not in _Y_EXEMPT_INPUT:
            _bad2 = [str(_src[:_m.start()].count('\n') + 1) for _m in _Y_INPUT.finditer(_src)]
            ck(not _bad2, 'Y-2 %s 无裸上下文输入框（行 %s）' % (_base, ','.join(_bad2[:4])))
ck('getDisplayName()' in rd('app/src/main/java/com/fongmi/android/tv/bean/Config.java'), 'Y-3 配置显示名规则存在（名称>文件名>主机名）')
for _fl in ('mobile', 'leanback'):
    ck('item.getDisplayName()' in rd('app/src/%s/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java' % _fl), 'Y-3 %s 配置列表走显示名' % _fl)
# Y-4 节奏表（归集三期）：弹窗布局禁用梯外字号 17sp（登记例外：dialog_quick_search 为媒体面标题）
for _d in ('app/src/main/res/layout', 'app/src/mobile/res/layout', 'app/src/leanback/res/layout'):
    for _p in sorted(_glob.glob(os.path.join(root, _d, 'dialog_*.xml'))):
        if os.path.basename(_p) == 'dialog_quick_search.xml':
            continue
        ck('textSize="17sp"' not in open(_p, encoding='utf-8').read(), 'Y-4 %s 无梯外字号 17sp' % os.path.basename(_p))
# Y-5 括号平衡（P2-2 教训：ThemeEngine.color 替换漏括号靠 CI 才发现）：含共享取色的单行语句括号必须平衡
for _d in _Y_DIRS:
    for _p in sorted(_glob.glob(os.path.join(root, _d, '*.java'))):
        for _ln, _line in enumerate(open(_p, encoding='utf-8'), 1):
            if 'ThemeEngine.color(' in _line and not _line.rstrip().endswith(('(', ',')):
                ck(_line.count('(') == _line.count(')'), 'Y-5 %s:%d 括号平衡' % (os.path.basename(_p), _ln))
_hk = rd('app/src/mobile/res/layout/activity_hk.xml')
ck('android:tint="#101216"' in _hk and _hk.count('android:tint="#101216"') >= 2, 'Y-6 海阔顶栏搜索/排序图标同为 HK 自有深色 tint（不随全局主题 onSurface 漂移）')
_ml = rd('app/src/main/res/menu/menu_lab.xml') + rd('app/src/main/res/menu/menu_lab_detail.xml')
ck('@android:color/white' not in _ml and '?attr/colorOnSurface' in _ml, 'Y-7 实验室工具栏菜单图标跟随主题（不再写死白色）')
_lp = rd('app/src/main/res/layout/adapter_lab_package.xml')
ck('android:textColor="?attr/colorOnSurface"' in _lp, 'Y-7 实验室包卡片标题跟随主题')
for _ca in ['app/src/mobile/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java', 'app/src/leanback/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java']:
    ck('View.VISIBLE : View.INVISIBLE' in rd(_ca), 'Y-8 配置行编辑位恒占位（药丸宽度不随可编辑性变化）: ' + _ca)
for _ha in ['app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java', 'app/src/mobile/java/com/fongmi/android/tv/ui/activity/HomeActivity.java']:
    _ht = rd(_ha)
    ck('Util.moveToBackground(this)' not in _ht and 'stopService(new Intent(this, PlaybackService.class))' in _ht, 'Z-1 确认退出应用必须停播真退出（后台播放只管 Home 键路径）: ' + _ha)
_st = rd('app/src/leanback/res/layout/activity_setting.xml')
ck('android:nextFocusRight="@id/enhance"' in _st and 'nextFocusRight="@id/personal"' not in _st, 'Z-2 设置页个性卡向右落到增强（不再自指）')
_en = rd('app/src/leanback/res/layout/activity_setting_enhance.xml')
ck('app:tint="@color/white"' not in _en, 'Z-3 增强页顶栏仓库图标不写死白色')
for _sl in ['activity_setting.xml', 'activity_setting_enhance.xml', 'activity_setting_player.xml', 'activity_setting_danmaku.xml', 'activity_setting_personal.xml']:
    _sx = rd('app/src/leanback/res/layout/' + _sl)
    ck('@drawable/selector_item"' not in _sx and '@drawable/selector_setting_item"' in _sx, 'Z-4 TV 设置页行背景走主题选择器（黑透药丸+白描边焦点退役）: ' + _sl)
_sf = rd('app/src/leanback/res/drawable/shape_setting_item_focused.xml')
ck('?attr/colorPrimary' in _sf and '?attr/colorSurfaceContainerHigh' in _sf, 'Z-4 设置行焦点态为主题高容器面+主色描边')
print('\n== 阶段IM: 接口管理与本地化 ==')
for _imf in ['LocalizeFiles', 'InterfaceRegistry', 'InterfaceWorkState', 'LocalizeSetting', 'InterfaceParser', 'LocalizeEngine']:
    ck(os.path.exists(os.path.join(root, 'app/src/main/java/com/fongmi/android/tv/utils/localize/' + _imf + '.java')), 'IM-1 本地化数据层齐全: ' + _imf)
_le = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/LocalizeEngine.java')
ck('.staging-' in _le and 'manifest.json' in _le and 'scanPackages' in _le, 'IM-2 引擎走暂存组装+清单发布+清单识别')
ck('snapshotAllSources' in _le, 'IM-2 引擎收割走双引擎 JS 快照')
ck('java.nio.file.Files' not in _le, 'IM-3 引擎不用 java.nio.file.Files（minSdk 24）')
ck('resolveRef' in _le and 'UrlUtil.resolve' in _le, 'IM-7 相对引用按配置地址展开（与 Decoder.fix 同口径）')
ck('harvestExt' in _le and 'processLogo' in _le, 'IM-7 ext 文件引用与顶层 logo 一并提取')
ck('snapshotName' in _le and 'recByRef' in _le, 'IM-7 直播快照命名与清单按引用去重')
_rg = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/InterfaceRegistry.java')
ck('it.remove()' in _rg and 'InterfaceWorkState.delete' in _rg, 'IM-8 点播列表真删除同步注销名册条目（下线条目不受影响）')
_hb = rd('app/src/main/java/com/fongmi/android/tv/setting/HomeButtonSetting.java')
_vf = rd('app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java')
ck('IFACE = "iface"' in _hb and 'MAX_TOP_SHOW = 4' in _hb, 'IM-9 接口管理加入首页按钮，顶部显示区上限 5 个（含固定搜索）')
ck('DEFAULT_TOP_SHOW = Arrays.asList(PROXY, SCRIPT, CACHE, IFACE)' in _hb and 'DEFAULT_BOTTOM = Arrays.asList(HIKER, KEEP, HISTORY)' in _hb, 'IM-9 出厂默认布局为用户定版（顶显 代理/脚本/缓存/接口管理，底导 小程序/收藏/历史）')
ck('R.id.menu_interface' in _vf and 'UnifiedManageDialog.show' in _vf and 'CARD_INTERFACE' in _vf, 'IM-9 首页工具栏接口管理按钮接线（UM-4 落统一卡卡1）')
_i10l = rd('app/src/main/res/layout/dialog_interface_manage.xml')
_i10i = rd('app/src/main/res/layout/adapter_interface_item.xml')
_i10d = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java')
_i10b = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceBatchDialog.java')
ck('isLocalUrl' in _le and 'isLocalUrl' in _i10d and 'isLocalUrl' in _i10b, 'IM-10 本地接口（file:/绝对路径）不参与本地化')
ck('layout_margin' not in _i10i, 'IM-10 格子不带 margin（S-7 后卡3 改脚本管理式双列直排，无 Decoration）')
ck('setInsetTop(0)' in _i10d and 'setInsetBottom(0)' in _i10d, 'IM-10 对话框按钮 insets 归零（代码构建 chip 归零；布局按钮已无 inset 承载者）')
_ls = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/LocalizeSetting.java')
ck('本地包' in _ls and 'MODE_OVERWRITE' in _ls, 'IM-2 保存路径默认值与覆盖刷新模式在位')
ck('snapshotAllSources' in rd('quickjs/src/main/java/com/fongmi/quickjs/utils/Module.java'), 'IM-3 legacy quickjs Module 有源码快照接口')
ck('snapshotAllSources' in rd('quickjsng/src/main/java/com/fongmi/quickjs/ng/utils/Module.java'), 'IM-3 quickjsng Module 有源码快照接口')
ck(os.path.exists(os.path.join(root, 'app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java')), 'IM-4 接口管理界面在位（已并入统一卡本地化卡）')
for _ef in ['app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingEnhanceFragment.java', 'app/src/leanback/java/com/fongmi/android/tv/ui/activity/SettingEnhanceActivity.java']:
    ck('UnifiedManageDialog.show' in rd(_ef), 'IM-5 增强页已接接口管理入口: ' + _ef)
for _el in ['app/src/mobile/res/layout/fragment_setting_enhance.xml', 'app/src/leanback/res/layout/activity_setting_enhance.xml']:
    ck('@+id/interfaceManage' in rd(_el), 'IM-5 增强页有接口管理行: ' + _el)
print('\n== 阶段UM: 统一管理卡 ==')
_um = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/UnifiedManageDialog.java')
_umc = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java')
ck(os.path.exists(os.path.join(root, 'app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java')), 'UM-2 接口管理卡在位')
ck('CARD_INTERFACE' in _um and 'InterfaceManageCardFragment' in _um and 'enqueueLocalize' in _um, 'UM-2 宿主接入接口管理卡与本地化队列')
ck('saveOrder' in rd('app/src/main/java/com/fongmi/android/tv/utils/localize/InterfaceRegistry.java') and 'saveOrder' in _umc, 'UM-2 排序即时写回名册（可见即可得）')
ck('CatSource.isBundle' in _umc and 'LocalScriptSource.isStoreUrl' in _umc, 'UM-2 种类按来源实时判定（猫源/脚本）')
ck('InterfaceRegistry.remove' in _umc and 'deleteTree' in _umc, 'UM-2 永久删除注销名册且连本地化包删除')
_iml = rd('app/src/main/res/layout/dialog_interface_manage.xml')
_umf = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java')
ck('@+id/sourceRow' in _iml and '@+id/localizeBtn' in _iml and '@+id/closeBtn' in _iml, 'R-4 站点管理卡行1/行2 新结构（标题+本地化钮+关闭、来源三段行）')
ck('localizeQueue' in _umf and 'renderSourceRow' in _umf and 'adoptShellFocus' in _umf, 'R-4 站点管理卡接过卡1 焦点并渲染当前管理接口 chip')
_ws = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/InterfaceWorkState.java')
ck('SESSION' in _ws and 'isLocalUrl' in _ws, 'UM-3 在线接口工作状态只存会话内存，本地数据落盘')
_ip = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/InterfaceParser.java')
_le2 = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/LocalizeEngine.java')
ck('sites_bac' in _ip and 'lives_bac' in _ip and 'frag.bac' in _le2, 'LB 解析器识别 sites_bac/lives_bac 且引擎启用区排除黑名单')
ck('sites_bac' in _le2 and 'lives_bac' in _le2 and 'bacEntry' in _le2 and 'isPackageFile' in _le2, 'LB 产物保留黑名单（原文+相对引用展开），且能识别本地化产物文件')
ck('rewritePackageInPlace' in _umf and 'iface_reloaded' in _umf, 'LB 本地包启用区变更即时写回包内 JSON，关卡时在用则重载')
_bad_inset = [p for p in _glob.glob(os.path.join(root, 'app/src/**/layout/*.xml'), recursive=True) if 'app:insetTop' in rd(os.path.relpath(p, root)) or 'app:insetBottom' in rd(os.path.relpath(p, root))]
ck(not _bad_inset, 'FIX 布局禁止 app:insetTop/insetBottom（MaterialButton 只认 android: 命名空间，app: 会 AAPT 链接失败）')
_um = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/UnifiedManageDialog.java')
ck(os.path.exists(os.path.join(root, 'app/src/main/java/com/fongmi/android/tv/ui/dialog/UnifiedManageDialog.java')), 'UM-1 统一管理卡宿主在位')
ck('ScriptManageCardFragment' in _um and 'InterfaceLocalizeCardFragment' in _um and 'commitOnClose' in _um, 'UM-1 宿主挂载两卡且关闭时统一收尾')
ck(not os.path.exists(os.path.join(root, 'app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageDialog.java')) and not os.path.exists(os.path.join(root, 'app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageDialog.java')), 'UM-4 旧弹窗类已下线，入口统一到 UnifiedManageDialog')
ck('scriptManage' not in rd('app/src/mobile/res/layout/fragment_setting_enhance.xml') and 'scriptManage' not in rd('app/src/leanback/res/layout/activity_setting_enhance.xml'), 'UM-4 增强页脚本管理行已合并（只剩接口管理一行）')
_sml = rd('app/src/main/res/layout/dialog_script_manage.xml')
_iml = rd('app/src/main/res/layout/dialog_interface_manage.xml')
ck('@+id/positive' not in _sml and '@+id/negative' not in _sml, 'UM-1 脚本管理卡已去掉确定/取消行（由切换行取代）')
ck('@+id/positive' not in _iml and '@+id/negative' not in _iml and '@+id/batchBtn' not in _iml, 'R-4 站点管理卡无确定/取消行，批量本地化已移卡1')
_umr1 = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/UnifiedManageDialog.java')
_umr1l = rd('app/src/main/res/layout/dialog_unified_manage.xml')
ck('TAB_CARDS = {CARD_INTERFACE, CARD_SCRIPT, CARD_LOCALIZE}' in _umr1, 'R-1 底栏顺序为接口管理/脚本管理/站点管理')
ck('MaterialButton' in _umr1 and 'dialog_primary_button_bg' in _umr1 and 'dialog_outlined_button_bg' in _umr1, 'R-1 底栏为胶囊按钮（选中填充主题色/未选描边）')
ck('@+id/closeBtn' not in _umr1l, 'R-1 壳底栏无独立关闭钮（关闭走各卡标题行）')
ck('um_tab_sites' in _umr1 and 'setFocusUrl' in _umr1 and 'focusUrl()' in _umr1, 'R-1 站点管理命名与焦点接口传递在位')
_umr2 = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java')
_umr2l = rd('app/src/main/res/layout/dialog_interface_card.xml')
ck('@+id/grid' in _umr2l and '@+id/summary' in _umr2l and '@+id/batchBtn' in _umr2l, 'R-2 卡1 布局单区格子（BULLET 改版取代双列）+地址行+标题行批量按钮')
ck('zoneList' in _umr2 and 'swapZones' in _umr2 and 'reorderZone' in _umr2 and 'showEntryMenu' in _umr2, 'R-2 卡1 两区模型与单击菜单在位')
ck('runPristine' in _le2 and 'runPristine' in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceBatchDialog.java'), 'R-2 批量本地化走 pristine 路径（不读单接口工作状态）')
ck('FileChooser' in _umr2 and 'InterfaceAddDialog.show' in _umr2 and 'setCurrent' in _umr2, 'R-2 卡1 来源动作（选本地包/加在线接口）与设为当前在位')
ck('markImportedHome' in rd('app/src/mobile/java/com/fongmi/android/tv/ui/activity/ImportActivity.java'), 'R-3a 导入切包后登记待开标记（待开机制有生产者）')
ck('openPendingImportIfAny' in rd('app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java') and 'pendingImportedHome' in rd('app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java'), 'R-3a TV 首页消费导入待开标记（与手机端同口径）')
_smf = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java')
ck('showScriptMenu' in _smf and 'setOnLongClickListener' in _smf, 'R-3b 脚本卡长按单脚本菜单在位')
ck('loadScript' in _smf and 'markImportedHome' in _smf and 'ScriptImport.findSite' in _smf and 'ScriptImport.configFor' in _smf, 'R-3b 加载脚本走切接口+setHome+待开标记全链')
ck('FileProvider.getUriForFile' in _smf and 'LocalScriptSource.removeUrl' in _smf and 'viewScriptCode' in _smf and 'editEntryJson' in _smf, 'R-3b 分享（文件）/删除/查看代码/编辑条目在位')
ck(_smf.count('LightDialog.apply') >= 3 and _umr2.count('LightDialog.apply') >= 2, 'R-3c 新增弹窗与导入弹窗同格：统一 LightDialog.apply 收尾（壳形框+TV 尺寸）')
ck('showSiteMenu' in _umf and 'loadSite' in _umf and 'switchToLocalized' in _umf and 'showSingle' in _umf, 'R-4 卡3 站点长按菜单/加载站点/切换本地化/单仓添加在位')
ck('showLocalizeDialog' in _umf and 'um_execute_localize' in rd('app/src/main/res/layout/dialog_interface_path.xml'), 'R-4 本地化设置与执行同弹窗')
ck(_umf.count('LightDialog.apply') >= 2, 'R-4 卡3 新菜单同格 LightDialog.apply 收尾')
_umdlg = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/UnifiedManageDialog.java')
ck('scriptFocusDir' in _umdlg and 'setScriptFocusDir' in _umdlg, 'R-6 宿主带脚本文件夹定位（show 前写入字段）')
_hm6 = rd('app/src/mobile/java/com/fongmi/android/tv/ui/dialog/HistoryDialog.java')
_hl6 = rd('app/src/leanback/java/com/fongmi/android/tv/ui/dialog/HistoryDialog.java')
ck('CARD_LOCALIZE' in _hm6 and 'CARD_INTERFACE' in _hm6 and 'dirOfUrl' in _hm6 and 'CARD_LOCALIZE' in _hl6 and 'CARD_INTERFACE' in _hl6 and 'dirOfUrl' in _hl6, 'R-6 切换列表管理键按种类落卡定位（双 flavor）')
_cam6 = rd('app/src/mobile/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java')
_cal6 = rd('app/src/leanback/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java')
ck('listType == 0' in _cam6 and 'listType == 0' in _cal6, 'R-6 点播切换列表全量显示管理键（双 flavor）')
ck('adoptScriptFocus' in _smf and _smf.count('public void onHiddenChanged') == 1, 'R-6 脚本卡消费文件夹定位')
ck('setScriptFocusDir' in _umr2, 'R-5 卡1 站点管理跳脚本卡时带文件夹定位')
ck('setPadding(ResUtil.dp2px(10), 0' in _umdlg, 'S-1 底部胶囊横向内距收窄防截字')
_dsm = rd('app/src/main/res/layout/dialog_script_manage.xml')
_dic1 = rd('app/src/main/res/layout/dialog_interface_card.xml')
ck('shape_shell_proxy_dialog' not in _dsm and 'shape_shell_proxy_dialog' not in _dic1, 'S-1 卡片根不再重复套壳背景/内距（宿主统一提供）')
ck('@+id/close' in _dsm and 'binding.close' in _smf, 'S-5 脚本卡标题行有关闭钮（同刷新钮样式）')
_bd = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceBatchDialog.java')
ck('isLocalUrl(entry.url)) continue' in _bd, 'S-3 批量本地化排除非远程接口（远程已本地化保留可更新）')
ck(_umr2.count('showEntryMenu') == 2 and 'setOnLongClickListener' in _umr2, 'S-2 卡1 长按弹菜单、单击只选择')
ck('!LocalizeEngine.isLocalUrl(e.url) && !isScript(e) && !isCat(e)' in _umr2 and '!LocalizeEngine.isLocalUrl(e.url) && isCat(e)' in _umr2, 'S-2 影视源/猫源按地址判本地：本地包/本地文件不进，远程已本地化仍是在线接口照常进')
ck('switchTo(UnifiedManageDialog.CARD_LOCALIZE)' in _umr2, 'S-6 脚本类站点管理落卡3 且脚本卡同步定位')
_ld = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/LightDialog.java')
ck('fitCodeArea' in _ld and 'fitCodeArea' in _umr2 and 'fitCodeArea' in _umf and _smf.count('fitCodeArea') >= 2, 'S-4 代码窗统一撑高（屏高约 55%）四处接入')
ck('new JSONObject(text).toString(2)' in _umr2, 'S-4 卡1 整份配置显示前格式化')
_ip = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/InterfaceParser.java')
ck('isLocalUrl(url)' in _ip and 'LocalizeFiles.read(file)' in _ip, 'FIX-LOCAL 本地地址取数直读磁盘（注册/显示地址不变）')
ck('Path.local(url)' in _le, 'FIX-LOCAL2 localFile 的 file: 形式走 Path.local 锚定存储根（根相对 file:/本地包/... 不再解析成不存在的路径）')
_cfgj = rd('app/src/main/java/com/fongmi/android/tv/bean/Config.java')
_regj = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/InterfaceRegistry.java')
ck('displayUrl' in _le and 'replaceFirst("^/+"' in _le and 'return file.getAbsolutePath();' in _le, 'FIX-LOCAL3 localFile 混合形式 file://相对路径 兜底锚定 + displayUrl 显示裸绝对路径')
ck('localDisplayName' in _cfgj and '脚本扫描.json' in _cfgj, 'FIX-NAME Config 显示名本地口径：脚本订阅源=文件夹名、json 文件=文件名去扩展名')
ck('nameForUrl' in _regj and 'isRawAddressName' in _regj, 'FIX-NAME2 名册对账时修复原始地址名条目')
ck('LocalizeEngine.displayUrl(focus.url)' in _umf and 'LocalizeEngine.displayUrl(focus.url)' in _umr2, 'FIX-LOCAL4 卡1/卡3 地址行显示规范路径')
ck('android:id="@+id/grid"' in _iml and 'workRecycler' not in _iml, 'S-7 卡3 列表改单区格子（BULLET 改版取代左右双列）')
ck('showRegisteredPicker' in _umf and 'um_add_registered' in _umf, 'S-7 卡3 添加已注册接口弹窗选名册')
ck('buildToolbar' in _umf and 'shape_shell_proxy_dialog' not in _iml, 'S-7 卡3 工具行代码构建同脚本管理 + 根不重复套壳')
ck('if (currentCard == -1) switchTo(restoredCard >= 0 ? restoredCard : initialCard);' in _umdlg and 'adoptRestoredCards' in _umdlg and 'um_current_card' in _umdlg, 'FIX-ONSTART onStart 不再无条件切回初始卡（返回前台分卡不乱跳）+ 当前卡存续重建')
ck('persistToStore' in _umf and 'LocalScriptSource.save(dir, sites, bac)' in _umf, 'REV 卡3 管脚本接口时分区直写回脚本扫描.json（与卡2 同源，不走覆盖层）')
ck('site.length() == 0' in _ip and 'live.length() == 0' in _ip, 'REV 解析跳过空占位条目（脚本 store 的 lives [{}] 不进站点管理）')
ck('chip.setTextSize(11);' in _umf and 'chip.setPadding(dp(3), dp(6), dp(3), dp(6));' in _umf, 'REV2 卡3 分类 chips 与脚本管理过滤 chips 同规格（11sp 紧凑内距）')
print('\n== 阶段GLASS 玻璃片主题配套 ==')
_gt = rd('app/src/mobile/res/layout/dialog_type.xml')
_gf = rd('app/src/mobile/res/layout/dialog_filter.xml')
_gq = rd('app/src/mobile/res/layout/dialog_quick_search.xml')
_gv = rd('app/src/mobile/res/layout/dialog_video_content.xml')
_ge = rd('app/src/mobile/res/layout/dialog_episode_list.xml')
_gtd = rd('app/src/mobile/res/layout/adapter_type_dialog.xml')
_gav = rd('app/src/mobile/res/layout/adapter_value.xml')
_hkl = rd('app/src/mobile/res/layout/activity_hk.xml')
ck(all('shape_dialog_glass_white_sheet' in x for x in (_gt, _gf, _gq, _gv)), 'GLASS 首页/详情底部片面板走主题面板（分类/筛选/快搜/简介）')
ck('shape_dialog_drawer_panel' in _ge and 'selector_dialog_sheet_chip' in _gtd and 'selector_dialog_sheet_chip' in _gav, 'GLASS 选集抽屉走主题抽屉面板 + 分类/筛选 chips 走主题 chip 对')
ck('shape_dialog_control_glass_panel' not in _gt + _gf and 'shape_quick_search_panel' not in _gq and 'shape_player_child_sheet_panel' not in _gv and 'shape_dialog_glass_panel' not in _ge, 'GLASS 五处布局不再引用玻璃面板')
ck(_hkl.count('android:minWidth="54dp"') >= 3, 'GLASS 海阔顶栏胶囊收至 54dp + 标题弹性宽（编辑钮不被裁）')

print('\n== 阶段BULLET 子弹头格子 + 底部上弹壳 ==')
_umd = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/UnifiedManageDialog.java')
_umdl = rd('app/src/main/res/layout/dialog_unified_manage.xml')
_bcl = rd('app/src/main/res/drawable/selector_bullet_cell_left.xml')
_bcr = rd('app/src/main/res/drawable/selector_bullet_cell_right.xml')
_brg = rd('app/src/main/res/drawable/selector_bullet_ring.xml')
_bcell = rd('app/src/main/res/layout/adapter_bullet_cell.xml')
ck('Gravity.BOTTOM' in _umd and '2f / 3f' in _umd, 'BULLET 统一卡壳底部上弹：全宽 + 屏高 2/3 + 贴底')
ck('shape_dialog_glass_white_sheet' in _umdl, 'BULLET 壳面板走顶部圆角主题面板')
ck('colorSecondaryContainer' in _bcl and 'colorSecondaryContainer' in _bcr and 'state_selected' in _brg, 'BULLET 子弹头格对 + 圆环资源就位（主题 attr）')
ck('duplicateParentState' in _bcell and '@+id/capIcon' in _bcell and '@+id/edgeIcon1' in _bcell, 'BULLET 共用格子布局：cap 区 + 圆环跟随父状态 + 竖边图标位')
_smf2 = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java')
_dsml = rd('app/src/main/res/layout/dialog_script_manage.xml')
ck('switchZone' in _smf2 and 'AdapterBulletCellBinding' in _smf2 and 'setPad' in _smf2, 'BULLET-2 卡2 脚本管理单区 + 子弹头格 + 空位填充（区切换已按修改点7改工具行两端文字钮）')
ck('@+id/grid' in _dsml and 'keepRecycler' not in _dsml, 'BULLET-2 卡2 布局改单格区（双列 GridLayoutManager）')
_umc2 = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java')
_dic2 = rd('app/src/main/res/layout/dialog_interface_card.xml')
ck('switchZone' in _umc2 and 'AdapterBulletCellBinding' in _umc2 and 'setActivated' in _umc2, 'BULLET-3 卡1 接口管理单区 + 子弹头格（焦点格 activated 高亮；区切换已按修改点7改工具行两端文字钮）')
ck('@+id/grid' in _dic2 and 'keepRecycler' not in _dic2, 'BULLET-3 卡1 布局改单格区')
ck('switchZone' in _umf and 'AdapterBulletCellBinding' in _umf and 'showRegisteredPicker' in _umf and 'GridLayoutManager(requireActivity(), span[0])' in _umf, 'BULLET-4 卡3 站点管理单区 + 子弹头格 + 注册接口格子选择弹窗（选择器列数已按修改点P-15改站点设置驱动）')
_sa = rd('app/src/mobile/java/com/fongmi/android/tv/ui/adapter/SiteAdapter.java')
_sal = rd('app/src/mobile/res/layout/adapter_site.xml')
ck('selector_bullet_cell_mid' in _sa and 'selector_bullet_ring' in _sal and '@+id/health' in _sal, 'BULLET-5 站点切换改子弹头格（圆环标当前站、健康点入圆弧、图标入竖边）')
_ca = rd('app/src/mobile/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java')
_cal = rd('app/src/mobile/res/layout/adapter_config.xml')
_dh = rd('app/src/mobile/res/layout/dialog_history.xml')
ck('selector_bullet_cell_right' in _ca and 'currentUrl' in _ca and 'selector_bullet_ring' not in _cal and 'setActivated' in _ca, 'BULLET-6 接口切换改子弹头格（删除入圆弧、管理入竖边、当前靠 activated 高亮底；圆环已按修改点6取消）')
ck('GridLayoutManager' in _dh and 'spanCount' in _dh, 'BULLET-6 接口切换列表改双列格')
ck('markHomeChanged' in _umd and 'openedUrl' in _umd and 'urlChanged' in _umd, 'FIX-REFRESH 统一卡关闭回调按需触发（当前接口切换或内容重载才刷新首页）')
ck(_smf2.count('markHomeChanged') >= 1 and _umf.count('markHomeChanged') >= 1 and _umc2.count('markHomeChanged') >= 1, 'FIX-REFRESH 三卡当前接口重载点都打了 homeChanged 标记')
_sd_m = rd('app/src/mobile/java/com/fongmi/android/tv/ui/dialog/SiteDialog.java')
_sd_l = rd('app/src/leanback/java/com/fongmi/android/tv/ui/dialog/SiteDialog.java')
_vc = rd('app/src/main/java/com/fongmi/android/tv/api/config/VodConfig.java')
ck('refreshSites' in _vc, 'FIX-SITEREFRESH VodConfig.refreshSites 只换站点列表（不重载配置/不发事件）')
ck('refreshSiteList' in _sd_m and 'VodConfig.load' not in _sd_m.split('refreshSiteList')[1].split('private')[0], 'FIX-SITEREFRESH 手机站点弹窗刷新不走 VodConfig.load')
ck('refreshSiteList' in _sd_l and 'reloadCurrentConfig' not in _sd_l, 'FIX-SITEREFRESH TV 站点弹窗刷新同样改列表级')
_mani = rd('app/src/mobile/AndroidManifest.xml')
_si = rd('app/src/main/java/com/fongmi/android/tv/utils/ScriptImport.java')
_ia = rd('app/src/mobile/java/com/fongmi/android/tv/ui/activity/ImportActivity.java')
ck(_mani.count('android.intent.action.SEND') == 1, 'FIX-SHARE 手机清单 SEND 只剩总门一个组件（分享面板不再出现两个同名入口）')
ck('UrlUtil.convert(raw)' in _si, 'FIX-SHARE findSite 同时比对 convert 改写后的站点地址（分享脚本能切到新站点）')
ck('VideoActivity.push' in _ia and 'Sniffer.getUrl' in _ia, 'FIX-SHARE 总门接管文本分诊（网址推送播放/其余转交海阔）')
_cwv = rd('app/src/main/java/com/fongmi/android/tv/ui/custom/CustomWallView.java')
ck('applyWindowBackdrop' not in _cwv and 'setBackgroundDrawable' not in _cwv, 'P-33 壁纸逻辑恢复 1207：CustomWallView 不刷宿主窗口（FIX-WALL/P-12 整套撤销，用户定版——刷窗口修底部连带把顶部状态栏条刷成预设色）')
ck('scheme="magnet"' not in _mani.split('HkPageActivity')[1].split('</activity>')[0], 'FIX-SHARE 海阔页摘除 magnet/ed2k 外部入口（与首页重复申报，只留首页推送播放一个门）')

print('\n== 阶段P 本轮修改点（短剧规则/本地地址/壁纸条） ==')
_sdc = rd('app/src/main/java/com/fongmi/android/tv/bean/ShortDramaConfig.java')
ck('List.of("红果", "短", "短剧", "hongguo")' in _sdc, 'P-1 短剧源默认启用规则为 红果/短/短剧/hongguo（contains 匹配，未存自定义规则时生效）')
_le2 = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/LocalizeEngine.java')
ck('public static String loadableUrl' in _le2 and '"file://" + file.getAbsolutePath()' in _le2, 'P-11 LocalizeEngine.loadableUrl 把本地地址规范化为 file:// + 绝对路径（存储形态不动）')
ck('Decoder.getJson(UrlUtil.convert(LocalizeEngine.loadableUrl(url)), TAG)' in _vc, 'P-11 VodConfig 加载收口过 loadableUrl（本地化包在订阅切换里可加载）')
_lc11 = rd('app/src/main/java/com/fongmi/android/tv/api/config/LiveConfig.java')
ck('LocalizeEngine.loadableUrl(config.getUrl())' in _lc11, 'P-11 LiveConfig 加载收口同过 loadableUrl（直播订阅同族）')
_wc11 = rd('app/src/main/java/com/fongmi/android/tv/api/config/WallConfig.java')
ck('LocalizeEngine.isLocalUrl(url)' in _wc11 and 'LocalizeEngine.localFile(url)' in _wc11, 'P-11 WallConfig 本地壁纸文件走 localFile 拷贝（裸路径不再掉进 Download 空转）')
_reg10 = rd('app/src/main/java/com/fongmi/android/tv/utils/localize/InterfaceRegistry.java')
ck('LOCAL_SUFFIX = "|本"' in _le2 and 'baseName + LOCAL_SUFFIX + ".json"' in _le2 and 'localName(entry.name)' in _le2, 'P-10 本地化产物命名 {名称}|本 / {名称}|本.json（清单名同步），在线原名不变')
ck('isPackageFile(url)' in _reg10 and 'LOCAL_SUFFIX' in _reg10, 'P-10 名册对存量本地化包显示名补 |本 后缀（文件不动）')
ck('setBackgroundColor(color)' not in _cwv, 'P-33 壁纸视图自身底色同步刷（P-12）已随整套撤销，不得回潮')

# P-2（修改点2）：内置 Eclipse 资产必须存在（theme.json + 两页 + 脚本）；本地皮肤四件套
ck(os.path.isfile(os.path.join(root, "app/src/main/assets/webhome/theme.json"))
   and os.path.isfile(os.path.join(root, "app/src/main/assets/webhome/eclipse.html"))
   and os.path.isfile(os.path.join(root, "app/src/main/assets/webhome/eclipse-detail.html")),
   "P-2 内置 Eclipse 资产缺失（webhome/theme.json / eclipse.html / eclipse-detail.html）")
_wht = rd("app/src/main/java/com/fongmi/android/tv/web/WebHomeTarget.java")
ck("isLocalThemeFile" in _wht and "getExternalStorageDirectory" in _wht,
   "P-2 本地皮肤文件安全校验（外部存储根内 + .html/.json）缺失")
_wml = rd("app/src/main/java/com/fongmi/android/tv/web/WebThemeManifestLoader.java")
ck("isLocalThemeFile(url)" in _wml and "FileInputStream" in _wml, "P-2 本地清单必须直读文件（不走远程抓取）")
_wtd = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/WebHomeThemeDialog.java")
ck("MODE_LOCAL" in _wtd and "applyLocal" in _wtd and "text/html" in _wtd,
   "P-2 皮肤弹窗本地文件选项/落地缺失")
_wmf = rd("app/src/main/java/com/fongmi/android/tv/web/WebThemeManifest.java")
ck("isLocalThemeFile(manifestUrl)" in _wmf, "P-2 本地清单条目必须限定同目录相对文件名")

# P-3（修改点3）：本地备份带名册/工作状态文件与首页按钮 SP；一键同步白名单补新功能键
_bk = rd("app/src/main/java/com/fongmi/android/tv/bean/Backup.java")
ck("interface_files" in _bk and "readInterfaceFiles" in _bk and "restoreInterfaceFiles" in _bk,
   "P-3 本地备份必须带 interface_registry.json + interface_work 并可写回")
ck("home_buttons" in _bk and "restoreHomeButtons" in _bk, "P-3 本地备份必须带首页按钮独立 SP 并可写回")
ck('"app_theme"' in _bk and '"site_column"' in _bk and '"short_drama_config"' in _bk,
   "P-3 同步白名单缺新功能键（app_theme/site_column/short_drama_config）")
ck('key.startsWith("localize_")' in _bk and 'key.startsWith("web_home_theme_")' in _bk,
   "P-3 同步白名单缺 localize_ / web_home_theme_ 前缀规则")
_ireg = rd("app/src/main/java/com/fongmi/android/tv/utils/localize/InterfaceRegistry.java")
ck("public static synchronized void invalidate()" in _ireg, "P-3 名册需有缓存失效钩子（恢复写回后调用）")

# P-4（修改点4）：关于弹窗加宽分层（竖屏 0.96、侧边距 18dp、正文容器块、出处拆分、分隔线走主题令牌）+ 关于行长按复制版本号
_ab = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/AboutDialog.java")
ck("0.96f" in _ab, "P-4 关于弹窗竖屏宽度应为 0.96")
_abl = rd("app/src/main/res/layout/dialog_about.xml")
ck("#E5E7EB" not in _abl and "colorOutlineVariant" in _abl, "P-4 分隔线不得写死颜色，走 colorOutlineVariant")
ck("shape_about_block" in _abl and "sourceLink1" in _abl and "sourceLink2" in _abl,
   "P-4 正文须进主题容器块，出处拆为独立小节两行链接")
_str = rd("app/src/main/res/values/strings.xml")
ck("about_source_title" in _str and "TVBoxOSC\\n" not in _str, "P-4 about_disclaimer 只留正文，出处已拆出")
for _sf in ("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingFragment.java",
            "app/src/leanback/java/com/fongmi/android/tv/ui/activity/SettingActivity.java"):
    ck("version.setOnLongClickListener" in rd(_sf) and "Util.copy(AppVersion.fullName())" in rd(_sf),
       "P-4 设置关于行长按复制版本号缺失: " + _sf)

# P-5/6/8b（修改点5/6/8b）：站点切换与三订阅弹窗改底部上弹片（全宽、屏高 2/3、与统一卡同高）
_sd = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/SiteDialog.java")
_hd = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/HistoryDialog.java")
for _dlg, _nm in ((_sd, "站点切换"), (_hd, "订阅切换")):
    ck("Gravity.BOTTOM" in _dlg and "2f / 3f" in _dlg and "UmSheetAnimation" in _dlg,
       "P-5/6 " + _nm + "必须为底部上弹片（全宽/屏高2/3/贴底）")
_sdl = rd("app/src/mobile/res/layout/dialog_site.xml")
ck('android:id="@+id/title"' in _sdl and "dialog_site_title" in _sdl, "P-5 站点切换弹窗缺标题")
ck('android:layout_height="40dp"' in _sdl, "P-5 搜索行未降高（应 40dp 与侧钮齐平）")
ck("dp2px(10), ResUtil.dp2px(4)" in _sd, "P-5 分类 chip 未收紧（内边距应 10/4）")
_sa = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/SiteAdapter.java")
ck("ring.setVisibility(View.GONE)" in _sa, "P-5 圆环已彻底取消（P-21 修订：当前站点靠高亮底标识）")
ck("Gravity.RIGHT : mid" in _sa, "P-5 站点文字右列未靠右（绝对 RIGHT，P-20 修订）")
_asl = rd("app/src/mobile/res/layout/adapter_site.xml")
ck('android:layout_gravity="end|center_vertical"' in _asl, "P-5 健康点未独立垂直居中于圆头区")
_hdl = rd("app/src/mobile/res/layout/dialog_history.xml")
ck('android:id="@+id/title"' in _hdl and "dialog_history_vod" in _hd and "dialog_history_live" in _hd and "dialog_history_wall" in _hd,
   "P-6 订阅弹窗缺标题（点播订阅/直播订阅/壁纸订阅）")
_acl = rd("app/src/mobile/res/layout/adapter_config.xml")
ck('android:id="@+id/ring"' not in _acl, "P-6 订阅条目圆环未取消（当前项靠 activated 高亮底）")
_ca = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java")
ck("listType == 2" in _ca and "removeIf" in _ca, "P-8b 点播/直播当前订阅应入列（仅壁纸维持剔除当前项）")
ck("Gravity.RIGHT : Gravity.LEFT" in _ca, "P-6 订阅文字右列未靠右（绝对 RIGHT，P-20 修订）")

# P-7/8a/9（修改点7/8a/9）：统一卡三卡工具行七钮 + 关闭钮统一 + 卡2/3单击焦点 + 卡3三钮改名
for _cf, _nm in (("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java", "卡1"),
                 ("app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java", "卡2"),
                 ("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java", "卡3")):
    _src = rd(_cf)
    ck("um_load_work" in _src and "um_enter_bin" in _src and "um_select_all" in _src and "um_invert_sel" in _src,
       "P-7 " + _nm + "工具行缺两端区切换钮/全选/反选（七钮口径）")
    ck("makeToolIcon" in _src and "setCornerRadius(dp(15))" in _src, "P-7 " + _nm + "工具行图标钮未做圈钮")
    ck("addZoneTab" not in _src, "P-7 " + _nm + "旧下划线页签应已下线")
    ck("switchZone" in _src and "renderZoneTabs" in _src, "P-7 " + _nm + "区切换钮态同步缺失")
ck("focusKey" in rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java"),
   "P-8a 卡2 单击焦点（focusKey + activated）缺失")
_kl = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java")
ck("focusFragId" in _kl, "P-8a 卡3 单击焦点（focusFragId + activated）缺失")
ck("um_registered_title" in _kl, "P-9 已订阅弹窗标题应为「已订阅接口」")
_strs = rd("app/src/main/res/values/strings.xml")
ck('name="um_add_local_pkg_new">+本地包<' in _strs and 'name="um_add_online_new">+在线接口<' in _strs
   and 'name="um_add_registered">+已订阅<' in _strs, "P-9 卡3 三钮改名未落地（+本地包/+在线接口/+已订阅）")
for _lay in ("app/src/main/res/layout/dialog_interface_card.xml", "app/src/main/res/layout/dialog_interface_manage.xml"):
    _lx = rd(_lay)
    ck('ic_dialog_close' in _lx and 'app:tint="@color/dialog_text_button"' in _lx,
       "P-7 关闭钮未与卡2统一（dialog_text_button）: " + _lay)

# P-11b（验收同族排查）：RemoteConfigSiteParser 也按 config 地址取 JSON，必须同走 loadableUrl 收口
_rp = rd("app/src/main/java/com/fongmi/android/tv/remote/RemoteConfigSiteParser.java")
ck("LocalizeEngine.loadableUrl(config.getUrl())" in _rp, "P-11b 远程配置解析未走 loadableUrl（本地包会重现订阅切换地址病）")

# P-14（订阅/点播/直播切换与站点切换同逻辑）：眼睛钮总控编辑/删除（默认隐藏）+ 单/双列切换，列数共用 site_column
_hd2 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/HistoryDialog.java")
ck("Setting.getSiteColumn()" in _hd2 and "Setting.putSiteColumn(baseColumn)" in _hd2,
   "P-14 订阅切换列数必须与站点切换共用 site_column 设置")
ck("adapter.chrome(chrome)" in _hd2 and "ic_site_visible" in _hd2 and "ic_site_hidden" in _hd2,
   "P-14 订阅切换缺眼睛钮（编辑/删除显隐总控，同站点切换图标逻辑）")
ck("setColumnCount" in _hd2 and "GridLayoutManager" in _hd2, "P-14 订阅切换缺单/双列切换")
_ca2 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java")
ck("public ConfigAdapter chrome(boolean chrome)" in _ca2 and "public ConfigAdapter column(int column)" in _ca2,
   "P-14 ConfigAdapter 缺 chrome/column 控制")
ck("chrome && !readOnly" in _ca2, "P-14 删除钮必须受眼睛钮总控（默认隐藏）")
_hdl2 = rd("app/src/mobile/res/layout/dialog_history.xml")
ck('android:id="@+id/chrome"' in _hdl2 and 'android:id="@+id/column"' in _hdl2, "P-14 订阅弹窗布局缺工具行两钮")

# P-15（单列全胶囊 + 已订阅选择器照订阅切换重做）
import os as _os15
ck(_os15.path.exists(_os15.path.join(root, "app/src/main/res/drawable/selector_bullet_cell_full.xml")),
   "P-15 缺单列全胶囊 selector_bullet_cell_full")
_f15 = rd("app/src/main/res/drawable/selector_bullet_cell_full.xml")
ck(_f15.count('Radius="24dp"') >= 12, "P-15 全胶囊四角必须都是半圆半径（两端半圆）")
_sa3 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/SiteAdapter.java")
ck("selector_bullet_cell_full" in _sa3, "P-15 站点列表单列未用全胶囊")
_ca3 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java")
ck("selector_bullet_cell_full" in _ca3, "P-15 订阅列表单列未用全胶囊")
_lc15 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java")
ck("selector_bullet_cell_full" in _lc15 and "Setting.putSiteColumn(span[0])" in _lc15,
   "P-15 已订阅选择器缺全胶囊或列数未共用 site_column")
ck("UmSheetAnimation" in _lc15 and "Gravity.BOTTOM" in _lc15, "P-15 已订阅选择器未改底部上弹片（参照订阅切换）")
ck("setTitle(R.string.um_registered_title)" not in _lc15, "P-15 已订阅选择器标题应进自带标题行（右侧带列钮），不再用系统标题")

# P-16（四主题切换正确性钉版，用户 2026-11-22 令）：本轮新增面必须全走主题 attr/对话框套件色，禁写死颜色
ck("#" not in _f15.replace("<?xml", "").replace("encoding=", "").replace("utf-8", ""),
   "P-16 全胶囊 drawable 不得出现写死颜色（须全 ?attr）")
_hd3 = rd("app/src/mobile/res/layout/dialog_history.xml")
ck(_hd3.count('app:tint="@color/dialog_outlined_button_text"') >= 2,
   "P-16 订阅弹窗工具行图标 tint 必须走对话框套件色（随四主题切换）")
_sa4 = rd("app/src/main/res/drawable/selector_bullet_cell_left.xml")
ck("#" not in _sa4 and "#" not in _f15, "P-16 子弹头格子（半/全胶囊）颜色必须全走主题 attr")

# P-17（格子文字对齐全统一，用户 2026-11-22 令）：所有子弹头格子左列靠左、右列靠右（含三卡）
for _f17, _tag17 in (("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java", "卡1"),
                     ("app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java", "卡2"),
                     ("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java", "卡3")):
    _s17 = rd(_f17)
    ck("right ? Gravity.RIGHT : Gravity.LEFT" in _s17, f"P-17 {_tag17} 格子文字未统一左列靠左/右列靠右（绝对对齐）")
    ck("right ? Gravity.CENTER : Gravity.START" not in _s17, f"P-17 {_tag17} 格子右列不得再居中")

# P-18（构建修复 run 44932255242 教训）：主 strings.xml 不得有同名 <string> 重复定义（资源合并器直接失败）
import re as _re18
_names18 = _re18.findall(r'<string\s+name="([^"]+)"', rd("app/src/main/res/values/strings.xml"))
ck(len(_names18) == len(set(_names18)), "P-18 values/strings.xml 存在同名 string 重复定义")

# P-19（构建修复 run 44932847907 教训）：main 源集 Java 引用的 R.drawable 必须在 main 资源
# 或 mobile+leanback 双变体都存在——只在单变体的图标会让另一变体 cannot find symbol。
import os as _os19, re as _re19
def _dr19(base):
    s = set()
    if _os19.path.isdir(base):
        for sub in _os19.listdir(base):
            if sub == "drawable" or sub.startswith("drawable-"):
                for f in _os19.listdir(_os19.path.join(base, sub)):
                    s.add(_os19.path.splitext(f)[0])
    return s
_main_dr = _dr19(_os19.path.join(root, "app/src/main/res"))
_mob_dr = _dr19(_os19.path.join(root, "app/src/mobile/res"))
_lean_dr = _dr19(_os19.path.join(root, "app/src/leanback/res"))
_bad19 = []
for _dp, _dn, _fn in _os19.walk(_os19.path.join(root, "app/src/main/java")):
    for _f in _fn:
        if not _f.endswith(".java"):
            continue
        _src = open(_os19.path.join(_dp, _f), encoding="utf-8").read()
        _src = _re19.sub(r"android\.R\.drawable\.\w+", "", _src)
        for _m in _re19.findall(r"R\.drawable\.(\w+)", _src):
            if _m not in _main_dr and not (_m in _mob_dr and _m in _lean_dr):
                _bad19.append(_f + ":" + _m)
ck(not _bad19, "P-19 main 源集引用了变体不可见的 drawable: " + ",".join(sorted(set(_bad19))[:6]))

# P-20（真机复验修复，用户 2026-11-22 截图）：格子文字禁用相对 START/END 对齐——纯数字名无强方向
# 字符会继承格子 RTL 方向把 END 翻边（122/123 贴左、字母名贴右）；一律绝对 LEFT/RIGHT 与内容无关。
for _f20 in ("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/SiteAdapter.java",
             "app/src/mobile/java/com/fongmi/android/tv/ui/adapter/ConfigAdapter.java",
             "app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java",
             "app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java",
             "app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java"):
    ck("right ? Gravity.END" not in rd(_f20) and "Gravity.END :" not in rd(_f20),
       "P-20 格子文字不得用相对 END 对齐（数字名会翻边）: " + _f20.rsplit("/", 1)[-1])
_hd20 = rd("app/src/mobile/res/layout/dialog_history.xml")
ck('android:id="@+id/title"' in _hd20 and 'android:layout_weight="1"' in _hd20
   and _hd20.index('android:id="@+id/title"') < _hd20.index('android:id="@+id/chrome"'),
   "P-20 订阅弹窗两钮必须与标题同一行、标题占满左侧、钮在最右")

# P-21（真机复验五修，用户 2026-11-22 截图）：站点弹窗——圆环取消/眼睛图标同向/四钮上标题行/搜索框拉长/分类字加大
ck("ring.setVisibility(View.GONE)" in _sa3, "P-21 站点行圆环必须恒 GONE")
ck("isSelected() ? View.VISIBLE" not in _sa3, "P-21 当前站点不得再画圆环")
_sd21 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/SiteDialog.java")
ck("block ? R.drawable.ic_site_visible : R.drawable.ic_site_hidden" in _sd21,
   "P-21 眼睛图标须与行内按钮显隐同向（睁眼=钮可见、闭眼=钮隐藏；P-35 起 block=管理态、图标映射随之翻转）")
ck("setTextSize(13)" in _sd21, "P-21 分类 chip 字体须 13sp（加大一号）")
_sdl21 = rd("app/src/mobile/res/layout/dialog_site.xml")
ck(_sdl21.index('android:id="@+id/block"') < _sdl21.index('android:id="@+id/keyword"')
   and _sdl21.index('android:id="@+id/search"') < _sdl21.index('android:id="@+id/keyword"'),
   "P-21 四个图标钮必须在标题行（搜索框之前），搜索框独占一行拉长")

# P-22（用户 2026-11-22 令）：站点弹窗两种眼睛状态单击都切换站点；屏蔽切换改长按（闭眼态）
_sd22 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/SiteDialog.java")
_i22 = _sd22.index("public void onTextClick")
ck("SiteBlockSetting.toggle" not in _sd22[_i22:_i22 + 400], "P-22 单击不得再切换屏蔽（两态都切换站点）")
ck("listener.setSite(item)" in _sd22[_i22:_i22 + 400], "P-22 单击必须切换站点")
_j22 = _sd22.index("public boolean onTextLongClick")
ck("SiteBlockSetting.toggle" in _sd22[_j22:_j22 + 700], "P-22 屏蔽/解除屏蔽必须保留在长按（闭眼态）")

# P-23（用户 2026-11-22 令）：三卡工具行改一行七钮等权均分（启用区｜全｜↑｜⇄｜↓｜反｜停用区），上方两行同逻辑
_p23_str = rd("app/src/main/res/values/strings.xml")
for _k, _v in (("um_load_work", "启用区"), ("um_enter_bin", "停用区"), ("um_select_all", "全"), ("um_invert_sel", "反")):
    ck(f'<string name="{_k}">{_v}</string>' in _p23_str, f"P-23 工具行标签 {_k} 必须为「{_v}」")
for _lay in ("dialog_interface_card.xml", "dialog_script_manage.xml", "dialog_interface_manage.xml"):
    _lx = rd(f"app/src/main/res/layout/{_lay}")
    ck("actionLeft" not in _lx and "actionCenter" not in _lx and "actionRight" not in _lx, f"P-23 {_lay} 不得再有三段式工具行容器")
for _frag in ("InterfaceManageCardFragment", "ScriptManageCardFragment", "InterfaceLocalizeCardFragment"):
    _fj = rd(f"app/src/main/java/com/fongmi/android/tv/ui/dialog/{_frag}.java")
    ck("actionLeft" not in _fj and "actionCenter" not in _fj and "actionRight" not in _fj, f"P-23 {_frag} 不得再引用三段容器")
    ck("private void equalizeRow" in _fj, f"P-23 {_frag} 必须有 equalizeRow 等权均分")
    ck("equalizeRow(binding.actionRow)" in _fj, f"P-23 {_frag} 工具行必须 equalizeRow")
    _u = _fj.index("ic_player_button_up"); _s = _fj.index("ic_script_swap"); _d = _fj.index("ic_player_button_down")
    ck(_u < _s < _d, f"P-23 {_frag} 图标顺序必须 上移｜交换｜下移")

# P-24（用户 2026-11-22 令）：批量本地化与站点管理共用同一本地化设置弹窗、值互通；停止钮即时生效
_p24_dlg = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/LocalizeSettingDialog.java")
ck("LocalizeSetting.setPath" in _p24_dlg and "LocalizeSetting.setRefreshMode" in _p24_dlg
   and "LocalizeSetting.setLiveSnapshot" in _p24_dlg and "LocalizeSetting.setWarmAll" in _p24_dlg,
   "P-24 共用设置弹窗必须读写 LocalizeSetting 四项全局值")
_p24_card3 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java")
ck("LocalizeSettingDialog.show" in _p24_card3, "P-24 卡3 必须走共用设置弹窗")
_p24_batch = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceBatchDialog.java")
ck("LocalizeSettingDialog.show" in _p24_batch, "P-24 批量本地化必须有同一设置弹窗入口")
_p24_blay = rd("app/src/main/res/layout/dialog_interface_batch.xml")
ck('android:id="@+id/settingsBtn"' in _p24_blay, "P-24 批量弹窗标题行必须有设置钮")
_p24_eng = rd("app/src/main/java/com/fongmi/android/tv/utils/localize/LocalizeEngine.java")
ck("private void awaitWarm" in _p24_eng and "control.stopped" in _p24_eng[_p24_eng.index("private void awaitWarm"):],
   "P-24 预热等待必须轮询终止信号（停止不等满预热超时）")
ck(_p24_eng.count('return fail("已终止")') >= 3, "P-24 引擎终止检查点：spider 前/逐站/发布前至少三处")

# P-25（用户 2026-11-22 令）：批量本地化列表形态与已订阅选择器一致（逻辑/按钮仍各自）
_p25_b = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceBatchDialog.java")
ck("AdapterBatchCellBinding" in _p25_b, "P-25 批量列表必须用子弹头格子（adapter_batch_cell）")
ck("GridLayoutManager" in _p25_b and "SpaceItemDecoration" in _p25_b, "P-25 批量列表必须是网格 + 同款间距装饰")
ck("Setting.getSiteColumn" in _p25_b and "Setting.putSiteColumn" in _p25_b, "P-25 批量列数必须共用 site_column")
ck("Gravity.BOTTOM" in _p25_b and "UmSheetAnimation" in _p25_b, "P-25 批量弹窗必须是底部上弹片（全宽 2/3 高）")
ck("selector_bullet_cell_full" in _p25_b and "selector_bullet_cell_right" in _p25_b, "P-25 批量格子背景必须同子弹头口径（单列全胶囊/双列半胶囊）")
_p25_lay = rd("app/src/main/res/layout/dialog_interface_batch.xml")
ck('android:id="@+id/columnBtn"' in _p25_lay, "P-25 批量标题行必须有列钮（同已订阅选择器）")
_p25_cell = rd("app/src/main/res/layout/adapter_batch_cell.xml")
ck('android:id="@+id/status"' in _p25_cell and 'android:id="@+id/capIcon"' in _p25_cell, "P-25 批量格子须含自有状态文字与勾选标记位")

# P-26（用户 2026-11-22 截图）：编辑远程URL 弹窗四钮必须贴文字宽、任意屏宽放得下
_p26 = rd("app/src/main/res/layout/dialog_script_url.xml")
ck(_p26.count('android:minWidth="0dp"') >= 4, "P-26 四个按钮都必须 minWidth=0（默认 88dp 会把四钮撑出弹窗）")
ck(_p26.count('android:paddingStart="14dp"') >= 4, "P-26 四个按钮横向内距统一 14dp 贴文字")

# P-27/P-30（用户 2026-11-22 令 + 03:37 修正）：两个站点切换弹窗统一为 search+change——
# 统一的方向被用户修正：不是砍掉设置页的 search，而是两边都保留列表里的搜索/换源两个开关。
_p27 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingFragment.java")
_p30 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java")
ck("SiteDialog.create().search().change().show(this)" in _p27, "P-30 设置页站点切换必须 search+change（两开关都保留）")
ck("SiteDialog.create().search().change().show(this)" in _p30, "P-30 首页站点切换必须 search+change（与设置页统一）")
ck("SiteDialog.create().change().show(this)" not in _p30, "P-30 首页不得再用只 change 的阉割调用")

# P-28（用户 2026-11-22 令）：设置/直播小房子的直播源切换套用订阅切换弹窗形态（LiveSheetDialog）
_p28 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/LiveSheetDialog.java")
ck(os.path.exists(os.path.join(root, "app/src/mobile/java/com/fongmi/android/tv/ui/dialog/LiveSheetDialog.java")), "P-28 LiveSheetDialog 类必须存在")
ck(os.path.exists(os.path.join(root, "app/src/mobile/res/layout/dialog_live_sheet.xml")), "P-28 dialog_live_sheet.xml 必须存在")
ck("@string/live_source_select" in rd("app/src/mobile/res/layout/dialog_live_sheet.xml"), "P-28 标题必须是 选择直播源")
ck("LiveSheetDialog.create().show(this)" in rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingFragment.java"), "P-28 设置页小房子必须改开 LiveSheetDialog")
ck("getBootIcon" in _p28 and "getPassIcon" in _p28, "P-28 boot/pass 两钮必须保留在格子竖边端")
ck("Setting.getSiteColumn" in _p28, "P-28 列数必须共用 site_column")
ck("LiveDialog.show(this)" not in rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingFragment.java"), "P-28 设置页不得再开旧 LiveDialog")

# P-29（用户 2026-11-22 补充令）：两个点播订阅统一——首页 logo 不再开 readOnly 版
_p29 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java")
ck("HistoryDialog.create().vod().show(this)" in _p29, "P-29 首页 logo 的点播订阅必须与设置页同款完整弹窗")
ck("HistoryDialog.create().vod().readOnly()" not in _p29, "P-29 首页 logo 不得再开 readOnly 点播订阅")

# P-34（用户 2026-11-22 截图）：均分行按内容比例配权，长标签不得再被截成「工…/回…」
for _f34 in ("InterfaceManageCardFragment", "ScriptManageCardFragment", "InterfaceLocalizeCardFragment"):
    _s34 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/%s.java" % _f34)
    ck("text.length()" in _s34 and "Math.min(8f" in _s34, "P-34 %s 的 equalizeRow 必须按文字长度配权（长标签拿大份）" % _f34)
_s34c = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java")
ck("managed ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT" in _s34c, "P-34 卡3 来源行添加钮自然宽、接口名 chip 吃剩余宽（不走均分）")

# P-35（用户 2026-11-22 定版）：所有眼睛管的编辑钮默认隐藏，必须手动开启，不得默认开启
_sa35 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/SiteAdapter.java")
ck("private boolean chrome;" in _sa35 and "chrome && search" in _sa35 and "chrome && change" in _sa35,
   "P-35 站点行搜索/换源钮显隐必须由 chrome 决定（与 block 解耦）")
ck("!block && search" not in _sa35, "P-35 钮显隐不得再挂 block（旧耦合：默认 block=false 即默认显示）")
_sd35 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/SiteDialog.java")
ck("adapter.chrome(block)" in _sd35, "P-35 站点弹窗眼睛开关必须同步驱动 adapter.chrome")
_sdl35 = rd("app/src/mobile/res/layout/dialog_site.xml")
ck('android:src="@drawable/ic_site_hidden"' in _sdl35, "P-35 站点弹窗眼睛布局默认必须是闭眼图标")
for _f35, _n35 in (("HistoryDialog", "订阅弹窗"), ("LiveSheetDialog", "直播源弹窗")):
    _s35 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/%s.java" % _f35)
    ck("private boolean chrome;" in _s35, "P-35 %s 的 chrome 必须默认 false（编辑钮默认隐藏）" % _n35)

# P-36（用户 2026-11-22 定版）：停用区批量 删（真删本地文件）/弃（仅注销），↑↓ 只在启用区
_c36 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java")
ck("batchDeleteBin" in _c36 and "batchDiscardBin" in _c36, "P-36 接口管理卡必须有停用区批量删/弃入口")
ck("packagesByFile" in _c36 and "LocalScriptSource.isStoreUrl(e.url)" in _c36,
   "P-36 删必须反查本地化包整包删除、且不误删脚本仓的脚本扫描.json")
ck("upBtn.setVisibility(zoneWork" in _c36 and "delBtn.setVisibility(zoneWork" in _c36,
   "P-36 ↑↓ 与 删/弃 必须按区互斥显隐（启用区 ↑↓、停用区 删/弃）")
_d36 = _c36[_c36.index("private void discardEntries"):]
_d36 = _d36[:_d36.index("\n    }\n")]
ck("deleteTree" not in _d36 and ".delete()" not in _d36, "P-36 弃（discardEntries）不得删除任何文件")

# P-36b 脚本管理卡停用区批量删/弃 + LocalScriptSource「弃」记录（sites_discard）
_l36 = rd("app/src/main/java/com/fongmi/android/tv/utils/LocalScriptSource.java")
ck("sites_discard" in _l36 and "removeEntries" in _l36, "P-36 LocalScriptSource 必须有 sites_discard 记录与 removeEntries 批量移除")
ck("discarded.contains(key)" in _l36, "P-36 load 扫描加回时必须跳过被弃条目（否则弃了立刻被扫描加回）")
_s36 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java")
ck("batchDeleteBin" in _s36 and "batchDiscardBin" in _s36, "P-36 脚本管理卡必须有停用区批量删/弃入口")
ck("upBtn.setVisibility(zoneWork" in _s36 and "delBtn.setVisibility(zoneWork" in _s36,
   "P-36 脚本卡 ↑↓ 与 删/弃 必须按区互斥显隐")

# P-36c 站点管理卡停用区批量删/弃（仅本地接口、spider 除外；删连带引用文件、共享文件保留）
_c36c = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java")
ck("batchDeleteBin" in _c36c and "batchDiscardBin" in _c36c, "P-36 站点管理卡必须有停用区批量删/弃入口")
ck("!zoneWork && local" in _c36c, "P-36 站点卡 删/弃 必须仅在停用区且本地接口时显示")
ck("referencedFiles" in _c36c and "out.removeAll(keep)" in _c36c, "P-36 站点卡 删 必须删引用文件且保留仍被其他条目引用的共享文件")
ck("addDiscards" in _c36c and "addDiscards" in _l36, "P-36 站点卡 弃 脚本文件夹条目必须记 discard 防扫描加回")

# P-37（用户 2026-11-22 实测）：工具行图标居中 + 卡1 ⇄/批量删弃整批一次读写后台执行（防几十条卡顿）
_r37 = rd("app/src/main/java/com/fongmi/android/tv/utils/localize/InterfaceRegistry.java")
ck("swapOnline" in _r37 and "removeAll" in _r37, "P-37 InterfaceRegistry 必须有批量 swapOnline/removeAll（一次读一次写）")
_c37 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java")
ck("InterfaceRegistry.swapOnline(toOnline, toOffline)" in _c37, "P-37 卡1 ⇄ 必须走批量 swapOnline，不得逐条 setOnline")
ck("InterfaceRegistry.removeAll(targets)" in _c37, "P-37 卡1 批量删/弃必须走 removeAll")
for _f37 in ("InterfaceManageCardFragment", "ScriptManageCardFragment", "InterfaceLocalizeCardFragment"):
    _s37 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/%s.java" % _f37)
    ck("ICON_GRAVITY_TEXT_START" in _s37, "P-37 %s 的工具行图标钮必须设 ICON_GRAVITY_TEXT_START 居中" % _f37)

# P-38（用户 2026-11-22 定版）：分类 chips 行文字不压缩——自然宽 + 横向滚动，三卡一致
for _lay38, _id38 in (("dialog_interface_card", "filterRow"), ("dialog_script_manage", "filterRow"), ("dialog_interface_manage", "catsList")):
    _x38 = rd("app/src/main/res/layout/%s.xml" % _lay38)
    ck("HorizontalScrollView" in _x38 and ('android:id="@+id/%s"' % _id38) in _x38, "P-38 %s 的分类行必须在 HorizontalScrollView 内" % _lay38)
for _f38, _row38 in (("InterfaceManageCardFragment", "filterRow"), ("ScriptManageCardFragment", "filterRow"), ("InterfaceLocalizeCardFragment", "catsList")):
    _s38 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/%s.java" % _f38)
    ck(("naturalRow(binding.%s)" % _row38) in _s38 and ("equalizeRow(binding.%s)" % _row38) not in _s38, "P-38 %s 的分类行必须 naturalRow 自然宽、不得再 equalizeRow 压缩" % _f38)

# P-39（用户 2026-11-22 定）：批量本地化标题行三者同色——标题/设置/列钮统一 dialog_outlined_button_text
_x39 = rd("app/src/main/res/layout/dialog_interface_batch.xml")
ck(_x39.count('android:textColor="@color/dialog_outlined_button_text"') >= 2 and 'app:tint="@color/dialog_outlined_button_text"' in _x39, "P-39 批量本地化标题行：标题、设置、列钮必须同为 dialog_outlined_button_text 色")
ck('android:textColor="@color/dialog_text_button"' not in _x39, "P-39 设置钮不得再用 dialog_text_button 异色")

# P-40（用户 2026-11-22 定：进入站点管理再用焦点加载）：卡3 隐藏时不抓取不解析，进卡才加载；解析缓存只留当前+上一焦点
_c40 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java")
ck("pendingLoad" in _c40 and "if (isHidden())" in _c40, "P-40 卡3 不可见时必须推迟焦点加载（pendingLoad + isHidden 门）")
ck("loadParsed(focus)" in _c40, "P-40 进卡（onHiddenChanged）必须补执行被推迟的焦点加载")
ck("trimParsedCache" in _c40, "P-40 解析缓存必须裁剪，只留当前与上一个焦点")

# P-41（冒烟审计发现）：批量后台操作的 App.post 回调必须防 detach——提示语预取 + isAdded 守卫
_c41a = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java")
ck(_c41a.count("if (!isAdded()) return;") >= 2 and "if (isAdded()) reload();" in _c41a, "P-41 卡1 批量删/弃/互换的 post 回调必须有 isAdded 守卫")
ck(_c41a.count("final String doneMsg") >= 2, "P-41 卡1 批量完成提示语必须在后台执行前预取（detach 后 getString 抛异常）")
_c41b = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java")
ck(_c41b.count("if (!isAdded()) return;") >= 2 and _c41b.count("final String doneMsg") >= 2, "P-41 卡2 批量删/弃的 post 回调必须有 isAdded 守卫且提示语预取")

# P-42（用户 2026-11-22 定：宫格内部缝减半、外沿不变、图片变大、文字不动）：条目边距/尺寸公式/列表内边距三处必须同步
for _lay42 in ("adapter_vod", "adapter_vod_rect", "adapter_vod_oval"):
    _x42 = rd("app/src/mobile/res/layout/%s.xml" % _lay42)
    ck('android:layout_margin="4dp"' in _x42, "P-42 %s 条目根边距必须 4dp（内部缝 16→8）" % _lay42)
_x42o = rd("app/src/mobile/res/layout/adapter_vod_oval.xml")
ck('android:layout_margin="8dp"' in _x42o, "P-42 oval 条目内层图片边距保持 8dp 不动（公式的 +16/列补偿与之对应）")
_p42 = rd("app/src/mobile/java/com/fongmi/android/tv/Product.java")
ck("column * 16" in _p42 and "8 * (column - 1)" not in _p42, "P-42/P-43 Product 公式：oval 内缩补偿 16/列保持，固定 8dp 已被用户间距推导取代（见 P-43 断言）")
for _lay42 in ("fragment_type", "activity_history", "activity_keep", "activity_cache"):
    _x42 = rd("app/src/mobile/res/layout/%s.xml" % _lay42)
    ck('android:paddingStart="12dp"' in _x42 and 'android:paddingEnd="12dp"' in _x42, "P-42 %s 列表左右内边距必须补偿到 12dp（外沿保持 16）" % _lay42)

# P-43（外观·宫格间距用户可调 + 重置）：值走白名单、几何由 Product 统一推导、各宫格面运行时应用
_ps43 = rd("app/src/main/java/com/fongmi/android/tv/setting/PlayerSetting.java")
ck("gap == 4 || gap == 16 ? gap : 8" in _ps43 and "resetGridDisplay" in _ps43, "P-43 宫格间距必须白名单校验（4/8/16 外一律回落 8）且提供 resetGridDisplay")
_p43 = rd("app/src/mobile/java/com/fongmi/android/tv/Product.java")
ck(_p43.count("PlayerSetting.getGridGap() * (column - 1)") == 2, "P-43 Product 两个 getSpec 重载必须按用户间距推导尺寸")
ck("applyGridMargins" in _p43 and "applyGridInsets" in _p43 and "gridEdgePx" in _p43, "P-43 Product 必须提供宫格边距/内边距运行时应用助手（外沿恒定推导）")
_ad43 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java")
ck("setting_grid_gap" in _ad43 and "resetGridDisplay" in _ad43, "P-43 外观弹窗必须有宫格间距行与宫格显示重置入口")
_tf43 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/TypeFragment.java")
ck("Product.gridEdgePx()" in _tf43, "P-43 首页/分类宫格列表内边距必须按当前间距运行时应用")
_h43 = 0
for _f43 in ("ui/holder/VodRectHolder.java", "ui/holder/VodOvalHolder.java", "ui/adapter/HistoryAdapter.java", "ui/adapter/KeepAdapter.java", "ui/adapter/CacheAdapter.java"):
    if "applyGridMargins" in rd("app/src/mobile/java/com/fongmi/android/tv/" + _f43):
        _h43 += 1
ck(_h43 == 5, "P-43 五个宫格条目持有者必须应用运行时边距（rect/oval/历史/收藏/缓存）")

# P-44（用户定：「准备播放」提示可开关、可移顶部不挡字幕）：三档白名单 + Notify 专用入口 + 四个调用点统一
_ps44 = rd("app/src/main/java/com/fongmi/android/tv/setting/PlayerSetting.java")
ck("PLAY_READY_OFF" in _ps44 and "getPlayReady" in _ps44 and "mode == PLAY_READY_OFF || mode == PLAY_READY_BOTTOM" in _ps44, "P-44 播放提示必须三档白名单（关/顶部/底部），异常值回落顶部")
_n44 = rd("app/src/main/java/com/fongmi/android/tv/utils/Notify.java")
ck("showPlayReady" in _n44 and "Gravity.TOP" in _n44, "P-44 Notify 必须有 showPlayReady 专用入口且顶部档设 Gravity.TOP")
for _f44 in ("app/src/mobile/java/com/fongmi/android/tv/ui/activity/VideoActivity.java", "app/src/mobile/java/com/fongmi/android/tv/ui/activity/LiveActivity.java", "app/src/leanback/java/com/fongmi/android/tv/ui/activity/VideoActivity.java", "app/src/leanback/java/com/fongmi/android/tv/ui/activity/LiveActivity.java"):
    ck("Notify.showPlayReady(getString(R.string.play_ready" in rd(_f44), "P-44 四个 play_ready 调用点必须走 showPlayReady：%s" % _f44)
_sp44 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingPlayerFragment.java")
ck("onPlayReady" in _sp44 and "select_play_ready" in _sp44, "P-44 播放器设置页必须有播放提示行与三档选择")

# P-45（宫格稳定性五条）：比例下限/列数钳制/挖孔相加/新键入备份/独立页回前台重算
_st45 = rd("app/src/main/java/com/fongmi/android/tv/bean/Style.java")
ck("!(ratio >= 0.2f)" in _st45, "P-45 Style.getRatio 必须把 NaN 与 <0.2 的异常比例回落默认（站点远程数据不可信）")
_p45 = rd("app/src/mobile/java/com/fongmi/android/tv/Product.java")
ck("clampColumn" in _p45 and "Math.max(1, Math.min(8, column))" in _p45, "P-45 列数出口必须钳制 [1,8]，防非法列数崩溃")
ck("return left + right;" in _p45, "P-45 挖孔左右宽必须相加（位或少算）")
_b45 = rd("app/src/main/java/com/fongmi/android/tv/bean/Backup.java")
ck('"grid_gap", "play_ready"' in _b45, "P-45 grid_gap/play_ready 必须在备份偏好白名单内")
for _f45 in ("HistoryActivity", "KeepActivity", "CacheActivity"):
    ck("appliedGap" in rd("app/src/mobile/java/com/fongmi/android/tv/ui/activity/%s.java" % _f45), "P-45 %s 必须在回前台时间距变化则重算宫格" % _f45)

# P-46（首页宫格五模式 + 圆角，按钮圆角经用户取消不做）：模式是接口无样式时的回落、圆角三档白名单、仅首页 VodAdapter/TypeFragment
_ps46 = rd("app/src/main/java/com/fongmi/android/tv/setting/PlayerSetting.java")
ck("getGridMode" in _ps46 and "mode >= 2 && mode <= 5 ? mode : 1" in _ps46, "P-46 宫格模式必须白名单 1..5，异常回落模式一")
ck("getGridCorner" in _ps46 and "GRID_CORNER_SQUARE" in _ps46, "P-46 宫格圆角必须三档白名单（小/大/方形）")
_tf46 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/TypeFragment.java")
ck("rawStyle" in _tf46 and "gridModeStyle" in _tf46 and "isModeStyle" in _tf46, "P-46 TypeFragment 必须接口样式优先、模式仅作回落（rawStyle/gridModeStyle/isModeStyle）")
_va46 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/VodAdapter.java")
ck("setTextMode" in _va46 and "ViewType.TEXT" in _va46, "P-46 VodAdapter 必须支持文字模式视图类型")
ck(os.path.exists(os.path.join(root, "app/src/mobile/java/com/fongmi/android/tv/ui/holder/VodTextHolder.java")), "P-46 文字列表持有者 VodTextHolder 必须存在")
ck(os.path.exists(os.path.join(root, "app/src/mobile/res/layout/adapter_vod_text.xml")), "P-46 文字列表条目布局 adapter_vod_text 必须存在")
_p46 = rd("app/src/mobile/java/com/fongmi/android/tv/Product.java")
ck("gridModeStyle" in _p46 and "gridModeColumns" in _p46 and "applyGridCorners" in _p46, "P-46 Product 必须提供模式样式/列数与圆角应用助手")
_ad46 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java")
ck("setting_grid_mode" in _ad46 and "setting_grid_corner" in _ad46, "P-46 外观弹窗必须有宫格模式与宫格圆角行（与间距同组）")

# P-47（P-46 验收修正）：第一条无形态信息时不得用默认合成样式冲掉站点样式/用户模式
_tf47 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/TypeFragment.java")
ck("first.hasStyle()" in _tf47 and "first.getLand() == 1" in _tf47, "P-47 addVideo 必须仅在第一条带形态信息时才由它定形态（hasStyle/land/circle/ratio 门禁）")
_vod47 = rd("app/src/main/java/com/fongmi/android/tv/bean/Vod.java")
ck("public boolean hasStyle()" in _vod47, "P-47 Vod 必须提供 hasStyle() 原始样式判定")

# P-48（用户定名）：统一管理两区改名 启用区/停用区（原启用区/停用区语义误导），Git 云盘启用区是另一概念不动
_s48 = rd("app/src/main/res/values/strings.xml")
ck("工作区" not in _s48 and "回收站" not in _s48 and "启用区" in _s48 and "停用区" in _s48, "P-48 基础字符串必须用启用区/停用区，不得残留工作区/回收站")

# P-49（用户定）：首页按钮加「宫格切换」（四宫格图标、点按循环切模式），默认 ⋮ 区、主题 tint 同其余按钮
_hb49 = rd("app/src/main/java/com/fongmi/android/tv/setting/HomeButtonSetting.java")
ck('String GRID = "grid"' in _hb49 and "IFACE, GRID" in _hb49, "P-49 HomeButtonSetting 必须注册 GRID 按钮并纳入 ALL")
_vf49 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java")
ck("onGridCycle" in _vf49 and "R.id.menu_grid" in _vf49 and "getGridMode() % 5 + 1" in _vf49, "P-49 VodFragment 必须有宫格循环切换处理（menu_grid → onGridCycle 五档循环）")
ck(os.path.exists(os.path.join(root, "app/src/main/res/drawable/ic_popup_grid.xml")) and os.path.exists(os.path.join(root, "app/src/main/res/drawable/ic_popup_grid_s.xml")), "P-49 四宫格图标（24dp 与 20dp 两档）必须存在")
_s49 = rd("app/src/main/res/values/strings.xml")
ck('name="grid_switch">宫格切换<' in _s49, "P-49 按钮名必须为「宫格切换」")

# P-54（用户纠正）：P-52 的海报比例改动系误读已撤销，模式 1/2 兜底恢复 Style.rect()，不得再出现 0.85f 写死比例
_pr54 = rd("app/src/mobile/java/com/fongmi/android/tv/Product.java")
ck("default -> Style.rect();" in _pr54 and 'new Style("rect", 0.85f)' not in _pr54, "P-54 gridModeStyle 默认支必须恢复 Style.rect()，海报比例不得写死 0.85")

# P-55（用户定）：宫格文字四档（较小/正常/大/较大），以现状为「大」、默认「正常」，一档关联卡片三处文字及容器
_ps55 = rd("app/src/main/java/com/fongmi/android/tv/setting/PlayerSetting.java")
ck('Prefers.getInt("grid_text", GRID_TEXT_NORMAL)' in _ps55 and "GRID_TEXT_XLARGE = 3" in _ps55, "P-55 grid_text 必须白名单校验且默认正常档")
ck("case GRID_TEXT_SMALL -> 0.85f" in _ps55 and "case GRID_TEXT_XLARGE -> 1.10f" in _ps55 and "default -> 0.92f" in _ps55, "P-55 文字缩放倍率必须为 较小 0.85 / 正常 0.92 / 大 1.0 / 较大 1.10")
ck('Prefers.put("grid_text", GRID_TEXT_NORMAL)' in _ps55, "P-55 重置宫格显示必须把宫格文字复位到正常档")
ck("applyGridLabel" in _pr54 and "applyGridName" in _pr54 and "getGridTextScale()" in _pr54, "P-55 Product 必须提供卡片文字/片名条缩放助手")
_vr55 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/holder/VodRectHolder.java")
ck(_vr55.count("Product.applyGridLabel") >= 3 and "Product.applyGridName" in _vr55, "P-55 首页竖版卡三处文字（年份/站点/备注）与片名条必须应用文字缩放")
for _ad55, _nm55 in (("HistoryAdapter", "历史"), ("KeepAdapter", "收藏"), ("CacheAdapter", "缓存")):
    _a55 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/" + _ad55 + ".java")
    ck("Product.applyGridLabel" in _a55 and "Product.applyGridName" in _a55, "P-55 " + _nm55 + "卡必须与首页同样应用文字缩放（样式统一）")
for _ac55, _nm55 in (("HistoryActivity", "历史"), ("KeepActivity", "收藏"), ("CacheActivity", "缓存")):
    _a55 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/activity/" + _ac55 + ".java")
    ck("appliedText" in _a55 and "text != appliedText" in _a55, "P-55 " + _nm55 + "页必须在 onResume 跟随宫格文字档位变化刷新")
_ap55 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java")
ck("setting_grid_text" in _ap55 and "chooseGridText" in _ap55 and "putGridText" in _ap55, "P-55 外观宫格组必须有「宫格文字」行与四档选择")
_s55 = rd("app/src/main/res/values/strings.xml")
ck('name="setting_grid_text">宫格文字<' in _s55 and 'name="select_grid_text"' in _s55 and "<item>较大</item>" in _s55, "P-55 宫格文字字符串与四档数组必须存在")
_bk55 = rd("app/src/main/java/com/fongmi/android/tv/bean/Backup.java")
ck('"grid_text"' in _bk55, "P-55 grid_text 必须进备份/同步白名单（与 grid_gap 同类）")

# P-56（用户定）：宫格间距/圆角/文字三设置必须覆盖全部宫格面——搜索宫格、模式4、圆形卡不得漏
_sa56 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/SearchAdapter.java")
ck("Product.applyGridCorners" in _sa56 and "Product.applyGridName" in _sa56 and "Product.applyGridLabel" in _sa56, "P-56 搜索结果宫格（SearchAdapter.GridHolder）必须应用圆角与文字缩放")
_cf56 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/CollectFragment.java")
ck("int margin = Product.gridMarginPx();" in _cf56 and "GRID_ITEM_MARGIN_DP" not in _cf56, "P-56 搜索宫格条目间距必须来自宫格间距设置，不得写死 4dp")
_vl56 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/holder/VodListHolder.java")
ck("Product.applyGridMargins" in _vl56, "P-56 横版列表（模式4）条目边距必须应用宫格间距")
_vo56 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/holder/VodOvalHolder.java")
ck("getGridTextScale()" in _vo56, "P-56 圆形卡片名必须随宫格文字档位缩放")

# P-57（用户定）：下载（缓存）页宫格三处文字与历史页统一——上行进度（已缓）、下行备注位（共N集）、站点角标按数据显隐
_ca57 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/CacheAdapter.java")
ck("historyProgress.setText(context.getString(R.string.cache_grid_done" in _ca57 and "remark.setText(context.getString(R.string.cache_grid_total" in _ca57, "P-57 缓存页上行必须是「已缓」进度、下行必须是「共N集」，不得与历史页上下关系颠倒")
ck('siteName.isEmpty() ? View.GONE : View.VISIBLE' in _ca57, "P-57 缓存页站点角标必须按数据显隐，无站点名不得显示空角标")

# P-58（用户定）：文字与阴影（底色块）的关系直接收紧——容器纵向内距只取横向之半/片名条纵向 4dp，且内距与字号同倍率缩放，任何档位比例恒定
ck("padDp / 2 * scale" in _pr54 and "Math.round(4 * scale)" in _pr54, "P-58 角标纵向内距必须为横向之半、片名条纵向内距必须为 4dp 基准，阴影不得随档位失衡")

# P-59（用户定）：首页分类行末按钮弃用彩色猫头图标（写死颜色、不跟主题），换单色调谐线条图标并删除旧图；按钮背景保持透明
_fv59 = rd("app/src/mobile/res/layout/fragment_vod.xml")
ck('srcCompat="@drawable/ic_action_type_more"' in _fv59 and "ic_action_menu" not in _fv59, "P-59 typeMore 必须用新线条图标，不得再引用猫头图")
ck(not os.path.exists(os.path.join(root, "app/src/mobile/res/drawable/ic_action_menu.xml")), "P-59 旧猫头图标文件必须删除")
_tm59 = rd("app/src/mobile/res/drawable/ic_action_type_more.xml")
ck('android:tint="?attr/webhtvOnWallpaper"' in _tm59 and "#03FFFC" not in _tm59, "P-59/P-60 新图标必须是主题 tint 单色线条图（与顶部按钮同色源 webhtvOnWallpaper），不得带写死彩色")
ck("M4,6.5 L20,6.5 M6.5,12 L17.5,12 M9,17.5 L15,17.5" in _tm59, "P-62 新图标造型必须是倒三角三横（长/中/短三线居中递减），不得画成调谐滑块式")
_vf60 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java")
ck("mBinding.typeMore.setImageTintList(onWallpaper)" in _vf60, "P-60 typeMore 必须在 updateToolbarMenu 里与顶部按钮同 pass 染色（真联动）")
ck("shape_type_more_bg" not in _fv59 and "selectableItemBackgroundBorderless" in _fv59.split('android:id="@+id/typeMore"')[1].split('/>')[0],
   "P-76 typeMore 必须无底色（用户改定：参照顶部图标按钮；仅留无边框水波纹按压反馈），P-61 色块方案已被用户本人推翻、不得恢复")
ck(not os.path.exists(os.path.join(root, "app/src/mobile/res/drawable/shape_type_more_bg.xml")),
   "P-76 shape_type_more_bg 色块资源必须已删除（无引用）")
ck(_fv59.count('app:tint="?attr/webhtvOnWallpaper"') == 3 and _fv59.count('android:background="?attr/selectableItemBackgroundBorderless"') == 5,
   "P-76/P-78 悬浮按钮无底色：三钮与漏斗钮同款无边框水波纹背景（三钮+漏斗+logo 共 5 处）、图标 tint 走 webhtvOnWallpaper 与顶部图标一致")

# 收-4: 导入进度前端与脚本弹窗同壳（shape 背景 + 主题 attr），深浅主题自适应
_lp = rd('app/src/main/res/layout/dialog_import_progress.xml')
ck('shape_shell_proxy_dialog' in _lp and '?attr/colorPrimary' in _lp and '?attr/colorOnSurface' in _lp,
   'T 导入进度布局与 app 元素同壳且用主题 attr')
ck('showImportProgress' in _dm and 'DialogImportProgressBinding' in _dm and 'hideImportProgress' in _dm,
   'T ScriptManageDialog 导入全程有进度反馈')
# 收-3: 脚本远程下载走平台证书校验的专用客户端（克隆共享客户端保留代理总闸）；明文 http 先警告
ck('secureDownloadClient' in _si and 'getDefaultHostnameVerifier' in _si, 'T ScriptImport 有证书校验下载客户端')
ck('secureDownloadClient' in _dm and 'script_import_http_warn' in _dm, 'T 远程导入用安全客户端 + http 警告')
# 收-2: 海阔 zip 读取有单条/总量/条目上限；合集包与备份恢复有 canonical containment；资产落盘失败上抛
_hk = rd('app/src/main/java/com/fongmi/android/tv/api/hk/HkRuleManager.java')
ck('readStreamCapped' in _hk and 'HK_ZIP_TOTAL_CAP' in _hk, 'T 海阔 zip 读取有上限')
ck('if (!saveHkZipAssets(data, imported))' in _hk, 'T importHkZip 检查资产落盘结果')
ck('getCanonicalPath().startsWith(rootPath)' in _hk, 'T 合集包解压有 containment')
_bu = rd('app/src/mobile/java/com/example/hikerview/utils/BackupUtil.java')
ck('getCanonicalPath().startsWith(rootPath)' in _bu, 'T 备份恢复解压有 containment')
# 收-1: 分享总闸 scanZip 有扫描预算；脚本包改走 staging 落地不再全驻留内存
_ia = rd('app/src/mobile/java/com/fongmi/android/tv/ui/activity/ImportActivity.java')
ck('scan.names.size() >= 2000' in _ia, 'T scanZip 条目名有上限')
ck('landScriptZipOutcome' in _ia and 'class ZipScript' not in _ia, 'T 总闸脚本包走 staging 落地')
ck('landScriptZipOutcome' in _si and 'class ZipOutcome' in _si, 'T ScriptImport 提供 ZipOutcome')
# I-2: 脚本 ZIP staging 全量校验后整体发布，两处入口都走共用实现
ck('landScriptZip' in _si and 'ZIP_MAX_TOTAL_BYTES' in _si and 'ZIP_MAX_LANDED' in _si,
   'T ScriptImport.landScriptZip 有总量/数量闸')
ck('ScriptImport.landScriptZip' in rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java'),
   'T ScriptManageDialog 走共用 staging 落地')
ck('ScriptImport.landScriptZip' in rd('app/src/main/java/com/fongmi/android/tv/server/process/Action.java'),
   'T TV Action 走共用 staging 落地')

print('\n== 阶段Q3 海阔表单输入框配对（2026-11-20 真机反馈） ==')
# 编辑小程序表单的输入框是浅底（bg_input_light）+ 白卡，曾误配深色弹窗字色
# #F2F4F8 导致输入文字看不见；已按 HkLight 配对（字 #101216 / hint #3A3F45，
# 与 item_hk_input 一致）。全仓同类配对已 sweep，仅此一处中招。
_hkp = rd('app/src/mobile/java/com/fongmi/android/tv/ui/activity/HkPageActivity.java')
_fi = _hkp.find('private EditText addFormField')
_fj = _hkp.find('private void addFormPicker', _fi)
_frag = _hkp[_fi:_fj] if _fi > 0 and _fj > _fi else ''
ck('bg_input_light' in _frag and 'setTextColor(0xFF101216)' in _frag
   and 'setTextColor(0xFFF2F4F8)' not in _frag,
   'Q3 海阔表单输入框为浅底深字配对（HkLight）')

print('\n== 阶段D-5 运行时重绘退役 ==')
_theme_dir = os.path.join(root, 'app/src/main/java/com/fongmi/android/tv/ui/theme')
ck(not os.path.exists(os.path.join(_theme_dir, 'ThemePaint.java')), 'D-5 ThemePaint 已删除')
ck(not os.path.exists(os.path.join(_theme_dir, 'ThemeMotion.java')), 'D-5 ThemeMotion 已删除')
_engine = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java')
ck('ThemeStyler.' not in _engine and 'ThemePaint.' not in _engine and 'ThemeMotion.' not in _engine
   and 'styleTree' not in _engine and 'pageBackground' not in _engine,
   'D-5 ThemeEngine 已瘦身（只剩静态套主题/变更重建/弹窗主题）')
ck('applyTheme' in _engine and 'dialogThemeRes' in _engine and 'isPlayerScreen' in _engine,
   'D-5 ThemeEngine 保留 applyTheme/dialogThemeRes/豁免名单')
_runtime = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeRuntime.java')
ck('clearCache' not in _runtime, 'D-5 ThemeRuntime 不再清 ThemePaint 缓存')
ck('0xFF' not in app and 'new Builder' not in app, 'D-5 AppTheme 不再保存配色副本（真源只剩 theme_colors.xml）')
_ids_xml = rd('app/src/main/res/values/theme_ids.xml')
ck('tag_theme_skin' in _ids_xml and 'tag_theme_static' not in _ids_xml and 'tag_theme_motion' not in _ids_xml,
   'D-5 theme_ids 只保留 tag_theme_skin 已套用标记')

print('\n== E-1 mobile 详情页尺寸/层次 ==')
_mv = rd('app/src/mobile/res/layout/activity_video.xml')
ck('textSize="13sp"' not in _mv and 'textSize="@dimen/text_h1"' in _mv,
   'E-1 详情页字号阶梯已建立（标题/区块/正文/辅助四级令牌，无 13sp 平层）')
ck('layout_width="32dp"' not in _mv and _mv.count('layout_height="40dp"') >= 10,
   'E-1 详情页图标按钮已放大到 40dp 且行内等高（原 32dp 清零）')

print('\n== E-2 leanback 详情页字号收敛 ==')
_lv = rd('app/src/leanback/res/layout/activity_video.xml')
ck('textSize="12sp"' not in _lv and 'textSize="13sp"' not in _lv and 'textSize="@dimen/text_h1"' in _lv,
   'E-2 TV 详情页字号收敛为四级令牌（12/13sp 小字清零）')

print('\n== E-3 字号标尺令牌 ==')
_ts = rd('app/src/main/res/values/text_scale.xml')
_ts_lb = rd('app/src/leanback/res/values/text_scale.xml')
ck('name="text_h1">20sp' in _ts and 'name="text_body">14sp' in _ts and 'name="text_aux">12sp' in _ts,
   'E-3 字号标尺令牌已定义（mobile 值）')
ck('name="text_h1">24sp' in _ts_lb and 'name="text_body">16sp' in _ts_lb,
   'E-3 leanback 字号标尺为 TV 覆盖值')
import glob as _g2
_dot0 = 0
for _pat in ('app/src/main/res/layout/*.xml', 'app/src/mobile/res/layout/*.xml', 'app/src/leanback/res/layout/*.xml'):
    for _p in _g2.glob(os.path.join(root, _pat)):
        _dot0 += len(re.findall(r'textSize="\d+\.0sp"', open(_p, encoding='utf-8', errors='ignore').read()))
ck(_dot0 == 0, 'E-3 布局中已无 15.0sp 式同义异写（归一为整数 sp）')

print('\n== F-1 媒体面图标不得带主题 tint ==')
_media_prefix = ('ic_control_', 'ic_widget_', 'ic_detail_', 'ic_audio_', 'ic_cache_', 'ic_osd_')
_media_exact = {'ic_action_more', 'ic_action_reverse', 'ic_action_search_shadow', 'ic_action_short_display_shadow'}
_media_tinted = []
for _p in _g2.glob(os.path.join(root, 'app/src/*/res/drawable*/*.xml')):
    _nm = os.path.basename(_p)[:-4]
    if _nm.startswith(_media_prefix) or _nm in _media_exact:
        _t = open(_p, encoding='utf-8', errors='ignore').read()
        if '<vector' in _t and 'android:tint="?attr' in _t:
            _media_tinted.append(_nm)
ck(not _media_tinted, 'F-1 播放/详情/OSD 媒体面矢量保持设计白色（无 ?attr tint）：%s' % (_media_tinted or '全部合规'))

print('\n== F-2 首页片名压壁纸 + chip 色对 ==')
for _vf in ('adapter_vod', 'adapter_vod_list', 'adapter_vod_oval'):
    _vx = rd('app/src/mobile/res/layout/%s.xml' % _vf)
    _seg = _vx[_vx.index('android:id="@+id/name"'):_vx.index('android:id="@+id/name"') + 600]
    ck('?attr/webhtvOnWallpaper' in _seg,
       'F-2/H %s 片名走 webhtvOnWallpaper（浅色主题深字、其余白色）' % _vf)
_st = rd('app/src/mobile/res/color/selector_text.xml')
ck('<item android:color="?attr/colorOnSurface" />' in _st,
   'F-2 selector_text 未选中字色与 selector_item 的 surfaceContainer 底配对（不再写死白色）')

print('\n== F-3 ChoiceDialog 弹窗主题取色 ==')
_cd = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/ChoiceDialog.java')
ck('parseColor("#' not in _cd and 'dialogThemeRes' in _cd,
   'F-3 ChoiceDialog 标题/消息/选项全部按弹窗主题取色（无写死浅色）')

print('\n== F-4 GitCloud 卡套件 attr 化 ==')
for _kf in ('app/src/main/res/drawable/selector_git_cloud_card.xml',
            'app/src/main/res/drawable/selector_git_cloud_tree_item.xml',
            'app/src/main/res/color/sync_device_text.xml'):
    _kt = rd(_kf)
    ck(not any(h in _kt for h in ('#E8F0FE', '#F8F9FA', '#0B57D0', '#D2E3FC', '#F3F5F7', '#202124')),
       'F-4 %s 已 attr 化（无写死浅色）' % _kf.split('/')[-1])
_ad = rd('app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java')
ck('Theme_WebHTV_LightDialog' not in _ad and 'dialogThemeRes' in _ad,
   'F-4 AppearanceDialog 内容行改以弹窗主题构建/取色（与面板同源）')

print('\n== F-5 弹窗 overlay 改走 dialogOverlayRes ==')
_te = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java')
ck('dialogOverlayRes' in _te and 'ThemeOverlay_WebHTV_Dialog_Frost' in _te
   and 'ThemeOverlay_WebHTV_Dialog_Glass' in _te and 'ThemeOverlay_WebHTV_Dialog_Muse' in _te
   and 'ThemeOverlay_WebHTV_Dialog_MuseDark' in _te,
   'F-5 ThemeEngine.dialogOverlayRes 已建立（四主题 overlay 路由）')
_hard = []
for _p in _g2.glob(os.path.join(root, 'app/src/*/java/**/*.java'), recursive=True):
    if _p.endswith('ui/theme/ThemeEngine.java'):
        continue
    if 'ThemeOverlay_WebHTV_LightDialog' in open(_p, encoding='utf-8', errors='ignore').read():
        _hard.append(os.path.basename(_p))
ck(not _hard, 'F-5 无弹窗再写死浅色 overlay：%s' % (_hard or '全部改走 dialogOverlayRes'))
_ba = rd('app/src/main/java/com/fongmi/android/tv/ui/dialog/BaseAlertDialog.java')
ck('dialogOverlayRes' in _ba, 'F-5 BaseAlertDialog.builder() 已带弹窗 overlay')

print('\n== G 圆角 token 层 ==')
_attrs = rd('app/src/main/res/values/attrs.xml')
ck(all(a in _attrs for a in ('webhtvRadiusCard', 'webhtvRadiusDialog', 'webhtvRadiusPopup')),
   'G 三个圆角 attr 已声明')
for _vf, _vn in (('app/src/mobile/res/values/styles.xml', 'mobile Theme.App'),
                 ('app/src/leanback/res/values/styles.xml', 'leanback Theme.App')):
    _vt = rd(_vf)
    ck(all(a in _vt for a in ('webhtvRadiusCard', 'webhtvRadiusDialog', 'webhtvRadiusPopup')),
       'G %s 已定义圆角默认值' % _vn)
for _sn in ('Theme_Global_Frost', 'Theme_Global_GlassCompact', 'Theme_Global_Muse', 'Theme_Global_MuseDark'):
    _seg = tg[tg.index('name="%s"' % _sn):]
    _seg = _seg[:_seg.index('</style>')]
    ck(all(a in _seg for a in ('webhtvRadiusCard', 'webhtvRadiusDialog', 'webhtvRadiusPopup')),
       'G %s 已定义圆角三件套' % _sn)
for _sn in ('Theme.WebHTV.LightDialog', 'Theme.WebHTV.Dialog.Frost', 'Theme.WebHTV.Dialog.Glass',
            'Theme.WebHTV.Dialog.Muse', 'Theme.WebHTV.Dialog.MuseDark'):
    _seg = main_styles[main_styles.index('name="%s"' % _sn):]
    _seg = _seg[:_seg.index('</style>')]
    ck(all(a in _seg for a in ('webhtvRadiusCard', 'webhtvRadiusDialog', 'webhtvRadiusPopup')),
       'G 弹窗主题 %s 已定义圆角三件套' % _sn)
for _df, _da in (('shape_shell_proxy_dialog.xml', 'webhtvRadiusDialog'),
                 ('selector_git_cloud_card.xml', 'webhtvRadiusCard'),
                 ('selector_git_cloud_tree_item.xml', 'webhtvRadiusCard'),
                 ('bg_popup_theme1.xml', 'webhtvRadiusPopup'), ('bg_popup_theme2.xml', 'webhtvRadiusPopup'),
                 ('bg_popup_theme3.xml', 'webhtvRadiusPopup'), ('bg_popup_theme4.xml', 'webhtvRadiusPopup'),
                 ('bg_popup_theme5.xml', 'webhtvRadiusPopup')):
    _dt = rd('app/src/main/res/drawable/' + _df)
    _radii = re.findall(r'android:radius="([^"]+)"', _dt)
    ck(bool(_radii) and all(r == '?attr/' + _da for r in _radii),
       'G %s 圆角已走 ?attr/%s（实际 %s）' % (_df, _da, _radii))
ck(os.path.exists(os.path.join(root, 'tools/tweakcn_to_theme.py')), 'G tweakcn 转换脚本存在')

print('\n== K 彩色图标保色（文件夹等本色图标不被主题 tint 压黑） ==')
for _kf in ('app/src/main/res/drawable/ic_folder.xml', 'app/src/main/res/drawable-anydpi/ic_bookmark_folder.xml'):
    _kx = rd(_kf)
    ck('?attr' not in _kx and '#F9AB00' in _kx, 'K 文件夹图标保琥珀本色：%s' % _kf)
import glob as _g2, re as _re2
def _is_color(_h):
    _h = _h.lstrip('#')
    if len(_h) == 8: _h = _h[2:]
    if len(_h) != 6: return False
    try: _r, _g, _b = int(_h[0:2], 16), int(_h[2:4], 16), int(_h[4:6], 16)
    except ValueError: return False
    return not (_r == _g == _b)
_bad = []
for _p in _g2.glob(os.path.join(root, 'app/src/**/res/drawable*/*.xml'), recursive=True):
    _x = open(_p, encoding='utf-8', errors='ignore').read()
    if '<vector' in _x and 'android:tint="?attr' in _x and any(_is_color(_c) for _c in _re2.findall(r'fillColor="([^"]+)"', _x)):
        _bad.append(os.path.relpath(_p, root))
ck(not _bad, 'K 带本色填充的矢量不得带根 ?attr tint：%s' % (_bad or '全部合规'))

print('\n== M-2 详情内容区图标随主题（媒体头图区保持白+影） ==')
for _vv in ('layout', 'layout-land', 'layout-sw600dp', 'layout-sw600dp-land'):
    _vx = rd('app/src/mobile/res/%s/activity_video.xml' % _vv)
    _vseg = _vx[_vx.index('@+id/name'):]
    ck('_shadow' not in _vseg, 'M-2 %s 详情段无压海报 _shadow 图标' % _vv)
    ck(_vseg.count('app:tint="?attr/colorOnSurface"') >= 8, 'M-2 %s 详情段图标行已加主题 tint（%d 处）' % (_vv, _vseg.count('app:tint="?attr/colorOnSurface"')))
    ck('_shadow' in _vx[:_vx.index('@+id/name')], 'M-2 %s 头图区 _shadow 图标保留（媒体面）' % _vv)
_sel = rd('app/src/mobile/res/drawable/selector_detail_short_display.xml')
ck('ic_episode_short_display' in _sel and 'ic_detail_short_display_on' in _sel,
   'M-2 shortDisplay 默认项换主题矢量、选中态黄色保留')
_esd = rd('app/src/mobile/res/drawable/ic_episode_short_display.xml')
ck('android:tint="?attr/colorOnSurface"' in _esd and 'black_80' not in _esd, 'M-2 ic_episode_short_display 去影 + 根 tint 随主题')

print('\n== M-1 详情文字投影随主题（浅色无影、深色保留） ==')
_ms = rd('app/src/main/res/values/styles.xml')
_ctx = _ms[_ms.index('name="Video.ContextText"'):]
_ctx = _ctx[:_ctx.index('</style>')]
ck('?attr/webhtvDetailTextShadow' in _ctx, 'M-1 Video.ContextText 投影色走 webhtvDetailTextShadow attr')
for _vf in ('app/src/mobile/res/values/styles.xml', 'app/src/leanback/res/values/styles.xml'):
    ck('webhtvDetailTextShadow">@color/black_90' in rd(_vf), 'M-1 %s Theme.App 投影默认 black_90（深色压墙图）' % _vf.split('/')[2])
for _sn in ('Theme_Global_Frost', 'Theme_Global_Muse'):
    _seg = tg[tg.index('name="%s"' % _sn):]
    _seg = _seg[:_seg.index('</style>')]
    ck('webhtvDetailTextShadow">@color/transparent' in _seg, 'M-1 %s 投影透明（浅色衬底无黑影）' % _sn)
_mas = rd('app/src/mobile/res/values/styles.xml')
_aab = _mas[_mas.index('name="AudioActionButton"'):]
_aab = _aab[:_aab.index('</style>')]
ck('shadowColor">@color/black_90' in _aab, 'M-1 AudioActionButton 自带媒体面投影（不随 ContextText 变化）')

print('\n== L 取消原版主题 + 选择器只留名字 ==')
_tl = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java')
ck(_tl.count('Theme_WebHTV_Dialog_Frost') >= 2 and _tl.count('ThemeOverlay_WebHTV_Dialog_Frost') >= 2,
   'L dialogThemeRes/dialogOverlayRes 兜底改指霜白（原 LightDialog 兜底取消）')
ck('id < 1 || id >= STATIC_THEMES.length) id = 1' in _tl, 'L applyTheme 对 0/越界 id 按霜白套用')
_adl = rd('app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java')
_spl = rd('app/src/leanback/java/com/fongmi/android/tv/ui/activity/SettingPersonalActivity.java')
ck('"  \u00b7  "' not in _adl and '"  \u00b7  "' not in _spl, 'L 双端主题选择器只显示名字（无描述拼接）')
ck('AppTheme.ALL.get(which).id' in _adl and 'all[which].id' in _spl,
   'L 双端选择器选中经 id 映射（不再下标即 id）')
_trt = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeRuntime.java')
ck('AppTheme.ALL.get(0)' in _trt and 'AppTheme.DEFAULT' not in _trt, 'L ThemeRuntime 初始缓存指向首套（霜白）')

print('\n== J 默认主题霜白 + 默认壁纸纯白 ==')
_sj = rd('app/src/main/java/com/fongmi/android/tv/setting/Setting.java')
ck('Prefers.getInt("app_theme", 1)' in _sj and '? id : 1;' in _sj, 'J 无已存偏好时默认主题=霜白(1)')
ck('Prefers.getInt("wall", WALL_PURE_WHITE)' in _sj and '? WALL_PURE_WHITE : wall' in _sj,
   'J 默认壁纸=纯白（getWall 缺省与 legacy 兜底一致）')
_ndw = _sj[_sj.index('nextDefaultWall()'):_sj.index('getDefaultWalls()')]
ck('return WALL_PURE_WHITE' in _ndw, 'J nextDefaultWall 兜底=纯白（§27 三处一致）')
_atj = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/AppTheme.java')
ck('"原版"' not in _atj, 'J/L 原版主题条目已取消（并入 L 段断言）')

print('\n== I 详情页文字随主题（播放器内不动） ==')
_mv = rd('app/src/mobile/res/layout/activity_video.xml')
_mt = _mv[_mv.index('android:id="@+id/name"'):]
ck('textColor="@color/white' not in _mt and _mt.count('?attr/colorOnSurface') >= 5,
   'I 手机详情段文字走主题角色（音频舞台在 name 之前，未触碰）')
_lv = rd('app/src/leanback/res/layout/activity_video.xml')
_lt = _lv[_lv.index('android:id="@+id/name"'):]
ck('textColor="@color/white' not in _lt and _lt.count('?attr/colorOnSurface') >= 10,
   'I TV 详情段文字走主题角色')
ck('?attr/webhtvDetailScrim' in _mv and '?attr/webhtvDetailScrim' in _lv, 'I 双端详情页已加主题衬底')
_tg2 = rd('app/src/main/res/values/theme_global.xml')
ck('#EBFAFCFE' in _tg2 and '#EBFFFEFB' in _tg2, 'I 霜白/Muse 衬底为各自 surface 约 92%')
ck('<item android:color="?attr/colorOnSurface" />' in rd('app/src/mobile/res/color/selector_video_text.xml')
   and '<item android:color="?attr/colorOnSurface" />' in rd('app/src/leanback/res/color/text.xml'),
   'I 集数/线路文字选择器默认态走主题角色')
ck('?attr/colorSurfaceContainer' in rd('app/src/mobile/res/color/selector_quick_search_item.xml'),
   'I 快捷卡卡底走主题面')

print('\n== H 压壁纸前景随主题（webhtvOnWallpaper） ==')
_at = rd('app/src/main/res/values/attrs.xml')
ck('webhtvOnWallpaper' in _at and 'webhtvOnWallpaperShadow' in _at, 'H attrs 已声明')
for _vp in ('app/src/mobile/res/values/styles.xml', 'app/src/leanback/res/values/styles.xml'):
    ck('<item name="webhtvOnWallpaper">@color/white</item>' in rd(_vp), 'H Theme.App 默认白色：%s' % _vp)
_tg = rd('app/src/main/res/values/theme_global.xml')
ck('<item name="webhtvOnWallpaper">@color/zk2_colorOnSurface</item>' in _tg
   and '<item name="webhtvOnWallpaper">@color/zkm_colorOnSurface</item>' in _tg,
   'H 霜白/Muse 覆盖为各自墨色')
ck('?attr/webhtvOnWallpaper' in rd('app/src/mobile/res/color/selector_nav.xml'), 'H 底部导航未选态走 attr')
ck('webhtvOnWallpaper' not in rd('app/src/mobile/res/menu/menu_vod.xml'), 'H 防崩溃：menu_vod 静态 tint 不用自定义 attr（运行时重建着色）')
_vf2 = rd('app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java')
ck('R.attr.webhtvOnWallpaper' in _vf2 and 'mBinding.title.setTextColor' in _vf2, 'H 顶栏图标 tint 与标题色运行时走 attr')
for _sp in ('app/src/main/res/values/styles.xml', 'app/src/mobile/res/values/styles.xml'):
    _tb = rd(_sp).split('ToolbarTextAppearance')[1].split('</style>')[0]
    ck('webhtv' not in _tb, 'H 防崩溃：ToolbarTextAppearance 不用自定义 attr（工具栏构造期解析不了）：%s' % _sp)
ck(rd('app/src/leanback/res/layout/activity_home.xml').count('?attr/webhtvOnWallpaper') == 2
   and '?attr/webhtvOnWallpaper' in rd('app/src/leanback/res/layout/adapter_home_button.xml'),
   'H TV 首页应用名/时钟/功能按钮走 attr')

print('\n== 内置纯白壁纸 ==')
_st = rd('app/src/main/java/com/fongmi/android/tv/setting/Setting.java')
_cw = rd('app/src/main/java/com/fongmi/android/tv/ui/custom/CustomWallView.java')
ck('WALL_PURE_WHITE = 37' in _st and '"纯白"' in _st and '0xFFFFFFFF' in _st,
   '纯白壁纸已登记（id=37 / 名字 / 兜底色）')
ck('wallpaper_design_37_pure_white' in _cw, '纯白壁纸已映射设计图资源')
ck(os.path.exists(os.path.join(root, 'app/src/mobile/res/drawable-nodpi/wallpaper_design_37_pure_white.webp'))
   and os.path.exists(os.path.join(root, 'app/src/leanback/res/drawable-nodpi/wallpaper_design_37_pure_white.webp')),
   '纯白壁纸双变体 webp 存在')

print('\n== 主题-壁纸自动搭配 ==')
_tr = rd('app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeRuntime.java')
ck('pairWallpaper' in _tr and 'WALL_PURE_WHITE' in _tr and 'WALL_MIDNIGHT_MOON' in _tr
   and 'getWallType() != 0' in _tr,
   '切主题自动搭配壁纸（浅→纯白/深→午夜月影），且仅内置壁纸模式生效')
ck('pairedWallpaper' in _tr and 'restorePairedWallpaper' in _tr,
   '搭配映射抽为共用 pairedWallpaper + restorePairedWallpaper（ThemeRuntime 单一出处）')
for _sf in ('app/src/mobile/java/com/fongmi/android/tv/ui/fragment/SettingFragment.java',
            'app/src/leanback/java/com/fongmi/android/tv/ui/activity/SettingActivity.java'):
    _ss = rd(_sf)
    _m = re.search(r'void setWallRefresh\(View view\) \{(.*?)\n    \}', _ss, re.S)
    ck(_m is not None and 'restorePairedWallpaper' in _m.group(1) and 'putWall(0)' not in _m.group(1),
       '壁纸行刷新按钮 = 恢复主题搭配壁纸（%s）' % _sf.split('/')[2])

print('\n== N 主题 attr 默认集全覆盖（values-v27 遮蔽防护） ==')
# 教训（2026-11-19 真机崩溃）：values-v27 的 Theme.App 存根只有 2 项，Android
# 样式不跨 qualifier 合并，API 27+ 上默认 Theme.App 的 webhtv* 默认值整体丢失；
# 玻璃/Muse·深未自带 scrim 等定义，详情页硬解析 ?attr/webhtvDetailScrim 直接崩。
# 断言一：双端 values 与 values-v27 的 Theme.App 中 webhtv* 默认集逐项一致。
# 断言二：全库布局/样式引用的每个 webhtv* attr 在 Theme.App 有默认值（双端）。
def _theme_app_webhtv(_p):
    _m = re.search(r'<style name="Theme\.App"[^>]*>(.*?)</style>', rd(_p), re.S)
    return dict(re.findall(r'<item name="(webhtv\w+)">([^<]+)</item>', _m.group(1))) if _m else {}
for _flavor in ('mobile', 'leanback'):
    _d = _theme_app_webhtv('app/src/%s/res/values/styles.xml' % _flavor)
    _v = _theme_app_webhtv('app/src/%s/res/values-v27/styles.xml' % _flavor)
    ck(bool(_d) and _d == _v,
       'N %s values-v27 Theme.App 的 webhtv* 默认集与默认 values 逐项一致（默认 %d 项 / v27 %d 项）'
       % (_flavor, len(_d), len(_v)))
_refs = set()
for _src in ('main', 'mobile', 'leanback'):
    for _dp, _, _fns in os.walk(os.path.join(root, 'app/src/%s/res' % _src)):
        for _fn in _fns:
            if _fn.endswith('.xml'):
                try:
                    _refs |= set(re.findall(r'\?attr/(webhtv\w+)',
                                            open(os.path.join(_dp, _fn), encoding='utf-8').read()))
                except OSError:
                    pass
for _flavor in ('mobile', 'leanback'):
    _d = _theme_app_webhtv('app/src/%s/res/values/styles.xml' % _flavor)
    ck(_refs <= set(_d),
       'N %s 全部被引用的 webhtv* attr（%d 个）在 Theme.App 有默认值，缺：%s'
       % (_flavor, len(_refs), sorted(_refs - set(_d))))

print('\n== P-63: 播放器弹层随主题 ==')
for _p63 in ("app/src/mobile/res/drawable/shape_dialog_control_glass_panel.xml",
             "app/src/mobile/res/drawable/shape_danmaku_setting_panel.xml",
             "app/src/mobile/res/drawable/shape_player_child_sheet_panel.xml"):
    _s63 = rd(_p63)
    ck('android:color="?attr/colorSurface"' in _s63 and "2F315E" not in _s63 and "303463" not in _s63,
       "P-63 面板 %s 必须用主题 colorSurface 实底，禁止写死靛蓝渐变" % _p63)
for _p63 in ("app/src/mobile/res/drawable/selector_control_sheet_button.xml",
             "app/src/mobile/res/drawable/selector_player_child_sheet_button.xml",
             "app/src/mobile/res/color/selector_control_sheet_text.xml",
             "app/src/main/res/color/selector_dialog_glass_button_tint.xml"):
    _s63 = rd(_p63)
    ck("?attr/color" in _s63 and "FFFFFF" not in _s63 and "C4BCFF" not in _s63 and "9B9FD0" not in _s63,
       "P-63 选择器 %s 必须主题 attr 驱动，禁止写死深色玻璃色" % _p63)
_s63 = rd("app/src/mobile/res/values/styles.xml")
ck('?attr/colorOnSurfaceVariant' in _s63.split('name="ControlSheetTitle"')[1].split('</style>')[0],
   "P-63 ControlSheetTitle 文字色必须走主题 colorOnSurfaceVariant")
for _p63 in ("app/src/mobile/res/layout/dialog_live.xml", "app/src/mobile/res/layout/dialog_live_epg.xml",
             "app/src/mobile/res/layout/dialog_danmaku_setting.xml", "app/src/mobile/res/layout/dialog_timer.xml",
             "app/src/mobile/res/layout/dialog_title.xml", "app/src/mobile/res/layout/dialog_track.xml",
             "app/src/mobile/res/layout/dialog_offset.xml"):
    _s63 = rd(_p63)
    ck('textColor="@color/white' not in _s63 and 'tint="@color/white' not in _s63 and 'textColorHint="@color/white' not in _s63,
       "P-63 弹层布局 %s 不得再写死白色文字/图标色（浅色主题下不可见）" % _p63)

print('\n== P-64: 播放器按钮默认隐藏 ==')
_pb64 = rd("app/src/main/java/com/fongmi/android/tv/setting/PlayerButtonSetting.java")
ck("!Prefers.getPrefers().contains(HIDDEN)" in _pb64 and "hidden.add(PREV)" in _pb64 and "hidden.add(NEXT)" in _pb64,
   "P-64 未保存过显隐配置时必须默认隐藏上集/下集（prev/next），保存过以用户值为准")

print('\n== P-65: 恢复弹窗套用子弹头主题 ==')
_rs65 = rd("app/src/mobile/res/layout/adapter_restore.xml")
ck('android:background="@drawable/selector_bullet_cell_full"' in _rs65 and "selector_git_cloud_card" not in _rs65,
   "P-65 选择备份条目必须套用与点播订阅相同的子弹头全胶囊主题（selector_bullet_cell_full），不得用 Git 云盘卡片样式")

print('\n== P-66: 宫格卡文字层锚点 ==')
_av66 = rd("app/src/mobile/res/layout/adapter_vod.xml")
ck('android:layout_alignBottom="@+id/image"' in _av66 and 'layout_above="@+id/progress"' not in _av66,
   "P-66 adapter_vod 文字层（已看/备注）必须直锚海报底部（alignBottom image），不得锚在进度条上方——缓存页进度条 GONE 时锚点塌陷、文字会被拽到顶部压住站点角标")

print('\n== P-67: 弹窗宽度 show 后重申 ==')
_bad67 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/BaseAlertDialog.java")
ck("applyWidthFactor" in _bad67 and "window.setLayout(params.width, params.height)" in _bad67,
   "P-67 BaseAlertDialog 必须有 applyWidthFactor（属性+setLayout 双写），只在 show 前写宽度会被 AlertDialog 显示流程覆盖（添加接口弹窗挤窄实证）")
ck("super.onStart(); // DialogFragment.onStart() 内部会 dialog.show()\n        if (dialog != null) applyWidthFactor(dialog.getWindow());" in _bad67,
   "P-67 BaseAlertDialog.onStart 必须在 super.onStart()（dialog.show()）之后重申宽度，与 ChoiceDialog 的 onStart 兜底同口径")

print('\n== P-68: 代码框打开从第一行显示 ==')
_ld68 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/LightDialog.java")
ck("setSelection(0)" in _ld68 and "scrollTo(0, 0)" in _ld68 and "codeView.post(" in _ld68,
   "P-68 fitCodeArea 必须在布局后把代码框光标与滚动归零，否则 setText 的文末光标+聚焦滚动会把首行顶出可视区")

print('\n== P-69: 三卡菜单统一 ChoiceDialog 款式 ==')
for _f69 in ("InterfaceManageCardFragment", "ScriptManageCardFragment", "InterfaceLocalizeCardFragment"):
    _s69 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/%s.java" % _f69)
    ck(".setItems(labels.toArray" not in _s69 and ".setItems(items," not in _s69 and "ChoiceDialog.showSingle" in _s69,
       "P-69 %s 的长按/动作菜单必须走 ChoiceDialog（选项行底板+取消钮，与外观单选同款），不得回退系统裸列表 setItems" % _f69)

print('\n== P-70: 首页胶囊与分区双线 ==')
_fv70 = rd("app/src/mobile/res/layout/fragment_vod.xml")
ck("shape_home_capsule" in _fv70 and 'android:id="@+id/logoCapsule"' in _fv70,
   "P-70 首页顶栏左胶囊（logo+标题包入 shape_home_capsule）必须在位（两条发丝线已于 P-78 按用户令拆除）")
_vf70 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java")
ck("R.drawable.shape_home_capsule" in _vf70 and "toolbarParams.height = ResUtil.dp2px(48)" in _vf70 and "menu.setElevation(ResUtil.dp2px(6))" in _vf70,
   "P-70R6 右胶囊由 compactToolbar 给 ActionMenuView 套 shape_home_capsule+48dp 居中+6dp 阴影（与左胶囊成对、中间断开）")
_hc70b = rd("app/src/mobile/res/drawable/shape_home_capsule.xml")
ck('android:color="?attr/colorOutlineVariant"' in _hc70b and 'android:radius="28dp"' in _hc70b,
   "P-70R5/R6 顶部胶囊必须带 1dp 主题描边（colorOutlineVariant 随主题：浅色蓝灰/米灰、深色深灰）且全圆角，不得写死颜色")
ck('android:id="@+id/lineTop"' in _fv70 and 'android:id="@+id/lineBottom"' in _fv70 and _fv70.count('android:background="?attr/colorOutlineVariant"') == 2,
   "P-80 两条横线回归（用户定版：去掉短杠后两线围分类带才有感觉）：lineTop/lineBottom 必须在位、同款 1dp colorOutlineVariant")
ck('android:elevation="6dp"' in _fv70 and 'app:contentInsetEnd="12dp"' in _fv70 and 'app:contentInsetStart="12dp"' in _fv70,
   "P-70R/P-79 左胶囊同为 48dp+6dp 阴影，顶栏左右边距单值 12dp（P-79 起 insetStart 直给 12、左胶囊不再叠 marginStart），与底部胶囊对齐")
_at70 = rd("app/src/mobile/res/layout/adapter_type.xml")
_ta70 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/adapter/TypeAdapter.java")
ck("@+id/bar" not in _at70 and "binding.bar" not in _ta70 and "MaterialTextView" in _at70,
   "P-74 分类条目必须是 1610 原样单按钮（短杠不得再进条目、不撑行高）")
ck('typeMark' not in _fv70 and "getSelectedPosition" not in _ta70 and "positionTypeMark" not in rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java") and not os.path.exists(os.path.join(root, 'app/src/mobile/res/drawable/shape_type_bar.xml')),
   "P-80 短杠已按用户令拆除：条带/对齐逻辑/TypeAdapter.getSelectedPosition/shape_type_bar 不得回潮；选中态只靠按钮自身胶囊底色")
ck('android:paddingBottom="0dp"' in _fv70.split('android:id="@+id/type"')[1].split('/>')[0],
   "P-77/P-78 分类列表底部内距保持 0dp（短杠条带紧贴分类行；两线已拆、此间距保留）")
_ah70 = rd("app/src/mobile/res/layout/activity_home.xml")
ck("shape_home_capsule_alpha" in _ah70 and 'android:layout_marginBottom="12dp"' in _ah70,
   "P-70/P-71 底部导航必须为一颗悬浮胶囊（shape_home_capsule_alpha 主题色半透明+左右下 12dp 留白），不得回退整条贴边")
_hc70 = rd("app/src/mobile/res/drawable/shape_home_capsule.xml")
ck("?attr/webhtvMask" in _hc70, "P-72/P-88 三颗胶囊底色统一（P-72 方案一的主题色半透明已被 P-88 蒙版定版取代：现走 webhtvMask 浅灰透50%，不要毛玻璃）")
ck('android:color="?attr/colorOutlineVariant"' in rd("app/src/mobile/res/drawable/shape_home_capsule_alpha.xml"),
   "P-72 底栏半透明胶囊须与顶部两颗同款带 1dp 主题描边（三颗成套）")

print('\n== P-71: 底栏覆盖式悬浮 + 半透明主题底 ==')
_ah71 = rd("app/src/mobile/res/layout/activity_home.xml")
ck('layout_above' not in _ah71 and "shape_home_capsule_alpha" in _ah71,
   "P-71 底栏必须覆盖式悬浮（容器不得 layout_above）且底板为半透明版 shape_home_capsule_alpha")
_ca71 = rd("app/src/mobile/res/drawable/shape_home_capsule_alpha.xml")
_at71 = rd("app/src/main/res/values/attrs.xml")
_tg71 = rd("app/src/main/res/values/theme_global.xml")
_tc71 = rd("app/src/main/res/values/theme_colors.xml")
ck('name="webhtvNavCapsule"' in _at71 and _tg71.count('name="webhtvNavCapsule"') >= 4 and "?attr/webhtvMask" in _ca71,
   "P-71/P-88 半透明底必须走主题 attr 体系（webhtvNavCapsule 管线保留在册；胶囊填充已由 P-88 改归 webhtvMask 蒙版），不得写死颜色")
ck("#D9FAFCFE" in _tc71 and "#D9161B21" in _tc71 and "#D9FFFEFB" in _tc71 and "#D930302E" in _tc71,
   "P-71 四主题半透明底 = 各自 colorSurface 的 85% alpha（D9 前缀），与实色一一对应")
_tf71 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/TypeFragment.java")
ck("ResUtil.dp2px(68)" in _tf71 and "setClipToPadding(false)" in _tf71,
   "P-71 首页宫格底部必须留 68dp 悬浮让位（P-78 底栏复核 48+12+8）且 clipToPadding=false（内容可滚入胶囊下方、末行不被遮）")
for _f71 in ("fragment_setting", "fragment_setting_player", "fragment_setting_enhance", "fragment_setting_danmaku", "fragment_setting_personal"):
    ck('android:paddingBottom="68dp"' in rd("app/src/mobile/res/layout/%s.xml" % _f71),
       "P-71/P-78 设置页 %s 的滚动区必须留 68dp 悬浮让位" % _f71)
ck('android:layout_height="48dp"' in rd("app/src/mobile/res/layout/activity_home.xml"),
   "P-78 底栏胶囊高 48dp（36dp 时导航项内距溢出、图标被裁切看不清——用户真机图证；48=图标 24+上下各 12 呼吸、仍细长，圆角 24=高之半）")

print('\n== P-75 胶囊线条图层开关 ==')
_ps75 = rd("app/src/main/java/com/fongmi/android/tv/setting/PlayerSetting.java")
ck("isHomeChrome" in _ps75 and 'getBoolean("home_chrome", true)' in _ps75,
   "P-75 胶囊线条开关 home_chrome 必须在 PlayerSetting 且默认开启")
ck('"home_chrome"' in rd("app/src/main/java/com/fongmi/android/tv/bean/Backup.java"),
   "P-75 home_chrome 必须进 Backup 白名单（与宫格设置同等待遇）")
_ap75 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java")
ck("setting_home_chrome" in _ap75 and "putHomeChrome" in _ap75 and "recreate()" in _ap75,
   "P-75 外观弹窗必须有「胶囊线条」行，切换写 pref 并重建当前页")
_fv75 = rd("app/src/mobile/res/layout/fragment_vod.xml")
ck('android:id="@+id/logoCapsule"' in _fv75,
   "P-75 顶部左胶囊必须有 id 供关层撤除（两线自 P-81 起归开关+分类数据双条件）")
_vf75 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java")
ck("applyHomeChrome" in _vf75 and "PlayerSetting.isHomeChrome() && menu.getBackground() == null" in _vf75,
   "P-75 VodFragment 关层须撤左胶囊、右胶囊套装须受开关门禁")
_ha75 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/activity/HomeActivity.java")
ck("applyHomeChrome" in _ha75 and "RelativeLayout.ABOVE" in _ha75 and "SettingPersonalFragment" in _ha75,
   "P-75 HomeActivity 关层须底栏通栏贴底+内容停靠其上，并归零五设置页悬浮让位")
ck("PlayerSetting.isHomeChrome() ? ResUtil.dp2px(68) : 0" in rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/TypeFragment.java"),
   "P-75 首页宫格悬浮让位 68dp 必须受图层开关门禁（关层归零）")


print('\n== P-78: 底栏复核/悬浮钮换型/拆两线 ==')
_fv78 = rd("app/src/mobile/res/layout/fragment_vod.xml")
_cb78 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/custom/CustomFabBehavior.java")
ck("CoordinatorLayout.Behavior<AppCompatImageButton>" in _cb78 and "FloatingActionButton" not in _cb78,
   "P-78 CustomFabBehavior 必须随悬浮钮换型为 AppCompatImageButton 泛型（滚动显隐逻辑与原 FAB 版一致）")
_vf78 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java")
ck("mBinding.filter.show()" not in _vf78 and "mBinding.link.show()" not in _vf78,
   "P-78 VodFragment 不得再调用 FAB 专属 show()")
ck("updateChromeLines" in _vf78 and "PlayerSetting.isHomeChrome() && mAdapter.getItemCount() > 0" in _vf78 and _fv78.count('android:visibility="gone"') >= 2 and 'android:id="@+id/lineTop"' in _fv78,
   "P-80/P-81 两线双条件显隐：布局默认 gone、updateChromeLines 须同时满足悬浮胶囊开关开 + 分类数据已到达（itemCount>0）才显示（无分类时两线不得先重叠出现）")
ck('android:radius="24dp"' in rd("app/src/mobile/res/drawable/shape_home_capsule_alpha.xml"),
   "P-78 底栏胶囊圆角 24dp（=48dp 高之半、全圆端头）")
ck('<string name="setting_home_chrome">悬浮胶囊</string>' in rd("app/src/main/res/values/strings.xml"),
   "P-78 图层开关改名「悬浮胶囊」（两线已拆、开关只管三颗胶囊）")
ck('android:layout_marginStart="4dp"' not in _fv78.split('android:id="@+id/logoCapsule"')[1].split('>')[0],
   "P-79 顶部两胶囊外缘对齐：左胶囊不得再用 marginStart 4dp 与 inset 叠加合成 12dp（底栏一侧的对齐要求已由 P-85 收拢居中取代）")


print('\n== P-82: 生成 JSON 去斜杠转义 ==')
_lf82 = rd("app/src/main/java/com/fongmi/android/tv/utils/localize/LocalizeFiles.java")
_le82 = rd("app/src/main/java/com/fongmi/android/tv/utils/localize/LocalizeEngine.java")
ck("unescapeSlashes" in _lf82 and "next == '/'" in _lf82,
   "P-82 LocalizeFiles 必须有 unescapeSlashes（按转义单元扫描、只还原 \\/ 为 /，其余转义原样保留）")
ck("unescapeSlashes(product.toString())" in _le82 and "unescapeSlashes(manifest.toString())" in _le82,
   "P-82 本地包 JSON 与 manifest.json 写盘必须过 unescapeSlashes（Android org.json 默认把 / 写成 \\/）")
_lc82 = rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceLocalizeCardFragment.java")
ck(_lc82.count("unescapeSlashes") >= 5 and "unescapeSlashes(out.toString())" in _lc82,
   "P-82 卡3 写回包文件与查看代码/分享站点文本必须过 unescapeSlashes")
ck("unescapeSlashes" in rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/InterfaceManageCardFragment.java") and "unescapeSlashes" in rd("app/src/main/java/com/fongmi/android/tv/ui/dialog/ScriptManageCardFragment.java"),
   "P-82 卡1 查看整份配置、卡2 查看条目代码同样必须去斜杠转义")


print('\n== P-82R: Java 源码非法 unicode 转义扫描 ==')
# javac 在分词前先做 unicode 转义预处理，连注释里的裸 \uXXXX 都会报 illegal unicode escape（P-82 注释中招、构建 45021902865 失败）。
# 规则与 javac 一致：紧邻 u 的反斜杠若其前反斜杠数为偶数则该转义生效，后 4 位必须全是十六进制。
import re as _re82
_bad82 = []
for _base82 in ("app/src/main/java", "app/src/mobile/java", "app/src/leanback/java"):
    for _dp82, _dn82, _fn82 in os.walk(os.path.join(root, _base82)):
        for _f82 in _fn82:
            if not _f82.endswith(".java"): continue
            _src82 = open(os.path.join(_dp82, _f82), encoding="utf-8", errors="replace").read()
            for _m82 in _re82.finditer(r"\\+u", _src82):
                if (_m82.end() - _m82.start() - 1) % 2 == 1:
                    _nx82 = _src82[_m82.end():_m82.end() + 4]
                    if len(_nx82) < 4 or any(_c82 not in "0123456789abcdefABCDEF" for _c82 in _nx82):
                        _bad82.append(os.path.join(_dp82, _f82))
ck(not _bad82, "P-82R Java 源码不得有非法 unicode 转义（注释里写裸的反斜杠-u 同样致命）: " + ", ".join(_bad82[:3]))


print('\n== P-84: 胶囊格内容嵌套（背景必须有内距逻辑） ==')
# 教训（用户图证）：adapter_restore 在 P-65 只换了胶囊背景、没给内距，文字贴着圆弧外沿——胶囊只是画了个背景、内容没嵌进去。
# 规则：凡用 selector_bullet_* 作背景的行布局，根容器必须声明 paddingStart（内容嵌进弧内的逻辑），一个都不许漏。
for _bp84 in ("app/src/main/res/layout/adapter_bullet_cell.xml", "app/src/main/res/layout/adapter_batch_cell.xml",
              "app/src/mobile/res/layout/adapter_config.xml", "app/src/mobile/res/layout/adapter_site.xml",
              "app/src/mobile/res/layout/adapter_restore.xml"):
    _bx84 = rd(_bp84)
    ck("selector_bullet" in _bx84 and "paddingStart" in _bx84,
       "P-84 用子弹头/胶囊背景的行必须带 paddingStart 把内容嵌进弧内: " + _bp84)
_rs84 = rd("app/src/mobile/res/layout/adapter_restore.xml")
ck('android:paddingStart="20dp"' in _rs84 and 'android:paddingEnd="14dp"' in _rs84 and 'android:ellipsize="end"' in _rs84,
   "P-84 备份行内距定版：左 20dp（让过 24dp 圆弧在文字上下沿的内收）/右 14dp（删除图标落在圆头区）/名称末尾省略")


print('\n== P-85: 底部胶囊与顶部同构（收拢+圆盘） ==')
_hx85 = rd("app/src/mobile/res/layout/activity_home.xml")
_hj85 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/activity/HomeActivity.java")
ck("BottomNavigationView" not in _hx85 and "LinearLayoutCompat" in _hx85 and 'android:layout_width="wrap_content"' in _hx85 and 'android:layout_centerHorizontal="true"' in _hx85,
   "P-85 首页底栏必须是与顶部胶囊同构的收拢行（wrap_content+居中），不得再用整屏宽 BottomNavigationView")
ck("navigation.getMenu()" not in _hj85 and "getSelectedItemId" not in _hj85 and "addNavCell" in _hj85 and "onNavCellClick" in _hj85 and "NAV_ICON_DP + 12" in _hj85,
   "P-85 HomeActivity 必须以 addNavCell/onNavCellClick 自绘格子，圆盘直径由图标边长 +12 推出；不得残留菜单式导航调用")
_dn85 = rd("app/src/mobile/res/drawable/shape_nav_disc.xml")
ck('android:shape="oval"' in _dn85 and "colorSecondaryContainer" in _dn85,
   "P-85 选中圆盘必须是正圆 + 主题既有色调 colorSecondaryContainer 作底色（随四主题调配、只垫底不盖图标)")
ck("BottomNavigationView" in rd("app/src/mobile/res/layout/activity_live.xml"),
   "P-85 直播页自有底栏不在本批范围，必须保持原 BottomNavigationView 不动")


print('\n== P-86: 选中色调全页统一 ==')
_si86 = rd("app/src/mobile/res/color/selector_item.xml")
ck("colorSecondaryContainer" in _si86 and "android:alpha" not in _si86,
   "P-86 分类/热词等选中片底色必须与底部圆盘同为足量 colorSecondaryContainer，不得再用 alpha 0.65 稀释（一页一个色调）")
ck("colorOnSecondaryContainer" in rd("app/src/mobile/res/color/selector_text.xml"),
   "P-86 选中片文字保持 colorOnSecondaryContainer（与足量底色成对）")


print('\n== P-87: 甲乙分家与写死色清理 ==')
_ck_chip = rd("app/src/mobile/res/color/selector_chip.xml")
ck("colorSecondaryContainer" in _ck_chip and "android:alpha" not in _ck_chip,
   "P-87/P-88 甲类片子选择器 selector_chip 选中保持足量 SecondaryContainer、无 alpha 稀释")
ck("@color/selector_chip" in rd("app/src/mobile/res/drawable/shape_item_round.xml"),
   "P-87 分类/搜索片（甲类）必须走 selector_chip")
ck("@color/selector_chip" in rd("app/src/mobile/res/drawable/shape_search_hot_word.xml"),
   "P-87 热词片（甲类）必须走 selector_chip")
ck("@color/selector_item" in rd("app/src/mobile/res/drawable/shape_item.xml"),
   "P-87 设置行（乙类）必须保留在 selector_item 上，不得被甲类改造污染")
_ldi87 = rd("app/src/mobile/res/drawable/shape_light_dialog_item.xml")
ck("#1F0B57D0" not in _ldi87 and "colorControlHighlight" in _ldi87,
   "P-87 shape_light_dialog_item 的水波纹不得再写死蓝色，必须走套件标准 colorControlHighlight")


print('\n== P-88: 甲类蒙版定版（浅灰 #C0C0C0 透50%） ==')
ck('name="webhtvMask"' in rd("app/src/main/res/values/attrs.xml"),
   "P-88 attrs 必须声明 webhtvMask")
ck("#80C0C0C0" in rd("app/src/main/res/values/theme_colors.xml"),
   "P-88 蒙版色必须为浅灰 #C0C0C0 透50%（#80C0C0C0，用户定案）")
_tg88 = rd("app/src/main/res/values/theme_global.xml")
ck(_tg88.count('name="webhtvMask"') == 4 and _tg88.count('webhtvMask">@color/webhtv_mask') == 4,
   "P-88 四主题必须全部把 webhtvMask 指向同一蒙版色（一种灰、四主题通用）")
ck("webhtvMask" in _ck_chip,
   "P-88 甲类片子未选底必须走 webhtvMask 蒙版")
for _cap88 in ("app/src/mobile/res/drawable/shape_home_capsule.xml",
               "app/src/mobile/res/drawable/shape_home_capsule_alpha.xml"):
    _c88 = rd(_cap88)
    ck("webhtvMask" in _c88 and "webhtvNavCapsule" not in _c88,
       "P-88 胶囊底色必须并入蒙版体系（webhtvMask），取代 P-72 的主题色半透明")


print('\n== P-89: 直播片子迁蒙版 ==')
_lc89 = rd("app/src/mobile/res/color/selector_live_classic.xml")
ck("webhtvMask" in _lc89,
   "P-89 直播未选片子必须走甲类蒙版 webhtvMask（取代原 onSurface 0.14 游离洗）")
ck("colorSecondaryContainer" in _lc89 and "android:alpha" not in _lc89,
   "P-89 直播选中片子必须与首页同规：足量 SecondaryContainer、不得带 alpha 稀释（U-2 收尾）")


print('\n== P-90: 焦点色板 overlay（焦点/蒙版二分） ==')
import re as _re90
_tf90 = rd("app/src/main/res/values/theme_focus.xml")
_FOCUS_GROUP = {"colorPrimary", "colorOnPrimary", "colorPrimaryContainer",
                "colorOnPrimaryContainer", "colorSecondaryContainer",
                "colorOnSecondaryContainer", "colorControlActivated"}
_styles90 = _re90.findall(r'<style name="(ThemeOverlay\.WebHTV\.Focus\.[A-Za-z]+)">(.*?)</style>', _tf90, _re90.S)
ck(len(_styles90) == 4, "P-90 焦点色板必须为 4 组（海蓝/琥珀/葡萄紫/玫瑰），实得 %d" % len(_styles90))
for _nm90, _body90 in _styles90:
    _items90 = set(_re90.findall(r'<item name="([A-Za-z]+)">', _body90))
    ck(_items90 == _FOCUS_GROUP,
       "P-90 色板 %s 必须恰好定义焦点组 7 个 attr（不多不少），实得 %s" % (_nm90, sorted(_items90)))
_te90 = rd("app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeEngine.java")
ck("applyStyle(FOCUS_OVERLAYS[palette], true)" in _te90 and "ThemeRuntime.skinKey()" in _te90,
   "P-90 ThemeEngine 必须在静态主题之上叠加色板 overlay，且已套用标记走 skinKey（主题+色板合成）")
_tr90 = rd("app/src/main/java/com/fongmi/android/tv/ui/theme/ThemeRuntime.java")
ck("focusPalette()" in _tr90 and "skinKey()" in _tr90,
   "P-90 ThemeRuntime 必须提供 focusPalette()/skinKey()")
_st90 = rd("app/src/main/java/com/fongmi/android/tv/setting/Setting.java")
ck("getFocusPalette" in _st90 and "id >= 0 && id < 5 ? id : 0" in _st90,
   "P-90 Setting.getFocusPalette 必须白名单校验、越界回落 0（跟随主题）")
ck('focus_palette' in rd("app/src/main/java/com/fongmi/android/tv/bean/Backup.java"),
   "P-90 focus_palette 必须进 Backup APP_PREFS 白名单")


print('\n== P-91: 焦点色入口（外观弹窗） ==')
_ad91 = rd("app/src/mobile/java/com/fongmi/android/tv/ui/dialog/AppearanceDialog.java")
ck("R.string.setting_focus_palette" in _ad91 and "Setting.getFocusPalette()" in _ad91
   and "Setting.putFocusPalette(which)" in _ad91,
   "P-91 外观弹窗必须有焦点色行：读 Setting.getFocusPalette、选后 putFocusPalette")
_ss91 = rd("app/src/main/res/values/strings.xml")
ck('name="setting_focus_palette"' in _ss91 and 'name="select_focus_palette"' in _ss91
   and _ss91.count("<item>") > 0 and "跟随主题" in _ss91,
   "P-91 strings 必须含 setting_focus_palette 与 select_focus_palette（首项=跟随主题）")


print('\n== P-92: 海报卡片家族归蒙版（B1） ==')
_tc92 = rd("app/src/main/res/values/theme_colors.xml")
ck('name="webhtv_mask_strong">#CCC0C0C0<' in _tc92,
   "P-92 蒙版浓版 webhtv_mask_strong 必须为 #CCC0C0C0（同灰盖80%，角标小字专用）")
for _bf92 in ("bg_year", "bg_site", "bg_remark"):
    _bt92 = rd("app/src/mobile/res/color/%s.xml" % _bf92)
    ck("webhtv_mask_strong" in _bt92 and "?attr" not in _bt92,
       "P-92 角标底 %s 必须走蒙版浓版、不得再挂主题语义色" % _bf92)
for _tf92 in ("text_year", "text_site", "text_remark"):
    _tt92 = rd("app/src/mobile/res/color/%s.xml" % _tf92)
    ck("@color/black_90" in _tt92 and "?attr" not in _tt92,
       "P-92 角标字 %s 必须固定深字 black_90（浅蒙版底禁用主题 on 色，深色主题下会同化）" % _tf92)
ck("?attr/webhtvMask" in rd("app/src/mobile/res/drawable/shape_vod_name.xml"),
   "P-92 片名条底必须走 webhtvMask（取代 black_20 黑洗）")
ck("webhtv_mask_strong" not in rd("app/src/leanback/res/color/bg_site.xml"),
   "P-92 leanback 角标不在本批范围（TV 单独定），不得被波及")


print('\n== P-93: 直播玻璃样式选中归焦点色（白色/黑洗不作焦点） ==')
_sl93 = rd("app/src/mobile/res/drawable/shape_live.xml")
ck('android:state_selected="true"' in _sl93 and "colorSecondaryContainer" in _sl93,
   "P-93 玻璃片子选中必须走主题焦点色 SecondaryContainer")
ck("#5C000000" not in _sl93 and "#5C000000" not in rd("app/src/mobile/res/color/selector_live.xml"),
   "P-93 原选中黑洗 #5C000000 必须清零（黑洗是蒙版层、不是焦点）")
ck("colorSecondaryContainer" in rd("app/src/mobile/res/color/selector_live.xml"),
   "P-93 selector_live 选中必须同步走焦点色")
_lt93 = rd("app/src/mobile/res/color/selector_live_text.xml")
ck("colorOnSecondaryContainer" in _lt93,
   "P-93 玻璃选中字必须配 colorOnSecondaryContainer（与焦点底成对）")
ck("#47000000" in rd("app/src/mobile/res/color/selector_live.xml"),
   "P-93 玻璃未选黑洗 #47000000 保留（玻璃蒙版本色不动）")

print('\n== 签名链未被改动 ==')
wf = rd('.github/workflows/android-release.yml')
if wf:
    ck('--v1-signing-enabled false' in wf and '--v3-signing-enabled false' in wf, '仍为只签 V2')
    ck('theme_static_check.py' in wf, '发布工作流已接入静态主题门禁（构建前执行）')

print('\nRESULT:', 'PASS' if not fails else 'FAIL %d' % len(fails))
sys.exit(1 if fails else 0)
