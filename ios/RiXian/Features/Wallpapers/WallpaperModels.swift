import Foundation

// MARK: - 数据模型

struct WallpaperItem: Identifiable, Equatable {
    let id: String
    /// 本地壁纸的 bundle 文件名（Wallpapers 子目录）
    var localFile: String? = nil
    /// 在线壁纸的远程地址
    var remote: URL? = nil
    var title: String
    var meta: String
    /// yyyy-MM-dd，「足迹」才有
    var date: String = ""
    /// 0 人物 1 科技 2 历史 3 文艺 4 苹果 5 风景
    var cat: Int = 3
}

/// 本地壁纸分类（与安卓 WallpaperActivity 的常量一致）
enum WallpaperCategory {
    static let all = -1
    static let footprint = 9

    struct Entry {
        let name: String
        let value: Int
    }

    static let locals: [Entry] = [
        Entry(name: "全部", value: all),
        Entry(name: "足迹", value: footprint),
        Entry(name: "人物", value: 0),
        Entry(name: "科技", value: 1),
        Entry(name: "历史", value: 2),
        Entry(name: "文艺", value: 3),
        Entry(name: "苹果", value: 4),
        Entry(name: "风景", value: 5)
    ]

    static func name(_ value: Int) -> String {
        for e in locals where e.value == value { return e.name }
        return "文艺"
    }

    static func match(_ cat: Int, want: Int) -> Bool {
        if want == all { return true }
        if want == footprint { return cat >= 0 && cat <= 3 }
        return cat == want
    }
}

// MARK: - 今日足迹（把安卓 TodayFootprint 的算法原样搬过来）

enum Footprint {
    /// 同一个平年（2025，非闰年）里算天数差；返回 0...364，解析失败 -1
    static func age(date: String, month: Int, day: Int) -> Int {
        guard date.count == 10 else { return -1 }
        let chars = Array(date)
        guard chars[4] == "-", chars[7] == "-" else { return -1 }
        guard let m = Int(date.dropFirst(5).prefix(2)), let d = Int(date.dropFirst(8).prefix(2)) else { return -1 }
        guard m >= 1, m <= 12, d >= 1, d <= 31, month >= 1, month <= 12, day >= 1, day <= 31 else { return -1 }
        var diff = dayOfYear(month: month, day: day) - dayOfYear(month: m, day: d)
        if diff < 0 { diff += 365 }
        return diff
    }

    /// 平年（2025）里的第几天，1 起；2 月只到 28 日，与安卓 Calendar(2025) 的表现一致
    static func dayOfYear(month: Int, day: Int) -> Int {
        let table = [0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334]
        if month < 1 || month > 12 { return 0 }
        var dd = min(max(day, 1), 31)
        if month == 2 { dd = min(dd, 28) }
        return table[month - 1] + dd
    }

    /// 离今天最近的一张（0 天=今天），一张都解析不了返回 nil
    static func pick(_ items: [WallpaperItem], now: Date = Date()) -> WallpaperItem? {
        let cal = Calendar(identifier: .gregorian)
        let comps = cal.dateComponents([.month, .day], from: now)
        guard let month = comps.month, let day = comps.day else { return nil }
        var best: WallpaperItem? = nil
        var bestAge = Int.max
        for item in items {
            guard item.cat >= 0, item.cat <= 3 else { continue }
            let a = age(date: item.date, month: month, day: day)
            if a >= 0 && a < bestAge {
                bestAge = a
                best = item
            }
        }
        return best
    }

    /// 「N 年前的今天」里的 N；取不到年份返回 0
    static func yearsAgo(date: String, now: Date = Date()) -> Int {
        guard date.count == 10, let y = Int(date.prefix(4)) else { return 0 }
        let cal = Calendar(identifier: .gregorian)
        let year = cal.component(.year, from: now)
        let n = year - y
        return n > 0 ? n : 0
    }
}

// MARK: - 本地壁纸库（120 张，启动时同步读两个 txt）

final class WallpaperLibrary {
    static let shared = WallpaperLibrary()

    let locals: [WallpaperItem]

    private init() {
        var cats: [String: Int] = [:]
        let groups = BundleAsset.text("wallpapers_groups.txt")
        for line in groups.split(separator: "\n") {
            let parts = line.split(separator: "\t", omittingEmptySubsequences: false)
            if parts.count < 2 { continue }
            let file = String(parts[0])
            if let c = Int(parts[1].trimmingCharacters(in: .whitespaces)) { cats[file] = c }
        }

        var list: [WallpaperItem] = []
        let index = BundleAsset.text("wallpapers_index.txt")
        for line in index.split(separator: "\n") {
            let parts = line.split(separator: "\t", omittingEmptySubsequences: false)
            if parts.isEmpty { continue }
            let file = String(parts[0]).trimmingCharacters(in: .whitespaces)
            if file.isEmpty { continue }
            let date = parts.count > 1 ? String(parts[1]).trimmingCharacters(in: .whitespaces) : ""
            var title = parts.count > 2 ? String(parts[2]).trimmingCharacters(in: .whitespaces) : file
            if title.isEmpty { title = file }
            list.append(WallpaperItem(
                id: file,
                localFile: file,
                remote: nil,
                title: title,
                meta: date,
                date: date,
                cat: cats[file] ?? 3
            ))
        }
        locals = list
    }
}

// MARK: - 在线图源（与安卓 ONLINE_CATS 一一对应）

struct OnlineSource: Identifiable {
    let id = UUID()
    /// 接口 source 参数，nil 表示全部
    let source: String?
    let name: String
    let note: String
}

enum OnlineSources {
    static let all: [OnlineSource] = [
        OnlineSource(source: nil, name: "全部", note: "锤子官方壁纸接口汇总"),
        OnlineSource(source: "Smartisan", name: "锤子官方", note: "Smartisan OS 官方壁纸"),
        OnlineSource(source: "纹理与材质壁纸", name: "纹理与材质", note: "Smartisan OS 纹理与材质系列"),
        OnlineSource(source: "壁纸摄影大赛精选", name: "摄影大赛", note: "锤子壁纸摄影大赛获奖作品"),
        OnlineSource(source: "Unsplash", name: "Unsplash", note: "Unsplash 风光图集"),
        OnlineSource(source: "Pexels", name: "Pexels", note: "Pexels 全景图库"),
        OnlineSource(source: "Fancycrave", name: "Fancycrave", note: "Fancycrave 生活文艺图集"),
        OnlineSource(source: "Magdeleine", name: "Magdeleine", note: "Magdeleine 文艺图集"),
        OnlineSource(source: "Snapwiresnaps", name: "Snapwiresnaps", note: "Snapwiresnaps 纪实摄影"),
        OnlineSource(source: "Memento", name: "Memento", note: "Memento 珍藏图集")
    ]

    static func name(_ source: String?) -> String {
        for s in all where s.source == source { return s.name }
        return source ?? "全部"
    }

    static func note(_ source: String?) -> String {
        for s in all where s.source == source { return s.note }
        return "锤子官方壁纸接口汇总"
    }
}
