import SwiftUI
import UIKit
import application


class AppDelegate: NSObject, UIApplicationDelegate {
	/// 非 nil 时, App 只允许这些屏幕方向. 全屏播放时会锁定为横屏.
	///
	/// 只靠 `requestGeometryUpdate` 旋转一次是不够的: 竖屏仍然是受支持的方向,
	/// 从后台切回来时系统会按设备实际方向 (或竖排方向锁定) 把界面转回竖屏.
	static var orientationLock: UIInterfaceOrientationMask? = nil

	func application(
		_ application: UIApplication,
		supportedInterfaceOrientationsFor window: UIWindow?
	) -> UIInterfaceOrientationMask {
		if let lock = AppDelegate.orientationLock {
			return lock
		}
		// 与 Info.plist 的 UISupportedInterfaceOrientations 保持一致
		return UIDevice.current.userInterfaceIdiom == .pad ? .all : .allButUpsideDown
	}
}

@main
struct iOSApp: App {
	@UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate

	let app: AniIosApplication

	/// 首次启动时把应用语言设为英语. 用户之后在系统设置中为本应用选择的语言优先.
	private static func applyDefaultLanguageOnce() {
		let defaults = UserDefaults.standard
		let appliedKey = "me.him188.ani.defaultLanguageApplied"
		guard !defaults.bool(forKey: appliedKey) else { return }
		defaults.set(true, forKey: appliedKey)

		// `defaults` 也包含系统全局的语言列表, 只有应用自己的 domain 能说明用户是否为本应用选择过语言.
		let appDomain = Bundle.main.bundleIdentifier.flatMap { defaults.persistentDomain(forName: $0) }
		guard appDomain?["AppleLanguages"] == nil else { return }
		defaults.set(["en"], forKey: "AppleLanguages")
	}

	init() {
		iOSApp.applyDefaultLanguageOnce()
		SwiftBridgeKt.SwiftBridge = SwiftBridgeImpl()
		app = AniIosKt.startIosApp()
	}

	var body: some Scene {
		WindowGroup {
			ContentView(app: app)
				.onOpenURL { url in
					// ani:// 链接, 例如扫码登录的 ani://qr-login?requestId=...
					_ = app.openUrl(url: url.absoluteString)
				}
		}
	}
}
