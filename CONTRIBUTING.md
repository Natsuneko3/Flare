# How To Contribute

First of all, I'd like to express my appreciation to you for contributing to this project.
Below is the guidance for how to report issues, propose new features, and submit contributions via Pull Requests (PRs).

## Before you start, use Flare
You **MUST** be a user of Flare, otherwise your issue/PR will be treated as a spam.

## File an issue
If you have a question, think you've discovered an issue, would like to propose a new feature, etc., then find/file an issue **BEFORE** starting work to fix/implement it.

### Search existing issues first

Before filing a new issue, search existing open and closed issues first: It is likely someone else has found the problem you're seeing, and someone may be working on or have already contributed a fix!

If no existing item describes your issue/feature, great - please file a new issue.

## Contributing fixes / features

For those able & willing to help fix issues and/or implement features ...

### Development environment

Make sure you have
 - JDK 25
 - Xcode 27 if you're building for iOS

### Code guidelines
Flare uses [ktlint](https://github.com/pinterest/ktlint) to check the code style for Kotlin, so make sure run `./gradlew ktlintFormat` and fix the errors before you submit any PR.

### Building
### Android
 - Make sure you have JDK 25 installed
 - Run `./gradlew installDebug` to build and install the debug version of the app
 - You can open the project in Android Studio or IntelliJ IDEA if you want

### iOS
 - Make sure you have JDK 25 installed
 - Make sure you have a Mac with Xcode 27 installed
 - run `xcodegen generate --spec ./appleApp/project.yml`
 - open `appleApp/Flare.xcodeproj` in Xcode
 - Select the iOS scheme and build and run the app

### CI and releases

App builds share the [Android CI workflow](.github/workflows/android.yml). Its
file and name are retained so release build numbers continue using the existing
Android run counter.

| Target | Builds and checks |
| --- | --- |
| `all` | Android, F-Droid and iOS |
| `android` | Android build, shared JVM and Android host tests, lint and emulator regressions |
| `ios` | Kotlin/Native simulator tests, Swift build and iOS simulator regressions |
| `fdroid` | Android F-Droid variant with Temurin |
| `google-play` | Manual internal-track upload in the official repository |

Android and F-Droid run on Ubuntu. The iOS job uses the macOS-based Xcode 27
runner. Fork PRs build and test both clients without production signing
credentials. F-Droid uses `fdroid.properties` for its version.

The official repository publishes Android to the Google Play internal track on
app tags or explicit dispatches. The fork uses its separate
[Mobile Release workflow](docs/releasing-android.md) for signed APK and IPA releases.

When merging upstream, keep the Android and iOS target list, Xcode schemes,
and release jobs in place. Run `ruby .github/scripts/test_ci_workflow.rb`,
inspect the Gradle task list and run both PR builds before pushing a sync to the
fork’s master branch. A push to master queues a Mobile Release.

SDK tags (`plugin-sdk-v*`) use the separate
[Plugin SDK workflow](.github/workflows/plugin-sdk.yml), whose filename is kept
for npm Trusted Publishing. PR checks, Dependabot, and Issue restoration remain
separate automatic workflows.

### Project structure
The main client modules are:
 - `shared`: Shared business logic and host tests.
 - `apple-shared`: The Kotlin framework exposed to Swift.
 - `compose-ui`: Compose UI components for Android and their JVM-hosted regression tests.
 - `app`: The Android app.
 - `appleApp`: The iOS app, its extension, Swift UI and simulator tests.

Most of the business logic is in `shared`, and the platform specific code and UI is in `app` and `appleApp`.
Flare uses [Kotlin Multiplatform](https://kotlinlang.org/docs/multiplatform.html) to share code between platforms, [Jetpack Compose](https://developer.android.com/jetpack/compose) for the UI on Android, [SwiftUI](https://developer.apple.com/xcode/swiftui/) for the UI on iOS.

### Business logic
Flare leverages [Molecule](https://github.com/cashapp/molecule) to implement business logic, with most presenters extending from `PresenterBase`. Additionally, Flare employs the concept of a "single source of truth" to ensure consistency in its business logic implementation.

### UI
Since Flare uses Jetpack Compose and SwiftUI, both of which are declarative UI frameworks, ensure that the UI contains no business logic and is solely responsible for rendering the state provided by the presenter.
