import Foundation
import GRDB

public enum ClearDataError: Error, Equatable {
    case database(String)
}

public struct ClearDataCounts: Equatable, Sendable {
    public let mistakes: Int
    public let userExamples: Int
    public let favorites: Int
    /// #71 B02 / C07：与 P13 数据概览同源的已学成语、待复习进度，四项影响数字逐项对应。
    public let learned: Int
    public let pending: Int

    public init(mistakes: Int, userExamples: Int, favorites: Int,
                learned: Int = 0, pending: Int = 0) {
        self.mistakes = mistakes
        self.userExamples = userExamples
        self.favorites = favorites
        self.learned = learned
        self.pending = pending
    }
}

public final class UserDataCleaner: @unchecked Sendable {
    private let queue: DatabaseQueue

    public init(queue: DatabaseQueue) {
        self.queue = queue
    }

    public func counts() throws -> ClearDataCounts {
        try queue.read { db in
            let mistakes = try Int.fetchOne(db, sql: "SELECT COUNT(*) FROM mistake") ?? 0
            let userExamples = try Int.fetchOne(db, sql: "SELECT COUNT(*) FROM user_example") ?? 0
            let favorites = try Int.fetchOne(db, sql: "SELECT COUNT(*) FROM idiom_state WHERE favorite = 1") ?? 0
            let learned = try Int.fetchOne(
                db, sql: "SELECT COUNT(*) FROM idiom_state WHERE status IN ('学过', '已掌握')"
            ) ?? 0
            let pending = try Int.fetchOne(db, sql: "SELECT COUNT(*) FROM mistake WHERE state = '待复习'") ?? 0
            return ClearDataCounts(mistakes: mistakes, userExamples: userExamples,
                                   favorites: favorites, learned: learned, pending: pending)
        }
    }

    public func clear() throws -> Date {
        let clearedAt = Date()
        do {
            try queue.write { db in
                try db.execute(sql: "DELETE FROM review_log")
                try db.execute(sql: "DELETE FROM user_example_idiom")
                try db.execute(sql: "DELETE FROM mistake_idiom")
                try db.execute(sql: "DELETE FROM user_example")
                try db.execute(sql: "DELETE FROM mistake")
                try db.execute(sql: "DELETE FROM idiom_state")
                let stamp = Backup.stamp(clearedAt)
                try db.execute(
                    sql: "INSERT OR REPLACE INTO settings(key, value) VALUES (?, ?)",
                    arguments: ["lastClearedAt", stamp]
                )
            }
        } catch {
            throw ClearDataError.database(String(describing: error))
        }
        return clearedAt
    }
}
