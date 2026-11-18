# -*- coding: utf-8 -*-
"""断言：所有 ic_*.xml 的 <vector> 根 tint 均为 ?attr/colorOnSurface 或明确豁免。"""
import os, re, sys
ATTR = '?attr/colorOnSurface'
bad, total = [], 0
for root, _, files in os.walk(sys.argv[1] if len(sys.argv) > 1 else 'app/src'):
    if 'drawable' not in root: continue
    for f in files:
        if not (f.startswith('ic_') and f.endswith('.xml')): continue
        total += 1
        s = open(os.path.join(root, f), encoding='utf-8', errors='ignore').read()
        if '<vector' not in s: continue
        m = re.search(r'android:tint="([^"]+)"', s)
        if m and m.group(1) != ATTR: bad.append((f, 'tint=' + m.group(1)))
        if not m and re.search(r'android:fillColor="(@android:color/white|@color/white|#FFF)', s, re.I):
            bad.append((f, 'hardcoded white path without tint'))
print('icons=%d bad=%d' % (total, len(bad)))
for f, why in bad[:30]: print(' ', f, why)
sys.exit(1 if bad else 0)
