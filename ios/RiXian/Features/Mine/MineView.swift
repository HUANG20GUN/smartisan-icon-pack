import SwiftUI

enum MineRoute: Hashable {
    case icons
    case design
    case guide
    case source
}

final class StorageInfo: ObservableObject {
    @Published var cacheBytes: Int64 = 0
    @Published var bundleBytes: Int64 = 0

    init() {
        refresh()
    }

    func refresh() {
        cacheBytes = RemoteImageCache.shared.diskSize()
        if bundleBytes == 0 {
            bundleBytes = StorageInfo.bundleAssetBytes()
        }
    }

    func clearCache() {
        RemoteImageCache.shared.clearDisk()
        cacheBytes = 0
    }

    static func bundleAssetBytes() -> Int64 {
        var total: Int64 = 0
        for dir in ["drawable-xxhdpi", "wallpapers", "sounds"] {
            guard let list = Bundle.main.urls(forResourcesWithExtension: nil, subdirectory: dir) else { continue }
            for url in list {
                let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
                total += Int64(size)
            }
        }
        return total
    }

    static func text(_ bytes: Int64) -> String {
        if bytes <= 0 { return "0 MB" }
        return ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
    }
}

struct MineView: View {
    let select: (Tab) -> Void

    @State private var path: [MineRoute] = []
    @StateObject private var storage = StorageInfo()
    @EnvironmentObject private var toast: ToastCenter

    private var version: String {
        (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0.0"
    }

    var body: some View {
        NavigationStack(path: $path) {
            VStack(spacing: 0) {
                TopBar(title: "我的")

                ScrollView(showsIndicators: false) {
                    VStack(spacing: 14) {
                        SectionBox("素材") {
                            Button { path.append(.icons) } label: {
                                RowContent(title: "图标库", value: "\(IconLibrary.shared.items.count) 枚")
                            }
                            .buttonStyle(.plain)

                            RowDivider()

                            Button { select(.wallpaper) } label: {
                                RowContent(title: "壁纸库", value: "\(WallpaperLibrary.shared.locals.count) 张")
                            }
                            .buttonStyle(.plain)

                            RowDivider()

                            Button { select(.sound) } label: {
                                RowContent(title: "铃声库", value: "\(SoundLibrary.shared.items.count) 首")
                            }
                            .buttonStyle(.plain)
                        }

                        SectionBox("设置") {
                            RowContent(title: "界面风格", value: "浅色 · 固定", showsChevron: false)
                            RowDivider()
                            RowContent(title: "系统要求", value: "iOS 16 及以上", showsChevron: false)
                            RowDivider()
                            RowContent(title: "版本", value: version, showsChevron: false)
                        }

                        SectionBox("存储") {
                            RowContent(title: "内置素材", value: StorageInfo.text(storage.bundleBytes), showsChevron: false)
                            RowDivider()
                            RowContent(title: "在线壁纸缓存", value: StorageInfo.text(storage.cacheBytes), showsChevron: false)
                            RowDivider()
                            Button {
                                storage.clearCache()
                                toast.show("缓存已清理")
                            } label: {
                                RowContent(title: "清理缓存", value: nil, showsChevron: false)
                            }
                            .buttonStyle(.plain)
                        }

                        SectionBox("关于") {
                            Button { path.append(.design) } label: {
                                RowContent(title: "设计说明")
                            }
                            .buttonStyle(.plain)

                            RowDivider()

                            Button { path.append(.guide) } label: {
                                RowContent(title: "图标包怎么用")
                            }
                            .buttonStyle(.plain)

                            RowDivider()

                            Button { path.append(.source) } label: {
                                RowContent(title: "素材来源")
                            }
                            .buttonStyle(.plain)
                        }

                        Text(Texts.aboutFooter)
                            .font(.system(size: 12))
                            .foregroundColor(Theme.ink3)
                            .multilineTextAlignment(.center)
                            .frame(maxWidth: .infinity)
                            .padding(.top, 6)
                    }
                    .padding(.horizontal, 14)
                    .padding(.top, 14)
                    .padding(.bottom, 24)
                }
            }
            .background(Theme.paper)
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: MineRoute.self) { route in
                Group {
                    switch route {
                    case .icons:
                        IconLibraryView(showsBack: true)
                    case .design:
                        TextPageView(title: "设计说明", body_: Texts.design)
                    case .guide:
                        TextPageView(title: "图标包怎么用", body_: Texts.guide)
                    case .source:
                        TextPageView(title: "素材来源", body_: Texts.source)
                    }
                }
                .toolbar(.hidden, for: .navigationBar)
            }
        }
    }
}
