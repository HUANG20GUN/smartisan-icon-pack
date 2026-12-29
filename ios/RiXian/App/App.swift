import SwiftUI

@main
struct RiXianApp: App {
    var body: some Scene {
        WindowGroup {
            RootView()
                .preferredColorScheme(.light)
        }
    }
}

enum Tab: Int, CaseIterable, Identifiable {
    case home, wallpaper, sound, mine

    var id: Int { rawValue }

    var title: String {
        switch self {
        case .home: return "首页"
        case .wallpaper: return "壁纸"
        case .sound: return "铃声"
        case .mine: return "我的"
        }
    }

    var symbol: String {
        switch self {
        case .home: return "house"
        case .wallpaper: return "photo"
        case .sound: return "music.note"
        case .mine: return "person"
        }
    }
}

struct RootView: View {
    @State private var tab: Tab = .home
    @StateObject private var toast = ToastCenter()

    var body: some View {
        ZStack {
            Theme.paper.ignoresSafeArea()
            content
                .safeAreaInset(edge: .bottom, spacing: 0) {
                    TabBar(selected: $tab)
                }
        }
        .overlay(alignment: .bottom) {
            if let text = toast.text {
                ToastView(text: text)
                    .padding(.bottom, Theme.tabbarHeight + 24)
                    .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.2), value: toast.text)
        .environmentObject(toast)
    }

    @ViewBuilder
    private var content: some View {
        switch tab {
        case .home:
            HomeView(select: { tab = $0 })
        case .wallpaper:
            WallpaperView()
        case .sound:
            SoundView()
        case .mine:
            MineView(select: { tab = $0 })
        }
    }
}

struct TabBar: View {
    @Binding var selected: Tab

    var body: some View {
        VStack(spacing: 0) {
            Rectangle()
                .fill(Theme.line)
                .frame(height: 0.5)

            HStack(spacing: 0) {
                ForEach(Tab.allCases) { item in
                    Button {
                        withAnimation(.easeOut(duration: 0.16)) { selected = item }
                    } label: {
                        VStack(spacing: 2) {
                            ZStack {
                                if selected == item {
                                    Circle()
                                        .fill(LinearGradient(
                                            colors: [Theme.tabA, Theme.tabB],
                                            startPoint: .top,
                                            endPoint: .bottom
                                        ))
                                } else {
                                    Circle().fill(Theme.tabOff)
                                }
                                Image(systemName: item.symbol)
                                    .font(.system(size: 15, weight: .medium))
                                    .foregroundColor(selected == item ? .white : Theme.ink2)
                            }
                            .frame(width: 32, height: 32)

                            Text(item.title)
                                .font(.system(size: 10))
                                .foregroundColor(selected == item ? Theme.brick : Theme.ink2)
                        }
                        .frame(maxWidth: .infinity)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.top, 6)
            .padding(.bottom, 8)
        }
        .background(Theme.bar.ignoresSafeArea(edges: .bottom))
    }
}
