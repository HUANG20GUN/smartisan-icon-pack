import UIKit
import Photos
import ImageIO

// MARK: - bundle 素材读取（图标 / 壁纸 / 铃声）

enum BundleAsset {
    /// App bundle 里的子目录：Icons / Wallpapers / Sounds
    static func url(dir: String, file: String) -> URL? {
        let name = file as NSString
        return Bundle.main.url(
            forResource: name.deletingPathExtension,
            withExtension: name.pathExtension,
            subdirectory: dir
        )
    }

    /// 降采样读图：网格里只要 100pt 左右，别把 2171 张 192px 全解到内存
    static func thumbnail(dir: String, file: String, maxPixel: CGFloat) -> UIImage? {
        guard let url = url(dir: dir, file: file),
              let src = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let opts: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: max(1, maxPixel),
            kCGImageSourceShouldCacheImmediately: true
        ]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) else { return nil }
        return UIImage(cgImage: cg)
    }

    /// 原图：预览与保存用
    static func image(dir: String, file: String) -> UIImage? {
        guard let url = url(dir: dir, file: file),
              let data = try? Data(contentsOf: url) else { return nil }
        return UIImage(data: data)
    }

    /// 原图字节：保存到相册时直接写文件数据，不二次压缩
    static func data(dir: String, file: String) -> Data? {
        guard let url = url(dir: dir, file: file) else { return nil }
        return try? Data(contentsOf: url)
    }

    /// 文本素材（assets 里那几个清单）
    static func text(_ name: String) -> String {
        let ns = name as NSString
        guard let url = Bundle.main.url(
            forResource: ns.deletingPathExtension,
            withExtension: ns.pathExtension
        ) else { return "" }
        return (try? String(contentsOf: url, encoding: .utf8)) ?? ""
    }
}

// MARK: - 在线图：内存 + 磁盘两级缓存

final class RemoteImageCache {
    static let shared = RemoteImageCache()

    private let memory = NSCache<NSString, UIImage>()
    private let session: URLSession
    private let queue = DispatchQueue(label: "com.smartisan.icont.ios.remote", qos: .utility, attributes: .concurrent)

    private lazy var diskDir: URL = {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        let dir = base.appendingPathComponent("OnlineWallpapers", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }()

    private init() {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 15
        cfg.timeoutIntervalForResource = 30
        cfg.requestCachePolicy = .reloadIgnoringLocalCacheData
        session = URLSession(configuration: cfg)
        memory.countLimit = 120
    }

    func cached(_ key: String) -> UIImage? {
        memory.object(forKey: key as NSString)
    }

    /// 网格用小图：按 maxPixel 降采样，内存里只存这一档
    func load(url: URL, key: String, maxPixel: CGFloat, done: @escaping (UIImage?) -> Void) {
        let cacheKey = key + "@" + String(Int(maxPixel))
        if let hit = cached(cacheKey) {
            done(hit)
            return
        }
        let disk = diskURL(key)
        queue.async { [weak self] in
            guard let self = self else { return }
            if let data = try? Data(contentsOf: disk), let img = self.downsample(data, maxPixel: maxPixel) {
                self.memory.setObject(img, forKey: cacheKey as NSString)
                DispatchQueue.main.async { done(img) }
                return
            }
            self.session.dataTask(with: url) { data, _, _ in
                guard let data = data, let img = self.downsample(data, maxPixel: maxPixel) else {
                    DispatchQueue.main.async { done(nil) }
                    return
                }
                self.memory.setObject(img, forKey: cacheKey as NSString)
                try? data.write(to: disk, options: .atomic)
                DispatchQueue.main.async { done(img) }
            }.resume()
        }
    }

    private func downsample(_ data: Data, maxPixel: CGFloat) -> UIImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let opts: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: max(1, maxPixel)
        ]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) else { return nil }
        return UIImage(cgImage: cg)
    }

    /// 下载原图字节（保存到相册用）
    func data(url: URL, key: String, done: @escaping (Data?) -> Void) {
        if let data = try? Data(contentsOf: diskURL(key)), let _ = UIImage(data: data) {
            done(data)
            return
        }
        session.dataTask(with: url) { data, _, _ in
            done(data)
        }.resume()
    }

    private func diskURL(_ key: String) -> URL {
        var safe = key.map { ch -> Character in
            if ch.isLetter || ch.isNumber || ch == "." || ch == "-" || ch == "_" { return ch }
            return "_"
        }
        if safe.count > 80 {
            safe = Array(safe.suffix(80))
        }
        return diskDir.appendingPathComponent(String(safe))
    }

    func diskSize() -> Int64 {
        let fm = FileManager.default
        guard let list = try? fm.contentsOfDirectory(at: diskDir, includingPropertiesForKeys: [.fileSizeKey]) else { return 0 }
        var total: Int64 = 0
        for url in list {
            let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
            total += Int64(size)
        }
        return total
    }

    func clearDisk() {
        memory.removeAllObjects()
        let fm = FileManager.default
        guard let list = try? fm.contentsOfDirectory(at: diskDir, includingPropertiesForKeys: nil) else { return }
        for url in list {
            try? fm.removeItem(at: url)
        }
    }
}

// MARK: - 保存到相册

enum PhotoSaver {
    static func save(_ data: Data, done: @escaping (Bool, String) -> Void) {
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
            guard status == .authorized || status == .limited else {
                DispatchQueue.main.async {
                    done(false, "没有相册写入权限，到 设置 › 细红线 › 照片 打开「添加照片」")
                }
                return
            }
            PHPhotoLibrary.shared().performChanges({
                let req = PHAssetCreationRequest.forAsset()
                let opt = PHAssetResourceCreationOptions()
                opt.shouldMoveFile = false
                req.addResource(with: .photo, data: data, options: opt)
            }) { ok, error in
                DispatchQueue.main.async {
                    if ok {
                        done(true, "已保存到相册")
                    } else {
                        done(false, error?.localizedDescription ?? "保存失败")
                    }
                }
            }
        }
    }

    static func save(image: UIImage, transparent: Bool, done: @escaping (Bool, String) -> Void) {
        let data: Data?
        if transparent {
            data = image.pngData()
        } else {
            data = image.jpegData(compressionQuality: 0.95)
        }
        guard let payload = data else {
            done(false, "图片编码失败")
            return
        }
        save(payload, done: done)
    }
}
