import Photos
import UIKit

/// A compact comment picture flow. Every tile has the same fixed height but
/// keeps the source picture's width/height ratio; rows wrap only when the next
/// tile does not fit. Tapping any tile opens the full-screen pager.
final class CommentImageStrip: UIView {
  private var urls: [String] = []
  private var ratios: [Double] = []
  private var tiles: [UIImageView] = []
  private var compact = false
  private var loadImages = true
  private var lastLayoutWidth: CGFloat = -1
  private var heightConstraint: NSLayoutConstraint?
  private let gap: CGFloat = 6

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = .clear
    heightConstraint = heightAnchor.constraint(equalToConstant: 0)
    heightConstraint?.isActive = true
    isHidden = true
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  /// Fixed-height, aspect-ratio flow. Every tile keeps the source picture's
  /// width/height ratio, wraps when the next width does not fit, and never
  /// stretches a picture to fill a row.
  func setImages(_ urls: [String], ratios sourceRatios: [Double] = [],
                 compact: Bool = false, loadImages: Bool = true) {
    var pairs: [(String, Double)] = []
    for (index, url) in urls.enumerated() where !url.isEmpty {
      let raw = index < sourceRatios.count ? sourceRatios[index] : 0
      let ratio = raw.isFinite && raw > 0.05
        ? max(0.2, min(5.0, raw)) : 4.0 / 3.0
      pairs.append((url, ratio))
    }
    self.urls = pairs.map { $0.0 }
    self.ratios = pairs.map { $0.1 }
    self.compact = compact
    self.loadImages = loadImages
    rebuildTiles()
  }

  private func rebuildTiles() {
    for tile in tiles {
      tile.removeFromSuperview()
    }
    tiles.removeAll()
    lastLayoutWidth = -1
    guard !urls.isEmpty else {
      heightConstraint?.constant = 0
      isHidden = true
      return
    }
    isHidden = false
    for (index, url) in urls.enumerated() {
      let imageView = UIImageView()
      imageView.contentMode = .scaleAspectFit
      imageView.clipsToBounds = true
      imageView.layer.cornerRadius = 9
      imageView.layer.cornerCurve = .continuous
      imageView.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.14)
      imageView.isUserInteractionEnabled = true
      imageView.tag = index
      imageView.addGestureRecognizer(
        UITapGestureRecognizer(target: self, action: #selector(tapped(_:))))
      if loadImages {
        ImageLoader.shared.load(url, into: imageView, allowAnimation: true)
      }
      addSubview(imageView)
      tiles.append(imageView)
    }
    setNeedsLayout()
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    let width = bounds.width
    guard width > 1 else { return }
    if abs(width - lastLayoutWidth) > 0.5 {
      lastLayoutWidth = width
      layoutTiles(width: width)
    }
  }

  private func tileWidth(_ index: Int, height: CGFloat) -> CGFloat {
    let ratio = index < ratios.count ? CGFloat(ratios[index]) : 4.0 / 3.0
    return max(1, height * ratio)
  }

  private func layoutTiles(width: CGFloat) {
    guard !tiles.isEmpty else { return }
    let tileHeight: CGFloat = compact ? 92 : 136
    var rows: [[Int]] = []
    var current: [Int] = []
    var used: CGFloat = 0
    for index in tiles.indices {
      var tileWidthValue = tileWidth(index, height: tileHeight)
      if tileWidthValue > width { tileWidthValue = width }
      let needed = current.isEmpty ? tileWidthValue : used + gap + tileWidthValue
      if !current.isEmpty && needed > width + 0.5 {
        rows.append(current)
        current = []
        used = 0
      }
      if current.isEmpty {
        used = tileWidthValue
      } else {
        used += gap + tileWidthValue
      }
      current.append(index)
    }
    if !current.isEmpty { rows.append(current) }

    var y: CGFloat = 0
    for row in rows {
      var x: CGFloat = 0
      for index in row {
        var tileWidthValue = tileWidth(index, height: tileHeight)
        if tileWidthValue > width { tileWidthValue = width }
        tiles[index].frame = CGRect(x: x, y: y,
                                    width: tileWidthValue, height: tileHeight)
        x += tileWidthValue + gap
      }
      y += tileHeight + gap
    }
    let total: CGFloat = rows.isEmpty ? 0 : CGFloat(rows.count) * tileHeight
      + CGFloat(rows.count - 1) * gap
    if let heightConstraint = heightConstraint,
       abs(heightConstraint.constant - total) > 0.5 {
      heightConstraint.constant = total
    }
  }

  @objc private func tapped(_ gesture: UITapGestureRecognizer) {
    guard let index = gesture.view?.tag, urls.indices.contains(index) else {
      return
    }
    Haptics.tap()
    CommentImageViewer.present(urls, startIndex: index)
  }
}

final class CommentImageViewer: UIViewController, UIScrollViewDelegate,
  UIGestureRecognizerDelegate {
  private let images: [String]
  private let startIndex: Int
  private let scroll = UIScrollView()
  private let pager = UIPageControl()
  private var pages: [ZoomPageView] = []
  private var didSetInitialPage = false
  private var dismissPan: UIPanGestureRecognizer?
  private let downloadButton = UIButton(type: .system)
  private var downloading = false

  init(images: [String], startIndex: Int) {
    self.images = images
    self.startIndex = max(0, min(startIndex, images.count - 1))
    super.init(nibName: nil, bundle: nil)
    modalPresentationStyle = .overFullScreen
    modalTransitionStyle = .crossDissolve
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = .black

    scroll.isPagingEnabled = true
    scroll.showsHorizontalScrollIndicator = false
    scroll.showsVerticalScrollIndicator = false
    scroll.delegate = self
    view.addSubview(scroll)

    for url in images {
      let page = ZoomPageView(url: url)
      page.onZoomChanged = { [weak self] zoomed in
        self?.scroll.isScrollEnabled = !zoomed
      }
      scroll.addSubview(page)
      pages.append(page)
    }

    pager.numberOfPages = max(1, images.count)
    pager.currentPage = startIndex
    pager.currentPageIndicatorTintColor = .white
    pager.pageIndicatorTintColor = UIColor.white.withAlphaComponent(0.32)
    pager.isUserInteractionEnabled = false
    view.addSubview(pager)

    downloadButton.setTitle("下载图片", for: .normal)
    downloadButton.setTitleColor(NativeTheme.foreground, for: .normal)
    downloadButton.titleLabel?.font = NativeTheme.font(16, weight: .semibold)
    downloadButton.backgroundColor = NativeTheme.surface
    downloadButton.layer.cornerRadius = 22
    downloadButton.layer.borderWidth = 0.5
    downloadButton.layer.borderColor = NativeTheme.hairline.cgColor
    downloadButton.contentEdgeInsets = UIEdgeInsets(top: 13, left: 26, bottom: 13, right: 26)
    downloadButton.addTarget(self, action: #selector(downloadTapped), for: .touchUpInside)
    view.addSubview(downloadButton)
    view.bringSubviewToFront(downloadButton)

    let pan = UIPanGestureRecognizer(target: self, action: #selector(handleDismissPan(_:)))
    pan.delegate = self
    view.addGestureRecognizer(pan)
    dismissPan = pan
  }

  override func viewDidLayoutSubviews() {
    super.viewDidLayoutSubviews()
    let size = view.bounds.size
    scroll.frame = view.bounds
    scroll.contentSize = CGSize(width: size.width * CGFloat(max(1, images.count)),
                                height: size.height)
    for (index, page) in pages.enumerated() {
      page.frame = CGRect(x: size.width * CGFloat(index), y: 0,
                          width: size.width, height: size.height)
    }
    let buttonHeight: CGFloat = 50
    let buttonWidth = max(
      132,
      downloadButton.sizeThatFits(
        CGSize(width: CGFloat.greatestFiniteMagnitude, height: buttonHeight)
      ).width
    )
    downloadButton.frame = CGRect(
      x: (size.width - buttonWidth) / 2,
      y: size.height - view.safeAreaInsets.bottom - 30 - buttonHeight,
      width: buttonWidth,
      height: buttonHeight
    )
    pager.frame = CGRect(x: 0, y: downloadButton.frame.minY - 10 - 20,
                         width: size.width, height: 20)
    if !didSetInitialPage {
      didSetInitialPage = true
      scroll.contentOffset = CGPoint(x: size.width * CGFloat(startIndex), y: 0)
    }
  }

  func scrollViewDidScroll(_ scrollView: UIScrollView) {
    guard scrollView.bounds.width > 0 else { return }
    let page = Int((scrollView.contentOffset.x / scrollView.bounds.width).rounded())
    pager.currentPage = max(0, min(images.count - 1, page))
    if !downloading {
      downloadButton.setTitle("下载图片", for: .normal)
    }
  }

  @objc private func downloadTapped() {
    guard !downloading, images.indices.contains(pager.currentPage) else { return }
    let target = Self.originalImageURL(images[pager.currentPage])
    guard let url = URL(string: target) else { return }
    Haptics.tap()
    downloading = true
    downloadButton.isEnabled = false
    downloadButton.alpha = 0.65
    downloadButton.setTitle("下载中…", for: .normal)
    var request = URLRequest(url: url)
    request.setValue(
      "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1",
      forHTTPHeaderField: "User-Agent"
    )
    request.setValue("https://www.bilibili.com/", forHTTPHeaderField: "Referer")
    URLSession.shared.dataTask(with: request) { [weak self] data, _, _ in
      guard let owner = self, let data = data, !data.isEmpty else {
        DispatchQueue.main.async { self?.finishDownload(false) }
        return
      }
      PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
        guard status == .authorized || status == .limited else {
          DispatchQueue.main.async { owner.finishDownload(false) }
          return
        }
        PHPhotoLibrary.shared().performChanges({
          let request = PHAssetCreationRequest.forAsset()
          request.addResource(with: .photo, data: data, options: nil)
        }) { success, error in
          DispatchQueue.main.async { owner.finishDownload(success && error == nil) }
        }
      }
    }.resume()
  }

  private func finishDownload(_ saved: Bool) {
    downloading = false
    downloadButton.isEnabled = true
    downloadButton.alpha = 1
    downloadButton.setTitle(saved ? "已保存" : "下载失败", for: .normal)
  }

  private static func originalImageURL(_ urlString: String) -> String {
    var value = urlString
    if let range = value.range(of: "@[0-9]+w_[0-9]+h\\.webp", options: .regularExpression) {
      value.removeSubrange(range)
    }
    return value
  }

  @objc private func handleDismissPan(_ gesture: UIPanGestureRecognizer) {
    let translation = max(0, gesture.translation(in: view).y)
    switch gesture.state {
    case .began:
      break
    case .changed:
      let scale = max(0.72, 1 - translation / max(1, view.bounds.height) * 0.55)
      view.transform = CGAffineTransform(translationX: 0, y: translation)
        .scaledBy(x: scale, y: scale)
      view.alpha = max(0.25, 1 - translation / 520)
    case .ended, .cancelled:
      let velocity = gesture.velocity(in: view).y
      if translation > 90 || velocity > 650 {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        UIView.animate(withDuration: 0.22, delay: 0,
                       options: [.curveEaseIn]) {
          self.view.transform = CGAffineTransform(
            translationX: 0, y: max(translation, self.view.bounds.height * 0.55))
            .scaledBy(x: 0.7, y: 0.7)
          self.view.alpha = 0
        } completion: { _ in
          self.dismiss(animated: false)
        }
      } else {
        UIView.animate(withDuration: 0.24, delay: 0,
                       usingSpringWithDamping: 0.82,
                       initialSpringVelocity: 0.3) {
          self.view.transform = .identity
          self.view.alpha = 1
        }
      }
    default:
      break
    }
  }

  func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
    guard let pan = gestureRecognizer as? UIPanGestureRecognizer,
          pan === dismissPan else { return true }
    guard currentPage?.isZoomed != true else { return false }
    let velocity = pan.velocity(in: view)
    let translation = pan.translation(in: view)
    return translation.y > abs(translation.x) * 1.1
      || velocity.y > abs(velocity.x) * 1.1
  }

  private var currentPage: ZoomPageView? {
    guard pages.indices.contains(pager.currentPage) else { return nil }
    return pages[pager.currentPage]
  }

  static func present(_ images: [String], startIndex: Int) {
    guard !images.isEmpty else { return }
    let controller = CommentImageViewer(images: images, startIndex: startIndex)
    var top = keyWindow()?.rootViewController
    while let presented = top?.presentedViewController {
      top = presented
    }
    top?.present(controller, animated: true)
  }

  private static func keyWindow() -> UIWindow? {
    let scenes = UIApplication.shared.connectedScenes
      .compactMap { $0 as? UIWindowScene }
    return scenes.flatMap { $0.windows }.first { $0.isKeyWindow }
  }
}

/// One paged image with pinch zoom and double-tap zoom around the tapped point.
private final class ZoomPageView: UIView, UIScrollViewDelegate {
  var onZoomChanged: ((Bool) -> Void)?

  private let scroll = UIScrollView()
  private let imageView = UIImageView()
  private var reportedZoomed = false
  private var lastSize = CGSize.zero

  init(url: String) {
    super.init(frame: .zero)
    backgroundColor = .black

    scroll.minimumZoomScale = 1
    scroll.maximumZoomScale = 4
    scroll.bouncesZoom = true
    scroll.showsHorizontalScrollIndicator = false
    scroll.showsVerticalScrollIndicator = false
    scroll.contentInsetAdjustmentBehavior = .never
    scroll.delegate = self
    scroll.panGestureRecognizer.isEnabled = false
    addSubview(scroll)

    imageView.contentMode = .scaleAspectFit
    imageView.backgroundColor = .black
    imageView.isUserInteractionEnabled = true
    scroll.addSubview(imageView)
    ImageLoader.shared.load(url, into: imageView, allowAnimation: true)

    let doubleTap = UITapGestureRecognizer(
      target: self, action: #selector(handleDoubleTap(_:)))
    doubleTap.numberOfTapsRequired = 2
    imageView.addGestureRecognizer(doubleTap)
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  var isZoomed: Bool { scroll.zoomScale > 1.01 }

  override func layoutSubviews() {
    super.layoutSubviews()
    scroll.frame = bounds
    let size = bounds.size
    guard size.width > 0, size.height > 0 else { return }
    if size != lastSize {
      lastSize = size
      scroll.zoomScale = 1
      imageView.frame = CGRect(origin: .zero, size: size)
      scroll.contentSize = size
      centerImage()
    }
  }

  func viewForZooming(in scrollView: UIScrollView) -> UIView? {
    return imageView
  }

  func scrollViewDidZoom(_ scrollView: UIScrollView) {
    let zoomed = scrollView.zoomScale > 1.01
    scrollView.panGestureRecognizer.isEnabled = zoomed
    if zoomed != reportedZoomed {
      reportedZoomed = zoomed
      onZoomChanged?(zoomed)
    }
    centerImage()
  }

  func scrollViewDidEndZooming(_ scrollView: UIScrollView,
                               with view: UIView?, atScale scale: CGFloat) {
    centerImage()
  }

  @objc private func handleDoubleTap(_ gesture: UITapGestureRecognizer) {
    Haptics.tap()
    if scroll.zoomScale > 1.01 {
      scroll.setZoomScale(1, animated: true)
      return
    }
    let point = gesture.location(in: imageView)
    let target: CGFloat = 2.5
    let width = max(1, bounds.width / target)
    let height = max(1, bounds.height / target)
    let rect = CGRect(x: point.x - width / 2, y: point.y - height / 2,
                      width: width, height: height)
    scroll.zoom(to: rect, animated: true)
  }

  private func centerImage() {
    let offsetX = max((scroll.bounds.width - scroll.contentSize.width) / 2, 0)
    let offsetY = max((scroll.bounds.height - scroll.contentSize.height) / 2, 0)
    imageView.center = CGPoint(
      x: scroll.contentSize.width / 2 + offsetX,
      y: scroll.contentSize.height / 2 + offsetY)
  }
}
