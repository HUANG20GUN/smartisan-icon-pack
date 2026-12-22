#!/usr/bin/env python3
# 静态检查：Java 里 findViewById 的强转类型，是否和布局里那个 id 的真实控件类型一致。
# 起因：v2.11.1 把空状态从 TextView 改成 LinearLayout 容器，字段改了、强转漏了，
#      javac 不报（TextView 转 View 合法），真机点图标页直接 ClassCastException。
# 这个脚本在编译前跑，把这类错误挡在打包之外。找不到布局里的 id（代码动态创建）就跳过。
import glob
import io
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def layout_types():
    table = {}
    for path in glob.glob(os.path.join(ROOT, "app/src/main/res/layout/*.xml")):
        cur = None
        for line in io.open(path, encoding="utf-8"):
            tag = re.search(r"<([A-Za-z][\w.]*)", line)
            if tag:
                cur = tag.group(1)
            rid = re.search(r'android:id="@\+id/(\w+)"', line)
            if rid and cur:
                table[rid.group(1)] = cur
    return table


def main():
    types = layout_types()
    bad = []
    files = glob.glob(os.path.join(ROOT, "app/src/main/java/com/smartisan/icont/*.java"))
    for path in files:
        src = io.open(path, encoding="utf-8").read()
        for m in re.finditer(r"\((\w+)\)\s*findViewById\(R\.id\.(\w+)\)", src):
            cast, rid = m.group(1), m.group(2)
            real = types.get(rid)
            if real is None:
                continue
            if cast != real.split(".")[-1]:
                line = src[:m.start()].count("\n") + 1
                bad.append("%s:%d  R.id.%s 强转 %s，布局里是 %s"
                           % (os.path.basename(path), line, rid, cast, real))
    if bad:
        print("控件类型对不上（真机会 ClassCastException）：")
        for b in bad:
            print("  " + b)
        return 1
    print("控件类型检查通过：%d 个 id" % len(types))
    return 0


if __name__ == "__main__":
    sys.exit(main())
