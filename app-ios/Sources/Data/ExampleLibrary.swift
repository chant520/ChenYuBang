import Foundation
import GRDB

/// example 表记录（信息架构 v1.4 P07；字段对齐规范 §4.1）。imagePath 可为空。
public struct ExampleRecord: FetchableRecord, Decodable, Equatable, Sendable {
    public let id: String
    public let stem: String
    public let optionA: String
    public let optionB: String
    public let optionC: String
    public let optionD: String
    public let answer: String
    public let explain: String
    public let examType: String
    public let year: Int
    public let region: String
    public let questionType: String
    public let imagePath: String?
}

/// P06 列表行：example 主表字段 + 关联成语数，口径与 Android ExampleDao.listInScope 一致。
public struct ExampleBrowseItem: Equatable, Sendable, Identifiable, FetchableRecord {
    public let id: String
    public let stem: String
    public let year: Int
    public let examType: String
    public let region: String
    public let questionType: String
    public let idiomCount: Int

    public init(
        id: String,
        stem: String,
        year: Int,
        examType: String,
        region: String,
        questionType: String,
        idiomCount: Int
    ) {
        self.id = id
        self.stem = stem
        self.year = year
        self.examType = examType
        self.region = region
        self.questionType = questionType
        self.idiomCount = idiomCount
    }

    public init(row: Row) throws {
        id = row["id"]
        stem = row["stem"]
        year = row["year"]
        examType = row["examType"]
        region = row["region"]
        questionType = row["questionType"]
        idiomCount = row["idiomCount"]
    }
}

/// 成语 id + 词（P07 文本高亮扫描用）；普通 POJO，非业务表记录。
public struct IdiomWordRef: FetchableRecord, Decodable, Equatable, Sendable {
    public let id: String
    public let word: String

    public init(id: String, word: String) {
        self.id = id
        self.word = word
    }
}

/// example / example_idiom 只读查询（P07 详情与关联成语；B3 一题多成语）。
/// 只读：不改表结构、不写任何用户表。
public enum ExampleLibrary {
    /// 按 uuid 取例题完整行，缺行返回 nil。
    public static func detail(_ db: Database, id: String) throws -> ExampleRecord? {
        try ExampleRecord.fetchOne(db, sql: "SELECT * FROM example WHERE id = ?", arguments: [id])
    }

    /// 该题关联的全部成语 id，按 idiomId 升序（与 Android ExampleDao.listByExample 同口径）。
    public static func relatedIdiomIDs(_ db: Database, exampleID: String) throws -> [String] {
        try String.fetchAll(
            db,
            sql: "SELECT idiomId FROM example_idiom WHERE exampleId = ? ORDER BY idiomId",
            arguments: [exampleID]
        )
    }

    /// 全量成语词表（id + word），供题干 / 选项 / 解析的成语高亮扫描。
    public static func idiomWords(_ db: Database) throws -> [IdiomWordRef] {
        try IdiomWordRef.fetchAll(db, sql: "SELECT id, word FROM idiom")
    }

    /// P06 例题列表：仅取范围（idiom_scope）内成语关联的真题，并带回关联成语数。
    /// SQL 与 Android ExampleDao.listInScope 同口径，只读不改表。
    public static func browseInScope(_ db: Database) throws -> [ExampleBrowseItem] {
        try ExampleBrowseItem.fetchAll(db, sql: """
            SELECT example.id, example.stem, example.year, example.examType, example.region,
                   example.questionType, COUNT(example_idiom.idiomId) AS idiomCount
            FROM example
            LEFT JOIN example_idiom ON example.id = example_idiom.exampleId
            WHERE EXISTS (
                SELECT 1 FROM example_idiom AS scoped
                JOIN idiom_scope ON scoped.idiomId = idiom_scope.idiomId
                WHERE scoped.exampleId = example.id
            )
            GROUP BY example.id
            ORDER BY example.year DESC, example.id
            """)
    }

    /// 题库内例题总数（判「题库未获取」与「筛选无结果」两张空态）。
    public static func exampleCount(_ db: Database) throws -> Int {
        try Int.fetchOne(db, sql: "SELECT COUNT(*) FROM example") ?? 0
    }

    /// 某成语关联的全部系统真题（A4，供 P05 真题区），按年份倒序、id 次级排序保证稳定
    /// （与 Android ExampleDao.listByIdiom 同口径）。
    public static func examples(ofIdiom db: Database, idiomID: String) throws -> [ExampleRecord] {
        try ExampleRecord.fetchAll(
            db,
            sql: """
                SELECT example.* FROM example
                JOIN example_idiom ON example.id = example_idiom.exampleId
                WHERE example_idiom.idiomId = ?
                ORDER BY example.year DESC, example.id
                """,
            arguments: [idiomID]
        )
    }
}

/// 读库入口：P07 通过协议注入，不直接持有 DatabaseQueue。
public final class ExampleLibraryReader {
    private let queue: DatabaseQueue

    public init(queue: DatabaseQueue) {
        self.queue = queue
    }

    public func detail(id: String) throws -> ExampleRecord? {
        try queue.read { db in try ExampleLibrary.detail(db, id: id) }
    }

    public func relatedIdiomIDs(exampleID: String) throws -> [String] {
        try queue.read { db in try ExampleLibrary.relatedIdiomIDs(db, exampleID: exampleID) }
    }

    public func idiomWords() throws -> [IdiomWordRef] {
        try queue.read { db in try ExampleLibrary.idiomWords(db) }
    }

    public func examples(idiomID: String) throws -> [ExampleRecord] {
        try queue.read { db in try ExampleLibrary.examples(ofIdiom: db, idiomID: idiomID) }
    }

    /// P06 列表读取口子：范围过滤 + 关联成语数，与 Android 的 listInScope 对齐。
    public func listInScope() throws -> [ExampleBrowseItem] {
        try queue.read { db in try ExampleLibrary.browseInScope(db) }
    }

    /// 题库例题总数，供空态分流。
    public func exampleCount() throws -> Int {
        try queue.read { db in try ExampleLibrary.exampleCount(db) }
    }
}
