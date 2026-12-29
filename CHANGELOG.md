# Versionshinweise

Alle Änderungen an der Android-App **Safe Home**. Die Integration für Home Assistant hat [eigene Versionshinweise](https://github.com/digital7even/safe_home/blob/main/CHANGELOG.de.md).

## 0.21.1 – Kein Schatten mehr in den Modusknöpfen

### Behoben
- **Zuhause, Unterwegs, Nacht:** Beim Farbwechsel war im Knopf kurz ein dunkles Rechteck zu sehen. Das Leuchten wird jetzt nur noch außen um den Knopf gezeichnet.
- Beim Ausschalten rutschten die Knöpfe kurz nach unten und wieder zurück. Sie bleiben jetzt stehen.
- „Sofort scharf schalten“ klappt sauber nach unten auf, statt hinter den Knöpfen hervorzurutschen.

## 0.21.0 – Modusknöpfe bleiben ruhig stehen

### Behoben
- **Zuhause, Unterwegs, Nacht:** Beim Tippen sprangen die Knöpfe nach unten oder oben, weil darüber der Ring und weitere Zeilen plötzlich auftauchten. Die Knöpfe bleiben jetzt an ihrem Platz, und die Farbe gleitet wieder sichtbar von einem Knopf zum anderen.
- **Ring und Countdown** blenden weich ein und aus.
- Die Taste zum sofortigen Scharfschalten steht jetzt unter den drei Knöpfen.

## 0.20.1 – Update lässt sich wieder installieren

### Behoben
- Eine Testversion von 0.20.0 ließ sich nicht über die vorhandene App installieren (*„App nicht installiert“*). Ihre interne Versionsnummer war zu niedrig. Die Nummer richtet sich jetzt immer nach der Version.

## 0.20.0 – Haus, Wohnung oder dein eigener Name

Passend zu Safe Home 1.32.0.

### Neu
- **Du bestimmst, wie dein Hauptbereich heißt:** *Haus*, *Wohnung* oder ein eigener Name, z. B. *Büro*. Die App übernimmt den Namen aus Safe Home. Einstellen kannst du ihn als Admin unter *Einstellungen → Konto und Verbindung → Haus → Wie heißt dieser Bereich?*. Ohne Auswahl heißt er *Haus*.

## 0.19.0 – „Haus“ heißt jetzt „Wohnung“

Passend zu Safe Home 1.31.0.

### Geändert
- Startseite und Einstellungen sprechen jetzt von der **Wohnung** statt vom Haus, z. B. *„Wohnung: Zuhause“* oder *„Einbruch in der Wohnung“*. Deine Einstellungen bleiben unverändert.

## 0.18.0 – Aufgeräumt: Startseite und Einstellungen

Passend zu Safe Home 1.30.0. Deine bisherigen Einstellungen werden automatisch übernommen.

### Neu
- **Alarme auf diesem Handy:** Für jedes Ereignis wählst du mit einem Tipp **Aus**, **Nachricht**, **Vollbild** oder **Mit Ton**. Das ersetzt die beiden Listen *Push-Benachrichtigungen* und *Akustische Warnungen*.
  - *Aus* ist neu: Die App zeigt für dieses Ereignis nichts mehr an. Bisher kam immer mindestens eine normale Benachrichtigung.
  - Ganz oben steht, ob Alarme sicher ankommen – oder welche Freigabe noch fehlt.
  - Modi, Uhrzeit, Teilbereiche, Stumm-Modus, Vibration und die Wahl des Warntons stehen unter **Feinheiten**.
- **Safe Home einrichten in der App (nur Admins):** Die Einstellungsseite öffnet sich ohne das Menü von Home Assistant und direkt an der passenden Stelle – Haus, Teilbereiche, Meldungen, Personen oder Übersicht. Auf der Startseite führt ein Tipp auf den Namen eines Teilbereichs direkt zu seinen Einstellungen. Bei ungespeicherten Änderungen fragt die App vor dem Schließen nach.

### Geändert
- **Startseite:** Oben steht in einem Satz, was los ist (*„Haus: Zuhause“*), darunter der nächste geplante Schritt. Der Ring erscheint nur noch bei Countdown und Alarm.
- **Reihenfolge:** Moduswahl, Panikalarm, Teilbereiche, Verlauf, Automatik und Sensoren, Letzte Alarme.
- **Teilbereiche** haben einen Knopf, der den Zustand zeigt (*Scharf* / *Unscharf*) und ihn beim Tippen wechselt. Darunter steht, ob der Teilbereich mit dem Haus mitschaltet (ab Safe Home 1.30.0).
- **Offene Sensoren in Teilbereichen** stehen jetzt mit bei den Sensoren – mit dem Namen des Teilbereichs.
- **Verlauf** (bisher *Protokoll*) zeigt längere Einträge zweizeilig.
- **Einstellungen:** drei Einträge – *Alarme auf diesem Handy*, *Standort und Gerät*, *Konto und Verbindung*.

### Behoben
- Push-Nachrichten zu einem Einbruch folgen jetzt der Einstellung des Ereignisses statt immer *Kritische Push-Benachrichtigungen* (ab Safe Home 1.30.0). Ein Alarm erscheint dadurch nicht mehr doppelt.
- Hast du den Warnton ausgeschaltet, startet ihn eine weitere Nachricht zum selben Alarm nicht neu.

## 0.17.0 – „Nicht stören“ wurde ungewollt eingeschaltet

### Behoben
- **Die App schaltete auf Android 15 und neuer immer wieder „Nicht stören“ ein.** Mit der Option *Stumm-Modus und „Nicht stören“ übergehen* merkte sich die App beim Warnton den „Nicht stören“-Zustand und stellte ihn danach wieder her. Seit Android 15 dürfen Apps das globale „Nicht stören“ aber nicht mehr ändern. Der Aufruf schaltete stattdessen einen eigenen „Nicht stören“-Modus der App ein, der danach aktiv blieb.
  - Auf Android 15 und neuer fasst die App „Nicht stören“ jetzt nicht mehr an. Der Warnton kommt trotzdem durch: Er läuft über den Kanal „Wecker“, und der Kanal *Alarm mit Warnton* darf „Nicht stören“ übergehen.
  - Die Lautstärke wird weiterhin für die Dauer des Alarms auf Maximum gestellt und danach zurückgesetzt.
  - Beim ersten Start nach dem Update schaltet die App einen hängengebliebenen eigenen Modus einmal ab. Dein eigenes „Nicht stören“ bleibt unberührt.
  - Bis Android 14 bleibt alles wie bisher.

## 0.16.0 – Push-Benachrichtigungen und Akustische Warnungen getrennt

### Behoben
- **Vollbild-Meldungen ohne Ton kamen nicht an** (z. B. Eingangsverzögerung): Die App zeigte eine Vollbild-Meldung bisher nur, wenn für die Art ein Warnton eingestellt war – oder beim Einbruchalarm. Für alles andere gab es gar keine Meldung. Jetzt gibt es dafür einen eigenen Kanal *Vollbild ohne Ton*.

### Geändert
- **Push-Benachrichtigungen** (bisher *Alarm-Benachrichtigungen*): enthält alles rund um Push – Dauerverbindung, Berechtigungen und neu die Auswahl **Im Vollbild anzeigen**: Einbruchalarm, Alarm in einem Teilbereich, Eingangsverzögerung, Haushalts-Meldungen und Kritische Push-Benachrichtigungen. Gewählte Arten erscheinen im Vollbild **ohne Ton**, abgewählte als normale Benachrichtigung.
- **Akustische Warnungen** (bisher *Warnton im Vollbild*): dieselbe Auswahl von Einbruchalarm bis Kritische Push-Benachrichtigungen. Gewählte Arten erscheinen im Vollbild **mit Warnton** – auch im Stumm-Modus. Modi, Zeitraum, Ton und Vibration bleiben wie bisher.
- Kritische Push-Nachrichten von Safe Home klingeln nicht mehr über den Kanal *Alarm*, sondern folgen diesen beiden Einstellungen.

## 0.15.0 – Server-Adresse ändern

### Neu
- **Server-Adresse ändern:** Hat dein Home Assistant eine neue Domain oder IP, änderst du die Adresse unter *Einstellungen → Konto → Ändern*. Die App prüft die neue Adresse und **meldet sich dort automatisch mit deiner bisherigen Anmeldung an** – ohne Passwort.
  - Gilt die Anmeldung dort nicht (z. B. ein anderes Home Assistant oder die Anmeldung wurde gelöscht), fragt die App **nach deinen Login-Daten** für die neue Adresse.
  - Brichst du den Login ab, bleibt alles wie vorher: alte Adresse, alte Anmeldung.
  - Widgets, Push und Live-Verbindung nutzen sofort die neue Adresse.
- **Hinweis bei fehlender Verbindung:** Ist Home Assistant länger als 20 Sekunden nicht erreichbar, zeigt die Startseite *„Hat sich die Adresse geändert?“* mit den Tasten **Adresse ändern** und **Erneut versuchen**.

## 0.14.0 – Was passiert als Nächstes, Alarmberichte, Urlaubsmodus

Passend zu Safe Home 1.27.0.

### Neu
- **Was passiert als Nächstes?** Unter dem Zustand steht der nächste geplante Schritt, z. B. *„22:30 → Nacht (Zeitplan)“* oder *„Alle weg → 17:58 Unterwegs“*.
- **Letzte Alarme:** Die Startseite zeigt die letzten Alarmberichte. Ein Tipp klappt einen Bericht auf und zeigt jeden Schritt mit Uhrzeit:
  - welcher Sensor zuerst, Sirene, Push, WhatsApp, Ansage – jeweils mit ✓ oder ✗
  - wer entschärft hat
  - Probeläufe sind mit **TEST** gekennzeichnet
- **Urlaubsmodus:** neuer Schalter *Urlaub* neben *Anwesenheit* und *Nachtzeit*, sobald der Urlaubsmodus in Safe Home eingerichtet ist.

### Verbessert
- **Warnton auf eigener Seite:** Die Einstellungen zum Warnton (Arten, Teilbereiche, Modi, Zeitraum, Ton, Vibration, Test) haben eine eigene Seite. In den Einstellungen steht nur noch eine Zeile mit Zusammenfassung, z. B. *„Einbruch, Teilbereich · nur Nacht · 22:00–07:00 · „Radar““*. Ein Tipp öffnet die Seite.
- **Beliebig viele Teilbereiche** werden angezeigt und lassen sich schalten.

### Behoben
- Versionshinweise: Die Überschriften von 0.9.0 bis 0.12.0 fehlten.

## 0.13.0 – Vollbild ohne Rahmen

### Verbessert
- **Startseite als Vollbild** wie die Custom-Karte mit „Vollbild“: kein Kasten, kein Rand, kein Schatten – der Hintergrund der Karte mit dem Schein in der Farbe des Zustands füllt den ganzen Bildschirm, auch hinter Status- und Navigationsleiste. Die Anordnung bleibt wie bei der Karte „Standard“.
- **Bei Alarm** wird der ganze Bildschirm rot, an den Rändern pulsiert ein rotes Leuchten.
- **Verbindung und Einstellungen** sitzen klein im Kopf neben der Zustands-Plakette (farbiger Punkt am Zahnrad zeigt die Verbindung).

## 0.12.0 – Aussehen wie die Dashboard-Karte

### Verbessert
- **Startseite neu gestaltet – wie die Dashboard-Karte „Standard“:** eine Karte mit Logo, Name, „Alarmanlage“ und farbiger Zustands-Plakette, darunter Ring, Zustand, Alarm-Tasten, Moduswahl, Teilbereiche, Automatik mit Personen, Sensoren, Protokoll und Panik-Taste.
- **Dieselben Symbole wie auf der Karte** – schlanke Linien-Symbole, auch in allen Widgets.
- **Schrift Inter** wie auf den Karten.
- **Ring mit Countdown:** Der Fortschritt läuft als Ring flüssig ab, die Sekunden stehen in der Farbe des Zustands direkt hinter dem Text („Unterwegs in **42s**“).
- **Modusknöpfe wie auf der Karte:** aktiver Modus mit Farbverlauf, weißer Schrift und farbigem Leuchten, Symbol im eigenen Kästchen. Bei Alarm und Eingangsverzögerung bleibt der Modus markiert, der scharf war.
- **Sensoren immer sichtbar** – mit „x überwacht“ und „Alles geschlossen & ruhig“, Chips wie auf der Karte (offen, überbrückt, Haushalt, Batterie).
- **Teilbereiche mit Tasten wie auf der Karte:** *Scharf*, *Sofort*, *Abbrechen*, *Unscharf*, *Entschärfen*.
- **Effekte:** Schein in der Farbe des Zustands mit weichem Übergang · bei Alarm rote Karte mit pulsierendem, leuchtendem Rand · Sirenen-Symbol wackelt · Punkte der Teilbereiche blinken · Banner bei Alarm in einem Teilbereich pulsiert · Schalter und Knöpfe gleiten weich, Knöpfe geben beim Tippen nach · Panik-Taste mit gestricheltem Rand.

## 0.11.0 – Richtige Namen, eigener Warnton, Warnton für Teilbereiche

### Verbessert
- **Warnton bei Alarm in einem Teilbereich** hängt nicht mehr vom Modus des Hauses ab: Standard ist jetzt **immer** – z. B. Einbruch in die Garage, während das Haus auf *Zuhause* steht. Wer möchte, stellt *nur in den gewählten Modi der Hauptanlage* ein.
- **Einzelne Teilbereiche abwählbar**, z. B. Warnton für die Garage, aber nicht für das Gartenhaus.
- **„Nur in diesen Modi“** gilt für Einbruch-Alarm und Eingangsverzögerung der Hauptanlage. Haushalts-Meldungen und kritische Push-Nachrichten kommen in jedem Modus.
- **Eigener Warnton:** In den Einstellungen wählst du einen der Wecktöne deines Telefons als Warnton. Ist der gewählte Ton nicht mehr vorhanden, spielt der Standard-Weckton.
- **Sirene stumm in den Widgets:** Das Quadrat-Widget hat jetzt die Taste *Sirene stumm* (Lautsprecher mit X), und in allen Widgets erscheint sie auch bei einem Alarm nur in einem Teilbereich. Der Alarm bleibt bestehen, bis er entschärft wird.
- Die Modi stehen in den Einstellungen untereinander – „Unterwegs“ wird nicht mehr abgeschnitten.

### Behoben
- **Sensoren und Personen erscheinen mit ihrem Anzeigenamen** – so, wie in Safe Home und auf den Dashboard-Karten – statt mit der Entitäts-ID. Die App nutzt dafür die fertigen Namen, die Safe Home ab Version 1.25.0 mitliefert.
- Konnte die App die Liste der Zustände beim Verbinden nicht vollständig laden (z. B. während Home Assistant noch startet), versucht sie es jetzt nach 5 Sekunden erneut.

## 0.10.0 – Warnton im Vollbild, auch im Stumm-Modus

### Neu
- **Warnton bei Alarm:** Ausgewählte Alarme erscheinen im Vollbild mit lautem Warnton in Schleife – auch wenn das Telefon stumm oder auf Vibration gestellt ist. Der Ton läuft über den Audiokanal „Wecker“, bis du ihn ausschaltest, der Alarm endet oder nach 10 Minuten.
- **Selbst festlegen, was dazu zählt:** Einbruch-Alarm (auch Panikalarm), Alarm in einem Teilbereich, Eingangsverzögerung, Haushalts-Meldungen (z. B. Wasser, Rauch) und kritische Push-Nachrichten von Safe Home.
- **Stumm-Modus und „Nicht stören“ übergehen:** Die Lautstärke wird für die Dauer des Alarms auf Maximum gestellt und danach zurückgesetzt. Mit der einmaligen Freigabe „Zugriff auf Nicht stören“ kommt der Alarm auch bei „Nicht stören“ durch.
- **Nur in bestimmten Modi:** z. B. nur bei *Unterwegs*, nur bei *Nacht* oder bei beiden – maßgeblich ist der Modus, der beim Alarm scharf war.
- **Zeitraum:** immer, eigene Zeit (von–bis, auch über Mitternacht) oder **wie das Sirenen-Zeitfenster von Safe Home** (braucht Safe Home ab 1.24.0). Außerhalb davon erscheint der Alarm wie gewohnt als Vollbild-Meldung, ohne Warnton im Stumm-Modus.
- **Warnton aus** – als Taste in der Alarm-Meldung und groß in der App. Der Alarm selbst bleibt dabei bestehen.
- **Vibrieren** zusätzlich zum Ton (abschaltbar) und **Warnton testen** in den Einstellungen.

## 0.9.0 – Widgets live

### Verbessert
- **Widgets zeigen Änderungen sofort.** Solange der Bildschirm an ist, hält die App die Verbindung zu Home Assistant offen – jede Änderung erscheint direkt im Widget, zusätzlich wird alle 10 Sekunden nachgeladen.
- **Beim Einschalten des Bildschirms** werden die Widgets sofort aktualisiert.
- Bei ausgeschaltetem Bildschirm ruht die Verbindung und schont den Akku (außer die Alarm-Benachrichtigungen sind an).
- Neue Einstellung **Widgets live aktualisieren** in der App – standardmäßig an, nur aktiv, wenn ein Widget auf dem Startbildschirm liegt.

## 0.8.0 – Leiste: gewählter Modus mit Namen

### Verbessert
- **Widget „Leiste“:** Der gewählte Modus (Zuhause, Unterwegs oder Nacht) erscheint jetzt als großer Knopf mit Farbverlauf, Symbol und Namen und füllt die freie Breite. Die beiden anderen Modi bleiben kompakte Symbolknöpfe.
- Während der Ausgangsverzögerung gilt der Zielmodus als gewählt, bei Eingangsverzögerung und Alarm der Modus, der scharf war.
- In der Breite 1×2 zeigt die Leiste den Zustand mit Symbol und Namen über die ganze Breite.
- Aufgeklappte Teilbereiche teilen sich die Breite und zeigen ihren Namen neben dem farbigen Punkt.

## 0.7.0 – Leiste kompakt mit Profilbildern

### Verbessert
- **Widget „Leiste“** neu gestaltet: vorn das Safe-Home-Logo, dann die Personen mit Profilbild (grüner Ring = zuhause, grau = unterwegs), dann die Knöpfe – ohne Titel und ohne Namen der Alarmanlage.
- Je breiter die Leiste, desto mehr Profilbilder (bis zu 6). Sie verdrängen nie die Knöpfe.
- Während einer Verzögerung läuft der Countdown als Zahl mit.

## 0.6.0 – Neues Widget „Leiste“

### Neu
- **Einzeiliges Widget „Leiste“** von 1×1 bis 1×5 – je breiter, desto mehr: Zustand, Schnellwahl, Moduswahl, *Sirene stumm*, *Sofort scharf* und Teilbereiche.

## 0.5.0 – Alles direkt im Widget bedienbar

### Neu
- **Quadrat-Widget auch als 1×1 und 2×2.** Die Ansicht passt sich beim Vergrößern und Verkleinern automatisch an.
- **PIN-Eingabe im Widget:** Braucht ein Knopf einen PIN, erscheint ein Ziffernblock direkt im Widget. Beim 1×1-Widget, in der Leiste und bei Text-Codes öffnet sich ein kleines Fenster über dem Startbildschirm – nicht die App.
- **SOS im Widget:** zweimal tippen innerhalb von 4 Sekunden löst den Panikalarm aus.
- **Teilbereiche im Kompakt-Widget:** Antippen der Punkte klappt die Liste mit *Scharf* und *Entschärfen* auf.
- **1×1 Schnellwahl:** Antippen zeigt den nächsten Schritt („Unterwegs?“ bzw. „Zuhause?“), erneutes Antippen schaltet.

### Verbessert
- Kein Knopf öffnet mehr die App. Antippen des Kopfbereichs lädt den Zustand neu.

## 0.4.0 – Widgets wie die Dashboard-Karten

### Neu
- **Widget „Kompakt“** (4×2) und **Widget „Quadrat“** (3×3) – aufgebaut wie die Dashboard-Karten Kompakt und Quadrat, mit denselben Funktionen: Statusbox, Countdown mit Fortschrittsbalken, *Sirene stumm*, *Sofort scharf*, Teilbereiche, Banner bei Alarm in einem Teilbereich, Personen mit Profilbild und SOS-Taste.
- **Einrichtung beim Hinzufügen:** eigener Titel und – beim Quadrat – Auswahl, was in der Mitte steht. Später änderbar per langem Druck → Einstellungen.
- Bei Alarm wird das ganze Widget rot.

### Geändert
- Die Widgets *Status*, *Leiste* und *Übersicht* aus Version 0.2.0 wurden durch die neuen ersetzt.

## 0.3.0 – Device Tracker nur auf Wunsch zuordnen

### Geändert
- **Standort senden** ist bei der Einrichtung standardmäßig aus.
- Der Device Tracker wird der eigenen Person in Home Assistant **nur noch zugeordnet, wenn du *Meiner Person zuordnen* anhakst** – bei der Einrichtung oder später in den App-Einstellungen (nur für Admins).

## 0.2.0 – Widgets und Profilbilder

### Neu
- **Profilbilder der Personen** aus Home Assistant in der App – grüner Rand, wenn zuhause, grau, wenn unterwegs.
- **Erste Widgets** für den Startbildschirm in drei Größen.

## 0.1.0 – Erste Version

### Neu
- **Anmeldung mit dem Home-Assistant-Konto**, auch mit Zwei-Faktor-Code.
- **Alarmanlage bedienen:** Zuhause, Unterwegs, Nacht, Teilbereiche, Sirene stumm, Sofort scharf, Panikalarm – mit PIN-Abfrage wie auf den Dashboard-Karten.
- **Live-Zustand** mit Countdown, Personen, offenen Sensoren, Batterien, Haushalts-Meldungen und Protokoll.
- **Device Tracker** mit stromsparender Ortung und Geofence um die Home-Zone.
- **Alarm-Benachrichtigungen ohne Google-Dienste** über eine Dauerverbindung zu Home Assistant – komplett abschaltbar.
- **Einstellungsseite von Safe Home** in der App für Admins.
- Deutsch und Englisch, ab Android 8.
