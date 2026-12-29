import SwiftUI

// MARK: - 图标索引（icons.txt：文件 \t 显示名 \t 标签 \t 检索串）

struct IconItem: Identifiable, Equatable {
    let id: String
    let file: String
    let display: String
    let label: String
    /// 资源名 + 全部别名 + 全部包名，小写空格分隔
    let search: String
}

final class IconLibrary {
    static let shared = IconLibrary()

    let items: [IconItem]

    private init() {
        var list: [IconItem] = []
        for line in BundleAsset.text("icons.txt").split(separator: "\n") {
            let parts = line.split(separator: "\t", omittingEmptySubsequences: false)
            guard parts.count >= 4 else { continue }
            let file = String(parts[0]).trimmingCharacters(in: .whitespaces)
            if file.isEmpty { continue }
            let display = String(parts[1]).trimmingCharacters(in: .whitespaces)
            let label = String(parts[2]).trimmingCharacters(in: .whitespaces)
            let search = String(parts[3])
            list.append(IconItem(
                id: file,
                file: file,
                display: display.isEmpty ? file : display,
                label: label,
                search: search.lowercased()
            ))
        }
        items = list
    }
}

// MARK: - 图标库页

struct IconLibraryView: View {
    /// 从「我的 › 素材 › 图标库」推入时给顶栏加返回钮
    var showsBack: Bool = false

    @Environment(\.dismiss) private var dismiss
    @State private var keyword: String = ""
    @State private var selected: IconItem? = nil
    @FocusState private var focused: Bool

    private var results: [IconItem] {
        let q = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let all = IconLibrary.shared.items
        if q.isEmpty { return all }
        return all.filter { $0.search.contains(q) || $0.display.lowercased().contains(q) }
    }

    var body: some View {
        VStack(spacing: 0) {
            TopBar(title: "图标库", onBack: showsBack ? { dismiss() } : nil)
            searchBar
            content
        }
        .background(Theme.paper)
        .sheet(item: $selected) { item in
            IconDetailSheet(item: item)
        }
    }

    private var searchBar: some View {
        HStack(spacing: 6) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 13))
                .foregroundColor(Theme.ink3)

            TextField("搜应用名或包名", text: $keyword)
                .font(.system(size: 14))
                .foregroundColor(Theme.ink)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled(true)
                .focused($focused)
                .submitLabel(.search)

            if !keyword.isEmpty {
                Button {
                    keyword = ""
                    focused = false
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 14))
                        .foregroundColor(Theme.ink3)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 10)
        .frame(height: 34)
        .background(Theme.card)
        .clipShape(RoundedRectangle(cornerRadius: 17, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 17, style: .continuous)
                .stroke(Theme.stroke, lineWidth: 0.5)
        )
        .padding(.horizontal, 14)
        .padding(.top, 10)
    }

    private var content: some View {
        GeometryReader { geo in
            let side: CGFloat = 14
            let gap: CGFloat = 8
            let columns: CGFloat = 4
            let cell = (geo.size.width - side * 2 - gap * (columns - 1)) / columns

            if results.isEmpty {
                StateText(text: "没找到，换个词试试")
            } else {
                ScrollView(showsIndicators: false) {
                    VStack(spacing: 0) {
                        Text(keyword.isEmpty ? "共 \(results.count) 枚图标" : "找到 \(results.count) 枚")
                            .font(.system(size: 13))
                            .foregroundColor(Theme.ink3)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.horizontal, side)
                            .padding(.top, 10)
                            .padding(.bottom, 4)

                        LazyVGrid(
                            columns: Array(repeating: GridItem(.fixed(cell), spacing: gap), count: Int(columns)),
                            alignment: .center,
                            spacing: 12
                        ) {
                            ForEach(results) { item in
                                IconCell(item: item, width: cell) {
                                    focused = false
                                    selected = item
                                }
                            }
                        }
                        .padding(.horizontal, side)
                        .padding(.top, 6)
                        .padding(.bottom, 20)
                    }
                }
            }
        }
    }
}

struct IconCell: View {
    let item: IconItem
    let width: CGFloat
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(spacing: 4) {
                LocalImageView(dir: "drawable-xxhdpi", file: item.file, maxPixel: width * 2)
                    .frame(width: width, height: width)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                Text(item.display)
                    .font(.system(size: 11))
                    .foregroundColor(Theme.ink2)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .frame(width: width)
            }
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 图标详情

struct IconDetailSheet: View {
    let item: IconItem

    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var toast: ToastCenter
    @State private var saving = false

    var body: some View {
        ZStack {
            Theme.paper.ignoresSafeArea()

            VStack(spacing: 0) {
                TopBar(title: "图标详情", onBack: { dismiss() })

                VStack(spacing: 14) {
                    LocalImageView(dir: "drawable-xxhdpi", file: item.file, maxPixel: 384)
                        .frame(width: 160, height: 160)
                        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                        .shadow(color: Color.black.opacity(0.08), radius: 8, x: 0, y: 3)

                    VStack(spacing: 6) {
                        Text(item.display)
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundColor(Theme.ink)

                        if !item.label.isEmpty {
                            Text(item.label)
                                .font(.system(size: 12))
                                .foregroundColor(Theme.ink3)
                                .multilineTextAlignment(.center)
                        }

                        Text(item.file.replacingOccurrences(of: ".webp", with: ""))
                            .font(.system(size: 11))
                            .foregroundColor(Theme.ink3)
                    }
                }
                .padding(.top, 24)

                Spacer(minLength: 0)

                VStack(spacing: 8) {
                    PrimaryButton(title: saving ? "正在保存…" : "保存图片到相册") { save() }
                        .disabled(saving)

                    Text("换图标：用「快捷指令 › 打开 App › 添加到主屏幕」手动换，iOS 不支持一键替换。")
                        .font(.system(size: 12))
                        .foregroundColor(Theme.ink3)
                        .multilineTextAlignment(.center)
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 18)
            }
        }
    }

    private func save() {
        guard let image = BundleAsset.image(dir: "drawable-xxhdpi", file: item.file) else {
            toast.show("图标文件读取失败")
            return
        }
        saving = true
        PhotoSaver.save(image: image, transparent: true) { _, message in
            saving = false
            toast.show(message)
        }
    }
}
