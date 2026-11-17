<p align="center"><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="Safe Home"></p>

<h1 align="center">Safe Home für Android</h1>
<p align="center"><b>Die Schaltzentrale für deine Safe-Home-Alarmanlage</b><br>
Native Android-App für die Integration <a href="https://github.com/digital7even/safe_home">Safe Home</a> in Home Assistant.</p>

---

## Was die App kann

- **Anmelden mit deinem Home-Assistant-Konto** – Adresse der Instanz eingeben, Benutzername und Passwort, auch mit Zwei-Faktor-Code. Das Passwort wird nicht gespeichert, nur ein verschlüsselter Zugangsschlüssel.
- **Alarmanlage bedienen** – Zuhause, Unterwegs, Nacht, Teilbereiche, Sirene stumm, Sofort scharf und Panikalarm (2 s halten). PIN-Abfrage wie auf den Dashboard-Karten.
- **Live-Zustand** – Status mit Countdown, Teilbereiche, Personen mit ihren Profilbildern aus Home Assistant, offene Sensoren, schwache Batterien, Haushalts-Meldungen, Protokoll. Bei Alarm wird die ganze App rot.
- **Device Tracker** – die App meldet sich bei Home Assistant als Gerät an und liefert den Standort (stromsparend, dazu eine Geofence um die Home-Zone für sofortiges Kommen und Gehen). Damit funktioniert „Anwesenheit“ in Safe Home. Ob der Standort gesendet wird, entscheidest du bei der Einrichtung. Der eigenen Person zugeordnet wird der Tracker nur, wenn du das Kästchen *Meiner Person zuordnen* anhakst (nur als Admin, jederzeit in den App-Einstellungen änderbar).
- **Alarm-Benachrichtigungen ohne Google-Dienste** – auf Wunsch hält die App eine Dauerverbindung zu Home Assistant: Alarme erscheinen sofort im Vollbild, auch auf dem Sperrbildschirm; Push-Nachrichten von Safe Home (`notify.mobile_app_<gerät>`) kommen über den lokalen Push-Kanal – inklusive Tasten *Sirene stumm* und *Entschärfen*. **Komplett abschaltbar.**
- **Widgets für den Startbildschirm** – aufgebaut wie die Dashboard-Karten, mit denselben Funktionen, alles direkt im Widget bedienbar:
  - *Kompakt* (4×2) – Statusbox, Titel, Zustand mit Countdown und Fortschrittsbalken, *Sirene stumm* bei Alarm, *Sofort scharf* während der Ausgangsverzögerung, Teilbereiche als Punkte (antippen klappt die Liste mit *Scharf* / *Entschärfen* auf), rotes Banner mit *Entschärfen* bei Alarm in einem Teilbereich, Moduswahl Zuhause / Unterwegs / Nacht
  - *Quadrat* in drei Größen: **1×1** (Zustand als Symbol – antippen zeigt „Unterwegs?“ bzw. „Zuhause?“, erneut antippen schaltet), **2×2** (Zustand, Mitte, Moduswahl als Symbole) und **3×3** (wie die Karte: Zustand, in der Mitte wählbar Status, Personen mit Profilbild und runde SOS-Taste, Moduswahl mit Beschriftung)
  - *Leiste* (einzeilig, **1×1 bis 1×5**, kompakt: nur der gewählte Modus mit Namen, sonst Symbole) – vorn das Safe-Home-Logo, dann die Personen mit Profilbild (grüner Ring = zuhause, grau = unterwegs), dann die Knöpfe: 1×1 Zustand als Symbol, 1×2 Zustand mit Namen über die ganze Breite – beide als Schnellwahl (antippen, nochmal antippen), ab 1×3 die Modusknöpfe – der gewählte Modus mit Farbverlauf, Symbol und Namen füllt die freie Breite, die anderen nur als Symbol, ab 1×4 zusätzlich *Sirene stumm*, *Sofort scharf* und Teilbereiche. Während einer Verzögerung läuft der Countdown als Zahl mit.

  Braucht ein Knopf einen PIN, erscheint der **Ziffernblock im Widget** (beim 1×1-Widget, in der Leiste und bei Text-Codes ein kleines Fenster über dem Startbildschirm – die App öffnet sich nicht). Die SOS-Taste löst nach **zweimaligem Tippen** innerhalb von 4 Sekunden aus. Kopf antippen lädt den Zustand neu. Titel und – beim Quadrat – die Bereiche in der Mitte legst du beim Hinzufügen fest (später per langem Druck → Einstellungen). Bei Alarm wird das ganze Widget rot. Aktuell sind die Widgets sofort, solange die Dauerverbindung läuft – sonst nach jedem Knopfdruck, nach Ablauf eines Countdowns und alle 30 Minuten.
- **Admins** öffnen in der App die komplette **Safe-Home-Einstellungsseite** – automatisch angemeldet. Normale Benutzer sehen nur die Bedienung.
- Deutsch und Englisch, ab Android 8.

## Installation

1. Unter **Releases** (oder *Actions → letzter Lauf → Artifacts*) die Datei `SafeHome-<version>.apk` laden.
2. Auf dem Handy öffnen und die Installation aus dieser Quelle erlauben.
3. App starten, Adresse von Home Assistant eingeben, anmelden.

Updates lassen sich direkt über die installierte App spielen – alle Versionen sind mit demselben Schlüssel signiert.

## Voraussetzungen

- Home Assistant mit der Integration **Safe Home** (ab 1.22.0 empfohlen).
- Anmeldung mit Benutzername und Passwort muss in Home Assistant aktiv sein (Standard).
- Für Push-Nachrichten von Safe Home: in den Safe-Home-Einstellungen unter *Benachrichtigungen* das neue Gerät anhaken. Einen Alarm zeigt die App bei eingeschalteter Dauerverbindung auch ohne das sofort an.

## Bauen

Jeder Push auf `main` baut über GitHub Actions eine signierte APK, ein Tag `v*` erstellt zusätzlich ein Release. Lokal: `./gradlew assembleRelease` (Android SDK nötig).

| Secret | Inhalt |
|---|---|
| `SIGNING_KEYSTORE_B64` | Keystore (Base64) |
| `SIGNING_STORE_PASSWORD` / `SIGNING_KEY_PASSWORD` | Passwörter |
| `SIGNING_KEY_ALIAS` | Alias des Schlüssels |

---

<p align="center">Mit ❤️ entwickelt in Deutschland · <a href="https://github.com/digital7even"><b>Digital7even</b></a></p>
