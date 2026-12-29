import SwiftUI

struct WallpaperPreviewView: View {
    let item: WallpaperItem

    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var toast: ToastCenter

    @State private var full: UIImage? = nil
    @State private var failed = false
    @State private var saving = false

    var body: some View {
        ZStack {
            Theme.paper.ignoresSafeArea()

            VStack(spacing: 0) {
                TopBar(title: "壁纸预览", onBack: { dismiss() })

                ZStack {
                    if let full = full {
                        Image(uiImage: full)
                            .resizable()
                            .aspectRatio(contentMode: .fit)
                            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                            .shadow(color: Color.black.opacity(0.10), radius: 10, x: 0, y: 4)
                            .padding(.horizontal, 20)
                            .padding(.vertical, 12)
                    } else if failed {
                        StateText(text: "加载失败，点这里重试")
                            .contentShape(Rectangle())
                            .onTapGesture { load() }
                    } else {
                        StateText(text: "加载中…")
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)

                infoBar
                actionBar
            }
        }
        .onAppear(perform: load)
    }

    private var infoBar: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(item.title)
                .font(.system(size: 15, weight: .medium))
                .foregroundColor(Theme.ink)
                .lineLimit(2)

            if !item.meta.isEmpty {
                Text(item.meta)
                    .font(.system(size: 12))
                    .foregroundColor(Theme.ink3)
                    .lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 20)
        .padding(.top, 4)
    }

    private var actionBar: some View {
        VStack(spacing: 8) {
            PrimaryButton(title: saving ? "正在保存…" : "保存到相册") { save() }
                .disabled(saving || full == nil)
                .opacity(full == nil ? 0.5 : 1)

            Text("保存后到「设置 › 墙纸」里选用；iOS 不允许 App 直接设壁纸。")
                .font(.system(size: 12))
                .foregroundColor(Theme.ink3)
                .multilineTextAlignment(.center)
        }
        .padding(.horizontal, 20)
        .padding(.top, 12)
        .padding(.bottom, 18)
    }

    private func load() {
        failed = false
        if let file = item.localFile {
            let fileCopy = file
            DispatchQueue.global(qos: .userInitiated).async {
                let img = BundleAsset.image(dir: "wallpapers", file: fileCopy)
                DispatchQueue.main.async {
                    if let img = img {
                        full = img
                    } else {
                        failed = true
                    }
                }
            }
        } else if let url = item.remote {
            RemoteImageCache.shared.data(url: url, key: item.id) { data in
                let img = data.flatMap { UIImage(data: $0) }
                DispatchQueue.main.async {
                    if let img = img {
                        full = img
                    } else {
                        failed = true
                    }
                }
            }
        } else {
            failed = true
        }
    }

    private func save() {
        guard let image = full else { return }
        saving = true
        PhotoSaver.save(image: image, transparent: false) { ok, message in
            saving = false
            toast.show(message)
            _ = ok
        }
    }
}
