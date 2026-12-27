# Fetchling — Plan: Download-Bridge als offener Einbahn-Standard

**Status: PLAN (2026-12-27) — besprochen, keine Zeile Code. Offen sind die Punkte in §10.**

Origin: hervorgegangen aus dem AdaptKey-Plan `one-way-download-bridge.md` (Nutzer-Diskussionen 2026-12-22 und
2026-12-27, dort Thema D-679). Hier steht alles zur Bridge und zur Schnittstelle; im AdaptKey-Repo steht nur noch die
Anbindung. AdaptKey ist der erste Client, aber kein Sonderfall.

---

## 1. Ausgangslage

- Eine App ohne `INTERNET`-Permission kann nachweisbar nichts nach Hause senden. Braucht sie doch einmal eine Datei,
  bleibt nur der Umweg: Download im Browser, dann Import über den Datei-Picker. Bei großen Dateien (AdaptKeys Modell hat
  ~378 MB) und auf schwachen Geräten ist das schmerzhaft.
- Fetchling stellt NUR eingehende Downloads bereit: streng genommen keine Straße "ins" Internet, sondern "aus dem
  Internet".
- Android kennt keine Permission "nur eingehend"; `INTERNET` ist all-or-nothing. Sollte sich das je ändern, ist der
  Contract die Nahtstelle, an der Clients umsteigen.

## 2. Was entsteht

- **Contract-Spec:** neutral, englisch; von jeder App nutzbar und von jeder App implementierbar.
- **Fetchling:** die Referenz-Implementation, Package-ID `de.froehlichmedia.fetchling` (Nutzer-Entscheid 2026-12-27).
  Eine Activity, ein Service/Provider, winzig genug für ein Einzelaudit.
- **Demo-App** im selben Repo (Nutzer-Entscheid 2026-12-27): ohne Client tut die Bridge nichts Sichtbares. Die Demo
  macht sie für F-Droid-Prüfer testbar und ist die Vorlage für fremde Clients.
- **Conformance-Beschreibung** für andere Implementierungen.

Warum offen: eine proprietäre Bridge wäre nur ihr eigener Audit-Gegenstand und zugleich der natürliche
Supply-Chain-Angriffspunkt. Realistisch bekommen kleine Utility-Apps wenig freiwillige Audit-Aufmerksamkeit; sie
entsteht am ehesten dort, wo dritte Apps selbst auf eine korrekte Bridge angewiesen sind.

## 3. Threat Model

- **Aus Sicht des Clients ist jede Bridge ein FEINDLICHER Akteur.** Die Spec verlangt von Clients nie, der Bridge zu
  vertrauen, sondern den Inhalt selbst zu prüfen (Prüfsumme im Client). Der Contract enthält keinen Pfad zu Daten des
  Clients.
- **Aus Sicht der Bridge ist jeder Client ein möglicher Missbraucher:** eine netzlose App könnte sich über die Bridge
  Netzzugang verschaffen, Daten in der URL hinausschmuggeln oder das Heimnetz abtasten. Dagegen stehen die Rückfrage (§6),
  die Netz-Regeln (§7) und der Strict-Mode (§8).
- **Was die Bridge erfährt:** welche App wann welche URL geladen hat; so viel wie heute Browser und Server.

## 4. Der Contract

- **Transport:** bound Service mit AIDL oder read-only ContentProvider (offen, §10). Große Dateien laufen zwingend als
  Stream über `ParcelFileDescriptor`.
- **Request:** die URL und ein optionaler Start-Offset in Bytes (Default 0), sonst nichts. GET-only, https-only, kein
  POST, keine Auth-/Cookie-Features. Header-Minimum, keine Identitäts-Extras.
- **Fortsetzen (Nutzer-Entscheid 2026-12-27):** der Offset wird als HTTP-`Range` weitergereicht, damit ein Abbruch bei
  370 von 378 MB nicht von vorn beginnt. Die Teildatei liegt beim Client; die Bridge legt nichts auf Disk ab. Die Antwort
  sagt, ab welchem Offset der Stream wirklich beginnt: ignoriert der Server den `Range`, ist das 0, und der Client
  verwirft seinen Teil. Eine Prüfsumme gilt immer der ganzen Datei. Gehört von Anfang an in den Contract, weil ein offener
  Standard sich nachträglich schwer ändert.
- **Response:** Stream mit tatsächlichem Start-Offset und Gesamtgröße (falls bekannt) oder definierte Fehlercodes
  (offline, abgebrochen, vom Nutzer abgelehnt, Policy-Verweigerung).
- **Aufrufer-Identität:** über Binder (`getCallingUid` → PackageManager), nie aus der Anfrage. Ein Client kann sich nicht
  verkleiden. Auf ihr beruhen Rückfrage und dauerhafte Erlaubnis (§6).
- **Redirects (Vorschlag):** max. 5 Hops, durchgehend https, jeder Hop muss die Regeln aus §7 und §8 selbst erfüllen.

## 5. Discovery

- Der Standard definiert einen Action-String; Bridge-Apps deklarieren ihn im Manifest. Clients finden Implementierungen
  per PackageManager-Query (mit `<queries>` für die Paket-Sichtbarkeit ab API 30).
- **Kein Broadcast:** spoof- und timing-anfällig, die Antwort müsste ohnehin per PackageManager nachgeprüft werden.
- Der Action-String trägt den Namen Fetchling nicht, weil auch fremde Bridges ihn deklarieren.

## 6. Rückfrage und Erlaubnis (Nutzer-Entscheid 2026-12-27)

- Jede Anfrage wird in der Bridge selbst bestätigt, nie in der anfragenden App: "AdaptKey möchte foo.zip von host.example
  laden. Erlauben?" App-Name und Icon kommen aus der Binder-verifizierten Identität; der Host wird immer angezeigt.
- Antworten: "Ablehnen", "Einmal erlauben", "Dieser App immer erlauben". Letzteres gilt für alle künftigen Downloads
  dieser App.
- Die Bridge listet die dauerhaft erlaubten Apps; jede Erlaubnis ist dort widerrufbar. Sie hängt an Paketname UND Signatur
  der anfragenden App, damit eine andere App unter gleichem Namen sie nicht erbt.
- Verworfen wurde ein 5-Minuten-Zeitfenster: 378 MB in 5 Minuten verlangen dauerhaft rund 10 Mbit/s; der harte Stopp
  träfe genau den Fall, für den es die Bridge gibt.
- Zu klären in M0: wie die Rückfrage auf den Bildschirm kommt. Android schränkt das Öffnen von Activities aus dem
  Hintergrund ein; naheliegend ist, dass der Client die Rückfrage aus seiner sichtbaren Activity heraus öffnet.

## 7. Laufzeit- und Netz-Regeln

- **Default inaktiv:** kein `BOOT_COMPLETED`-Receiver, kein WorkManager, keine Alarme, kein Sync-Adapter.
- **Während eines Downloads:** Foreground Service mit Notification, Fortschritt und Abbrechen; danach endet er.
- **Heimnetz gesperrt:** Loopback, Link-Local und private Adressbereiche (IPv4 und IPv6), geprüft an der aufgelösten IP
  und bei jedem Redirect-Hop erneut.
- Kein Content-Cache, keine Telemetrie.

## 8. Strict-Mode: nur URLs ohne GET-Parameter (Nutzer-Idee 2026-12-22)

- **Was er schließt:** den bequemsten Schmuggel-Pfad, Daten im Query-String (`?data=...`).
- **Was er NICHT schließt:** Pfad-Segmente und Subdomains tragen Daten genauso gut (`/log/wort1/wort2`,
  `daten.host.example`). Die Form einer URL beweist nie, dass keine Daten darin stecken.
- Optional in den Einstellungen. Empfehlung: Default AUS, weil Hosts mit signierten URLs (presigned S3, Azure SAS) sonst
  ausfallen (offen, §10).

## 9. Meilensteine

- **M0 — Contract-Freeze:** die offenen Punkte aus §10 entscheiden, danach die Contract-Spec schreiben.
- **M1 — Fetchling und Demo-App:** alles aus §4 bis §8, mit Tests; GERÄT-Verifikation mit einer großen Datei, inkl.
  Abbruch und Fortsetzen.
- **M2 — Veröffentlichung:** reproduzierbarer Build, Aufnahme bei F-Droid.

Nichts davon wartet auf AdaptKey. Umgekehrt wartet die Anbindung in AdaptKey auf M2.

## 10. Offene Punkte

- AIDL oder ContentProvider. Empfehlung AIDL: Start-Offset, Gesamtgröße, Fehlercodes und Abbrechen lassen sich sauberer
  abbilden.
- Action-String. Vorschlag: `de.froehlichmedia.downloadbridge.action.FETCH`.
- Redirect-Regeln (Vorschlag in §4).
- Strict-Mode: Default (Empfehlung in §8).
- Weg der Rückfrage auf den Bildschirm (§6).
- Lizenz der Schnittstelle: die App steht unter GPL-3.0-or-later wie AdaptKey. Für Spec, AIDL-Dateien und Demo-App wäre
  eine freizügige Lizenz (z. B. Apache-2.0) zu überlegen, damit auch Apps unter anderen Lizenzen sie übernehmen können.
