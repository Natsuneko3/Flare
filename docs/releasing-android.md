# Android fork releases

This fork upgrades the installed `dev.dimension.flare.videofix` application in place. Its first managed release is `1.7.8-custom.1` / version code `1781`, following the installed `1.7.8-local-glass-animation` / `1780` build. Android requires the same package ID and signing certificate and a higher version code. Do not uninstall the existing app to work around a signing error: uninstalling removes its local data.

The version baseline is `1.8.0` / version code `1808`, following the published `1.8.0-custom.8` release. New releases use plain three-part versions such as `1.8.1`, then `1.8.2`, with tags such as `android-v1.8.1`. Historical `custom` tags remain readable and are never renamed. A source configuration does not mean a build has been verified or published.

The authoritative version and package identity are committed in `android-release.properties`. `BUILD_NUMBER`, `BUILD_VERSION`, and upstream `fdroid.properties` do not override them. The Android release includes `arm64-v8a` native libraries; debug builds also support the x86_64 CI emulator. The tool inspects the APK and uses the actual ABI set in its filename.

## Prerequisites

- Python 3.9+, Git, Java 25, the repository's Gradle wrapper, and Android SDK build-tools containing `aapt2` and `apksigner`.
- `ANDROID_HOME`, `ANDROID_SDK_ROOT`, or the existing ignored `local.properties` must locate the SDK.
- GitHub CLI (`gh`) authenticated to GitHub with permission to push and create releases in the public `Natsuneko3/Flare` repository. The tool only checks authentication; it never retrieves passwords, logs in for you, or embeds tokens in the APK. Run `gh auth login` yourself when needed.
- The **existing** signing keystore. The expected certificate SHA-256 is `f000d6ac91b2617d0112fa8aa112ef049c43b1367dc4f0929fa3ad3a1dc27584`. The current setup uses the existing Android debug keystore. Release signing and packaging fail if it is missing or its certificate does not match; they never generate a replacement key. Ordinary debug builds and lint do not run this release-only check. Keep a private backup of that existing keystore. Never generate a replacement for this application ID.

An ignored root `signing.properties` can later point to a stable copy of that same keystore using the already-supported `storeFile`, `storePassword`, `keyAlias`, and `keyPassword` keys. Do not commit that file, any keystore, credentials, or personal machine paths. The release script verifies the APK certificate against the configured fingerprint regardless of the signing configuration used. It does not read signing passwords. `GH_TOKEN` and related GitHub token variables are removed from the Gradle subprocess environment.

On Windows, use `python` instead of `python3` in the commands below. The release tool selects `gradlew.bat` and SDK `.exe`/`.bat` tools, including SDK paths with spaces and escaped `sdk.dir` values in `local.properties`. `JAVA_HOME` must point to the installed JDK.

## Local Android publication

This fork publishes a signed APK and `flare-update.json` together. Check remote `master`, tags, drafts, the latest manifest and pending work first. Use one version and build code higher than all released and reserved values. Never rerun the bump for an existing version commit. Use `[skip ci]` on local release commits. Do not trigger a second publisher.

From an isolated branch, use `--prepare-only` and validate the receipt, signing identity and manifest. Fast-forward master to the tested commit and push only master and its annotated `android-v<version>` tag. Upload only the APK and manifest to a draft, download both, verify their hashes and the APK signature, and recheck the remote commit before publishing as latest. Check both public downloads and the in-app update URL. The one-command publisher below pushes the current branch, so use it only from master.

The optional `.github/workflows/android-apk-release.yml` workflow requires explicit dispatch on this fork's master. It plans a separate version commit and tag, tests the APK, checks the existing signing identity and verifies the draft before publication. A push never launches this publisher. Its only signing secret is `FLARE_ANDROID_KEYSTORE_BASE64`. Never include signing material or build receipts in a release.

## Release in one command

1. Finish the source changes, then increment the patch version and build code:

   ```console
   python3 -B scripts/android_release.py --bump-version
   ```

   For example, this changes `1.8.0` / `1808` to `1.8.1` / `1809`, and checks Android's maximum version code. When intentionally moving to a new major/minor line, configure its initial plain version (for example `1.9.0`) and continue increasing `versionCode` globally. Check the latest CI release before a local release: the committed baseline may be older than published builds.

2. Write UTF-8 release notes, then commit all source and version changes. Keep notes outside the repository or commit them too. The tool rejects tracked changes and untracked files; ignored build outputs are allowed.

3. From the repository root, run:

   ```console
   python3 -B scripts/android_release.py --notes-file /path/to/release-notes.md
   ```

The command checks GitHub authentication, runs the release tool's tests and `:app:testDebugUnitTest`, builds `:app:assembleRelease`, and verifies the APK package ID, version, minimum SDK and signing certificate. Existing generated release APK output is moved into `build/android-release/.previous-apks/`, so an old APK cannot satisfy a failed or skipped build. Source content and the Git commit are checked before and after building.

The prepared files are stored under `build/android-release/android-v1.8.1/` (using the configured version). The folder contains the APK, `flare-update.json`, release notes and `build-receipt.json`. The receipt binds the commit, source content and file hashes to the successful test/build run. Do not hand-edit the manifest or receipt.

Only after successful local preparation does the tool push the current branch and its annotated tag, create a **draft** GitHub Release, upload the APK and manifest, and download both assets to compare their hashes. It then publishes the release and marks it latest. The public unauthenticated manifest is checked after publishing. Existing published releases are never overwritten; a partial draft can be resumed only if all existing assets match the local SHA-256 digests. If an upload or verification fails, the draft stays unpublished, and the previous latest release remains usable.

The script rejects version codes that do not advance beyond the current public manifest. The initial fork release has no previous manifest and is required to exceed the installed baseline `1780`.

## Prepare, inspect, then publish

Preparing is local and does not require GitHub authentication:

```console
python3 -B scripts/android_release.py --prepare-only --notes-file /path/to/release-notes.md
```

After reviewing or installing the prepared APK, publish exactly that verified build:

```console
python3 -B scripts/android_release.py --publish-existing build/android-release/android-v1.8.1
```

Publishing rechecks the source commit, clean tree, source fingerprint, APK hash, manifest hash, APK metadata and certificate. If the source or version changes after preparation, commit and rebuild. To deliberately rebuild the same unpublished version, move its existing prepared folder aside first. Generated backups can be reviewed and removed manually when no longer needed.

A machine-specific Gradle network initialization script can be passed without committing its path:

```console
FLARE_GRADLE_INIT_SCRIPT=/path/to/local-network.init.gradle python3 -B scripts/android_release.py --prepare-only --notes-file /path/to/release-notes.md
```

Optional safe Gradle options can be repeated, for example `--gradle-arg=--offline` or `--gradle-arg=-Dorg.gradle.workers.max=2`. The repository's KMP plugin compatibility diagnostic has a known false positive; only this exact task exclusion is supported:

```console
python3 -B scripts/android_release.py --prepare-only --notes-file /path/to/release-notes.md --gradle-arg=--exclude-task=kmpPartiallyResolvedDependenciesChecker
```

This bypasses only that diagnostic; `:app:testDebugUnitTest` and `:app:assembleRelease` still run. All other task exclusions, dry runs and debug logging are rejected. A Gradle init script is trusted local build configuration; do not use one that suppresses tests or rewrites release metadata.

## Update manifest contract

The client always checks this public URL without credentials:

`https://github.com/Natsuneko3/Flare/releases/latest/download/flare-update.json`

Example (hash and size come from the actual APK):

```json
{
  "schemaVersion": 1,
  "applicationId": "dev.dimension.flare.videofix",
  "versionCode": 1809,
  "versionName": "1.8.1",
  "minSdk": 26,
  "apkFileName": "Flare-1.8.1-arm64-v8a.apk",
  "sha256": "<64 lowercase hexadecimal characters>",
  "sizeBytes": 12345678,
  "releaseTag": "android-v1.8.1",
  "releaseNotes": "Release notes shown in the app"
}
```

The APK URL is derived from the fixed repository, `releaseTag`, and `apkFileName`: `https://github.com/Natsuneko3/Flare/releases/download/<releaseTag>/<apkFileName>`. A multi-ABI or ABI-independent APK uses `universal` in its filename. Neither the manifest nor the APK needs a GitHub token to download.

The publisher applies the same limits as the Android client: the complete UTF-8 JSON document, including formatting and release notes, must be at most 64 KiB; the APK must contain at least one byte and be at most 256 MiB; `releaseTag` and `apkFileName` must each be safe ASCII path segments of at most 128 characters. `versionName` is limited to 256 UTF-16 code units. A violation stops preparation or publication. Existing public and prepared manifests are also read with the 64 KiB limit.

Run the standalone release-tool checks without invoking Gradle or contacting GitHub:

```console
python3 -B scripts/test_android_release.py
python3 -B scripts/test_github_android_release.py
ruby .github/scripts/test_ci_workflow.rb
```
