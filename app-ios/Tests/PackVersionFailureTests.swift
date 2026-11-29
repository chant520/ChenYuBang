import XCTest
@testable import ChenYuBang

/// T-P16-03：独立失败态两类原因在展示模型上可区分（标题相同、副句按 cause 取值）。
final class PackVersionFailureTests: XCTestCase {
    func testFailureCauseDefaultsToCheckAndDistinguishesDownload() {
        let check = PackVersionPresentation(
            status: .recoverableFailure,
            version: "v1.0.0",
            idiomCount: 59,
            exampleCount: 11,
            reason: "检查更新时没有连上网络"
        )
        let download = PackVersionPresentation(
            status: .recoverableFailure,
            version: "v1.0.0",
            idiomCount: 59,
            exampleCount: 11,
            reason: "下载中途中断，可重试",
            failureCause: .download
        )

        XCTAssertEqual(check.status, download.status)
        XCTAssertEqual(check.version, download.version)
        XCTAssertEqual(check.failureCause, .check)
        XCTAssertEqual(download.failureCause, .download)
        XCTAssertNotEqual(check.failureCause, download.failureCause)
    }
}
