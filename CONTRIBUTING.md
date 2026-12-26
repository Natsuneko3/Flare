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

### Code guidelines
Flare uses [ktlint](https://github.com/pinterest/ktlint) to check the code style for Kotlin, so make sure run `./gradlew ktlintFormat` and fix the errors before you submit any PR.

### Building
### Android
 - Make sure you have JDK 25 installed
 - Run `./gradlew installDebug` to build and install the debug version of the app
 - You can open the project in Android Studio or IntelliJ IDEA if you want

### CI and releases

App builds share the [Android CI workflow](.github/workflows/android.yml). Its
file and name are retained so release build numbers continue using the existing
Android run counter.

| Target | Builds and checks |
| --- | --- |
| `all` | Android and F-Droid |
| `android` | Android build, shared JVM and Android host tests, lint and emulator regressions |
| `fdroid` | Android F-Droid variant with Temurin |
| `google-play` | Manual internal-track upload in the official repository |

Android and F-Droid run on Ubuntu. The official Google Play jobs are restricted to the upstream repository. This fork uses [local signed APK releases](docs/releasing-android.md). Its separate APK workflow requires manual dispatch.

When integrating upstream, preserve Android behavior, local data migrations and the signing identity. Keep the JVM targets for host testing and tooling. Run `ruby .github/scripts/test_ci_workflow.rb` and check the Gradle task list before publishing.

SDK tags (`plugin-sdk-v*`) use the separate
[Plugin SDK workflow](.github/workflows/plugin-sdk.yml), whose filename is kept
for npm Trusted Publishing. PR checks, Dependabot, and Issue restoration remain
separate automatic workflows.

### Project structure
The main client modules are:
 - `shared`: Shared business logic and host tests.
 - `compose-ui`: Compose UI components for Android and their JVM-hosted regression tests.
 - `app`: The Android app.

Flare uses [Kotlin Multiplatform](https://kotlinlang.org/docs/multiplatform.html) for the Android and host test source sets and [Jetpack Compose](https://developer.android.com/jetpack/compose) for Android UI.

### Business logic
Flare leverages [Molecule](https://github.com/cashapp/molecule) to implement business logic, with most presenters extending from `PresenterBase`. Additionally, Flare employs the concept of a "single source of truth" to ensure consistency in its business logic implementation.

### UI
Flare uses Jetpack Compose. Ensure that the UI contains no business logic and is solely responsible for rendering the state provided by the presenter.
