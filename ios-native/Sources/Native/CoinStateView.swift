import UIKit

/// Coin action icon: a grey coin before investing, one gold coin after the
/// first coin, and two offset gold coins after the second. Only the icon and
/// the count label belong to this control.
final class CoinStateView: UIView {
  private let backCoin = UIImageView()
  private let frontCoin = UIImageView()
  private var coins = 0

  private let badgeSide: CGFloat = 24
  private var coinSide: CGFloat = 18

  override init(frame: CGRect) {
    super.init(frame: frame)
    isUserInteractionEnabled = false
    clipsToBounds = false

    let config = UIImage.SymbolConfiguration(pointSize: 16, weight: .bold)
    let image = UIImage(systemName: "bitcoinsign.circle.fill",
                        withConfiguration: config)
    for coin in [backCoin, frontCoin] {
      coin.image = image
      coin.contentMode = .scaleAspectFit
      coin.isUserInteractionEnabled = false
      coin.frame = CGRect(x: (badgeSide - coinSide) / 2,
                          y: (badgeSide - coinSide) / 2,
                          width: coinSide, height: coinSide)
      addSubview(coin)
    }
    backCoin.alpha = 0
    backCoin.isHidden = true
    updateTint(gold: false)
    frontCoin.transform = pose(for: 0).front
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override var intrinsicContentSize: CGSize {
    CGSize(width: badgeSide, height: badgeSide)
  }

  func setCoinSide(_ value: CGFloat) {
    guard value > 0, value != coinSide else { return }
    coinSide = value
    setNeedsLayout()
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    guard bounds.width > 1, bounds.height > 1 else { return }
    let center = CGPoint(x: bounds.midX, y: bounds.midY)
    for coin in [backCoin, frontCoin] {
      coin.bounds = CGRect(x: 0, y: 0, width: coinSide, height: coinSide)
      coin.center = center
    }
  }

  func setCoins(_ value: Int, animated: Bool) {
    let next = max(0, min(2, value))
    guard next != coins else { return }
    let previous = coins
    coins = next
    let target = pose(for: next)

    // Investing is the only direction that animates: 0 → 1 → 2. Loading a
    // different video or resetting the ledger snaps back without replaying the
    // transition in reverse.
    guard animated, next > previous else {
      snap(to: next, target: target)
      return
    }

    if next == 1 && previous == 0 {
      UIView.transition(
        with: frontCoin, duration: 0.30,
        options: [.transitionFlipFromBottom, .allowAnimatedContent]) {
        self.updateTint(gold: true)
        self.frontCoin.transform = target.front
        self.backCoin.isHidden = true
      }
      return
    }

    if next == 2 && previous == 1 {
      backCoin.isHidden = false
      backCoin.alpha = 0
      backCoin.transform = CGAffineTransform(scaleX: 0.68, y: 0.68)
      updateTint(gold: true)
      UIView.animate(
        withDuration: 0.44, delay: 0,
        usingSpringWithDamping: 0.68,
        initialSpringVelocity: 0.6,
        options: [.curveEaseOut]) {
        self.frontCoin.transform = target.front
        self.backCoin.transform = target.back
        self.backCoin.alpha = 1
      }
      return
    }

    snap(to: next, target: target)
  }

  private func snap(to count: Int, target: (front: CGAffineTransform,
                                           back: CGAffineTransform)) {
    backCoin.layer.removeAllAnimations()
    frontCoin.layer.removeAllAnimations()
    backCoin.isHidden = count < 2
    backCoin.alpha = count >= 2 ? 1 : 0
    backCoin.transform = target.back
    frontCoin.transform = target.front
    frontCoin.alpha = 1
    updateTint(gold: count > 0)
  }

  private func pose(for count: Int) -> (front: CGAffineTransform,
                                        back: CGAffineTransform) {
    if count >= 2 {
      return (CGAffineTransform(translationX: 2.5, y: 2.5),
              CGAffineTransform(translationX: -3.5, y: -3.5))
    }
    return (CGAffineTransform(scaleX: 1.2, y: 1.2), .identity)
  }

  private func updateTint(gold: Bool) {
    frontCoin.tintColor = gold ? NativeTheme.coinPastelActive : NativeTheme.tertiary
    backCoin.tintColor = gold ? NativeTheme.coinPastel : NativeTheme.tertiary
  }
}
