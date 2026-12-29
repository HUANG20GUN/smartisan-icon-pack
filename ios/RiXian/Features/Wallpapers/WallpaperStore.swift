import SwiftUI

/// 壁纸页数据：本地 120 张 + 在线图源（分页、按图源缓存、失败可重试）
final class WallpaperStore: ObservableObject {

    enum LoadState: Equatable {
        case idle
        case loading
        case failed
        case none
        case loaded
    }

    // 本地
    let locals: [WallpaperItem] = WallpaperLibrary.shared.locals
    @Published var localCategory: Int = WallpaperCategory.all

    // 在线
    @Published var online: Bool = false
    @Published var onlineSource: String? = nil
    @Published var onlineItems: [WallpaperItem] = []
    @Published var state: LoadState = .idle

    private var buckets: [String: [WallpaperItem]] = [:]
    private var cursors: [String: String] = [:]
    private var finished: Set<String> = []
    private var inFlight: Set<String> = []
    private var token = 0

    private func key(_ source: String?) -> String {
        source ?? "__ALL__"
    }

    var localFiltered: [WallpaperItem] {
        locals.filter { WallpaperCategory.match($0.cat, want: localCategory) }
    }

    var localCaption: String {
        if localCategory == WallpaperCategory.all { return "内置 120 张，按分类挑选" }
        if localCategory == WallpaperCategory.footprint { return "每张对应一个历史上的今天" }
        if localCategory == 4 { return "系统原厂质感，按机型裁切" }
        if localCategory == 5 { return "自然风景，竖屏裁切" }
        return WallpaperCategory.name(localCategory) + " · 与历史上的今天相关"
    }

    /// 图源旁边那行「已加载 N 张」在不加载时也要能算
    var onlineCaption: String {
        let label = onlineSource == nil ? "全部图源" : OnlineSources.name(onlineSource)
        if state == .loaded && !onlineItems.isEmpty {
            return "\(label) · 已加载 \(onlineItems.count) 张，下滑继续加载"
        }
        return label
    }

    func setOnline(_ value: Bool) {
        guard online != value else { return }
        online = value
        token += 1
        if value {
            // 回到上次看过的图源：有缓存就直接显示，没有就拉第一页
            onlineItems = buckets[key(onlineSource)] ?? []
            if onlineItems.isEmpty {
                state = .loading
                loadPage()
            } else {
                state = .loaded
            }
        }
    }

    func selectSource(_ source: String?) {
        guard onlineSource != source else { return }
        onlineSource = source
        token += 1
        onlineItems = buckets[key(source)] ?? []
        if onlineItems.isEmpty {
            state = .loading
            loadPage()
        } else {
            state = .loaded
        }
    }

    func selectCategory(_ value: Int) {
        guard localCategory != value else { return }
        localCategory = value
    }

    func retry() {
        if online {
            finished.remove(key(onlineSource))
            state = .loading
            loadPage()
        }
    }

    /// 首屏或下滑到底时调用；同一图源同时只跑一个请求
    func loadPage() {
        let bucket = key(onlineSource)
        if inFlight.contains(bucket) || finished.contains(bucket) { return }
        inFlight.insert(bucket)
        if onlineItems.isEmpty { state = .loading }
        let cursor = cursors[bucket] ?? "0"
        let requestToken = token

        OnlineAPI.fetch(source: onlineSource, cursor: cursor) { [weak self] result in
            guard let self = self else { return }
            self.inFlight.remove(bucket)
            guard requestToken == self.token else { return }

            switch result {
            case .failure:
                if bucket == self.key(self.onlineSource) {
                    self.state = .failed
                }
            case .success(let page):
                let items = page.0
                let next = page.1
                self.cursors[bucket] = next
                if items.isEmpty {
                    self.finished.insert(bucket)
                }
                var list = self.buckets[bucket] ?? []
                list.append(contentsOf: items)
                self.buckets[bucket] = list
                if bucket == self.key(self.onlineSource) {
                    self.onlineItems = list
                    if list.isEmpty {
                        self.state = .none
                    } else {
                        self.state = .loaded
                    }
                }
            }
        }
    }

    func loadMoreIfNeeded(current: WallpaperItem) {
        guard online else { return }
        guard let last = onlineItems.last else { return }
        if current.id == last.id {
            loadPage()
        }
    }
}
