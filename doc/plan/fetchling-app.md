# Fetchling — Plan: Download-Bridge als offener Einbahn-Standard

**Status: PLAN (2026-12-27) — besprochen. Die Contract-Spec liegt als Entwurf vor
(`contract/SPEC.md`), Fetchling selbst hat noch keine Zeile Code.**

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

Verbindlich ist `contract/SPEC.md` samt den AIDL-Dateien in `contract/aidl/`; hier stehen nur die Entscheidungen und ihre
Gründe.

- **Transport: AIDL-Service (Nutzer-Entscheid 2026-12-27)** statt ContentProvider: Start-Offset, Gesamtgröße, Fehlercodes und
  Abbrechen lassen sich sauberer abbilden. Der Inhalt läuft als Stream über einen `ParcelFileDescriptor`.
- **Request:** URL und Start-Offset, sonst nichts.
- **Fortsetzen (Nutzer-Entscheid 2026-12-27):** damit ein Abbruch bei 370 von 378 MB nicht von vorn beginnt. Die Teildatei
  liegt beim Client; die Bridge legt nichts auf Disk ab.
- **Ende des Streams ist kein Erfolg:** ein Abbruch sieht am Stream genauso aus. Erst `onFinished( STATUS_OK, bytesSent )`
  bestätigt die vollständige Datei.
- **Aufrufer-Identität:** über Binder, nie aus der Anfrage. Ein Client kann sich nicht verkleiden.
- **Redirects:** höchstens 5, durchgehend https, jeder wird neu geprüft; keine zweite Rückfrage.

## 5. Discovery

- Action-String `de.froehlichmedia.downloadbridge.action.FETCH` (Nutzer-Entscheid 2026-12-27). Er trägt den Namen Fetchling
  nicht, weil auch fremde Bridges ihn deklarieren.
- **Kein Broadcast:** spoof- und timing-anfällig, die Antwort müsste ohnehin per PackageManager nachgeprüft werden.

## 6. Rückfrage und Erlaubnis (Nutzer-Entscheid 2026-12-27)

- Jede Anfrage wird in der Bridge selbst bestätigt, nie in der anfragenden App: "AdaptKey möchte foo.zip von host.example
  laden. Erlauben?" Antworten: "Ablehnen", "Einmal erlauben", "Dieser App immer erlauben".
- Die Bridge listet die dauerhaft erlaubten Apps; jede Erlaubnis ist dort widerrufbar. Sie hängt an Paketname UND Signatur
  der anfragenden App.
- **Weg auf den Bildschirm:** die Bridge schickt dem Client einen `PendingIntent`, den er aus seiner sichtbaren Activity
  öffnet. Aus dem Hintergrund darf die Bridge selbst kein Fenster öffnen. Clients mit Ziel Android 14 oder neuer müssen das
  Öffnen ausdrücklich freigeben, sonst wird es ohne Fehlermeldung blockiert
  (https://developer.android.com/guide/components/activities/background-starts).
- Verworfen wurde ein 5-Minuten-Zeitfenster: 378 MB in 5 Minuten verlangen dauerhaft rund 10 Mbit/s; der harte Stopp
  träfe genau den Fall, für den es die Bridge gibt.

## 7. Laufzeit- und Netz-Regeln

- **Default inaktiv:** kein `BOOT_COMPLETED`-Receiver, kein WorkManager, keine Alarme, kein Sync-Adapter.
- **Während eines Downloads:** Foreground Service mit Notification, Fortschritt und Abbrechen; danach endet er. Hat der Client
  eine Dauererlaubnis, ist kein Fenster der Bridge sichtbar, und Android kann den Start des Foreground Service verweigern
  (https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start). Dann läuft der Download ohne
  ihn weiter, solange der Client gebunden ist. Wie gut das trägt, wenn der Nutzer die App wechselt, muss M1 am Gerät zeigen.
- **Heimnetz gesperrt:** Loopback, Link-Local und private Adressbereiche (IPv4 und IPv6), geprüft an der aufgelösten IP
  und bei jedem Redirect-Hop erneut.
- Kein Content-Cache, keine Telemetrie.

## 8. Strict-Mode: nur URLs ohne GET-Parameter (Nutzer-Idee 2026-12-22)

- **Was er schließt:** den bequemsten Schmuggel-Pfad, Daten im Query-String (`?data=...`).
- **Was er NICHT schließt:** Pfad-Segmente und Subdomains tragen Daten genauso gut (`/log/wort1/wort2`,
  `daten.host.example`). Die Form einer URL beweist nie, dass keine Daten darin stecken.
- Optional in den Einstellungen, Default AUS (Nutzer-Entscheid 2026-12-27), weil Hosts mit signierten URLs (presigned S3,
  Azure SAS) sonst ausfallen.

## 9. Meilensteine

- **M0 — Contract-Entwurf:** `contract/SPEC.md` und die AIDL-Dateien. Eingefroren wird Version 1 erst mit der ersten
  Veröffentlichung (M2), damit Erkenntnisse aus M1 noch einfließen können.
- **M1 — Fetchling und Demo-App:** alles aus §4 bis §8, mit Tests; GERÄT-Verifikation mit einer großen Datei, inkl.
  Abbruch und Fortsetzen.
- **M2 — Veröffentlichung:** reproduzierbarer Build, Aufnahme bei F-Droid.

Nichts davon wartet auf AdaptKey. Umgekehrt wartet die Anbindung in AdaptKey auf M2.

## 10. Lizenzen (Nutzer-Entscheid 2026-12-27)

- Fetchling: GPL-3.0-or-later, wie AdaptKey (`LICENSE`).
- Contract-Spec, AIDL-Dateien (`contract/LICENSE`) und Demo-App: Apache-2.0, damit auch Apps unter anderen Lizenzen sie
  übernehmen können.
