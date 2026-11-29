import CangyuData
import GRDB
import XCTest
@testable import ChenYuBang

/// P06 读库 SQL、状态脚注与视图模型行为：对齐 Android P06ExamplesViewModelTest。
final class P06ExamplesModelTests: XCTestCase {
    private enum TestError: Error {
        case read
    }

    private final class StubReader: ExampleBrowsing {
        var rows: [ExampleBrowseItem]
        var total: Int
        var fail: Bool

        init(rows: [ExampleBrowseItem] = [], total: Int = 0, fail: Bool = false) {
            self.rows = rows
            self.total = total
            self.fail = fail
        }

        func listInScope() throws -> [ExampleBrowseItem] {
            if fail { throw TestError.read }
            return rows
        }

        func exampleCount() throws -> Int {
            total
        }
    }

    private final class StubRefresh: ExamplesRefreshTrigger, @unchecked Sendable {
        var calls = 0
        var fail = false

        func onEnterExamples() async {
            calls += 1
        }
    }

    private func row(_ id: String) -> ExampleBrowseItem {
        ExampleBrowseItem(
            id: id,
            stem: "做事不可墨守成规。",
            year: 2023,
            examType: "国考",
            region: "中央",
            questionType: "言语理解",
            idiomCount: 2
        )
    }

    func testFootnoteFollowsState() {
        var state = P06ExamplesState()
        XCTAssertEqual(state.footnote, "加载中…")
        state.loading = false
        XCTAssertEqual(state.footnote, "共 0 条")
        state.items = [P06ExampleItem(row("e-1"))]
        XCTAssertEqual(state.footnote, "共 1 条 · 上拉加载更多")
        state.reachedEnd = true
        XCTAssertEqual(state.footnote, "共 1 条 · 已到末尾")
        state.paging = true
        XCTAssertEqual(state.footnote, "加载中…")
    }

    func testEmptyReasonSplitByBankItems() {
        var state = P06ExamplesState()
        state.loading = false
        XCTAssertEqual(state.emptyReason, .bankUnavailable)
        state.totalCount = 4
        XCTAssertEqual(state.emptyReason, .filterNoResult)
    }

    @MainActor
    func testEnterLoadsLocalRowsAndChecksOnce() async {
        let reader = StubReader(rows: [row("e-1")], total: 1)
        let refresh = StubRefresh()
        let model = P06ExamplesViewModel(reader: reader, refreshTrigger: refresh)
        await model.enter()
        await model.enter()
        XCTAssertEqual(refresh.calls, 1)
        XCTAssertEqual(model.state.items.map(\.id), ["e-1"])
        XCTAssertEqual(model.state.items.first?.source, "2023 · 国考")
        XCTAssertFalse(model.state.loading)
        XCTAssertFalse(model.state.failed)
        XCTAssertFalse(model.state.updateFailed)
    }

    @MainActor
    func testBankEmptyUsesBankCopy() async {
        let model = P06ExamplesViewModel(reader: StubReader())
        await model.enter()
        XCTAssertEqual(model.state.emptyReason, .bankUnavailable)
        XCTAssertEqual(model.state.footnote, "共 0 条")
    }

    @MainActor
    func testFilterEmptyUsesScopeCopy() async {
        let model = P06ExamplesViewModel(reader: StubReader(total: 7))
        await model.enter()
        XCTAssertEqual(model.state.emptyReason, .filterNoResult)
        XCTAssertEqual(model.state.emptyReason.actionTitle, "去考试范围设置")
    }

    @MainActor
    func testReadFailureShowsRetryBar() async {
        let model = P06ExamplesViewModel(reader: StubReader(fail: true))
        await model.enter()
        XCTAssertTrue(model.state.failed)
        XCTAssertTrue(model.state.items.isEmpty)
        XCTAssertFalse(model.state.loading)
    }

    @MainActor
    func testUpdateFailureKeepsLocalRows() async {
        let refresh = StubRefresh()
        refresh.fail = true
        let model = P06ExamplesViewModel(
            reader: StubReader(rows: [row("e-1")], total: 1),
            refreshTrigger: refresh,
            updateFailure: { refresh.fail ? "检查更新失败" : nil }
        )
        await model.enter()
        XCTAssertTrue(model.state.updateFailed)
        XCTAssertFalse(model.state.failed)
        XCTAssertEqual(model.state.items.map(\.id), ["e-1"])
    }

    @MainActor
    func testLoadMoreMarksEndAfterPaging() async {
        let model = P06ExamplesViewModel(reader: StubReader(rows: [row("e-1")], total: 1))
        await model.enter()
        XCTAssertEqual(model.state.footnote, "共 1 条 · 上拉加载更多")
        await model.loadMore()
        XCTAssertTrue(model.state.reachedEnd)
        XCTAssertEqual(model.state.footnote, "共 1 条 · 已到末尾")
        await model.loadMore()
        XCTAssertFalse(model.state.paging)
    }

    func testReaderListsOnlyScopedExamplesWithCounts() throws {
        let queue = try DatabaseQueue()
        try ChenYuBangDatabase.makeMigrator().migrate(queue)
        try queue.write { db in
            try db.execute(sql: """
                INSERT INTO idiom
                    (id, word, pinyin, initials, sense, origin, color, pitfalls, synonyms, antonyms, frequency)
                VALUES ('i-1', '按部就班', 'anbujiuban', 'abjb', '释义', NULL, '中', '[]', '[]', '[]', 1)
                """)
            try db.execute(sql: "INSERT INTO idiom_scope (idiomId, scopeId) VALUES ('i-1', 's-1')")
        }
        try insertExample("e-old", year: 2021, in: queue)
        try insertExample("e-new", year: 2023, in: queue)
        try insertExample("e-out", year: 2024, in: queue)
        try queue.write { db in
            for id in ["e-old", "e-new"] {
                try db.execute(
                    sql: "INSERT INTO example_idiom (exampleId, idiomId) VALUES (?, 'i-1')",
                    arguments: [id]
                )
            }
        }
        let reader = ExampleLibraryReader(queue: queue)
        let rows = try reader.listInScope()
        XCTAssertEqual(rows.map(\.id), ["e-new", "e-old"])
        XCTAssertEqual(rows.map(\.idiomCount), [1, 1])
        XCTAssertEqual(try reader.exampleCount(), 3)
    }

    private func insertExample(_ id: String, year: Int, in queue: DatabaseQueue) throws {
        try queue.write { db in
            try db.execute(
                sql: """
                    INSERT INTO example
                        (id, stem, optionA, optionB, optionC, optionD, answer, explain,
                         examType, year, region, questionType, imagePath)
                    VALUES (?, '题干', 'A', 'B', 'C', 'D', 'A', '解析', '国考', ?, '中央', '言语理解', NULL)
                    """,
                arguments: [id, year]
            )
        }
    }
}
