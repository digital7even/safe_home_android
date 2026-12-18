<p align="center"><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="110" alt="Safe Home"></p>

<h1 align="center">Safe Home für Android</h1>
<p align="center"><b>Deine Alarmanlage in der Hosentasche – und auf dem Startbildschirm.</b><br>
Die native App zur Home-Assistant-Integration <a href="https://github.com/digital7even/safe_home">Safe Home</a>.</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8%2B-34D399?style=for-the-badge&logo=android&logoColor=white" alt="Android 8+">
  <img src="https://img.shields.io/badge/Home%20Assistant-Safe%20Home-3B7BFF?style=for-the-badge&logo=homeassistant&logoColor=white" alt="Home Assistant">
  <img src="https://img.shields.io/badge/Sprache-Deutsch%20%7C%20English-A78BFA?style=for-the-badge" alt="Deutsch | English">
</p>

---

## Auf einen Blick

- 🛡️ **Alarmanlage bedienen** – Zuhause, Unterwegs, Nacht, Teilbereiche, Sirene stumm, Sofort scharf und Panikalarm
- 📱 **Widgets** für den Startbildschirm – aufgebaut wie die Dashboard-Karten, alles direkt im Widget bedienbar
- 🚨 **Alarm im Vollbild mit Warnton** – sofort, auch auf dem Sperrbildschirm und im Stumm-Modus, ohne Google-Dienste
- 📍 **Anwesenheit** – die App ist Device Tracker für Home Assistant
- 🔒 **Keine Cloud, kein Tracking** – die App spricht nur mit deinem eigenen Home Assistant

## Funktionen

### Bedienung

- **Anmelden mit deinem Home-Assistant-Konto** – Adresse eingeben, Benutzername und Passwort, auch mit Zwei-Faktor-Code.
- **Neue Server-Adresse?** – unter *Einstellungen → Konto → Ändern* eintragen. Die App meldet sich dort automatisch mit der bisherigen Anmeldung an und fragt nur nach den Login-Daten, wenn das nicht klappt.
- **Alle Modi und Teilbereiche** – Zuhause, Unterwegs, Nacht, Teilbereiche wie Garage oder Gartenhaus, *Sirene stumm*, *Sofort scharf* während der Ausgangsverzögerung und Panikalarm (2 Sekunden halten).
- **PIN-Abfrage** wie auf den Dashboard-Karten – mit Ziffernblock oder Text-Code, inklusive Sperre nach zu vielen Fehlversuchen.
- **Live-Zustand** – Status mit Countdown, Teilbereiche, Personen mit ihren Profilbildern, offene Sensoren, schwache Batterien, Haushalts-Meldungen und Protokoll. Bei Alarm wird die ganze App rot.
- **Automatik** – Anwesenheits- und Nacht-Automatik sowie den **Urlaubsmodus** direkt in der App ein- und ausschalten.
- **Was passiert als Nächstes?** – der nächste geplante Schritt, z. B. „22:30 → Nacht (Zeitplan)“.
- **Letzte Alarme** – zu jedem Alarm ein Bericht: welcher Sensor zuerst, Sirene, Meldungen mit ✓ oder ✗ und wer entschärft hat.
- **Einstellungen für Admins** – Administratoren öffnen die komplette Safe-Home-Einstellungsseite direkt in der App, automatisch angemeldet. Alle anderen sehen nur die Bedienung.

### Widgets

Drei Widgets im Design der Alarmanlage. Jeder Knopf wirkt direkt im Widget – die App muss dafür nicht geöffnet werden.

| Widget | Größe | Inhalt |
|---|---|---|
| **Kompakt** | 4×2 | Status mit Countdown und Fortschrittsbalken, *Sirene stumm*, *Sofort scharf*, Teilbereiche zum Aufklappen, Banner bei Alarm in einem Teilbereich, Moduswahl |
| **Quadrat** | 1×1, 2×2, 3×3 | Zustand oben, in der Mitte wählbar Status, Personen mit Profilbild und SOS-Taste, unten die Moduswahl. Als 1×1 ein Symbol mit Schnellwahl |
| **Leiste** | 1×1 bis 1×5 | Einzeilig und kompakt: Safe-Home-Logo, Personen mit Profilbild und Status, der gewählte Modus mit Namen, die anderen als Symbol – je breiter, desto mehr |

- **PIN direkt im Widget** – braucht ein Knopf einen PIN, erscheint ein Ziffernblock im Widget. Wo dafür kein Platz ist, öffnet sich ein kleines Fenster über dem Startbildschirm.
- **Schutz vor Versehen** – die SOS-Taste löst erst nach zweimaligem Tippen aus, die Schnellwahl im 1×1-Widget fragt einmal nach („Unterwegs?“).
- **Einrichtung** – Titel und Inhalt legst du beim Hinzufügen fest, später per langem Druck → Einstellungen.
- **Immer aktuell** – solange der Bildschirm an ist, zeigen die Widgets jede Änderung sofort und laden alle 10 Sekunden nach; beim Einschalten des Bildschirms sofort. Bei ausgeschaltetem Bildschirm ruht die Verbindung. Abschaltbar in den Einstellungen der App (*Widgets live aktualisieren*).

### Push-Benachrichtigungen

Auf Wunsch hält die App eine eigene, stromsparende Verbindung zu deinem Home Assistant – ganz ohne Google-Dienste oder fremde Server.

- **Im Vollbild, ohne Ton** – du wählst, welche Meldungen im Vollbild erscheinen: Einbruchalarm, Alarm in einem Teilbereich, Eingangsverzögerung, Haushalts-Meldungen und Kritische Push-Benachrichtigungen. Auch auf dem Sperrbildschirm und auch, wenn Safe Home dieses Gerät gar nicht benachrichtigt.
- **Akustische Warnungen, auch im Stumm-Modus** – du legst fest, welche Alarme zusätzlich einen Warnton bekommen: Einbruchalarm, Alarm in einem Teilbereich, Eingangsverzögerung, Haushalts-Meldungen und kritische Push-Nachrichten. Der Ton läuft über den Kanal „Wecker“ in Schleife, bis du ihn mit *Warnton aus* abschaltest oder der Alarm endet. Als Warnton wählst du einen der Wecktöne deines Telefons. Auf Wunsch nur in bestimmten Modi (z. B. nur *Unterwegs* oder *Nacht*), nur zu eigenen Zeiten oder im Sirenen-Zeitfenster von Safe Home – mit voller Lautstärke und auch bei „Nicht stören“. Alle Optionen stehen auf einer eigenen Seite, in den Einstellungen siehst du sie in einem Satz zusammengefasst.
- **Push-Nachrichten von Safe Home** (`notify.mobile_app_<gerät>`) kommen direkt an – mit Bild der Kamera und den Tasten *Sirene stumm* und *Entschärfen*. *Entschärfen* funktioniert erst nach dem Entsperren des Handys.
- **Komplett abschaltbar.** Ist die Funktion aus, läuft nichts im Hintergrund.

### Anwesenheit

- Die App meldet sich bei Home Assistant als Gerät an und liefert den Standort – stromsparend, dazu eine Geofence um die Home-Zone für sofortiges Kommen und Gehen. Damit funktioniert die **Anwesenheits-Automatik** von Safe Home.
- **Freiwillig:** Ob der Standort gesendet wird, entscheidest du bei der Einrichtung – und jederzeit in den Einstellungen der App.
- Der eigenen Person in Home Assistant wird der Tracker nur zugeordnet, wenn du **Meiner Person zuordnen** anhakst.

## Voraussetzungen

- **Home Assistant**, aus dem Internet oder im eigenen WLAN erreichbar
- die Integration **[Safe Home](https://github.com/digital7even/safe_home)** – empfohlen ab Version 1.27.0 (Was passiert als Nächstes, Alarmberichte, Urlaubsmodus)
- ein Benutzerkonto in Home Assistant mit Anmeldung per Benutzername und Passwort (Standard)
- ein Android-Handy ab **Android 8**

## Installation

1. Unter [**Releases**](../../releases/latest) die Datei `SafeHome-<version>.apk` herunterladen.
2. Die Datei auf dem Handy öffnen. Beim ersten Mal fragt Android, ob Apps aus dieser Quelle installiert werden dürfen – erlauben.
3. Safe Home starten.

**Updates** installierst du genauso – einfach die neue Version über die alte spielen. Anmeldung und Einstellungen bleiben erhalten.

## Einrichtung

1. **Adresse eingeben** – die Adresse deines Home Assistant, z. B. `https://mein-zuhause.duckdns.org` oder `http://192.168.1.10:8123`.
2. **Anmelden** – Benutzername und Passwort deines Home-Assistant-Kontos, bei Bedarf der Zwei-Faktor-Code.
3. **Gerät einrichten** – Name des Geräts festlegen und wählen, ob **Standort senden** und **Push-Benachrichtigungen** aktiv sein sollen. Die App fragt danach die nötigen Berechtigungen ab.
4. **Push-Nachrichten von Safe Home** – in Safe Home unter *Benachrichtigungen* das neue Gerät anhaken. (Den Alarm im Vollbild zeigt die App bei eingeschalteten Push-Benachrichtigungen auch ohne diesen Schritt.)
5. **Widgets** – auf dem Startbildschirm lange drücken → *Widgets* → *Safe Home*.

Mehrere Alarmanlagen in einem Home Assistant? Die gewünschte wählst du in den Einstellungen der App.

## Datenschutz und Sicherheit

- **Nur dein Home Assistant.** Die App verbindet sich ausschließlich mit der Adresse, die du eingibst. Es gibt keine Cloud, keine Werbung, keine Analyse und keine Weitergabe an Dritte.
- **Kein gespeichertes Passwort.** Nach der Anmeldung bewahrt die App nur einen Zugangsschlüssel auf – verschlüsselt auf dem Gerät. Beim Abmelden wird er in Home Assistant widerrufen und vom Gerät gelöscht.
- **Standort nur auf Wunsch** und nur an deinen Home Assistant.
- **Gleiche Rechte wie im Browser.** Die App kann nur, was dein Home-Assistant-Konto darf. PIN, Sperre und alle Regeln von Safe Home gelten auch in der App und in den Widgets.

### Berechtigungen

| Berechtigung | Wofür |
|---|---|
| Internet | Verbindung zu deinem Home Assistant |
| Benachrichtigungen | Alarme und Push-Nachrichten |
| Vollbild-Benachrichtigung | Alarm über dem Sperrbildschirm |
| Zugriff auf „Nicht stören“ (optional) | Warnton auch bei „Nicht stören“ – nur für die Dauer des Alarms |
| Standort (auch im Hintergrund) | Anwesenheit – nur, wenn *Standort senden* an ist |
| Dienst im Vordergrund | Verbindung für Push-Benachrichtigungen und Widgets – nur, wenn eingeschaltet |
| Start nach dem Hochfahren | Push-Benachrichtigungen, Widgets und Anwesenheit nach einem Neustart fortsetzen |

## Häufige Fragen

**Die Push-Benachrichtigungen kommen verspätet oder gar nicht.**
Manche Hersteller beenden Apps im Hintergrund sehr streng. Nimm Safe Home in den Einstellungen der App von der Akku-Optimierung aus – die App weist dich darauf hin.

**Die Anwesenheit erkennt mein Kommen und Gehen nicht.**
Für die Anwesenheit braucht die App den Standort *immer* (nicht nur während der Nutzung). Prüfe außerdem, ob der Tracker deiner Person in Home Assistant zugeordnet ist.

**Ich sehe die Einstellungen von Safe Home nicht.**
Die Einstellungsseite steht nur Administratoren von Home Assistant zur Verfügung.

**Ein Widget zeigt „Nicht verfügbar“.**
Die App ist abgemeldet oder Home Assistant war nicht erreichbar. Tippe auf den Kopf des Widgets, um neu zu laden, oder öffne die App und melde dich an.

## Feedback

Fehler gefunden oder eine Idee? Erstelle ein [Issue](../../issues) – am besten mit der Version der App und von Safe Home.

Was sich in jeder Version geändert hat, steht in den [Versionshinweisen](CHANGELOG.md).

---

<p align="center">Mit ❤️ entwickelt in Deutschland · <a href="https://github.com/digital7even"><b>Digital7even</b></a></p>
