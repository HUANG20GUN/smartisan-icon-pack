import SwiftUI

// MARK: - 顶栏

/// 52pt 顶栏：标题 16pt 居中，左侧 44×36 返回按钮（只在二级页显示）
struct TopBar: View {
    let title: String
    var onBack: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                Text(title)
                    .font(.system(size: 16, weight: .bold))
                    .foregroundColor(Theme.ink)
                    .lineLimit(1)
                    .padding(.horizontal, 56)

                if let onBack = onBack {
                    HStack(spacing: 0) {
                        Button(action: onBack) {
                            Image(systemName: "chevron.left")
                                .font(.system(size: 16, weight: .medium))
                                .foregroundColor(Theme.body)
                                .frame(width: 44, height: 36)
                                .background(Theme.card)
                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                                        .stroke(Theme.stroke, lineWidth: 0.5)
                                )
                        }
                        .buttonStyle(.plain)
                        .padding(.leading, 12)
                        Spacer(minLength: 0)
                    }
                }
            }
            .frame(height: Theme.barHeight)

            Rectangle().fill(Theme.line).frame(height: 0.5)
        }
        .background(Theme.bar)
    }
}

// MARK: - 分类胶囊

/// 高 32pt、字 15pt；选中浅灰胶囊 #EFF0F4，未选中白底。
struct ChipButton: View {
    let text: String
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(text)
                .font(.system(size: 15))
                .foregroundColor(selected ? Theme.ink : Theme.ink2)
                .padding(.horizontal, 14)
                .frame(height: 32)
                .background(selected ? Theme.chipSel : Theme.card)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(selected ? Color.clear : Theme.stroke, lineWidth: 0.5)
                )
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 空 / 加载态

/// 三态文案：14pt #8A8F99，垂直居中偏上（距内容区顶约 40%）
struct StateText: View {
    let text: String

    var body: some View {
        GeometryReader { geo in
            Text(text)
                .font(.system(size: 14))
                .foregroundColor(Theme.ink2)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 14)
                .position(x: geo.size.width / 2, y: geo.size.height * 0.4)
        }
    }
}

// MARK: - 按钮

/// 主按钮：橙底白字，高 44pt、圆角 6pt
struct PrimaryButton: View {
    let title: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 16, weight: .medium))
                .foregroundColor(.white)
                .frame(maxWidth: .infinity)
                .frame(height: 44)
                .background(Theme.brick)
                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 分组卡与行

/// 分组：13pt 标题 + 白卡；卡内行之间 1px 分隔线
struct SectionBox<Content: View>: View {
    let title: String
    let content: Content

    init(_ title: String, @ViewBuilder content: () -> Content) {
        self.title = title
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.system(size: 13))
                .foregroundColor(Theme.ink3)
                .padding(.leading, 14)

            VStack(spacing: 0) {
                content
            }
            .background(Theme.card)
            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .stroke(Theme.stroke, lineWidth: 0.5)
            )
        }
    }
}

/// 行：52pt，标题 15pt，右侧值 13pt
struct RowContent: View {
    let title: String
    var value: String? = nil
    var showsChevron: Bool = true

    var body: some View {
        HStack(spacing: 8) {
            Text(title)
                .font(.system(size: 15))
                .foregroundColor(Theme.ink)
            Spacer(minLength: 8)
            if let value = value {
                Text(value)
                    .font(.system(size: 13))
                    .foregroundColor(Theme.ink2)
                    .lineLimit(1)
            }
            if showsChevron {
                Image(systemName: "chevron.right")
                    .font(.system(size: 11, weight: .medium))
                    .foregroundColor(Theme.ink3)
            }
        }
        .padding(.horizontal, 14)
        .frame(height: Theme.rowHeight)
        .contentShape(Rectangle())
    }
}

/// 行之间的 1px 分隔线（左右缩进 14pt，和安卓一致）
struct RowDivider: View {
    var body: some View {
        HStack(spacing: 0) {
            Rectangle().fill(Theme.line).frame(height: 0.5).padding(.leading, 14)
        }
    }
}

// MARK: - 轻提示

/// 自绘轻提示（iOS 没有 Toast），底部上方悬一条白卡
final class ToastCenter: ObservableObject {
    @Published var text: String? = nil
    private var pending: DispatchWorkItem?

    func show(_ message: String) {
        text = message
        pending?.cancel()
        let item = DispatchWorkItem { [weak self] in
            self?.text = nil
        }
        pending = item
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.8, execute: item)
    }
}

struct ToastView: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.system(size: 14))
            .foregroundColor(Theme.ink)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(Theme.card)
            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .stroke(Theme.stroke, lineWidth: 0.5)
            )
            .shadow(color: Color.black.opacity(0.08), radius: 8, x: 0, y: 2)
    }
}
