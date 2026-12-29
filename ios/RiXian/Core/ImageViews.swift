import SwiftUI
import UIKit

/// 本地素材图（bundle 里的 webp）：先铺占位底，解码完淡入
struct LocalImageView: View {
    let dir: String
    let file: String
    var contentMode: ContentMode = .fill
    var maxPixel: CGFloat = 720

    @State private var image: UIImage? = nil

    var body: some View {
        ZStack {
            Theme.placeholder
            if let image = image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
                    .transition(.opacity)
            }
        }
        .clipped()
        .onAppear(perform: load)
    }

    private func load() {
        guard image == nil else { return }
        let dir = self.dir
        let file = self.file
        let px = maxPixel
        DispatchQueue.global(qos: .userInitiated).async {
            let img = BundleAsset.thumbnail(dir: dir, file: file, maxPixel: px)
            DispatchQueue.main.async {
                withAnimation(.easeIn(duration: 0.18)) { self.image = img }
            }
        }
    }
}

/// 在线图：URLSession + 内存/磁盘两级缓存，同样先占位后淡入
struct RemoteImageView: View {
    let url: URL
    let cacheKey: String
    var maxPixel: CGFloat = 720
    @State private var image: UIImage? = nil

    var body: some View {
        ZStack {
            Theme.placeholder
            if let image = image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
                    .transition(.opacity)
            }
        }
        .clipped()
        .onAppear(perform: load)
    }

    private func load() {
        guard image == nil else { return }
        let url = self.url
        let key = self.cacheKey
        let px = maxPixel
        RemoteImageCache.shared.load(url: url, key: key, maxPixel: px) { img in
            withAnimation(.easeIn(duration: 0.18)) { self.image = img }
        }
    }
}
