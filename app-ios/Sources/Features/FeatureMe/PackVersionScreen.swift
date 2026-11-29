import CangyuData
import CangyuDesignSystem
import CangyuTokens
import SwiftUI

public struct PackVersionScreen: View {
    @Environment(\.colorScheme) private var colorScheme

    private let presentation: PackVersionPresentation
    private let onBack: () -> Void
    private let onRetry: () -> Void
    private let onContinueOffline: () -> Void
    private let onOpenLibrary: () -> Void

    public init(pack: ValidatedPack, onBack: @escaping () -> Void) {
        presentation = .builtin(pack)
        self.onBack = onBack
        onRetry = {}
        onContinueOffline = {}
        onOpenLibrary = {}
    }

    init(presentation: PackVersionPresentation, onBack: @escaping () -> Void = {},
         onRetry: @escaping () -> Void = {}, onContinueOffline: @escaping () -> Void = {},
         onOpenLibrary: @escaping () -> Void = {}) {
        self.presentation = presentation
        self.onBack = onBack
        self.onRetry = onRetry
        self.onContinueOffline = onContinueOffline
        self.onOpenLibrary = onOpenLibrary
    }

    public var body: some View {
        let colors = CangyuTheme.colors(for: colorScheme)
        ScrollView {
            VStack(alignment: .leading, spacing: Tokens.Space.block) {
                HStack(spacing: Tokens.Space.lt1Gap) {
                    Button(action: onBack) {
                        CIcon(.back, size: Tokens.Icon.n21, strokeWidth: 1.8, color: colors.text)
                    }
                    .buttonStyle(.plain)
                    // 21pt 返回图标透明命中区外扩到 ≥44pt（规范 7.4）。
                    .contentShape(Rectangle().inset(by: -12))
                    .accessibilityLabel("返回")
                    Text(presentation.status == .recoverableFailure ? "题库更新失败" : "题库版本与更新")
                        .font(.system(size: Tokens.Font.n20, weight: .semibold))
                        .foregroundStyle(colors.text)
                        .accessibilityAddTraits(.isHeader)
                }

                // T-P16-03：独立失败态屏，标题相同、副句区分两类原因、三条可点退路。
                if presentation.status == .recoverableFailure {
                    failureScreen(colors)
                } else {
                    if presentation.version == Phase4Copy.testVersion {
                        mockVersionBlock(colors)
                    } else {
                        builtinVersionBlock(colors)
                    }
                    updateArea()

                    Text("每次进入成语库页或例题页时自动尝试拉取一次；失败后可在本页重试或继续离线使用。")
                        .font(.system(size: Tokens.Font.n14))
                        .cLineHeight(1.65, size: Tokens.Font.n14)
                        .foregroundStyle(colors.text3)
                    Text("随安装包内置的题库作离线底座，联网获取成功即更新、失败回落内置包（版本号不变、可重试）；内置包也没有时才用标注 TEST 的 mock 兜底。")
                        .font(.system(size: Tokens.Font.n14))
                        .cLineHeight(1.65, size: Tokens.Font.n14)
                        .foregroundStyle(colors.text3)
                    Text("联网只用于获取/更新题库内容，不改动本机学习记录。")
                        .font(.system(size: Tokens.Font.n14))
                        .cLineHeight(1.65, size: Tokens.Font.n14)
                        .foregroundStyle(colors.text3)
                    if presentation.status == .builtin || presentation.status == .offline {
                        Text(Phase4Copy.offlineNotice)
                            .font(.system(size: Tokens.Font.n13))
                            .foregroundStyle(colors.text3)
                    }
                }
            }
            .padding(.horizontal, Tokens.Space.pageX)
            .padding(.vertical, Tokens.Space.contentTop)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(colors.page)
    }

    private func builtinVersionBlock(_ colors: TokenColors) -> some View {
        VStack(alignment: .leading, spacing: Tokens.Space.block) {
            CCard {
                CLabel("当前题库版本")
                Text(presentation.version)
                    .font(.system(size: Tokens.Font.n30, weight: .bold))
                    .foregroundStyle(colors.head)
                    .padding(.top, Tokens.Space.lmetaTop)
                Text("当前已安装版本，可离线使用")
                    .font(.system(size: Tokens.Font.n13))
                    .cLineHeight(1.65, size: Tokens.Font.n13)
                    .foregroundStyle(colors.text3)
                    .padding(.top, Tokens.Space.lsubTop)
            }

            CCard {
                CLabel("收录说明")
                (Text("成语 ") + Text(formatted(presentation.idiomCount)).bold()
                    + Text(" 条 · 真题 ") + Text(formatted(presentation.exampleCount)).bold() + Text(" 条"))
                    .font(.system(size: Tokens.Font.n13))
                    .cLineHeight(1.7, size: Tokens.Font.n13)
                    .foregroundStyle(colors.text2)
                    .padding(.top, Tokens.Space.lmetaTop)
                Text("覆盖国考 / 省考 / 事业编，按范围筛选后可用的条数会随之变化。")
                    .font(.system(size: Tokens.Font.n13))
                    .cLineHeight(1.7, size: Tokens.Font.n13)
                    .foregroundStyle(colors.text2)
                    .padding(.top, Tokens.Space.lsubTop)
                Text("条数为排版示意，实际以题库定稿为准。")
                    .font(.system(size: Tokens.Font.n13))
                    .cLineHeight(1.65, size: Tokens.Font.n13)
                    .foregroundStyle(colors.text3)
                    .padding(.top, Tokens.Space.lsubTop)
            }
        }
    }

    private func mockVersionBlock(_ colors: TokenColors) -> some View {
        CCard {
            CLabel("当前题库版本")
            Text(Phase4Copy.testVersion)
                .font(.system(size: Tokens.Font.n30, weight: .bold))
                .foregroundStyle(colors.head)
                .padding(.top, Tokens.Space.lmetaTop)
            Text("成语 \(formatted(presentation.idiomCount)) 条 · 真题 \(formatted(presentation.exampleCount)) 条")
                .font(.system(size: Tokens.Font.n13))
                .foregroundStyle(colors.text2)
                .padding(.top, Tokens.Space.lsubTop)
            Text("题库未获取成功")
                .font(.system(size: Tokens.Font.n13))
                .cLineHeight(1.65, size: Tokens.Font.n13)
                .foregroundStyle(colors.text3)
                .padding(.top, Tokens.Space.lsubTop)
        }
    }

    @ViewBuilder
    /// C v2 唯一独立失败态：同一标题、副句区分检查失败 / 下载中断、三条退路各自有去向。
    private func failureScreen(_ colors: TokenColors) -> some View {
        VStack(alignment: .leading, spacing: Tokens.Space.block) {
            CCard {
                Text("题库更新失败")
                    .font(.system(size: Tokens.Font.n20, weight: .bold))
                    .foregroundStyle(colors.head)
                Text(presentation.failureCause == .download
                     ? "下载中途中断，可重试"
                     : "检查更新时没有连上网络")
                    .font(.system(size: Tokens.Font.n14))
                    .foregroundStyle(colors.text2)
                    .padding(.top, Tokens.Space.lsubTop)
            }
            CBar(kind: .warn, title: "版本号不变，本机题库照常可用",
                 subtitle: "失败只影响这次更新，学习记录未被改动。")
            CButton(text: "重试", action: onRetry)
            HStack(spacing: Tokens.Space.lt1Gap) {
                CButton(text: "查看当前题库", variant: .ghost, action: onOpenLibrary)
                CButton(text: "返回", variant: .ghost, action: onBack)
            }
        }
    }

    @ViewBuilder
    private func updateArea() -> some View {
        switch presentation.status {
        case .builtin, .offline:
            CButton(text: "检查题库更新", action: onRetry)
            Text("手动重试入口")
                .font(.system(size: Tokens.Font.n12))
                .foregroundStyle(CangyuTheme.colors(for: colorScheme).text3)
            CCard {
                HStack {
                    CLabel("更新状态")
                    Spacer()
                    CTag(text: "离线可用")
                }
                Text("当前已安装题库可离线使用；检查失败不会改变版本号。")
                    .font(.system(size: Tokens.Font.n14))
                    .cLineHeight(1.65, size: Tokens.Font.n14)
                    .foregroundStyle(CangyuTheme.colors(for: colorScheme).text3)
                    .padding(.top, Tokens.Space.lsubTop)
            }
        case .upToDate:
            CButton(text: "检查题库更新", action: onRetry)
            Text("手动重试入口")
                .font(.system(size: Tokens.Font.n12))
                .foregroundStyle(CangyuTheme.colors(for: colorScheme).text3)
            CCard {
                HStack {
                    CLabel("更新状态")
                    Spacer()
                    CTag(text: "已是最新版本")
                }
                Text("失败时会在这里显示「检查失败，请检查网络后重试」，版本号不变，可点重试。")
                    .font(.system(size: Tokens.Font.n14))
                    .cLineHeight(1.65, size: Tokens.Font.n14)
                    .foregroundStyle(CangyuTheme.colors(for: colorScheme).text3)
                    .padding(.top, Tokens.Space.lsubTop)
            }
        case .checking:
            CButton(text: Phase4Copy.checkingUpdate, loading: true) {}
        case .downloading:
            CButton(text: Phase4Copy.downloadingUpdate(presentation.progress), loading: true) {}
        case .updated:
            CLabel("更新状态")
            CTag(text: Phase4Copy.updateComplete)
            CButton(text: "检查题库更新", action: onRetry)
            Text("手动重试入口")
                .font(.system(size: Tokens.Font.n12))
                .foregroundStyle(CangyuTheme.colors(for: colorScheme).text3)
        case .recoverableFailure:
            CBar(kind: .warn, title: presentation.reason ?? "检查失败，请检查网络后重试",
                 subtitle: "当前版本号不变，仍是 \(presentation.version)；题库本身可离线继续用。")
            HStack(spacing: Tokens.Space.lt1Gap) {
                CButton(text: "重试", action: onRetry)
                CButton(text: Phase4Copy.continueOffline, variant: .ghost, action: onContinueOffline)
            }
        case .mock:
            CButton(text: "重试", action: onRetry)
        }
    }

    private func formatted(_ value: Int) -> String {
        NumberFormatter.localizedString(from: NSNumber(value: value), number: .decimal)
    }
}
