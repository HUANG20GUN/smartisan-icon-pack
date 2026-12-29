# 细红线 iOS 版（SwiftUI，未签名 IPA 由 GitHub Actions 出）

和安卓版同一套素材、同一套视觉规格（一卒听库式的克制轻拟物），换成了 iOS 的原生实现。

## 目录

```
ios/
├── project.yml                 # XcodeGen 工程描述（换 Bundle ID 只改这一处）
├── tools/gen_icon_index.py     # 从安卓工程生成 icons.txt（图标检索索引）
├── RiXian/
│   ├── App/App.swift           # @main + 四项底栏（32pt 圆、选中橙渐变）
│   ├── App/Theme.swift         # 颜色/尺寸令牌
│   ├── Core/Components.swift   # 顶栏、胶囊、三态文案、按钮、分组卡、轻提示
│   ├── Core/Media.swift        # bundle 素材读取、在线图内存+磁盘缓存、存相册
│   ├── Core/ImageViews.swift   # 本地/远程图（占位→淡入）
│   ├── Features/Home/          # 今日足迹大卡 + 三张小卡
│   ├── Features/Wallpapers/    # 本地/在线壁纸、预览保存、足迹算法、接口
│   ├── Features/Sounds/        # 铃声列表、试听、导出分享
│   ├── Features/Icons/         # 图标库搜索/网格/详情保存
│   ├── Features/Mine/          # 我的（素材/设置/存储/关于）
│   ├── Assets/{Icons,Wallpapers,Sounds}/   # 文件夹引用，原样进 bundle
│   ├── Assets.xcassets/        # App 图标
│   └── Resources/              # icons.txt / wallpapers_index.txt / groups.txt / sounds.txt
└── .github/workflows/ios-unsigned-ipa.yml  # 在仓库根，见下
```

## 本地生成工程（有 macOS 的机器）

```bash
brew install xcodegen
cd ios && xcodegen generate && open RiXian.xcodeproj
```

## 出未签名 IPA

推 `ios/**` 到 master（或手动 workflow_dispatch）后，Actions 跑 `macos-latest`：

1. `xcodegen generate` 生成 `RiXian.xcodeproj`
2. `xcodebuild archive`，带 `CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO` 关签名
3. 把 `RiXian.xcarchive/Products/Applications/RiXian.app` 放进 `Payload/`，`zip` 成 `RiXian-1.0.0-unsigned.ipa`
4. 上传 artifact：`RiXian-1.0.0-unsigned-ipa`

自己签名（示例，需自备证书与描述文件）：

```bash
# 用你惯用的工具（Sideloadly / AltStore / iOS App Signer / ldid + codesign）签 RiXian-1.0.0-unsigned.ipa
# 想改 Bundle ID 就把下面这行改掉，再重新跑一次 Actions：
#   ios/project.yml → PRODUCT_BUNDLE_IDENTIFIER: com.smartisan.icont.ios
```

## 素材规模（实测，2026-12-29）

| 项 | 数量 | 体积 |
| --- | --- | --- |
| 图标 | 2171 枚 192×192 WebP | 17,029,054 B |
| 壁纸 | 120 张 WebP | 约 13 MB |
| 铃声 | 43 首 mp3 | 7.2 MB |
| 合计 | — | 约 37.5 MB |

## 功能边界（iOS 的限制，不是没做）

- 不能程序设壁纸 / 铃声：壁纸存相册后到「设置 › 墙纸」选用，铃声导出 mp3 后用库乐队导入。
- 不能一键换图标：图标保存到相册后，用「快捷指令 › 打开 App › 添加到主屏幕」手动换。
- 字体固定系统字体（安卓版的字体切换在 iOS 上没有对应机制，砍掉）。
