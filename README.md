# Fetchling

A small Android app that downloads files on behalf of apps that have no internet permission.

**Status:** released. The APK is in the [releases](https://github.com/m-froehlich/fetchling/releases).

## The idea

An app without `android.permission.INTERNET` cannot open a network connection; Android enforces that. Such an app
still needs a file from the internet now and then, such as a dictionary or a model. Fetchling fetches it:

1. The app asks Fetchling for an address.
2. Fetchling asks **you**: "App X wants to download foo.zip from host.example. Allow?" You can allow it once, always
   for this app, or decline. A permanent permission can be revoked in Fetchling at any time.
3. Fetchling downloads the file and hands it to the app as a stream.

Fetchling only downloads: https and GET only, no uploads, no cookies, no logins. It keeps no copy of the files and does
nothing in the background while no download is running.

Every request can carry data, if only in its address. Fetchling therefore asks again, even about an app that is always allowed, when it
uses a new host, makes many downloads in a day or sends an unusually long address. That keeps the amount small, but cannot rule it out.

The interface is an open standard: any app may use it, and any app may implement it in place of Fetchling. It is described
in the [Download Bridge Contract](contract/SPEC.md).

## For app developers

Do not trust the bridge. Check what you receive, for example against a SHA-256 checksum built into your app. Then even a
malicious bridge cannot slip you a manipulated file.

The app in [demo/](demo) shows a complete client without internet permission. Its `BridgeClient` and `PartialFile` are written to be
copied into other apps.

## Languages

Fetchling speaks the same 32 languages as [AdaptKey](https://github.com/m-froehlich/adaptkey). Apart from English and German, the
texts have been translated by an AI and not yet been checked by native speakers. Corrections are welcome, as an issue or a pull
request; the texts are in `app/src/main/res/values-*/strings.xml`.

## Building

```
gradlew assembleRelease testReleaseUnitTest
```

This needs JDK 17 or 21 and the Android SDK 35. Without a `keystore.properties` the APKs are unsigned and cannot be
installed as they are.

## License

- Fetchling: GPL-3.0-or-later, see [LICENSE](LICENSE).
- The interface in `contract/`, the demo in `demo/`, the log in `diagnostics/` and the
  design in `design/`: Apache-2.0, see [contract/LICENSE](contract/LICENSE), so that any app can
  adopt them.
