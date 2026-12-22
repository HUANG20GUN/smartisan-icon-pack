#!/usr/bin/env python3
"""阶段一瘦身：壁纸 JPG→WebP、图标 PNG→WebP。

只会处理还剩 .jpg/.png 的文件，已经是 .webp 的直接跳过——
所以想把图标换一档质量重跑（--icon-quality），必须先把原 PNG 从 git 快照取回来，
否则所有图标都被跳过、什么都不会发生：
    git archive b63f0a0 app/src/main/res/drawable-xxhdpi | tar -x -C /tmp/pngsrc
再把 /tmp/pngsrc 里的 PNG 拷回 res/drawable-xxhdpi 覆盖（webp 同名会被 PNG 顶掉），然后重跑本脚本。
原图在转换时直接删除，需要时同样从 b63f0a0 取回。

用法：
    python3 tools/slim.py                        # 壁纸 q75、图标 q95
    python3 tools/slim.py --dry                  # 只统计不落盘
"""
import argparse
import io
import os
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WALL = os.path.join(ROOT, 'app/src/main/assets/wallpapers')
ICON = os.path.join(ROOT, 'app/src/main/res/drawable-xxhdpi')
LISTS = [os.path.join(WALL, 'index.txt'), os.path.join(WALL, 'groups.txt')]


def human(n):
    return '%.2fMB' % (n / 1048576.0) if n >= 1048576 else '%dKB' % (n / 1024)


def convert_wallpapers(quality, dry):
    """JPG→WebP，尺寸不变；同时把 index.txt / groups.txt 第一列的扩展名改掉。"""
    files = sorted(f for f in os.listdir(WALL) if f.lower().endswith('.jpg'))
    before = after = 0
    for f in files:
        src = os.path.join(WALL, f)
        dst = os.path.join(WALL, f[:-4] + '.webp')
        before += os.path.getsize(src)
        if dry:
            after += int(os.path.getsize(src) * 0.53)   # 干跑用经验值
            continue
        im = Image.open(src).convert('RGB')
        im.save(dst, 'WEBP', quality=quality, method=6)
        after += os.path.getsize(dst)
        os.remove(src)
    if not dry and files:
        for lst in LISTS:
            if not os.path.exists(lst):
                continue
            text = io.open(lst, encoding='utf-8').read()
            text = text.replace('.jpg\t', '.webp\t')
            io.open(lst, 'w', encoding='utf-8').write(text)
    return len(files), before, after


def convert_icons(quality, dry):
    """drawable-xxhdpi 里所有 icon 开头的 PNG→WebP，保留透明通道。
    不动的：adaptive_*（自适应启动图三层）、ic_*（界面小图）、
    qr_*（二维码，有损会扫不出来）、色块、ommiao。"""
    files = sorted(f for f in os.listdir(ICON)
                   if f.lower().startswith('icon') and f.lower().endswith('.png'))
    before = after = 0
    for f in files:
        src = os.path.join(ICON, f)
        dst = os.path.join(ICON, f[:-4] + '.webp')
        before += os.path.getsize(src)
        if dry:
            after += int(os.path.getsize(src) * 0.334)
            continue
        im = Image.open(src)
        has_alpha = im.mode in ('RGBA', 'LA') or (im.mode == 'P' and 'transparency' in im.info)
        if not has_alpha:
            im = im.convert('RGB')
        im.save(dst, 'WEBP', quality=quality, method=6)
        after += os.path.getsize(dst)
        os.remove(src)
    return len(files), before, after


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--wallpaper-quality', type=int, default=75)
    ap.add_argument('--icon-quality', type=int, default=95)
    ap.add_argument('--dry', action='store_true')
    a = ap.parse_args()

    print('壁纸 --------')
    n, b, f = convert_wallpapers(a.wallpaper_quality, a.dry)
    print('  %d 张 q%d：%s → %s（%.1f%%）' % (n, a.wallpaper_quality, human(b), human(f),
                                              f * 100.0 / b if b else 0))
    print('图标 --------')
    n2, b2, f2 = convert_icons(a.icon_quality, a.dry)
    print('  %d 个 q%d：%s → %s（%.1f%%）' % (n2, a.icon_quality, human(b2), human(f2),
                                              f2 * 100.0 / b2 if b2 else 0))
    print('合计省下 %s' % human((b + b2) - (f + f2)))


if __name__ == '__main__':
    sys.exit(main())
