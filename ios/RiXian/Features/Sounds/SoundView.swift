import SwiftUI
import AVFoundation

// MARK: - 铃声库（sounds.txt：文件 \t 名称 \t 分类）

struct SoundItem: Identifiable, Equatable {
    let id: String
    let file: String
    let name: String
    /// 0 来电 / 1 通知 / 2 闹钟
    let cat: Int
}

final class SoundLibrary {
    static let shared = SoundLibrary()

    let items: [SoundItem]

    private init() {
        var list: [SoundItem] = []
        for line in BundleAsset.text("sounds.txt").split(separator: "\n") {
            let parts = line.split(separator: "\t", omittingEmptySubsequences: false)
            guard parts.count >= 2 else { continue }
            let file = String(parts[0]).trimmingCharacters(in: .whitespaces)
            if file.isEmpty { continue }
            let name = String(parts[1]).trimmingCharacters(in: .whitespaces)
            let cat = parts.count > 2 ? (Int(parts[2].trimmingCharacters(in: .whitespaces)) ?? 0) : 0
            list.append(SoundItem(
                id: file,
                file: file,
                name: name.isEmpty ? file : name,
                cat: cat
            ))
        }
        items = list
    }

    func url(_ item: SoundItem) -> URL? {
        BundleAsset.url(dir: "sounds", file: item.file)
    }

    static func catName(_ cat: Int) -> String {
        switch cat {
        case 0: return "来电"
        case 1: return "通知"
        case 2: return "闹钟"
        default: return "其它"
        }
    }
}

// MARK: - 播放器（同一时间只放一首）

final class SoundPlayer: NSObject, ObservableObject, AVAudioPlayerDelegate {
    @Published var playingId: String? = nil
    private var player: AVAudioPlayer?

    func toggle(item: SoundItem, url: URL) {
        if playingId == item.id {
            stop()
            return
        }
        stop()

        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, options: [])
        try? session.setActive(true)

        guard let p = try? AVAudioPlayer(contentsOf: url) else {
            playingId = nil
            return
        }
        p.delegate = self
        p.prepareToPlay()
        p.play()
        player = p
        playingId = item.id
    }

    func stop() {
        player?.stop()
        player = nil
        playingId = nil
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        DispatchQueue.main.async {
            self.playingId = nil
            self.player = nil
        }
    }
}

// MARK: - 页面

struct SoundView: View {
    @StateObject private var player = SoundPlayer()
    @EnvironmentObject private var toast: ToastCenter
    @State private var category: Int = -1

    private var filtered: [SoundItem] {
        let all = SoundLibrary.shared.items
        return category < 0 ? all : all.filter { $0.cat == category }
    }

    var body: some View {
        VStack(spacing: 0) {
            TopBar(title: "铃声")
            chipsBar
            list
            noteBar
        }
        .background(Theme.paper)
    }

    private var chipsBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ChipButton(text: "全部", selected: category < 0) { category = -1 }
                ChipButton(text: "来电", selected: category == 0) { category = 0 }
                ChipButton(text: "通知", selected: category == 1) { category = 1 }
                ChipButton(text: "闹钟", selected: category == 2) { category = 2 }
            }
            .padding(.horizontal, 14)
        }
        .frame(height: 44)
    }

    private var list: some View {
        ScrollView(showsIndicators: false) {
            VStack(spacing: 0) {
                ForEach(Array(filtered.enumerated()), id: \.element.id) { index, item in
                    row(item)
                    if index < filtered.count - 1 {
                        RowDivider()
                    }
                }
            }
            .background(Theme.card)
            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .stroke(Theme.stroke, lineWidth: 0.5)
            )
            .padding(.horizontal, 14)
            .padding(.top, 10)
            .padding(.bottom, 12)
        }
    }

    private func row(_ item: SoundItem) -> some View {
        let isPlaying = player.playingId == item.id
        return HStack(spacing: 10) {
            Button {
                guard let url = SoundLibrary.shared.url(item) else {
                    toast.show("这个铃声文件没打进包里")
                    return
                }
                player.toggle(item: item, url: url)
            } label: {
                ZStack {
                    Circle()
                        .fill(isPlaying ? Theme.brick : Theme.tabOff)
                    Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(isPlaying ? .white : Theme.ink2)
                }
                .frame(width: 28, height: 28)
            }
            .buttonStyle(.plain)

            VStack(alignment: .leading, spacing: 1) {
                Text(item.name)
                    .font(.system(size: 15))
                    .foregroundColor(isPlaying ? Theme.brick : Theme.ink)
                    .lineLimit(1)
                Text(SoundLibrary.catName(item.cat))
                    .font(.system(size: 11))
                    .foregroundColor(Theme.ink3)
            }

            Spacer(minLength: 8)

            if let url = SoundLibrary.shared.url(item) {
                ShareLink(item: url) {
                    Text("导出")
                        .font(.system(size: 13))
                        .foregroundColor(Theme.brick)
                        .padding(.horizontal, 10)
                        .frame(height: 28)
                        .background(Theme.card)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 14, style: .continuous)
                                .stroke(Theme.stroke, lineWidth: 0.5)
                        )
                }
            }
        }
        .padding(.horizontal, 14)
        .frame(height: Theme.rowHeight)
        .contentShape(Rectangle())
    }

    private var noteBar: some View {
        Text("iOS 不允许 App 直接设铃声：点「导出」把 mp3 存到文件，再用库乐队（GarageBand）做成铃声。")
            .font(.system(size: 12))
            .foregroundColor(Theme.ink3)
            .multilineTextAlignment(.leading)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.bar)
    }
}
