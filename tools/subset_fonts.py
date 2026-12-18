#!/usr/bin/env python3
"""把两款界面字体截取到「本应用用到的字符」，输出到 app/src/main/assets/fonts。
改了界面文字、壁纸或铃声清单之后要重新运行一次：python3 tools/subset_fonts.py
源字体放在 设计定稿/fonts/ 下的目录里（不入库）。"""
import glob, io, os, string, sys
from fontTools import subset
from fontTools.ttLib import TTFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'font_src')          # HarmonyOS_Sans_SC/、AlibabaPuHuiTi/
APP = os.path.join(ROOT, 'app', 'src', 'main')
OUT = os.path.join(APP, 'assets', 'fonts')

chars = set(string.printable)
for a, b in ((0xA0, 0x2FF), (0x370, 0x3FF), (0x2000, 0x206F), (0x3000, 0x303F), (0xFF00, 0xFFEF)):
    chars.update(chr(c) for c in range(a, b + 1))
for p in glob.glob(APP + '/res/values/*.xml') + glob.glob(APP + '/assets/*.txt') + glob.glob(APP + '/assets/*.md') + glob.glob(APP + '/java/com/smartisan/icont/*.java'):
    chars.update(io.open(p, encoding='utf-8').read())

JOBS = [('HarmonyOS_Sans_SC/HarmonyOS_Sans_SC_%s.ttf', ('Regular', 'Medium'), 'harmony'),
        ('AlibabaPuHuiTi/AlibabaPuHuiTi-3-%s.ttf', ('55-Regular', '65-Medium'), 'puhui')]
for base, weights, kind in JOBS:
    for w in weights:
        dst = os.path.join(OUT, '%s_%s.ttf' % (kind, 'regular' if 'Regular' in w else 'medium'))
        subset.main([os.path.join(SRC, base % w), '--text=' + ''.join(sorted(chars)), '--output-file=' + dst,
                     '--layout-features=kern,liga,clig,calt,locl,tnum,vert,vrt2', '--no-hinting',
                     '--desubroutinize', '--drop-tables+=DSIG', '--name-IDs=1,2,4,6', '--canonical-order'])
        cm = TTFont(dst).getBestCmap()
        miss = sorted(c for c in chars if 0x3400 <= ord(c) <= 0x9FFF and ord(c) not in cm)
        print(os.path.basename(dst), os.path.getsize(dst) // 1024, 'KB，缺字', len(miss), ''.join(miss[:20]))
