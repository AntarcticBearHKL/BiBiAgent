import Foundation

struct VideoOwner: Equatable {
  var mid: Int64 = 0
  var name = ""
  var face = ""
  var role = ""
  var follower: Int64 = 0

  init() {}

  init(mid: Int64, name: String, face: String, role: String = "",
       follower: Int64 = 0) {
    self.mid = mid
    self.name = name
    self.face = face
    self.role = role
    self.follower = follower
  }

  init(json: [String: Any]) {
    mid = bibiagentInt64(json["mid"])
    name = bibiagentString(json["name"])
    face = bibiagentHTTPS(bibiagentString(json["face"]))
    role = bibiagentString(json["role"])
    follower = bibiagentInt64(json["follower"])
  }
}

struct VideoItem: Equatable {
  var bvid = ""
  var aid: Int64 = 0
  var cid: Int64 = 0
  var mid: Int64 = 0
  var title = ""
  var pic = ""
  var owner = "UP 主"
  var ownerFace = ""
  var owners: [VideoOwner] = []
  var duration = "00:00"
  var durationSec = 0
  var play: Int64 = 0
  var like: Int64 = 0
  var coin: Int64 = 0
  var favorite: Int64 = 0
  var playText = "0"
  var pubdate: Int64 = 0
  var desc = ""
  var kind = "video"
  var seasonId: Int64 = 0
  var roomId: Int64 = 0
  var epId: Int64 = 0
  var user = ""
  var avatar = ""
  var text = ""
  var time: Int64 = 0
  var meta = ""
  var badge = ""
  var progress: Int64 = 0
  var unread = false
  var online: Int64 = 0
  var area = ""

  init() {}

  init(json: [String: Any]) {
    bvid = bibiagentString(json["bvid"])
    aid = bibiagentInt64(json["aid"])
    cid = bibiagentInt64(json["cid"])
    mid = bibiagentInt64(json["mid"])
    title = bibiagentString(json["title"])
    pic = bibiagentHTTPS(bibiagentString(json["pic"]))
    owner = bibiagentString(json["owner"])
    ownerFace = bibiagentHTTPS(bibiagentString(json["ownerFace"]))
    if let list = json["owners"] as? [[String: Any]] {
      owners = list.map { VideoOwner(json: $0) }.filter { $0.mid > 0 }
    }
    duration = bibiagentString(json["duration"])
    durationSec = bibiagentInt(json["durationSec"])
    play = bibiagentInt64(json["play"])
    like = bibiagentInt64(json["like"])
    if let stat = json["stat"] as? [String: Any] {
      if like == 0 { like = bibiagentInt64(stat["like"]) }
      coin = bibiagentInt64(stat["coin"])
      favorite = bibiagentInt64(stat["favorite"])
    }
    if coin == 0 { coin = bibiagentInt64(json["coin"]) }
    if favorite == 0 { favorite = bibiagentInt64(json["favorite"]) }
    playText = bibiagentString(json["playText"])
    pubdate = bibiagentInt64(json["pubdate"])
    desc = bibiagentString(json["desc"])
    kind = bibiagentString(json["kind"]).isEmpty ? "video" : bibiagentString(json["kind"])
    seasonId = bibiagentInt64(json["seasonId"])
    roomId = bibiagentInt64(json["roomId"])
    epId = bibiagentInt64(json["epId"])
    user = bibiagentString(json["user"])
    avatar = bibiagentHTTPS(bibiagentString(json["avatar"]))
    text = bibiagentString(json["text"])
    time = bibiagentInt64(json["time"])
    meta = bibiagentString(json["meta"])
    badge = bibiagentString(json["badge"])
    progress = bibiagentInt64(json["progress"])
    online = bibiagentInt64(json["online"])
    area = bibiagentString(json["area"])
    if let value = json["unread"] as? Bool {
      unread = value
    } else if let value = json["unread"] as? NSNumber {
      unread = value.boolValue
    }
    if title.isEmpty { title = "视频" }
    if owner.isEmpty { owner = "UP 主" }
    if duration.isEmpty { duration = "00:00" }
    if playText.isEmpty { playText = "0" }
    if owners.isEmpty, mid > 0 || !owner.isEmpty {
      owners = [VideoOwner(mid: mid, name: owner, face: ownerFace)]
    }
  }
}

struct FeedResult {
  var items: [VideoItem] = []
  var page = 1
  var fresh = 1
  var error: String?
}

struct DynamicItem {
  var id = ""
  var commentId = ""
  var commentType = 17
  var kind = ""
  var author = "用户"
  var avatar = ""
  var mid: Int64 = 0
  var time: Int64 = 0
  var text = ""
  var images: [String] = []
  var likes = 0
  var comments = 0
  var video: VideoItem?
  var articleId: Int64 = 0
  var articleTitle = ""
  var articleCover = ""
  var articleSummary = ""
  var linkTitle = ""
  var linkCover = ""
  var linkLabel = ""
  var linkURL = ""
  var shared: DynamicShared?

  init() {}

  init(json: [String: Any]) {
    id = bibiagentString(json["id"])
    commentId = bibiagentString(json["commentId"])
    if commentId.isEmpty { commentId = id }
    let typeValue = bibiagentInt(json["commentType"])
    commentType = typeValue > 0 ? typeValue : 17
    kind = bibiagentString(json["kind"])
    author = bibiagentString(json["author"])
    avatar = bibiagentHTTPS(bibiagentString(json["avatar"]))
    mid = bibiagentInt64(json["mid"])
    time = bibiagentInt64(json["time"])
    text = bibiagentString(json["text"])
    likes = bibiagentInt(json["likes"])
    comments = bibiagentInt(json["comments"])
    if let rows = json["images"] as? [String] {
      images = rows.filter { !$0.isEmpty }
    } else if let rows = json["images"] as? [Any] {
      images = rows.compactMap { bibiagentString($0) }.filter { !$0.isEmpty }
    }
    if let payload = json["video"] as? [String: Any] {
      video = VideoItem(json: payload)
    }
    if let article = json["article"] as? [String: Any] {
      articleId = bibiagentInt64(article["id"])
      articleTitle = bibiagentString(article["title"])
      articleCover = bibiagentHTTPS(bibiagentString(article["cover"]))
      articleSummary = bibiagentString(article["summary"])
    }
    if let link = json["link"] as? [String: Any] {
      linkTitle = bibiagentString(link["title"])
      linkCover = bibiagentHTTPS(bibiagentString(link["cover"]))
      linkLabel = bibiagentString(link["label"])
      linkURL = bibiagentString(link["url"])
    }
    if let payload = json["shared"] as? [String: Any] {
      shared = DynamicShared(json: payload)
    }
    if author.isEmpty { author = "用户" }
  }
}

struct DynamicShared {
  var kind = ""
  var author = "用户"
  var avatar = ""
  var mid: Int64 = 0
  var text = ""
  var images: [String] = []
  var video: VideoItem?
  var articleId: Int64 = 0
  var articleTitle = ""
  var articleCover = ""
  var articleSummary = ""
  var linkTitle = ""
  var linkCover = ""
  var linkLabel = ""
  var linkURL = ""

  init(json: [String: Any]) {
    kind = bibiagentString(json["kind"])
    author = bibiagentString(json["author"])
    avatar = bibiagentHTTPS(bibiagentString(json["avatar"]))
    mid = bibiagentInt64(json["mid"])
    text = bibiagentString(json["text"])
    if let rows = json["images"] as? [String] {
      images = rows.filter { !$0.isEmpty }
    } else if let rows = json["images"] as? [Any] {
      images = rows.compactMap { bibiagentString($0) }.filter { !$0.isEmpty }
    }
    if let payload = json["video"] as? [String: Any] {
      video = VideoItem(json: payload)
    }
    if let article = json["article"] as? [String: Any] {
      articleId = bibiagentInt64(article["id"])
      articleTitle = bibiagentString(article["title"])
      articleCover = bibiagentHTTPS(bibiagentString(article["cover"]))
      articleSummary = bibiagentString(article["summary"])
    }
    if let link = json["link"] as? [String: Any] {
      linkTitle = bibiagentString(link["title"])
      linkCover = bibiagentHTTPS(bibiagentString(link["cover"]))
      linkLabel = bibiagentString(link["label"])
      linkURL = bibiagentString(link["url"])
    }
    if author.isEmpty { author = "用户" }
  }
}

struct PlaySource {
  var url = ""
  var backup = ""
  var backups: [String] = []
  var audio = ""
  var audioBackup = ""
  var audioBackups: [String] = []
  var quality = 0
  var qualityLabel = ""
  var bitrate: Double = 0
  var cid: Int64 = 0
  var availableQn: [Int] = []
}

struct VideoPage: Equatable {
  var cid: Int64 = 0
  var page = 1
  var title = ""
  var duration = 0
}

/// A low-resolution stream that is already playing in the feed preview, handed
/// to the player so it can start from the same frame while the full-quality
/// stream is fetched and preloaded.
struct PreviewHandoff {
  var url = ""
  var backup = ""
  var backups: [String] = []
  var audio = ""
  var audioBackup = ""
  var audioBackups: [String] = []
  var seconds: Double = 0
  var duration: Double = 0
  var quality = 0
  var qualityLabel = ""
  var bitrate: Double = 0
  var engine: VideoEngine?
  var cid: Int64 = 0
  var fromImmersive = false
  var availableQn: [Int] = []
}

struct FavoriteFolder {
  var id: Int64 = 0
  var title = ""
  var count = 0
  var faved = false
}

struct SearchUser {
  var mid: Int64 = 0
  var name = ""
  var face = ""
  var fans = ""
}

struct SearchBangumi {
  var seasonId: Int64 = 0
  var title = ""
  var cover = ""
  var subtitle = ""
}

enum SearchEntry {
  case video(VideoItem)
  case user(SearchUser)
  case bangumi(SearchBangumi)
}

enum SearchType: String, CaseIterable {
  case all = "video"
  case bangumi = "media_bangumi"
  case user = "bili_user"

  var title: String {
    switch self {
    case .all: return "综合"
    case .bangumi: return "番剧"
    case .user: return "用户"
    }
  }
}

struct AccountInfo {
  var loggedIn = false
  var name = ""
  var face = ""
  var mid: Int64 = 0
  var level = 0
  var vip = false
  var sign = ""
  var follower: Int64 = 0
}

struct CommentItem {
  var rpid: Int64 = 0
  var name = ""
  var face = ""
  var message = ""
  var likes = 0
  var time = 0
  var replies = 0
  var location = ""
  var emotes: [String: String] = [:]
  var images: [String] = []
  /// Width / height for each entry in `images`, used to keep the comment
  /// picture flow at a fixed height without forcing full-width tiles.
  var imageRatios: [Double] = []
}

struct LiveSource {
  var url = ""
  var title = ""
  var owner = ""
  var format = ""
}

struct DanmakuItem {
  var time: Double = 0
  var text = ""
  var color: UInt32 = 0xFFFFFF
  var mode = 1
}

struct SeasonResult {
  var title = ""
  var cover = ""
  var evaluate = ""
  var episodes: [VideoItem] = []
}

struct MemberTask {
  var label = ""
  var detail = ""
  var done = false
  var reward = 0
}

struct MemberLog {
  var delta = 0
  var reason = ""
  var time = ""
}

struct MemberInfo {
  var vip = false
  var vipType = 0
  var vipDue: Int64 = 0
  var tasks: [MemberTask] = []
  var log: [MemberLog] = []
}

struct LiveMessage {
  var user = ""
  var text = ""
  var time = ""
}

enum NativeError: LocalizedError {
  case message(String)
  case cancelled

  var errorDescription: String? {
    switch self {
    case .message(let value): return value
    case .cancelled: return "已取消"
    }
  }
}

func nativeJSON(_ data: Data) -> [String: Any]? {
  guard let object = try? JSONSerialization.jsonObject(with: data) else { return nil }
  return object as? [String: Any]
}

func nativeItems(_ json: [String: Any]) -> [VideoItem] {
  guard let rows = json["items"] as? [[String: Any]] else { return [] }
  return rows.map { VideoItem(json: $0) }
}
