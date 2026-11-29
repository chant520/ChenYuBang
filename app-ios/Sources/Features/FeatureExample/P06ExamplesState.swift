import CangyuData
import Foundation

/// P06 只读数据口子：页面只依赖协议，读库实现由 app 注入的 ExampleLibraryReader 承担。
public protocol ExampleBrowsing {
    func listInScope() throws -> [ExampleBrowseItem]
    func exampleCount() throws -> Int
}

extension ExampleLibraryReader: ExampleBrowsing {}

/// 进页题库检查触发点：复用已有题库版本检查，不新增联网路径。
public protocol ExamplesRefreshTrigger: Sendable {
    func onEnterExamples() async
}

public struct NoExamplesRefreshTrigger: ExamplesRefreshTrigger, Sendable {
    public init() {}
    public func onEnterExamples() async {}
}

/// 两张中性空态的文案口径（全页稿 B v2 P06 / 异常态稿 D v2 P06）：
/// 题库无例题走「题库未获取」，题库有例题但范围过滤后为空走「当前范围还没有例题」。
public enum P06EmptyReason: Equatable {
    case bankUnavailable
    case filterNoResult

    public var title: String {
        switch self {
        case .bankUnavailable: return "题库未获取，暂无例题"
        case .filterNoResult: return "当前范围还没有例题"
        }
    }

    public var detail: String {
        switch self {
        case .bankUnavailable:
            return "当前筛选条件下没有结果。联网更新题库或调整筛选后再看。"
        case .filterNoResult:
            return "例题按考试范围取，范围里没有对应的真题时这里就是空的。"
        }
    }

    public var actionTitle: String {
        switch self {
        case .bankUnavailable: return "调整筛选"
        case .filterNoResult: return "去考试范围设置"
        }
    }
}

/// P06 列表行投影：取值与 Android ExampleListItem + CListRow 一致。
public struct P06ExampleItem: Equatable, Identifiable {
    public let id: String
    public let stem: String
    public let source: String
    public let region: String
    public let questionType: String
    public let idiomCount: Int

    public init(
        id: String,
        stem: String,
        source: String,
        region: String,
        questionType: String,
        idiomCount: Int
    ) {
        self.id = id
        self.stem = stem
        self.source = source
        self.region = region
        self.questionType = questionType
        self.idiomCount = idiomCount
    }

    public init(_ row: ExampleBrowseItem) {
        id = row.id
        stem = row.stem
        source = "\(row.year) · \(row.examType)"
        region = row.region
        questionType = row.questionType
        idiomCount = row.idiomCount
    }
}

/// P06 页面状态：首载骨架 / 分页加载中 / 读库失败 / 更新失败 / 两张空态 / 脚注三态。
public struct P06ExamplesState: Equatable {
    public var items: [P06ExampleItem] = []
    public var totalCount = 0
    public var loading = true
    public var paging = false
    public var failed = false
    public var updateFailed = false
    public var reachedEnd = false

    public init() {}

    public var emptyReason: P06EmptyReason {
        totalCount == 0 ? .bankUnavailable : .filterNoResult
    }

    /// T-P06-01/02：有数据且未加载完＝「上拉加载更多」，完成后才「已到末尾」，0 条只给「共 0 条」。
    public var footnote: String {
        if loading || paging { return "加载中…" }
        if items.isEmpty { return "共 0 条" }
        let suffix = reachedEnd ? "已到末尾" : "上拉加载更多"
        return "共 \(items.count) 条 · \(suffix)"
    }

    public var canLoadMore: Bool {
        !items.isEmpty && !loading && !paging && !reachedEnd && !failed
    }
}

/// P06 视图模型：本机列表先显示，再复用已有题库检查；不新增联网路径。
@MainActor
public final class P06ExamplesViewModel: ObservableObject {
    @Published public private(set) var state = P06ExamplesState()

    private let reader: ExampleBrowsing
    private let refreshTrigger: ExamplesRefreshTrigger
    private let updateFailure: (() -> String?)?
    private var entered = false

    public init(
        reader: ExampleBrowsing,
        refreshTrigger: ExamplesRefreshTrigger = NoExamplesRefreshTrigger(),
        updateFailure: (() -> String?)? = nil
    ) {
        self.reader = reader
        self.refreshTrigger = refreshTrigger
        self.updateFailure = updateFailure
    }

    /// 首载骨架 → 本机列表 → 复用题库检查 → 无失败时重读本机数据（分页加载中）。
    public func enter() async {
        guard !entered else { return }
        entered = true
        await readLocal(showLoading: true)
        await refreshTrigger.onEnterExamples()
        if updateFailure?() == nil {
            await readLocal(showLoading: false)
        }
        state.updateFailed = updateFailure?() != nil
    }

    public func retry() async {
        await readLocal(showLoading: true)
    }

    /// 本机列表已全量在内存，上拉只确认末尾：先给「加载中」，完成才写「已到末尾」。
    public func loadMore() async {
        guard state.canLoadMore else { return }
        state.paging = true
        await Task.yield()
        state.paging = false
        state.reachedEnd = true
    }

    private func readLocal(showLoading: Bool) async {
        if showLoading {
            state.loading = true
            state.paging = false
        } else {
            state.paging = true
        }
        state.failed = false
        do {
            let rows = try reader.listInScope()
            state.items = rows.map { P06ExampleItem($0) }
            state.totalCount = try reader.exampleCount()
            state.loading = false
            state.paging = false
            state.reachedEnd = false
        } catch {
            state.items = []
            state.totalCount = 0
            state.loading = false
            state.paging = false
            state.failed = true
        }
    }
}
