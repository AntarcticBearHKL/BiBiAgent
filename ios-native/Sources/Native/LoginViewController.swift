import UIKit
import WebKit

/// Bilibili's mobile passport page, embedded full screen. It opens on the
/// phone + SMS-code form and hands the resulting cookies back to the app.
final class LoginViewController: UIViewController, WKNavigationDelegate {
  var onLogin: (() -> Void)?
  var cancellable = true

  private let titleLabel = UILabel()
  private let closeButton = UIButton(type: .system)
  private let webView: WKWebView
  private let progress = UIActivityIndicatorView(style: .medium)
  private let progressLabel = UILabel()
  private var cookieTimer: Timer?
  private var stopped = false
  private var loaded = false

  override init(nibName nibNameOrNil: String?, bundle nibBundleOrNil: Bundle?) {
    let configuration = WKWebViewConfiguration()
    configuration.websiteDataStore = .nonPersistent()
    configuration.preferences.javaScriptCanOpenWindowsAutomatically = false
    let hideChrome = WKUserScript(
      source: """
      var style = document.createElement('style');
      style.textContent = '.v-nav-bar-wrapper{display:none!important}' +
        '.v-nav-bar__placeholder{height:0!important}' +
        '.login-content{padding-top:8px!important}';
      document.head.appendChild(style);
      """,
      injectionTime: .atDocumentEnd,
      forMainFrameOnly: true
    )
    configuration.userContentController.addUserScript(hideChrome)
    webView = WKWebView(frame: .zero, configuration: configuration)
    super.init(nibName: nibNameOrNil, bundle: nibBundleOrNil)
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override var preferredStatusBarStyle: UIStatusBarStyle {
    return traitCollection.userInterfaceStyle == .dark ? .lightContent : .darkContent
  }

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = NativeTheme.background
    isModalInPresentation = !cancellable

    titleLabel.text = "登录 B 站"
    titleLabel.font = NativeTheme.titleFont(17)
    titleLabel.textColor = NativeTheme.foreground
    titleLabel.textAlignment = .center
    view.addSubview(titleLabel)

    let config = UIImage.SymbolConfiguration(pointSize: 14, weight: .semibold)
    closeButton.setImage(UIImage(systemName: "xmark", withConfiguration: config),
                         for: .normal)
    closeButton.tintColor = NativeTheme.secondary
    closeButton.isHidden = !cancellable
    closeButton.addTarget(self, action: #selector(close), for: .touchUpInside)
    view.addSubview(closeButton)

    let line = UIView()
    line.backgroundColor = NativeTheme.hairline
    view.addSubview(line)

    webView.backgroundColor = NativeTheme.background
    webView.isOpaque = false
    webView.scrollView.backgroundColor = NativeTheme.background
    webView.scrollView.contentInsetAdjustmentBehavior = .never
    webView.navigationDelegate = self
    webView.allowsBackForwardNavigationGestures = false
    webView.customUserAgent =
      "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) " +
      "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 " +
      "Mobile/15E148 Safari/604.1"
    view.addSubview(webView)

    progress.color = NativeTheme.secondary
    progressLabel.text = "正在打开登录页…"
    progressLabel.font = NativeTheme.bodyFont(12)
    progressLabel.textColor = NativeTheme.secondary
    view.addSubview(progress)
    view.addSubview(progressLabel)

    for item in [titleLabel, closeButton, line, webView, progress, progressLabel] {
      item.translatesAutoresizingMaskIntoConstraints = false
    }
    NSLayoutConstraint.activate([
      titleLabel.centerXAnchor.constraint(equalTo: view.centerXAnchor),
      titleLabel.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
      titleLabel.heightAnchor.constraint(equalToConstant: 56),

      closeButton.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -16),
      closeButton.centerYAnchor.constraint(equalTo: titleLabel.centerYAnchor),
      closeButton.widthAnchor.constraint(equalToConstant: 36),
      closeButton.heightAnchor.constraint(equalToConstant: 36),

      line.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      line.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      line.topAnchor.constraint(equalTo: titleLabel.bottomAnchor),
      line.heightAnchor.constraint(equalToConstant: 0.5),

      webView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      webView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      webView.topAnchor.constraint(equalTo: line.bottomAnchor),
      webView.bottomAnchor.constraint(equalTo: view.bottomAnchor),

      progress.centerXAnchor.constraint(equalTo: view.centerXAnchor),
      progress.centerYAnchor.constraint(equalTo: view.centerYAnchor, constant: -12),
      progressLabel.centerXAnchor.constraint(equalTo: view.centerXAnchor),
      progressLabel.topAnchor.constraint(equalTo: progress.bottomAnchor, constant: 10),
    ])
    progress.startAnimating()
    loadLogin()
  }

  override func viewDidAppear(_ animated: Bool) {
    super.viewDidAppear(animated)
    cookieTimer?.invalidate()
    cookieTimer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) {
      [weak self] _ in
      self?.captureCookies()
    }
  }

  override func viewDidDisappear(_ animated: Bool) {
    super.viewDidDisappear(animated)
    stop()
  }

  deinit {
    stop()
  }

  private func stop() {
    stopped = true
    cookieTimer?.invalidate()
    cookieTimer = nil
  }

  private func loadLogin() {
    guard !loaded else { return }
    loaded = true
    guard let url = URL(string:
      "https://passport.bilibili.com/h5-app/passport/login?gourl=" +
      "https%3A%2F%2Fwww.bilibili.com%2F") else { return }
    webView.load(URLRequest(url: url))
  }

  @objc private func close() {
    stop()
    dismiss(animated: true)
  }

  func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
    progress.stopAnimating()
    progress.isHidden = true
    progressLabel.isHidden = true
    captureCookies()
  }

  func webView(_ webView: WKWebView, didFail navigation: WKNavigation!,
               withError error: Error) {
    progress.stopAnimating()
    progressLabel.text = "登录页加载失败，请重试"
  }

  func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!,
               withError error: Error) {
    progress.stopAnimating()
    progressLabel.text = "登录页加载失败，请检查网络"
  }

  private func captureCookies() {
    guard !stopped else { return }
    webView.configuration.websiteDataStore.httpCookieStore.getAllCookies {
      [weak self] cookies in
      guard let self = self, !self.stopped else { return }
      let relevant = cookies.filter {
        $0.domain.contains("bilibili.com") && !$0.value.isEmpty
      }
      guard relevant.contains(where: { $0.name == "SESSDATA" }) else { return }
      let header = relevant.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
      BiliAPI.shared.importCookieHeader(header)
      DispatchQueue.main.async {
        guard !self.stopped else { return }
        self.stopped = true
        self.cookieTimer?.invalidate()
        self.onLogin?()
        self.dismiss(animated: true)
      }
    }
  }
}
