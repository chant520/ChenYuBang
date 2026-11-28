import XCTest
import SnapshotTesting
import SwiftUI
import CangyuData
import CangyuTokens
@testable import ChenYuBang

/// P21 保存成功快照：单归属 / 多归属 × 浅深，基线目录 __Snapshots__/P21DoneSnapshotTests/。
@MainActor
final class P21DoneSnapshotTests: XCTestCase {
    override func setUp() {
        super.setUp()
        isRecording = ProcessInfo.processInfo.environment["SNAPSHOT_RECORD"] == "1"
    }

    private func assertP21(
        idioms: [SavedIdiom],
        isMistake: Bool = true,
        dark: Bool,
        file: StaticString = #filePath,
        testName: String = #function,
        line: UInt = #line
    ) {
        let view = P21DoneScreen(
            idioms: idioms,
            isMistake: isMistake,
            onOpenIdiom: { _ in },
            onOpenMistakes: {},
            onContinue: {}
        )
        .environment(\.colorScheme, dark ? .dark : .light)
        assertSnapshot(
            of: view,
            as: .image(layout: .fixed(width: 390, height: 844)),
            file: file,
            testName: testName,
            line: line
        )
    }

    private var single: [SavedIdiom] {
        [SavedIdiom(id: "idiom-anbu", word: "按部就班")]
    }

    private var multiple: [SavedIdiom] {
        [
            SavedIdiom(id: "idiom-anbu", word: "按部就班"),
            SavedIdiom(id: "idiom-moshou", word: "墨守成规")
        ]
    }

    func testSingleLight() {
        assertP21(idioms: single, dark: false)
    }

    func testSingleDark() {
        assertP21(idioms: single, dark: true)
    }

    func testMultipleLight() {
        assertP21(idioms: multiple, dark: false)
    }

    func testMultipleDark() {
        assertP21(idioms: multiple, dark: true)
    }

    /// #71 C09：未标错不进错题本，新增两帧钉住「去错题本」隐藏。
    func testUnmarkedSingleLight() {
        assertP21(idioms: single, isMistake: false, dark: false)
    }

    func testUnmarkedSingleDark() {
        assertP21(idioms: single, isMistake: false, dark: true)
    }

    /// #71 C09：归属文案——单归属原句、多归属「等 N 个成语」。
    func testOwnershipCopyMatchesApprovedWording() {
        XCTAssertEqual(P21DoneScreen.ownershipText(for: single), "这道题归到了 按部就班 下")
        XCTAssertEqual(P21DoneScreen.ownershipText(for: multiple), "归到了 按部就班 等 2 个成语下")
    }

    /// 文案断言：归属轻提示逐字按 2026-11-29 拍板口径。
    func testOwnershipHintCopyMatchesApprovedWording() {
        XCTAssertEqual(P21DoneScreen.ownershipHint, "在成语详情里可随时增删这道题的归属")
    }
}
