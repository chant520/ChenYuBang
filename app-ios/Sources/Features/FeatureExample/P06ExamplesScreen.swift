import CangyuData
import CangyuDesignSystem
import CangyuTokens
import SwiftUI

/// P06 页面回调口子：重试、上拉确认末尾、题库版本、考试范围、例题详情。
public struct P06ExamplesActions {
    public let onRetry: () -> Void
    public let onLoadMore: () -> Void
    public let onOpenPack: () -> Void
    public let onOpenScope: () -> Void
    public let onOpenExample: (String) -> Void

    public init(
        onRetry: @escaping () -> Void = {},
        onLoadMore: @escaping () -> Void = {},
        onOpenPack: @escaping () -> Void = {},
        onOpenScope: @escaping () -> Void = {},
        onOpenExample: @escaping (String) -> Void = { _ in }
    ) {
        self.onRetry = onRetry
        self.onLoadMore = onLoadMore
        self.onOpenPack = onOpenPack
        self.onOpenScope = onOpenScope
        self.onOpenExample = onOpenExample
    }
}

/// P06 纯渲染层：顶栏禁用搜索位 + 筛选预留卡 + 提示条 + 三态列表 + 状态脚注。
/// colors 由外部注入，便于快照测试在浅深两套 token 下逐帧比对。
public struct P06ExamplesContent: View {
    private static let skeletonRowCount = 3

    private let state: P06ExamplesState
    private let actions: P06ExamplesActions
    private let colors: TokenColors

    public init(state: P06ExamplesState, actions: P06ExamplesActions, colors: TokenColors) {
        self.state = state
        self.actions = actions
        self.colors = colors
    }

    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Tokens.Space.block) {
                header
                filterCard
                notices
                listArea
                footnote
                loadMoreSentinel
            }
            .padding(.horizontal, Tokens.Space.pageX)
            .padding(.top, Tokens.Space.contentTop)
            .padding(.bottom, Tokens.Space.fabBottom)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(colors.page)
    }

    private var header: some View {
        HStack(spacing: 0) {
            Text("例题")
                .font(.system(size: Tokens.Font.n20, weight: .semibold))
                .foregroundStyle(colors.text)
                .accessibilityAddTraits(.isHeader)
            Spacer(minLength: 0)
            disabledSearch
        }
    }

    /// T-P06-03：搜索为进阶预留位，图标用 disfg 表达可见禁用态，不接跳转。
    private var disabledSearch: some View {
        Button(action: {}, label: {
            CIcon(.search, size: Tokens.Icon.n21, strokeWidth: 1.8, color: colors.disfg)
                .frame(width: Tokens.Space.hitMin, height: Tokens.Space.hitMin)
                .contentShape(Rectangle())
        })
        .buttonStyle(CPressDimStyle())
        .disabled(true)
        .accessibilityLabel("搜索（进阶预留，暂不可用）")
        .accessibilityAddTraits(.notEnabled)
    }

    private var filterCard: some View {
        CCard {
            HStack(spacing: Tokens.Space.lmetaGap) {
                Text("筛选：考试类型 / 年份 / 题型 / 是否做过")
                    .font(.system(size: Tokens.Font.n12))
                    .foregroundStyle(colors.text3)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                CTag(text: "进阶", style: .disabled)
            }
        }
    }

    @ViewBuilder
    private var notices: some View {
        if state.updateFailed {
            CBar(
                kind: .warn,
                title: "题库更新失败，\n当前题库仍可离线浏览",
                subtitle: "请到题库版本页手动重试。",
                actionTitle: "去题库版本",
                onAction: actions.onOpenPack
            )
        }
        if state.failed {
            CBar(
                kind: .warn,
                title: "例题读取失败，请重试",
                subtitle: "重试只重新读取本机数据。",
                actionTitle: "重试",
                onAction: actions.onRetry
            )
        }
    }

    @ViewBuilder
    private var listArea: some View {
        if state.failed {
            EmptyView()
        } else if state.loading {
            skeletonRows
        } else if state.items.isEmpty {
            CEmptyState(
                title: state.emptyReason.title,
                description: state.emptyReason.detail,
                actionTitle: state.emptyReason.actionTitle,
                onAction: actions.onOpenScope
            )
        } else {
            exampleList
        }
    }

    private var skeletonRows: some View {
        VStack(alignment: .leading, spacing: Tokens.Space.block) {
            ForEach(0..<Self.skeletonRowCount, id: \.self) { _ in
                CImagePlaceholder(kind: .skeleton, height: Tokens.Space.hitMin)
            }
        }
    }

    private var exampleList: some View {
        CList {
            ForEach(state.items) { item in
                CListRow(
                    name: item.source,
                    pinyin: item.region.isEmpty ? item.questionType : item.region,
                    sub: item.stem,
                    action: { actions.onOpenExample(item.id) },
                    showsDivider: false,
                    meta: { CTag(text: item.questionType, style: .solid) },
                    trailing: { Text("\(item.idiomCount) 个成语") }
                )
            }
        }
    }

    private var footnote: some View {
        Text(state.footnote)
            .font(.system(size: Tokens.Font.n12))
            .foregroundStyle(colors.text3)
            .frame(maxWidth: .infinity, alignment: .center)
            .accessibilityLabel("列表脚注：\(state.footnote)")
    }

    @ViewBuilder
    private var loadMoreSentinel: some View {
        if state.canLoadMore {
            Color.clear
                .frame(height: 1)
                .onAppear { actions.onLoadMore() }
        }
    }
}

/// P06 屏幕层：注入本机读库口子与已有题库检查触发点，保留页面状态与滚动位置。
public struct P06ExamplesScreen: View {
    @Environment(\.colorScheme) private var colorScheme
    @StateObject private var model: P06ExamplesViewModel

    private let externalActions: P06ExamplesActions
    private let isActive: Bool

    @MainActor
    public init(
        reader: ExampleBrowsing,
        refreshTrigger: ExamplesRefreshTrigger? = nil,
        updateFailure: (() -> String?)? = nil,
        onOpenPack: @escaping () -> Void,
        onOpenScope: @escaping () -> Void,
        onOpenExample: @escaping (String) -> Void,
        isActive: Bool = true
    ) {
        _model = StateObject(
            wrappedValue: P06ExamplesViewModel(
                reader: reader,
                refreshTrigger: refreshTrigger ?? NoExamplesRefreshTrigger(),
                updateFailure: updateFailure
            )
        )
        externalActions = P06ExamplesActions(
            onOpenPack: onOpenPack,
            onOpenScope: onOpenScope,
            onOpenExample: onOpenExample
        )
        self.isActive = isActive
    }

    public var body: some View {
        let actions = P06ExamplesActions(
            onRetry: { Task { await model.retry() } },
            onLoadMore: { Task { await model.loadMore() } },
            onOpenPack: externalActions.onOpenPack,
            onOpenScope: externalActions.onOpenScope,
            onOpenExample: externalActions.onOpenExample
        )
        P06ExamplesContent(
            state: model.state,
            actions: actions,
            colors: CangyuTheme.colors(for: colorScheme)
        )
        .task(id: isActive) {
            if isActive { await model.enter() }
        }
    }
}
