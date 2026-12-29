# -*- coding: utf-8 -*-
"""把安卓的三份映射合成 iOS 用的 icons.txt（制表符分隔四列）：
   file  图标文件名(不含 .webp)  display 完整名  label 格子短名  search 小写检索串
规则与安卓 IconActivity 一致：aliases 应用名 > generic 中文名 > 第一个包名 > 资源名；
短名 pretty()：icon_ 前缀去掉、下划线换空格；有包名取最后一段有意义的；
两三个字符的脏包名退回资源名。顺序按完整名不分大小写排序。
用法：python3 ios/tools/gen_icon_index.py <仓库根>
"""
import os, sys, collections

GENERIC = {"app","apps","android","mobile","phone","client","main","release","pro","free",
           "com","cn","net","org","air","io","cc","apk","lite","plus","hd"}

def pretty(raw):
    s = raw.strip()
    if s.startswith("icon_"):
        return s[5:].replace("_", " ")
    if "." not in s:
        return s
    p = s.split(".")
    i = len(p) - 1
    while i > 0 and (len(p[i]) == 0 or p[i].lower() in GENERIC):
        i -= 1
    return p[i]

root = sys.argv[1] if len(sys.argv) > 1 else "."
a = os.path.join(root, "app/src/main/assets")
alias, generic, firstpkg = {}, {}, {}
names, pkgs = collections.defaultdict(set), collections.defaultdict(set)

def rows(name):
    with open(os.path.join(a, name), encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if not line:
                continue
            yield line.split("\t")

for f in rows("aliases.txt"):
    if len(f) < 2: continue
    name, draw = f[0].strip(), f[1].strip()
    if not draw or not name: continue
    alias.setdefault(draw, name); names[draw].add(name)

for f in rows("generic.txt"):
    if len(f) < 3: continue
    draw, name = f[0].strip(), f[2].strip()
    if not draw or not name: continue
    generic.setdefault(draw, name); names[draw].add(name)

for f in rows("iconmap.txt"):
    if len(f) < 2: continue
    pkg, draw = f[0].strip(), f[1].strip()
    if not pkg or not draw: continue
    firstpkg.setdefault(draw, pkg); pkgs[draw].add(pkg)

icon_dir = os.path.join(root, "ios/RiXian/Resources/Icons")
files = sorted(x[:-5] for x in os.listdir(icon_dir) if x.endswith(".webp"))

out = []
for draw in files:
    pkg = firstpkg.get(draw)
    name = alias.get(draw) or generic.get(draw) or pkg or draw
    label = pretty(name)
    if pkg and "." not in pkg and len(pkg) <= 2:
        label = pretty(draw)
    parts = [draw] + sorted(names[draw]) + sorted(pkgs[draw])
    search = " ".join(parts).lower()
    out.append((name, draw, name, label, search))

out.sort(key=lambda r: r[0].lower())
dst = os.path.join(root, "ios/RiXian/Resources/icons.txt")
with open(dst, "w", encoding="utf-8") as f:
    for _, draw, name, label, search in out:
        f.write("\t".join([draw, name, label, search]) + "\n")
print("icons.txt 行数", len(out), "大小", os.path.getsize(dst))
