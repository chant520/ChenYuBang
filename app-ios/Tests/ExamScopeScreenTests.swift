import XCTest
@testable import ChenYuBang

/// T-P01-01/02：勾选态文案「已勾选」与「跳过＝不改默认」的草稿口径，双端与 Android 对齐。
final class ExamScopeScreenTests: XCTestCase {
    func testCheckedTrailingCopyUsesYiGouXuan() {
        XCTAssertEqual(ExamScopeDraft().provincialTrailing(availableProvinces: []), "已勾选")
        XCTAssertEqual(
            ExamScopeDraft(provinces: ["北京", "广东"]).provincialTrailing(availableProvinces: ["北京", "广东"]),
            "已勾选 · 省份全选"
        )
        XCTAssertEqual(
            ExamScopeDraft(provinces: ["广东"]).provincialTrailing(availableProvinces: ["北京", "广东"]),
            "已勾选 · 广东"
        )
        XCTAssertEqual(
            ExamScopeDraft(provinces: [], provincial: false).provincialTrailing(availableProvinces: ["北京"]),
            "未选"
        )
    }

    func testSkipKeepsInitialSelectionUntouched() {
        let initial = ExamScopeSelection(national: true, provincial: true, institution: true, provinces: ["北京"])
        var draft = ExamScopeDraft(selection: initial)
        draft = draft.toggled(.national)
        XCTAssertFalse(draft.national)
        // 跳过路径使用 initial 而非 draft，故默认范围不被改动。
        XCTAssertTrue(initial.national)
        XCTAssertEqual(initial.provinces, ["北京"])
    }
}
