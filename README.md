# Fetchling

A small Android app that downloads files on behalf of apps that have no internet permission.

**Status: planning.** There is no code yet.

## The idea

An app without `android.permission.INTERNET` cannot open a network connection; Android enforces that. Such an app
still needs a file from the internet now and then, such as a dictionary or a model. Fetchling fetches it:

1. The app asks Fetchling for an address.
2. Fetchling asks **you**: "App X wants to download foo.zip from host.example. Allow?" You can allow it once, always
   for this app, or decline. A permanent permission can be revoked in Fetchling at any time.
3. Fetchling downloads the file and hands it to the app as a stream.

Fetchling only downloads: https and GET only, no uploads, no cookies, no logins. It keeps no copy of the files and does
nothing in the background while no download is running.

The interface is meant to be an open standard: any app may use it, and any app may implement it in place of Fetchling.

## For app developers

Do not trust the bridge. Check what you receive, for example against a SHA-256 checksum built into your app. Then even a
malicious bridge cannot slip you a manipulated file.

## License

GPL-3.0-or-later, see [LICENSE](LICENSE).
