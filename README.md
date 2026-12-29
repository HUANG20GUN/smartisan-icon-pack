# 细红线 iOS 版 · 交付包说明

这个包里是 iOS 版「细红线」的完整 Swift 工程 + 一条 GitHub Actions 工作流。云端没有 macOS/Xcode，所以**没有在这里编译过**，也**没有 IPA 产物**——IPA 要等你在 GitHub 上第一次跑工作流才会出来。

## 一、怎么上传

解压后一共三样东西，按下面放（**目录结构必须保持**，工程里是用相对路径引用安卓那边现有素材的）：

| 包内路径 | 上传到仓库的位置 |
| --- | --- |
| `ios/` | 仓库根目录下的 `ios/`（和 `app/`、`build.gradle` 同级） |
| `workflow/ios.yml` | `.github/workflows/ios.yml` |
| `README.md` | 随便放，仅作说明，不用上传也行 |

关键点是 `ios/` 必须和 `app/` 平级，因为工程这样引用素材（都是文件夹引用，整目录进 bundle，没有复制第二份）：

| 引用路径 | bundle 里的名字 | 内容 |
| --- | --- | --- |
| `../app/src/main/res/drawable-xxhdpi` | `drawable-xxhdpi/` | 2171 枚图标 + 32 个安卓专用 png/webp（顺带打包，共 255,993 B） |
| `../app/src/main/assets/wallpapers` | `wallpapers/` | 120 张壁纸 webp + index.txt / groups.txt |
| `../app/src/main/assets/sounds` | `sounds/` | 43 首铃声 mp3 |

## 二、文件清单

```
ios/
├── project.yml                     # XcodeGen 工程描述（Bundle ID 只在这里写一处）
├── README.md                       # 工程内说明
├── tools/gen_icon_index.py         # 从安卓工程生成 icons.txt 的脚本（可复跑）
└── RiXian/
    ├── Info.plist                  # 仅竖屏、浅色、相册写入用途文案（中文）
    ├── App/App.swift               # @main + 四项底栏（32pt 圆、选中橙渐变 #EE9F52→#CF6D46）
    ├── App/Theme.swift             # 颜色/尺寸令牌（页底 #E0E4E7、栏 #F2F3F8、卡 #FCFDFF、橙 #EA7D45）
    ├── Core/Components.swift       # 顶栏 52pt / 胶囊 32pt / 三态 14pt #8A8F99 / 主按钮 44pt / 分组卡 / 轻提示
    ├── Core/Media.swift            # 素材读取、在线图内存+磁盘缓存、存相册（jpg/png 重编码）
    ├── Core/ImageViews.swift       # 本地/远程图：占位底 → 解码后淡入
    ├── Features/Home/HomeView.swift
    ├── Features/Wallpapers/WallpaperModels.swift   # 壁纸模型 + 今日足迹算法（安卓 TodayFootprint 同逻辑）
    ├── Features/Wallpapers/OnlineAPI.swift         # 锤子官方壁纸接口
    ├── Features/Wallpapers/WallpaperStore.swift
    ├── Features/Wallpapers/WallpaperView.swift
    ├── Features/Wallpapers/WallpaperPreviewView.swift
    ├── Features/Sounds/SoundView.swift             # 列表 / 试听 / 导出分享
    ├── Features/Icons/IconLibraryView.swift        # 搜索 / 网格 / 详情保存
    ├── Features/Mine/MineView.swift                # 素材 / 设置 / 存储 / 关于
    ├── Features/Mine/TextPageView.swift            # 设计说明 / 图标包怎么用 / 素材来源
    ├── Assets.xcassets/AppIcon.appiconset/         # 1024×1024 PNG（无透明）
    └── Resources/{icons.txt, sounds.txt, wallpapers_index.txt, wallpapers_groups.txt}
workflow/ios.yml                    # → .github/workflows/ios.yml
```

工程本身零第三方依赖（图片加载和缓存是自己写的），只有构建时用 XcodeGen 生成 `.xcodeproj`。

## 三、素材实测数字（2026-12-29 量的）

| 项 | 数量 | 体积 |
| --- | --- | --- |
| 图标 | 2171 枚，全部 192×192 WebP | 17,029,054 B（16.24 MiB） |
| 壁纸 | 120 张 WebP（1080×1948 66 张、900×1625 34 张、900×1624 11 张、900×1626 8 张、593×1070 1 张） | 约 13 MB |
| 铃声 | 43 首 mp3 | 7.2 MB |
| 三项合计 | — | 约 37.5 MB |

App 二进制加素材预计仍在 60 MB 以内，**但这是估算，实际 IPA 大小要等构建成功才有数**。

## 四、第一次跑工作流的注意事项

1. 推 `ios/**` 或 `.github/workflows/ios.yml` 到 master 会自动跑；也可以手动 `Run workflow`。
2. 工作流做的事：`xcodegen generate` → 断言共享 scheme 存在 → `xcodebuild -sdk iphoneos -configuration Release -derivedDataPath build`（`CODE_SIGNING_ALLOWED=NO`）→ `build/Build/Products/Release-iphoneos/RiXian.app` 塞进 `Payload/` → `zip` 成 `细红线.ipa` → 上传 artifact。
3. 产物在 Actions 页面的 artifact 里下载，未签名，用你自己的证书签（Sideloadly / AltStore / iOS App Signer 都行）。
4. 要改 Bundle ID（现在 `com.smartisan.icont.ios`）：只改 `ios/project.yml` 里那一行，重推即可。

## 五、iOS 上做不到的事（不是没做）

- 不能程序设壁纸：壁纸「保存到相册」，再自己到「设置 › 墙纸」选。
- 不能程序设铃声：铃声「导出」mp3 到「文件」，再用库乐队导入做铃声。
- 不能一键换图标：图标保存到相册后，用「快捷指令 › 打开 App › 添加到主屏幕」手动换。
- 字体切换砍掉（iOS 固定系统字体）；缓存清理保留（清在线壁纸磁盘缓存）。
