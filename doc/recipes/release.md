# Recipe: release and F-Droid

Reference implementation: the release process of AdaptKey, which F-Droid builds reproducibly.

## Once

1. Create the signing key with `tools/create-signing-key.ps1`. It writes `release.keystore` and `keystore.properties` into the
   project folder; Git ignores both. The key is Fetchling's own, not AdaptKey's.
2. Back up both files outside this machine. The key is irreplaceable: without it, no update can ever be installed over an existing
   version.
3. After the first release, open a merge request at `fdroiddata` with `metadata/de.froehlichmedia.fetchling.yml` as below. This needs
   the maintainer's GitLab login.

## Every release

1. The checks of `doc/plan/fetchling-app.md`, section "Open: verification on a device", have passed for what changed.
2. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, add `fastlane/metadata/android/*/changelogs/<versionCode>.txt`.
   Commit, tag `v<versionName>`, push both.
3. Build the APK from a fresh clone at the tag, never from the working folder: cached builds differ from F-Droid's.
   `gradlew :app:assembleRelease --no-build-cache --no-configuration-cache`
4. Check it with `apksigner verify --print-certs` and publish it as `Fetchling.apk` in a GitHub release of the same tag.

## Metadata for fdroiddata

```yaml
Categories:
  - Download
License: GPL-3.0-or-later
AuthorName: Froehlich Media
SourceCode: https://github.com/m-froehlich/fetchling
IssueTracker: https://github.com/m-froehlich/fetchling/issues

AutoName: Fetchling

RepoType: git
Repo: https://github.com/m-froehlich/fetchling.git
Binaries: https://github.com/m-froehlich/fetchling/releases/download/v%v/Fetchling.apk

Builds:
  - versionName: <versionName>
    versionCode: <versionCode>
    commit: <full hash of the tagged commit>
    subdir: app
    gradle:
      - yes

AllowedAPKSigningKeys: 40b70adec48713fa6d2f8dd3ef8ce3572b659fd52367e2d47cf8a2bb96e5ff64

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: <versionName>
CurrentVersionCode: <versionCode>
```

For the reviewers: Fetchling does nothing visible without a client. The demo app in the same repository is one
(`gradlew :demo:assembleRelease`).
