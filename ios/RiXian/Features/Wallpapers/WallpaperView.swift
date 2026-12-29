import SwiftUI

struct WallpaperView: View {
    @StateObject private var store = WallpaperStore()
    @State private var preview: WallpaperItem? = nil

    var body: some View {
        VStack(spacing: 0) {
            TopBar(title: "壁纸")
            segmentBar
            chipsBar
            contentArea
        }
        .background(Theme.paper)
        .fullScreenCover(item: $preview) { item in
            WallpaperPreviewView(item: item)
        }
    }

    // MARK: 本地 / 在线 分段（176×32 轨道，白胶囊）

    private var segmentBar: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(Theme.card)
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(Theme.stroke, lineWidth: 0.5)
                )
                .frame(width: 88, height: 32)
                .offset(x: store.online ? 44 : -44)
                .animation(.easeInOut(duration: 0.2), value: store.online)

            HStack(spacing: 0) {
                segmentItem("本地", active: !store.online) { store.setOnline(false) }
                segmentItem("在线", active: store.online) { store.setOnline(true) }
            }
        }
        .frame(width: 176, height: 32)
        .frame(maxWidth: .infinity)
        .frame(height: 44)
    }

    private func segmentItem(_ text: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(text)
                .font(.system(size: 15, weight: active ? .medium : .regular))
                .foregroundColor(active ? Theme.ink : Theme.ink2)
                .frame(width: 88, height: 32)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    // MARK: 分类胶囊

    private var chipsBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                if store.online {
                    ForEach(OnlineSources.all) { src in
                        ChipButton(text: src.name, selected: store.onlineSource == src.source) {
                            store.selectSource(src.source)
                        }
                    }
                } else {
                    ForEach(WallpaperCategory.locals, id: \.value) { cat in
                        ChipButton(text: cat.name, selected: store.localCategory == cat.value) {
                            store.selectCategory(cat.value)
                        }
                    }
                }
            }
            .padding(.horizontal, 14)
        }
        .frame(height: 44)
        .background(Theme.paper)
    }

    // MARK: 内容

    private var contentArea: some View {
        GeometryReader { geo in
            let side: CGFloat = 14
            let gap: CGFloat = 10
            let columns: CGFloat = 3
            let cell = (geo.size.width - side * 2 - gap * (columns - 1)) / columns

            ZStack {
                if store.online && store.onlineItems.isEmpty {
                    stateView
                } else {
                    ScrollView(showsIndicators: false) {
                        VStack(spacing: 0) {
                            if store.online {
                                Text(store.onlineCaption)
                                    .font(.system(size: 13))
                                    .foregroundColor(Theme.ink3)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(.horizontal, side)
                                    .padding(.top, 6)
                                    .padding(.bottom, 2)
                            }
                            grid(cell: cell, side: side, gap: gap, columns: columns)
                        }
                        .padding(.bottom, 18)
                    }
                }
            }
        }
    }

    private func grid(cell: CGFloat, side: CGFloat, gap: CGFloat, columns: CGFloat) -> some View {
        LazyVGrid(
            columns: Array(repeating: GridItem(.fixed(cell), spacing: gap), count: Int(columns)),
            alignment: .center,
            spacing: 14
        ) {
            ForEach(displayItems) { item in
                WallpaperCell(item: item, width: cell) {
                    preview = item
                }
                .onAppear {
                    if store.online { store.loadMoreIfNeeded(current: item) }
                }
            }
        }
        .padding(.horizontal, side)
        .padding(.top, 10)
    }

    private var displayItems: [WallpaperItem] {
        store.online ? store.onlineItems : store.localFiltered
    }

    private var stateView: some View {
        Group {
            switch store.state {
            case .failed:
                StateText(text: "加载失败，点这里重试")
            case .none:
                StateText(text: "没找到，换个图源试试")
            default:
                StateText(text: "加载中…")
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .contentShape(Rectangle())
        .onTapGesture {
            if store.state == .failed { store.retry() }
        }
    }
}

// MARK: - 壁纸格

struct WallpaperCell: View {
    let item: WallpaperItem
    let width: CGFloat
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(spacing: 0) {
                ZStack {
                    if let file = item.localFile {
                        LocalImageView(dir: "wallpapers", file: file, maxPixel: width * 3)
                    } else if let url = item.remote {
                        RemoteImageView(url: url, cacheKey: item.id, maxPixel: width * 3)
                    } else {
                        Theme.placeholder
                    }
                }
                .frame(width: max(1, width - 6), height: max(1, width - 6) * Theme.wallpaperRatio)
                .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                .padding(3)
                .background(Theme.card)
                .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                .shadow(color: Color.black.opacity(0.05), radius: 1, x: 0, y: 1)

                Text(item.title)
                    .font(.system(size: 12))
                    .foregroundColor(Theme.ink2)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .frame(width: width, height: 22)
            }
        }
        .buttonStyle(.plain)
    }
}
