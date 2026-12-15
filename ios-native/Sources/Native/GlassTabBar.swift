import UIKit

/// Bottom navigation that unfolds into one continuous list. The four tabs are
/// the first four rows; the four utility entries follow. The compact bar and
/// the list share the same views, so nothing is cross-faded or replaced.
final class GlassTabBar: UIView, UIGestureRecognizerDelegate {
  var onSelect: ((String) -> Void)?
  var onReselect: ((String) -> Void)?

  private let blur = UIVisualEffectView(effect: nil)
  private let tint = UIView()
  private let contentClip = UIView()
  private let pill = UIView()
  private var items: [TabItemView] = []
  private var separators: [UIView] = []
  private var forcedDark = false

  private let entryTitles = ["视频流", "动态", "Agent", "收藏夹", "稍后再看", "播放历史", "搜索", "消息", "设置"]
  private let entrySymbols = ["house.fill", "waveform", "fish.fill", "star.fill",
                              "clock.fill", "clock.arrow.circlepath",
                              "magnifyingglass", "text.bubble.fill",
                              "gearshape.fill"]
  private let entryIDs = ["recommend", "dynamic", "fish", "favorites", "watch_later",
                          "history", "search", "messages", "settings"]
  private(set) var selectedID = "recommend"
  private var activeExtraID = "settings"
  private let macaronSoft: [UIColor] = [
    UIColor(red: 0.965, green: 0.788, blue: 0.835, alpha: 1),
    UIColor(red: 0.804, green: 0.922, blue: 0.867, alpha: 1),
    UIColor(red: 0.859, green: 0.843, blue: 0.957, alpha: 1),
    UIColor(red: 0.984, green: 0.914, blue: 0.776, alpha: 1),
    UIColor(red: 0.812, green: 0.910, blue: 0.969, alpha: 1),
    UIColor(red: 0.980, green: 0.847, blue: 0.780, alpha: 1),
    UIColor(red: 0.949, green: 0.827, blue: 0.898, alpha: 1),
    UIColor(red: 0.867, green: 0.910, blue: 0.831, alpha: 1),
    UIColor(red: 0.760, green: 0.900, blue: 0.900, alpha: 1),
    UIColor(red: 0.902, green: 0.894, blue: 0.980, alpha: 1),
  ]
  private let macaronDeep: [UIColor] = [
    UIColor(red: 0.714, green: 0.365, blue: 0.471, alpha: 1),
    UIColor(red: 0.306, green: 0.545, blue: 0.431, alpha: 1),
    UIColor(red: 0.435, green: 0.392, blue: 0.647, alpha: 1),
    UIColor(red: 0.631, green: 0.486, blue: 0.196, alpha: 1),
    UIColor(red: 0.294, green: 0.498, blue: 0.612, alpha: 1),
    UIColor(red: 0.655, green: 0.380, blue: 0.271, alpha: 1),
    UIColor(red: 0.635, green: 0.349, blue: 0.502, alpha: 1),
    UIColor(red: 0.365, green: 0.498, blue: 0.322, alpha: 1),
    UIColor(red: 0.270, green: 0.550, blue: 0.550, alpha: 1),
    UIColor(red: 0.369, green: 0.353, blue: 0.659, alpha: 1),
  ]
  private var selectedIndex: Int {
    return compactSlot(for: selectedID) ?? 0
  }
  private var selectedRow: Int {
    return entryIDs.firstIndex(of: selectedID) ?? 0
  }
  private(set) var barHidden = false
  private let selectionFeedback = UISelectionFeedbackGenerator()
  private let barRadius: CGFloat = NativeTheme.cornerRadius
  private let compactHeight: CGFloat = 76
  private let listRowHeight: CGFloat = 60
  private let expansionDuration: CFTimeInterval = 0.52
  private var expandedHeight: CGFloat { listRowHeight * CGFloat(items.count) }

  private var heightConstraint: NSLayoutConstraint?
  private var expansion: CGFloat = 0
  private var dragStartExpansion: CGFloat = 0
  private var pillAnimating = false
  private var pillGeneration = 0
  private var displayLink: CADisplayLink?
  private var animationStart: CFTimeInterval = 0
  private var animationFrom: CGFloat = 0
  private var animationTo: CGFloat = 0

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = .clear
    layer.cornerRadius = barRadius
    layer.cornerCurve = .continuous
    layer.borderWidth = 1
    layer.borderColor = NativeTheme.hairline.cgColor
    layer.shadowColor = UIColor.black.cgColor
    layer.shadowOpacity = 0.18
    layer.shadowRadius = 17
    layer.shadowOffset = CGSize(width: 0, height: 7)
    heightConstraint = heightAnchor.constraint(equalToConstant: compactHeight)
    heightConstraint?.isActive = true

    blur.layer.cornerRadius = barRadius
    blur.layer.cornerCurve = .continuous
    blur.clipsToBounds = true
    blur.contentView.backgroundColor = NativeTheme.glassWhite
    addSubview(blur)
    blur.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      blur.leadingAnchor.constraint(equalTo: leadingAnchor),
      blur.trailingAnchor.constraint(equalTo: trailingAnchor),
      blur.topAnchor.constraint(equalTo: topAnchor),
      blur.bottomAnchor.constraint(equalTo: bottomAnchor),
    ])

    // The thin material is whiter than the ultra-thin one while still letting
    // blurred feed shapes through; the light tint only nudges it towards paper
    // white instead of dim grey.
    tint.backgroundColor = UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 0, alpha: 0.06)
        : UIColor(white: 1, alpha: 0.55)
    }
    tint.layer.cornerRadius = barRadius
    tint.layer.cornerCurve = .continuous
    tint.clipsToBounds = true
    tint.isUserInteractionEnabled = false
    addSubview(tint)
    tint.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      tint.leadingAnchor.constraint(equalTo: leadingAnchor),
      tint.trailingAnchor.constraint(equalTo: trailingAnchor),
      tint.topAnchor.constraint(equalTo: topAnchor),
      tint.bottomAnchor.constraint(equalTo: bottomAnchor),
    ])

    contentClip.layer.cornerRadius = barRadius
    contentClip.layer.cornerCurve = .continuous
    contentClip.clipsToBounds = true
    addSubview(contentClip)
    contentClip.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      contentClip.leadingAnchor.constraint(equalTo: leadingAnchor),
      contentClip.trailingAnchor.constraint(equalTo: trailingAnchor),
      contentClip.topAnchor.constraint(equalTo: topAnchor),
      contentClip.bottomAnchor.constraint(equalTo: bottomAnchor),
    ])

    pill.backgroundColor = macaronSoft[0]
    pill.layer.cornerRadius = barRadius
    pill.layer.cornerCurve = .continuous
    pill.isUserInteractionEnabled = false
    contentClip.addSubview(pill)

    rebuildItems()

    let expandPan = UIPanGestureRecognizer(target: self, action: #selector(handleExpandPan(_:)))
    expandPan.cancelsTouchesInView = true
    expandPan.delegate = self
    addGestureRecognizer(expandPan)

    selectionFeedback.prepare()
    selectEntry("recommend", notify: false)
    applyExpansion(0)
    applyBarAppearance()
  }

  private func colorIndex(for id: String) -> Int {
    switch id {
    case "recommend": return 0
    case "dynamic": return 1
    case "fish": return 2
    case "settings": return 3
    case "following": return 4
    case "live": return 5
    case "bangumi": return 6
    case "messages": return 7
    case "history": return 8
    case "search": return 9
    case "watch_later": return 4
    default: return 0
    }
  }

  private func isFixedEntry(_ id: String) -> Bool {
    return id == "recommend" || id == "dynamic" || id == "fish"
  }

  private func compactSlot(for id: String) -> Int? {
    if id == "recommend" { return 0 }
    if id == "dynamic" { return 1 }
    if id == "fish" { return 2 }
    if id == activeExtraID { return 3 }
    return nil
  }

  private func rebuildItems() {
    for item in items {
      item.removeFromSuperview()
    }
    items.removeAll()
    for line in separators {
      line.removeFromSuperview()
    }
    separators.removeAll()

    let count = entryTitles.count
    for _ in 0..<max(0, count - 1) {
      let line = UIView()
      line.backgroundColor = NativeTheme.hairline
      line.alpha = 0
      line.isUserInteractionEnabled = false
      contentClip.addSubview(line)
      separators.append(line)
    }
    for index in 0..<count {
      let item = TabItemView()
      item.tag = index
      let ci = colorIndex(for: entryIDs[index])
      item.configure(title: entryTitles[index], symbol: entrySymbols[index],
                     menu: false,
                     soft: macaronSoft[ci], deep: macaronDeep[ci])
      item.addTarget(self, action: #selector(itemTapped(_:)), for: .touchUpInside)
      contentClip.addSubview(item)
      items.append(item)
    }
    applyExpansion(min(1, max(0, expansion)))
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  deinit {
    displayLink?.invalidate()
  }

  override func didMoveToWindow() {
    super.didMoveToWindow()
    if window == nil {
      displayLink?.invalidate()
      displayLink = nil
    } else {
      applyBarAppearance()
    }
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    layoutItems(expansion)
  }

  /// The Douyin/immersive recommend feed keeps a dark bottom bar even when
  /// the rest of the app is in the light theme. Every other page leaves this
  /// off, so their tab bar still follows the normal theme.
  func setForcedDark(_ value: Bool) {
    guard forcedDark != value else { return }
    forcedDark = value
    // Force the whole bar and every subview onto the dark trait so no
    // dynamic material, icon or separator can fall back to the light theme.
    overrideUserInterfaceStyle = value ? .dark : .unspecified
    applyBarAppearance()
  }

  private func applyBarAppearance() {
    let traits = forcedDark
      ? UITraitCollection(userInterfaceStyle: .dark)
      : traitCollection
    let dark = traits.userInterfaceStyle == .dark
    blur.effect = UIBlurEffect(
      style: dark ? .systemUltraThinMaterialDark : .systemUltraThinMaterialLight)
    blur.contentView.backgroundColor =
      NativeTheme.glassWhite.resolvedColor(with: traits)
    tint.backgroundColor = forcedDark
      ? UIColor(white: 0, alpha: 0.5)
      : (dark ? UIColor(white: 0, alpha: 0.06)
              : UIColor(white: 1, alpha: 0.55))
    let hairline = NativeTheme.hairline.resolvedColor(with: traits)
    layer.borderColor = hairline.cgColor
    for line in separators {
      line.backgroundColor = hairline
    }
    for item in items {
      item.forcedDark = forcedDark
    }
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    applyBarAppearance()
    updateColors()
    updatePillColor(animated: false)
    for item in items {
      item.setNeedsLayout()
    }
    setNeedsLayout()
  }

  private func layoutItems(_ value: CGFloat) {
    let p = max(0, min(1, value))
    let width = contentClip.bounds.width > 1 ? contentClip.bounds.width : bounds.width
    guard width > 1 else { return }
    let quarter = width / 4
    let measureFont = NativeTheme.font(16, weight: .bold)
    var maxLabelWidth: CGFloat = 0
    for title in entryTitles {
      let w = (title as NSString).size(withAttributes: [.font: measureFont]).width
      maxLabelWidth = max(maxLabelWidth, w)
    }
    let iconSize: CGFloat = 25
    let rowGap: CGFloat = 16
    let groupWidth = iconSize + rowGap + maxLabelWidth
    let groupLeft = max(18, (width - groupWidth) / 2)
    let rowIconCenterX = groupLeft + iconSize / 2
    let rowTextLeft = groupLeft + iconSize + rowGap

    for (index, item) in items.enumerated() {
      item.rowIconCenterX = rowIconCenterX
      item.rowTextLeft = rowTextLeft
      let slot = index < entryIDs.count ? compactSlot(for: entryIDs[index]) : nil
      let targetRowY = CGFloat(index) * listRowHeight
      let compactX: CGFloat
      let compactY: CGFloat
      let compactW: CGFloat
      let compactH: CGFloat
      if let slot = slot {
        compactX = CGFloat(slot) * quarter
        compactY = 0
        compactW = quarter
        compactH = compactHeight
      } else {
        compactX = 0
        compactY = compactHeight
        compactW = width
        compactH = compactHeight
      }
      item.frame = CGRect(
        x: compactX + (0 - compactX) * p,
        y: compactY + (targetRowY - compactY) * p,
        width: compactW + (width - compactW) * p,
        height: compactH + (listRowHeight - compactH) * p
      )
      item.morph = p
      if slot == nil {
        let reveal = min(1, max(0, (p - 0.02) / 0.55))
        item.alpha = reveal * reveal * (3 - 2 * reveal)
        item.isUserInteractionEnabled = p > 0.16
      } else {
        item.alpha = 1
        item.isUserInteractionEnabled = true
      }
      item.layoutIfNeeded()
    }

    for (index, line) in separators.enumerated() {
      line.frame = CGRect(x: 18, y: CGFloat(index + 1) * listRowHeight,
                          width: max(0, width - 36), height: 0.5)
      line.alpha = p
    }

    if !pillAnimating {
      pill.frame = pillFrame(compactIndex: selectedIndex, row: selectedRow,
                             morph: p, width: width)
      pill.layer.cornerRadius = barRadius * (1 - p)
    }
  }

  private func pillFrame(compactIndex: Int, row: Int,
                         morph: CGFloat, width: CGFloat) -> CGRect {
    let p = max(0, min(1, morph))
    let quarter = width / 4
    let compact = CGRect(x: CGFloat(compactIndex) * quarter + 5, y: 7,
                         width: max(0, quarter - 10), height: compactHeight - 14)
    // The expanded list uses a full-width, full-height row highlight.
    let rowFrame = CGRect(x: 0, y: CGFloat(row) * listRowHeight,
                          width: width, height: listRowHeight)
    return CGRect(
      x: compact.minX + (rowFrame.minX - compact.minX) * p,
      y: compact.minY + (rowFrame.minY - compact.minY) * p,
      width: compact.width + (rowFrame.width - compact.width) * p,
      height: compact.height + (rowFrame.height - compact.height) * p
    )
  }

  private func applyExpansion(_ value: CGFloat) {
    if pillAnimating {
      pillGeneration += 1
      pillAnimating = false
      pill.layer.removeAllAnimations()
    }
    expansion = max(0, min(1, value))
    let height = compactHeight + (expandedHeight - compactHeight) * expansion
    if let constraint = heightConstraint, abs(constraint.constant - height) > 0.01 {
      constraint.constant = height
      superview?.layoutIfNeeded()
    }
    layoutItems(expansion)
  }

  private func setExpansion(_ value: CGFloat, animated: Bool = false) {
    let target = max(0, min(1, value))
    displayLink?.invalidate()
    displayLink = nil
    guard animated, abs(target - expansion) > 0.001 else {
      applyExpansion(target)
      return
    }
    animationFrom = expansion
    animationTo = target
    animationStart = CACurrentMediaTime()
    let link = CADisplayLink(target: self, selector: #selector(expansionStep(_:)))
    link.add(to: .main, forMode: .common)
    displayLink = link
  }

  @objc private func expansionStep(_ link: CADisplayLink) {
    let elapsed = CACurrentMediaTime() - animationStart
    let t = max(0, min(1, elapsed / expansionDuration))
    let eased = springCurve(t)
    let value = animationFrom + (animationTo - animationFrom) * eased
    applyExpansion(value)
    if t >= 1 {
      link.invalidate()
      displayLink = nil
      applyExpansion(animationTo)
    }
  }

  private func springCurve(_ t: CGFloat) -> CGFloat {
    let zeta: Double = 0.78
    let omega: Double = 14.0
    let damped = omega * sqrt(1 - zeta * zeta)
    let time = Double(max(0, min(1, t)))
    let decay = exp(-zeta * omega * time)
    let value = 1 - decay * (cos(damped * time)
      + (zeta * omega / damped) * sin(damped * time))
    return CGFloat(value)
  }

  func setExpanded(_ expanded: Bool, animated: Bool) {
    setExpansion(expanded ? 1 : 0, animated: animated)
  }

  func selectEntry(_ id: String, notify: Bool) {
    guard entryIDs.contains(id) else { return }
    if id == "search" {
      if notify { onSelect?(id) }
      return
    }
    if isFixedEntry(id) {
      activeExtraID = "settings"
    } else {
      activeExtraID = id
    }
    let changed = id != selectedID
    selectedID = id
    updateColors()
    updatePillColor(animated: changed)
    if changed {
      layoutPill(animated: true)
      if let row = entryIDs.firstIndex(of: id), items.indices.contains(row) {
        bounce(items[row])
      }
      selectionFeedback.selectionChanged()
      selectionFeedback.prepare()
    }
    layoutItems(expansion)
    if notify { onSelect?(id) }
  }

  private func layoutPill(animated: Bool) {
    let target = pillFrame(compactIndex: selectedIndex, row: selectedRow,
                           morph: expansion, width: contentClip.bounds.width)
    let radius = barRadius * (1 - expansion)
    pillGeneration += 1
    let generation = pillGeneration
    if animated && displayLink == nil {
      pillAnimating = true
      let current = pill.layer.presentation()?.frame ?? pill.frame
      pill.layer.removeAllAnimations()
      pill.frame = current
      UIView.animate(withDuration: 0.38, delay: 0,
                     usingSpringWithDamping: 0.82,
                     initialSpringVelocity: 0.5,
                     options: [.allowUserInteraction, .beginFromCurrentState]) {
        self.pill.frame = target
        self.pill.layer.cornerRadius = radius
      } completion: { _ in
        guard generation == self.pillGeneration else { return }
        self.pillAnimating = false
        self.pill.frame = target
        self.pill.layer.cornerRadius = radius
      }
    } else {
      pillAnimating = false
      pill.layer.removeAllAnimations()
      pill.frame = target
      pill.layer.cornerRadius = radius
    }
  }

  private func updateColors() {
    for (index, item) in items.enumerated() {
      item.active = index < entryIDs.count && entryIDs[index] == selectedID
    }
  }

  private func updatePillColor(animated: Bool) {
    let color = macaronSoft[colorIndex(for: selectedID)]
    if animated {
      UIView.transition(
        with: pill, duration: 0.26,
        options: [.transitionCrossDissolve, .allowUserInteraction]) {
        self.pill.backgroundColor = color
      }
    } else {
      pill.backgroundColor = color
    }
  }

  @objc private func itemTapped(_ sender: UIControl) {
    guard let item = sender as? TabItemView else { return }
    let index = item.tag
    guard index >= 0 && index < entryIDs.count else { return }
    let id = entryIDs[index]
    if id == "search" {
      bounce(item)
      UIImpactFeedbackGenerator(style: .light).impactOccurred()
      onSelect?(id)
      if expansion > 0.01 {
        setExpansion(0, animated: true)
      }
      return
    }
    if id == selectedID {
      bounce(item)
      onReselect?(id)
    } else {
      UIImpactFeedbackGenerator(style: .light).impactOccurred()
      selectEntry(id, notify: true)
    }
    if expansion > 0.01 {
      setExpansion(0, animated: true)
    }
  }

  @objc private func handleExpandPan(_ gesture: UIPanGestureRecognizer) {
    let translation = gesture.translation(in: self).y
    switch gesture.state {
    case .began:
      displayLink?.invalidate()
      displayLink = nil
      dragStartExpansion = expansion
    case .changed:
      let travel = max(1, expandedHeight - compactHeight)
      let value = min(1, max(0, dragStartExpansion - translation / travel))
      applyExpansion(value)
    case .ended, .cancelled:
      let velocity = gesture.velocity(in: self).y
      var open = expansion > 0.34 || velocity < -260
      if velocity > 320 { open = false }
      setExpansion(open ? 1 : 0, animated: true)
    default:
      break
    }
  }

  override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
    guard let pan = gestureRecognizer as? UIPanGestureRecognizer else { return true }
    let velocity = pan.velocity(in: self)
    let translation = pan.translation(in: self)
    let vertical = abs(translation.y)
    let horizontal = abs(translation.x)
    let verticalVelocity = abs(velocity.y)
    let horizontalVelocity = abs(velocity.x)
    guard vertical > 4 || verticalVelocity > 90 else { return false }
    return vertical > horizontal * 1.15 || verticalVelocity > horizontalVelocity * 1.15
  }

  private func bounce(_ item: TabItemView) {
    let icon = item.iconView
    UIView.animate(withDuration: 0.11, delay: 0, options: [.curveEaseOut]) {
      icon.transform = CGAffineTransform(scaleX: 0.82, y: 0.82)
    } completion: { _ in
      UIView.animate(withDuration: 0.34, delay: 0,
                     usingSpringWithDamping: 0.55,
                     initialSpringVelocity: 0.8,
                     options: [.allowUserInteraction]) {
        icon.transform = .identity
      }
    }
  }

  func setHidden(_ shouldHide: Bool, animated: Bool) {
    if !shouldHide {
      // A direct `isHidden = true` from an older presentation path could leave
      // the bar permanently invisible even though barHidden is already false.
      // Showing always clears that state and any interrupted slide.
      isHidden = false
      if !barHidden {
        layer.removeAllAnimations()
        transform = .identity
        alpha = 1
        return
      }
    } else if barHidden {
      return
    }
    barHidden = shouldHide
    if shouldHide {
      displayLink?.invalidate()
      displayLink = nil
      applyExpansion(0)
    }
    let distance = compactHeight + 28
    let transform = shouldHide ? CGAffineTransform(translationX: 0, y: distance) : .identity
    let alpha: CGFloat = shouldHide ? 0 : 1
    if animated {
      UIView.animate(
        withDuration: 0.75,
        delay: 0,
        usingSpringWithDamping: 0.9,
        initialSpringVelocity: 0.2,
        options: [.allowUserInteraction, .beginFromCurrentState]
      ) {
        self.transform = transform
        self.alpha = alpha
      } completion: { _ in
        if !shouldHide {
          self.setNeedsLayout()
          self.layoutIfNeeded()
        }
      }
    } else {
      layer.removeAllAnimations()
      self.transform = transform
      self.alpha = alpha
      if !shouldHide {
        setNeedsLayout()
        layoutIfNeeded()
      }
    }
  }
}

/// One icon + label pair shared by the compact bar and the expanded list.
private final class TabItemView: UIControl {
  let iconView = UIImageView()
  let label = UILabel()
  private var softColor = UIColor.systemPink
  private var deepColor = UIColor.systemPink
  private var menuRow = false
  var rowIconCenterX: CGFloat = 30.5
  var rowTextLeft: CGFloat = 59
  var forcedDark = false {
    didSet { setNeedsLayout() }
  }
  var morph: CGFloat = 0 {
    didSet { setNeedsLayout() }
  }
  var active = false {
    didSet { setNeedsLayout() }
  }

  override init(frame: CGRect) {
    super.init(frame: frame)
    clipsToBounds = false
    iconView.contentMode = .scaleAspectFit
    iconView.isUserInteractionEnabled = false
    addSubview(iconView)
    label.textAlignment = .left
    label.isUserInteractionEnabled = false
    addSubview(label)
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  func configure(title: String, symbol: String, menu: Bool,
                 soft: UIColor, deep: UIColor) {
    menuRow = menu
    softColor = soft
    deepColor = deep
    let config = UIImage.SymbolConfiguration(pointSize: 24, weight: .bold)
    let plain = symbol.replacingOccurrences(of: ".fill", with: "")
    let image = UIImage(systemName: symbol, withConfiguration: config)
      ?? UIImage(systemName: plain, withConfiguration: config)
    iconView.image = image?.withRenderingMode(.alwaysTemplate)
    label.text = title
    isAccessibilityElement = true
    accessibilityLabel = title
    accessibilityTraits = .button
    setNeedsLayout()
  }

  override var isHighlighted: Bool {
    didSet { alpha = isHighlighted ? 0.68 : 1 }
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    setNeedsLayout()
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    guard bounds.width > 1, bounds.height > 1 else { return }
    let m = max(0, min(1, morph))
    let iconSize: CGFloat = 25
    let compactIcon = CGPoint(x: bounds.midX, y: bounds.midY - 8)
    let rowIcon = CGPoint(x: rowIconCenterX, y: bounds.midY)
    iconView.bounds = CGRect(x: 0, y: 0, width: iconSize, height: iconSize)
    iconView.center = CGPoint(
      x: compactIcon.x + (rowIcon.x - compactIcon.x) * m,
      y: compactIcon.y + (rowIcon.y - compactIcon.y) * m
    )

    let dark = forcedDark || traitCollection.userInterfaceStyle == .dark
    let inactiveColor = dark ? softColor : deepColor
    label.textColor = active ? deepColor : inactiveColor
    iconView.tintColor = active ? deepColor : inactiveColor

    // Collapsed: icon above a centered title. Expanded: icons share one
    // vertically centered column and the labels are left aligned.
    let compactLabel = CGRect(x: 1, y: bounds.midY + 4,
                              width: max(1, bounds.width - 2), height: 14)
    let rowLabel = CGRect(x: rowTextLeft,
                          y: bounds.midY - 11,
                          width: max(1, bounds.width - rowTextLeft - 12), height: 22)
    label.textAlignment = m > 0.5 ? .left : .center
    label.frame = CGRect(
      x: compactLabel.minX + (rowLabel.minX - compactLabel.minX) * m,
      y: compactLabel.minY + (rowLabel.minY - compactLabel.minY) * m,
      width: compactLabel.width + (rowLabel.width - compactLabel.width) * m,
      height: compactLabel.height + (rowLabel.height - compactLabel.height) * m
    )
    let fontSize = 10.5 + (16 - 10.5) * m
    label.font = NativeTheme.font(fontSize, weight: active ? .bold : .medium)
    label.alpha = 1
    label.transform = .identity

    accessibilityTraits = active ? [.button, .selected] : .button
  }

  private func blend(_ from: UIColor, _ to: UIColor, _ amount: CGFloat) -> UIColor {
    let a = from.resolvedColor(with: traitCollection)
    let b = to.resolvedColor(with: traitCollection)
    var ar: CGFloat = 0, ag: CGFloat = 0, ab: CGFloat = 0, aa: CGFloat = 0
    var br: CGFloat = 0, bg: CGFloat = 0, bb: CGFloat = 0, ba: CGFloat = 0
    a.getRed(&ar, green: &ag, blue: &ab, alpha: &aa)
    b.getRed(&br, green: &bg, blue: &bb, alpha: &ba)
    let t = max(0, min(1, amount))
    return UIColor(red: ar + (br - ar) * t,
                   green: ag + (bg - ag) * t,
                   blue: ab + (bb - ab) * t,
                   alpha: aa + (ba - aa) * t)
  }
}
