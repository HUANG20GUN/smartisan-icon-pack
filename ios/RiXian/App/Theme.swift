import SwiftUI

/// 设计令牌：与安卓版逐项对齐（页面底、顶栏、白卡、橙、灰阶）
enum Theme {
    /// 页面底
    static let paper = Color(hex: 0xE0E4E7)
    /// 顶栏 / 底栏 / 状态栏
    static let bar = Color(hex: 0xF2F3F8)
    /// 白卡 / 白按钮
    static let card = Color(hex: 0xFCFDFF)
    /// 标题
    static let ink = Color(hex: 0x2B2D31)
    /// 正文
    static let body = Color(hex: 0x3A3D42)
    /// 次要文字（也是「加载中 / 失败 / 空」三态的字色）
    static let ink2 = Color(hex: 0x8A8F99)
    /// 说明文字
    static let ink3 = Color(hex: 0x9AA0AA)
    /// 橙色点睛
    static let brick = Color(hex: 0xEA7D45)
    /// 分隔线
    static let line = Color(hex: 0xDFE2E8)
    /// 卡片与按钮描边
    static let stroke = Color(hex: 0xD9DCE3)
    /// 选中的分类胶囊底（浅灰，不是橙）
    static let chipSel = Color(hex: 0xEFF0F4)
    /// 底栏未选中圆面
    static let tabOff = Color(hex: 0xECEEF2)
    /// 底栏选中圆渐变
    static let tabA = Color(hex: 0xEE9F52)
    static let tabB = Color(hex: 0xCF6D46)
    /// 图片占位底
    static let placeholder = Color(hex: 0xD9DCE3)

    /// 壁纸格：安卓是 121×182dp，图片高宽比固定，加载前后不跳
    static let wallpaperRatio: CGFloat = 182.0 / 121.0
    /// 一行高度
    static let rowHeight: CGFloat = 52
    /// 顶栏高度
    static let barHeight: CGFloat = 52
    /// 底栏总高
    static let tabbarHeight: CGFloat = 62
}

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255.0,
            green: Double((hex >> 8) & 0xFF) / 255.0,
            blue: Double(hex & 0xFF) / 255.0,
            opacity: alpha
        )
    }
}

extension View {
    /// 白卡：6pt 圆角、1px 描边、微投影
    func cardStyle(radius: CGFloat = 6) -> some View {
        self
            .background(Theme.card)
            .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: radius, style: .continuous)
                    .stroke(Theme.stroke, lineWidth: 0.5)
            )
            .shadow(color: Color.black.opacity(0.05), radius: 3, x: 0, y: 1)
    }

    /// 1px 分隔线
    func hairline(_ color: Color = Theme.line) -> some View {
        overlay(alignment: .bottom) {
            Rectangle().fill(color).frame(height: 0.5)
        }
    }

    /// 整屏左右内边距：14pt（与安卓一致）
    func pagePadding() -> some View {
        padding(.horizontal, 14)
    }
}
