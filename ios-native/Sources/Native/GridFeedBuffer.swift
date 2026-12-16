import Foundation

/// Perpetual 18-row queue for the Bilibili grid feed.
/// The queue is logically three groups of six rows (36 videos). Rows that have
/// scrolled far above the current screen are unloaded from the head and the
/// same number of rows are appended from the smart pending buffer.
final class GridFeedBuffer {
  static let groupCount = 3
  static let groupRows = 6
  static let queueRows = groupCount * groupRows // 18 rows
  static let rowsAfterFocus = 9
  static let pendingTargetRows = 10 // one API page is 20 videos = 10 rows

  private var active: [VideoItem] = []
  private var pending: [VideoItem] = []

  func clear() {
    active.removeAll(keepingCapacity: true)
    pending.removeAll(keepingCapacity: true)
  }

  var activeRowCount: Int {
    return active.count / 2
  }

  var pendingRowCount: Int {
    return pending.count / 2
  }

  func enqueue(_ values: [VideoItem]) {
    guard !values.isEmpty else { return }
    pending.append(contentsOf: values)
  }

  func snapshot() -> [VideoItem] {
    return active
  }

  @discardableResult
  func appendPendingRows(_ rows: Int) -> [VideoItem] {
    guard rows > 0 else { return [] }
    let takeRows = min(rows, pending.count / 2)
    guard takeRows > 0 else { return [] }
    let takeCount = takeRows * 2
    let appended = Array(pending.prefix(takeCount))
    pending.removeFirst(takeCount)
    active.append(contentsOf: appended)
    return appended
  }

  @discardableResult
  func removeFirstRows(_ rows: Int) -> Bool {
    guard rows > 0 else { return false }
    let count = min(active.count, rows * 2)
    guard count > 0 else { return false }
    active.removeFirst(count)
    return true
  }
}
