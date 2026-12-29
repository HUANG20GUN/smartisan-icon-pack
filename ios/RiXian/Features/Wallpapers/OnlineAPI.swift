import Foundation

/// 在线壁纸接口（与安卓 WallpaperActivity.API / ONLINE_CATS 同一套参数）
enum OnlineAPI {
    struct Failure: Error {
        let message: String
    }

    private static func stringOf(_ any: Any?) -> String {
        if let s = any as? String { return s }
        if let n = any as? NSNumber { return n.stringValue }
        return ""
    }

    private static func dateText(_ seconds: String) -> String {
        guard let t = Double(seconds), t > 0 else { return "" }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "yyyy年M月d日"
        return formatter.string(from: Date(timeIntervalSince1970: t))
    }

    /// 拉一页；回调始终在主线程
    static func fetch(source: String?, cursor: String, done: @escaping (Result<([WallpaperItem], String), Failure>) -> Void) {
        var comps = URLComponents(string: "https://wallpaper-api.smartisan.com/app/index.php")
        // 先拼到局部变量，再一次性赋给 comps（避免 comps 同时读写的 overlapping access）
        var query: [URLQueryItem] = [
            URLQueryItem(name: "r", value: "paperapi/index/list"),
            URLQueryItem(name: "client_version", value: "2"),
            URLQueryItem(name: "limit", value: "40"),
            URLQueryItem(name: "paper_id", value: cursor)
        ]
        // source 为空时不带这个参数，和安卓端「不带 source」等价
        if let source = source, !source.isEmpty {
            query.append(URLQueryItem(name: "source", value: source))
        }
        comps?.queryItems = query
        guard let url = comps?.url else {
            done(.failure(Failure(message: "接口地址拼装失败")))
            return
        }

        var req = URLRequest(url: url)
        req.timeoutInterval = 20
        req.setValue("okhttp/3.12.0", forHTTPHeaderField: "User-Agent")

        URLSession.shared.dataTask(with: req) { data, response, error in
            if let error = error {
                DispatchQueue.main.async { done(.failure(Failure(message: error.localizedDescription))) }
                return
            }
            guard let http = response as? HTTPURLResponse else {
                DispatchQueue.main.async { done(.failure(Failure(message: "没有响应"))) }
                return
            }
            guard http.statusCode == 200, let data = data else {
                DispatchQueue.main.async { done(.failure(Failure(message: "HTTP \(http.statusCode)"))) }
                return
            }
            guard let root = (try? JSONSerialization.jsonObject(with: data, options: [])) as? [String: Any] else {
                DispatchQueue.main.async { done(.failure(Failure(message: "返回内容不是 JSON"))) }
                return
            }
            var out: [WallpaperItem] = []
            var next = cursor
            if let arr = root["data"] as? [[String: Any]] {
                for it in arr {
                    var urlText = stringOf(it["url"])
                    if urlText.isEmpty { continue }
                    urlText = urlText.replacingOccurrences(of: "http://", with: "https://")
                    guard let remote = URL(string: urlText) else { continue }

                    let src = stringOf(it["source"])
                    let author = stringOf(it["author"]).trimmingCharacters(in: .whitespaces)
                    var title = stringOf(it["title"]).trimmingCharacters(in: .whitespaces)
                    if title.isEmpty { title = stringOf(it["sub_title"]).trimmingCharacters(in: .whitespaces) }
                    let label = src.isEmpty ? "在线壁纸" : OnlineSources.name(src)
                    if title.isEmpty {
                        title = author.isEmpty ? label : (label + " · " + author)
                    }

                    var meta = OnlineSources.note(src)
                    if !author.isEmpty { meta += " · 摄影 " + author }
                    let w = stringOf(it["width"])
                    let h = stringOf(it["height"])
                    if !w.isEmpty && !h.isEmpty { meta += " · " + w + " × " + h }
                    let when = dateText(stringOf(it["created_time"]))
                    if !when.isEmpty { meta += " · " + when }

                    out.append(WallpaperItem(
                        id: urlText,
                        localFile: nil,
                        remote: remote,
                        title: title,
                        meta: meta,
                        date: "",
                        cat: -1
                    ))
                    let nextId = stringOf(it["id"])
                    if !nextId.isEmpty { next = nextId }
                }
            }
            DispatchQueue.main.async { done(.success((out, next))) }
        }.resume()
    }
}
//（注：内容由AI生成）
