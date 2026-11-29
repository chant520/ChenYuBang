import XCTest
@testable import ChenYuBang

/// T-P03-03：默认「按考试范围」不显示「考频 N」，仅「按考频」视图显示。
final class LibraryFrequencyTagTests: XCTestCase {
    func testOnlyFrequencyDimensionShowsTag() {
        XCTAssertFalse(LibraryDimension.scope.showsFrequencyTag)
        XCTAssertFalse(LibraryDimension.initial.showsFrequencyTag)
        XCTAssertTrue(LibraryDimension.frequency.showsFrequencyTag)
    }
}
