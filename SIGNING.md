# Signing

## Android

Debug builds use the local debug keystore:

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

CI publishes `bibiagent-debug` / `android-debug` APK artifacts.

Release builds use the same local debug keystore so the release APK can be
installed over an existing debug install:

```powershell
.\gradlew.bat :app:assembleRelease
# app\build\outputs\apk\release\app-release.apk
```

## iOS

The `ios-native` GitHub Actions workflow builds an unsigned device IPA. The IPA
is published to the `ios-unsigned` release.

Local unsigned build (macOS):

```bash
cd ios-native
xcodegen generate
xcodebuild -project BiBiAgent.xcodeproj -scheme BiBiAgent \
  -configuration Release -sdk iphoneos \
  -destination 'generic/platform=iOS' \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO build
```

For a physical iPhone, open the generated project in Xcode, select the `BiBiAgent`
target, set your Personal Team and a unique bundle identifier, then Run. The
default bundle identifier is `com.bibiagent.app`.

The app uses the audio background mode for PiP/background playback. It does not
need a local network server or any web entitlements.
