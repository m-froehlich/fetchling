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

The user starts it, for example with "please release the present state". Pushing and tagging are part of it then.

1. **Ready?** Tests and lint are green, the change has been tried on a device where it matters, `versionCode` and `versionName` in
   `app/build.gradle.kts` are raised, and `fastlane/metadata/android/*/changelogs/<versionCode>.txt` exists in English and German.
2. **Push** `main`, then an **annotated tag** `v<versionName>` with the message "Fetchling <versionName>", and push it.
3. **Build** from a fresh `git clone` at the tag, with `local.properties`, `keystore.properties` and `release.keystore` copied in and
   the latter two removed afterwards:
   `gradlew :app:assembleRelease --no-build-cache --no-configuration-cache`.
   Never from the working folder and never from a `git worktree`: a stale build cache once put other code into AdaptKey's APK than
   F-Droid built from the same source.
4. **Check** with `apksigner verify --print-certs` (certificate `40b70ade…96e5ff64`) and `aapt2 dump badging` (version). The APK must
   contain no `version-control-info` entry.
5. **GitHub release** for the tag, with the asset named exactly `Fetchling.apk`, because the metadata points to that address.
   Attach `Fetchling-Demo.apk` to every release as well, so that the text needs no reference to another version and
   `releases/latest/download/Fetchling-Demo.apk` always works. If `demo`, `contract`, `design` and `diagnostics` have no code changes,
   take the file from the previous release; otherwise raise the demo's version and build it with `:demo:assembleRelease` as in step 3.
6. **Download the asset again** and compare its SHA-256 with the local build. Only then is the release done.

F-Droid finds the tag by itself, builds it and compares the result with the asset. Its log is at
`https://monitor.f-droid.org/builds/log/de.froehlichmedia.fetchling/<versionCode>`.

## The merge request at F-Droid (only for the first version)

- **Order:** tag and GitHub release first, the merge request afterwards; its checks download the asset.
- **No newer tag while it is open**, or its `checkupdates` check fails. If a new version is needed, update the metadata as well.
- **Upload the file as it is, through the API** (`glab`), never by copy and paste: that turns the line ends into CRLF, and the checks
  fail.
- The metadata has to look exactly as `fdroid rewritemeta` would write it: no quotes around versions, blank lines only where they are
  below. Only the latest version belongs in `Builds`.
- `subdir: app` makes `output:` unnecessary. Reviewers expect reproducible builds, R8, fastlane texts and screenshots; all of that is
  in place.
- Answers to reviewers are the user's own: draft them and ask before posting.
- **The six-month rule:** an app has to be developed in public for six months, unless its author maintains another app on F-Droid. The
  request names AdaptKey for that.
- **GitLab's API could not create the branch** ("Deadline Exceeded"), because the fork was months behind. What worked: clone F-Droid's
  `fdroiddata` with `--shallow-since` a date before the state of the fork, commit the one file on top, and push only that branch to the
  fork.

The request for 1.0.0 is https://gitlab.com/fdroid/fdroiddata/-/merge_requests/64700, opened on 2026-12-28.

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
  - versionName: 1.0.0
    versionCode: 3
    commit: cde2f15f869c7934f0ff4110b40c3b7df4154990
    subdir: app
    gradle:
      - yes

AllowedAPKSigningKeys: 40b70adec48713fa6d2f8dd3ef8ce3572b659fd52367e2d47cf8a2bb96e5ff64

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: 1.0.0
CurrentVersionCode: 3
```

For the reviewers: Fetchling does nothing visible without a client. The demo app in the same repository is one
(`gradlew :demo:assembleRelease`).
