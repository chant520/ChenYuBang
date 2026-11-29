import CangyuData
import XCTest
@testable import ChenYuBang

/// 进页题库检查触发点迁移：原 RoutePlaceholderPage.packUpdateTaskID 断言改为 P06ExamplesViewModel.enter()。
@MainActor
final class PackUpdateTriggerTests: XCTestCase {
    private final class StubReader: ExampleBrowsing {
        var rows: [ExampleBrowseItem]
        init(rows: [ExampleBrowseItem] = []) { self.rows = rows }
        func listInScope() throws -> [ExampleBrowseItem] { rows }
        func exampleCount() throws -> Int { rows.count }
    }

    private final class CountingRefreshTrigger: ExamplesRefreshTrigger, @unchecked Sendable {
        private(set) var calls = 0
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

    func testEnterTriggersCheckOnceAndNeverRepeats() async {
        let trigger = CountingRefreshTrigger()
        let model = P06ExamplesViewModel(reader: StubReader(), refreshTrigger: trigger)
        await model.enter()
        XCTAssertEqual(trigger.calls, 1)
        await model.enter()
        XCTAssertEqual(trigger.calls, 1)
    }

    func testCheckFailureShowsUpdateHintAndKeepsLocalRows() async {
        let trigger = CountingRefreshTrigger()
        let model = P06ExamplesViewModel(
            reader: StubReader(rows: [row("e-1")]),
            refreshTrigger: trigger,
            updateFailure: { "检查更新失败" }
        )
        await model.enter()
        XCTAssertEqual(trigger.calls, 1)
        XCTAssertTrue(model.state.updateFailed)
        XCTAssertFalse(model.state.failed)
        XCTAssertEqual(model.state.items.map(\.id), ["e-1"])
    }
}
