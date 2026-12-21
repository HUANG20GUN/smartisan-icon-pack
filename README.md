# 锤子图标包 · 壁纸 · 铃声

锤子科技（Smartisan OS）风格的 Android 图标包，同时内置壁纸库与原厂铃声库。
界面配色与拟物细节致敬罗永浩细红线公司的「且听」听库与 Smartisan OS。
仓库名：锤子图标包 + 壁纸 + 铃声（GitHub 只允许 ASCII，仓库地址用 `smartisan-icon-pack`）
应用内显示名：**细红线**（桌面图标、首页标题、关于页都是「细红线」）
包名 `com.smartisan.icont`（沿用旧包名，可直接覆盖升级），minSdk 24 / Android 7.0+，targetSdk 33。

## 内容

- **图标**：2171 枚，`appfilter.xml` 组件映射 4199 条，覆盖 2397 个应用包名
- **图标页**：内置图标库可搜索预览（应用名 / 包名双向匹配），点开看大图与包名
- **壁纸**：内置 120 张（足迹系列 + 苹果原厂风格 + 4K 风景），另接在线图源 9 个分类
- **铃声**：43 首 Smartisan OS 原厂音效（来电 / 通知 / 闹钟），支持自定义导入
- **字体**：内置 HarmonyOS Sans SC、阿里巴巴普惠体 3.0 两款，可在「我的 → 界面字体」切换

## 下载安装包

不用编译，直接到 [Releases](https://github.com/HUANG20GUN/smartisan-icon-pack/releases) 下载最新 APK，
允许安装未知来源后覆盖安装即可（同签名，数据不丢）。

## 版本

- **v2.9.1**（52）：新增图标页（第五个底栏项）；底栏选中圆加高光与描边；铃声页导入按钮改白底灰图标；关于页增加「设计说明」；在线壁纸标题改为「中文图源 · 作者」
- **v2.9.0**（51）：已撤回（误改了应用内名称），请用 2.9.1
- **v2.8.8**（50）：在线壁纸标题修正尝试，预览页补中文出处 / 摄影者 / 尺寸 / 日期
- **v2.8.6**（48）：图标页首次落地

## 构建（无 Gradle / Android Studio）

本机环境：JDK 11、Android SDK 33、build-tools 34/35。

```bash
./build.sh
```

脚本依次完成：`aapt2 compile → aapt2 link → javac → d8 → zipalign → apksigner`，
产物为工程根目录下的 `锤子图标包_vX.Y.Z.apk`。签名密钥保留在本地 `keystore/`，**未入库**。

## 目录

```
app/src/main/
├── java/com/smartisan/icont/   # 界面、动效、预览、图标/壁纸/铃声/我的页
├── res/                        # 布局、颜色、矢量图标、动画
└── assets/
    ├── wallpapers/             # 内置壁纸 + 索引 index.txt
    ├── sounds/                 # 内置铃声 + 清单 sounds.txt
    ├── fonts/                  # 子集后的两款字体
    └── iconmap.txt / aliases.txt / generic.txt
tools/                          # 字体子集脚本
build.sh                        # 命令行构建 + 签名脚本
```

## 版权与免责声明

- 图标、壁纸、铃声等素材版权归原权利人（锤子科技、苹果及各图源作者）所有，本仓库仅用于个人学习与界面研究，**不得商用或二次分发**。
- 两款字体分别遵循 HarmonyOS Sans SC 与阿里巴巴普惠体 3.0 各自的开源许可。
- 构建脚本与界面代码可自由学习、参考；引用时请保留本声明。
