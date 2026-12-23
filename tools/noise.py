#!/usr/bin/env python3
# 生成页面底用的噪点平铺图：128×128，随机像素，透明度 1.5~2%。
# 目的：冷灰底加一层几乎看不见的颗粒，去掉「纯色塑料感」，平铺时不能看出接缝。
# 用法：python3 tools/noise.py   → 覆盖写入 app/src/main/res/drawable-nodpi/noise.png
import os
import random

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app/src/main/res/drawable-nodpi/noise.png")
SIZE = 128
# 1.5~2% 的透明度：目标「去塑料感但看不见颗粒」，255 * 0.015 ≈ 4，255 * 0.02 ≈ 5
ALPHA_MIN, ALPHA_MAX = 4, 5


def main():
    random.seed(20261223)  # 固定种子，重复生成结果一致，不会每次构建都变
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    px = img.load()
    for y in range(SIZE):
        for x in range(SIZE):
            # 深浅两种颗粒各占一半，避免整张图偏暗或偏亮
            tone = 0 if random.random() < 0.5 else 255
            px[x, y] = (tone, tone, tone, random.randint(ALPHA_MIN, ALPHA_MAX))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    img.save(OUT, "PNG", optimize=True)
    print("写入 %s（%d 字节）" % (OUT, os.path.getsize(OUT)))


if __name__ == "__main__":
    main()
