import SwiftUI

struct HomeView: View {
    let select: (Tab) -> Void

    @State private var today: WallpaperItem? = nil
    @State private var preview: WallpaperItem? = nil

    var body: some View {
        VStack(spacing: 0) {
            TopBar(title: "细红线")

            ScrollView(showsIndicators: false) {
                VStack(spacing: 12) {
                    todayCard
                    entryRow
                    tintLine
                }
                .padding(.horizontal, 14)
                .padding(.top, 12)
                .padding(.bottom, 18)
            }
        }
        .background(Theme.paper)
        .onAppear {
            if today == nil {
                today = Footprint.pick(WallpaperLibrary.shared.locals)
            }
        }
        .fullScreenCover(item: $preview) { item in
            WallpaperPreviewView(item: item)
        }
    }

    // MARK: 今日足迹大卡

    private var dateLine: String {
        guard let item = today, item.date.count == 10 else { return "按日期每天换一张" }
        let parts = item.date.split(separator: "-")
        guard parts.count == 3 else { return item.date }
        return "\(parts[0]) 年 \(Int(parts[1]) ?? 0) 月 \(Int(parts[2]) ?? 0) 日"
    }

    private var todayCard: some View {
        VStack(spacing: 0) {
            LocalImageView(dir: "wallpapers", file: today?.localFile ?? "", maxPixel: 900)
                .frame(height: 300)
                .frame(maxWidth: .infinity)
                .clipShape(RoundedRectangle(cornerRadius: 5, style: .continuous))

            VStack(alignment: .leading, spacing: 6) {
                Text(today?.title ?? "今天还没有匹配的足迹")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundColor(Theme.ink)
                    .lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)

                Text(dateLine)
                    .font(.system(size: 13))
                    .foregroundColor(Theme.ink2)

                if let item = today {
                    let years = Footprint.yearsAgo(date: item.date)
                    Text(years > 0 ? "\(years) 年前的今天 · 点开可保存" : "历史上的今天 · 点开可保存")
                        .font(.system(size: 13))
                        .foregroundColor(Theme.brick)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
        }
        .cardStyle()
        .contentShape(Rectangle())
        .onTapGesture {
            if let item = today { preview = item }
        }
    }

    // MARK: 小卡入口

    private var entryRow: some View {
        HStack(spacing: 10) {
            entryCard(count: "\(WallpaperLibrary.shared.locals.count)", unit: "张壁纸", name: "壁纸库") {
                select(.wallpaper)
            }
            entryCard(count: "\(SoundLibrary.shared.items.count)", unit: "首铃声", name: "铃声库") {
                select(.sound)
            }
            entryCard(count: "\(IconLibrary.shared.items.count)", unit: "枚图标", name: "图标库") {
                select(.mine)
            }
        }
    }

    private func entryCard(count: String, unit: String, name: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .firstTextBaseline, spacing: 3) {
                    Text(count)
                        .font(.system(size: 20, weight: .semibold))
                        .foregroundColor(Theme.ink)
                    Text(unit)
                        .font(.system(size: 11))
                        .foregroundColor(Theme.ink3)
                }
                Text(name)
                    .font(.system(size: 13))
                    .foregroundColor(Theme.ink2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 12)
            .padding(.vertical, 12)
            .cardStyle()
        }
        .buttonStyle(.plain)
    }

    // MARK: 页脚一句

    private var tintLine: some View {
        Text("图标、壁纸、铃声，都是那个时代留下的好东西。")
            .font(.system(size: 12))
            .foregroundColor(Theme.ink3)
            .frame(maxWidth: .infinity, alignment: .center)
            .padding(.top, 6)
    }
}
