import CangyuTokens
import SnapshotTesting
import SwiftUI
import XCTest

@testable import ChenYuBang

/// P06 例题列表快照（开发规范第 11.1 节）：首载骨架、分页加载中、两张空态、
/// 有数据未到底 / 已到底、更新失败、读库失败，各 × 浅深。
/// 基线目录 `__Snapshots__/P06ExamplesSnapshotTests/`；新增页基线待 macOS CI 重录。
@MainActor
final class P06ExamplesSnapshotTests: XCTestCase {
    override func setUp() {
        super.setUp()
        isRecording = ProcessInfo.processInfo.environment["SNAPSHOT_RECORD"] == "1"
    }

    private func assertP06(
        _ state: P06ExamplesState,
        dark: Bool,
        file: StaticString = #filePath,
        testName: String = #function,
        line: UInt = #line
    ) {
        let view = P06ExamplesContent(
            state: state,
            actions: P06ExamplesActions(),
            colors: dark ? Tokens.dark : Tokens.light
        ).environment(\.colorScheme, dark ? .dark : .light)
        assertSnapshot(
            of: view,
            as: .image(layout: .fixed(width: 390, height: 844)),
            file: file,
            testName: testName,
            line: line
        )
    }

    private func row(_ id: String, year: Int, count: Int) -> P06ExampleItem {
        P06ExampleItem(
            id: id,
            stem: "下列各句中，加点的成语使用不恰当的一项是",
            source: "\(year) · 国考",
            region: "中央",
            questionType: "言语理解",
            idiomCount: count
        )
    }

    private func loaded(reachedEnd: Bool = false, paging: Bool = false) -> P06ExamplesState {
        var state = P06ExamplesState()
        state.loading = false
        state.items = [row("e-1", year: 2023, count: 1), row("e-2", year: 2022, count: 2)]
        state.totalCount = state.items.count
        state.reachedEnd = reachedEnd
        state.paging = paging
        return state
    }

    private func empty(total: Int) -> P06ExamplesState {
        var state = P06ExamplesState()
        state.loading = false
        state.totalCount = total
        return state
    }

    func testFirstLoadSkeletonLight() {
        assertP06(P06ExamplesState(), dark: false)
    }

    func testFirstLoadSkeletonDark() {
        assertP06(P06ExamplesState(), dark: true)
    }

    func testPagingLight() {
        assertP06(loaded(paging: true), dark: false)
    }

    func testPagingDark() {
        assertP06(loaded(paging: true), dark: true)
    }

    func testBankEmptyLight() {
        assertP06(empty(total: 0), dark: false)
    }

    func testBankEmptyDark() {
        assertP06(empty(total: 0), dark: true)
    }

    func testFilterEmptyLight() {
        assertP06(empty(total: 5), dark: false)
    }

    func testFilterEmptyDark() {
        assertP06(empty(total: 5), dark: true)
    }

    func testExamplesLight() {
        assertP06(loaded(), dark: false)
    }

    func testExamplesDark() {
        assertP06(loaded(), dark: true)
    }

    func testExamplesEndLight() {
        assertP06(loaded(reachedEnd: true), dark: false)
    }

    func testExamplesEndDark() {
        assertP06(loaded(reachedEnd: true), dark: true)
    }

    func testUpdateFailedLight() {
        var state = loaded()
        state.updateFailed = true
        assertP06(state, dark: false)
    }

    func testUpdateFailedDark() {
        var state = loaded()
        state.updateFailed = true
        assertP06(state, dark: true)
    }

    func testReadFailedLight() {
        var state = empty(total: 0)
        state.failed = true
        assertP06(state, dark: false)
    }

    func testReadFailedDark() {
        var state = empty(total: 0)
        state.failed = true
        assertP06(state, dark: true)
    }

    /// T-P06-01/02 脚注文案钉死：0 条不出现「已到末尾」，加载中优先于条数。
    func testFootnoteCopy() {
        XCTAssertEqual(P06ExamplesState().footnote, "加载中…")
        XCTAssertEqual(empty(total: 0).footnote, "共 0 条")
        XCTAssertEqual(loaded().footnote, "共 2 条 · 上拉加载更多")
        XCTAssertEqual(loaded(reachedEnd: true).footnote, "共 2 条 · 已到末尾")
        XCTAssertEqual(loaded(paging: true).footnote, "加载中…")
    }

    /// T-P06-03 搜索位禁用文案与两张空态文案。
    func testEmptyCopy() {
        XCTAssertEqual(empty(total: 0).emptyReason.title, "题库未获取，暂无例题")
        XCTAssertEqual(empty(total: 0).emptyReason.actionTitle, "调整筛选")
        XCTAssertEqual(empty(total: 5).emptyReason.title, "当前范围还没有例题")
        XCTAssertEqual(empty(total: 5).emptyReason.actionTitle, "去考试范围设置")
    }
}
