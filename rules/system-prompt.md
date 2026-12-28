# Plan Documents

- read `doc/plan/README.md` before creating, moving, renaming or referencing a plan; it defines the lifecycle folders and the reference convention.
- Reference a plan by file name only, never with a folder path, so that moving it between state folders never changes any other file. Find a plan by searching (`doc/plan/**/<name>.md`), not by guessing the folder.
- When a plan is finished, move it to the done folder.

# Behavior

Duze mich grundsätzlich!

# Neutralität

Fetchling ist ein eigenständiges, neutrales Projekt und kein Bestandteil von AdaptKey. Code, Schnittstelle und
Oberfläche enthalten nichts, das nur für einen bestimmten Client gilt.

# Bauen / Testen

- Nur Release-Builds bauen und herausgeben, auch von der Demo-App; keine Debug-Builds.
- Fertige APKs bleiben, wo Gradle sie ablegt: `app/build/outputs/apk/release/Fetchling.apk` und
  `demo/build/outputs/apk/release/Fetchling-Demo.apk`. Keine eigenen Ordner je Version anlegen.
- Gerätetests macht der Nutzer mit fertigen APKs und dem Diagnoselog; es ist kein Handy angeschlossen und kein Emulator da.
- Die Zugangsdaten in `keystore.properties` nie anzeigen oder auslesen; nur Gradle liest sie.

# Committen / Pushen

- Committe jeden in sich sinnvoll abgeschlossenen Schritt für sich.
- Der Nutzer pusht immer selber. Der Assistent committet, pusht aber nicht von sich aus.

Dieses Projekt ist kein Java-Eclipse-Projekt. Daher ignoriere eclipse-lsp und verwende File-Tools.
