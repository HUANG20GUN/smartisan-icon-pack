import SwiftUI

enum Texts {
    /// 与安卓版关于页「设计说明」同一段原文
    static let design = """
    细红线，致敬锤子科技与且听的设计语言。浅灰底、白卡片、橙色只做点睛，克制、细致、不打扰。图标、壁纸、铃声，都是那个时代留下的好东西，收在这里，慢慢用。
    """

    /// iOS 没有图标包机制，这里换成快捷指令的做法（安卓那份 Nova 文案在 iOS 上没有对应入口）
    static let guide = """
    ① 打开「快捷指令」App，新建一个快捷指令
    ② 添加动作「打开 App」，选中要换图标的那个应用
    ③ 点右上角分享 →「添加到主屏幕」，在名称和图标处选一张本 App 保存到相册的图
    ④ 原来的应用可以留在资源库，用新图标从主屏幕打开

    系统限制：通知、状态栏、多任务里的小图标由系统绘制，换不了；iOS 也没有「一键套用图标包」的机制，只能一个个用快捷指令做。
    """

    static let source = """
    图标：取自锤子科技 Smartisan OS 图标资源，共 2171 枚，192×192 WebP，收录应用名、别名与包名，可直接搜索。

    壁纸：120 张，含锤子官方壁纸与「历史上的今天」系列，按人物 / 科技 / 历史 / 文艺 / 苹果 / 风景分类；在线部分沿用锤子官方壁纸接口，图源包括 Smartisan、纹理与材质、壁纸摄影大赛精选、Unsplash、Pexels、Fancycrave、Magdeleine、Snapwiresnaps、Memento。

    铃声：43 首，取自 Smartisan OS 来电、通知、闹钟铃声，mp3 原文件打包。

    以上素材版权归原作者与锤子科技所有，本 App 只做收藏与整理，不用于商业用途。
    """

    static let aboutFooter = "细红线 iOS 版 · 1.0.0\n个人收藏用途，非官方应用"
}

struct TextPageView: View {
    let title: String
    let body_: String

    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(spacing: 0) {
            TopBar(title: title, onBack: { dismiss() })

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(body_)
                        .font(.system(size: 14))
                        .foregroundColor(Theme.body)
                        .lineSpacing(7)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(16)
                }
                .background(Theme.card)
                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .stroke(Theme.stroke, lineWidth: 0.5)
                )
                .padding(.horizontal, 14)
                .padding(.top, 14)
                .padding(.bottom, 24)
            }
        }
        .background(Theme.paper)
    }
}
