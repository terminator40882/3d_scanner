# Scanraum

[Signierte APK herunterladen](https://raw.githubusercontent.com/terminator40882/3d_scanner/download/Scanraum.apk) · [Releases](https://github.com/terminator40882/3d_scanner/releases) · [Builds](https://github.com/terminator40882/3d_scanner/actions)

Android ab Version 10. Die App erzeugt lokal eine erste 3D-Form aus den Umrissen mehrerer Fotos. Sie ist für einfache, kontrastreiche Teile gedacht. Der erste Test auf dem OPPO Find X9 Ultra steht aus.

## Ausprobieren

1. Öffne **Testscan** und wähle **3D-Modell berechnen**. Die synthetische Distanzhülse hat 60 mm Außendurchmesser, 40 mm Höhe und eine Bohrung von 16 mm. Ziehen dreht das Modell. Zwei Finger zoomen. Zwei kurze Berührungen messen einen Abstand zwischen Oberflächenzellen.
2. Lege für einen echten Scan das Teil vor einen einfarbigen, kontrastreichen Hintergrund. Vermeide harte Schatten. Halte die Kamera aufrecht und das Objekt mittig. Lass rundherum Platz.
3. Gehe mit gleichem Abstand langsam im Kreis. Die Automatik nimmt neue Blickwinkel auf, prüft die Kontur und verwirft ungeeignete Bilder. Tippen fokussiert. Die Anzeige zählt seitliche Richtungen in 15-Grad-Schritten. Fotografiere auch von oben. Für die Unterseite drehst du das Teil aus Sicht der ersten Aufnahme nach hinten um die waagerechte Achse. Bei versetzter Lage lässt sich der Drehwinkel nachjustieren.
4. Über **Fotos und Winkel bearbeiten** kannst du ein Foto antippen, um den Umriss zu sehen und zwei Punkte mit bekanntem Abstand zu markieren. Die Referenz muss in gleicher Tiefe wie das Objekt liegen. Bei importierten Rundgängen werden gleichmäßige Winkel in der gewählten Reihenfolge angenommen. Einzelne Richtungen kannst du ändern. Das Abwählen eines Fotos erhält das Original.
5. Alternativ nutzt **MacBook** ein separates senkrechtes Referenzbild des geschlossenen MacBook Pro 14 Zoll (Mac15,6). Den Deckel waagerecht im Rahmen ausrichten, das Teil in der Mitte platzieren. Die App schätzt den längsten Durchmesser von oben anhand der [Gehäusemaße von Apple](https://support.apple.com/de-de/117736) von 312,6 × 221,2 mm. Dafür müssen die Außenkanten und der Gegenstand gut erkennbar sein. Aufnahmen für die Rekonstruktion können anschließend näher am Objekt erfolgen. Die Deckelfläche und die Objekthöhe können systematische Maßfehler verursachen.
6. Berechne die Form. Die höchste Qualität nutzt ein Raster von 144 Zellen je Achse. Orange hebt widersprüchliche Zellen bzw. fehlende Aufsichten hervor. Das ist keine vollständige Fehlerkarte. Prüfe Passmaße am Original.

## Aussagekraft und Export

Das Verfahren schneidet die projizierten Silhouetten im Raum (Visual Hull). Es nimmt näherungsweise parallele Blickstrahlen, einen festen Abstand und zentrierte Konturen an. Perspektivwechsel, asymmetrische Formen, magnetische Störungen und wechselnde Ausschnitte können das Ergebnis verzerren. Hinterschneidungen oder Sacklöcher ohne sichtbare Kontur können massiv erscheinen. Die größte zusammenhängende Form bleibt erhalten. Das Verfahren ist keine dichte Photogrammetrie. ±0,5 mm und drei Minuten Gesamtzeit sind unbestätigte Ziele. Allein bei einem 1 m breiten Teil ist die Rasterweite bei höchster Stufe größer als 6 mm.

STL und OBJ nutzen mit Referenz Millimeter, GLB Meter und Vertexfarben. Ohne Referenz sind alle Größen relativ. Das SolidCraft-ZIP enthält OBJ, JSON mit Aufnahmewinkeln, Herkunft des Maßstabs und Modellabmessungen sowie Originalbilder, auch deaktivierte, mit möglichen EXIF-Daten. Die KI kann das Paket als Vorlage zur Nachkonstruktion über SolidCraft MCP verwenden. Die App selbst erzeugt kein parametrisches CAD-Modell und überträgt keine Scans. Die Updateprüfung fragt beim Start den neuesten öffentlichen GitHub-Release ab.

## Entwicklung und Fehlersuche

Mit JDK 21, Android SDK 35 und Build Tools 35.0.0 im Projektverzeichnis ausführen.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
python3 tools/lid_simulation.py
```

Die Tests prüfen Maßstab, sichtbare Bohrung, Gegenprobe ohne Aufsicht, unzureichende Blickwinkel, Ausrichtung, Deckelerkennung, Mesh-Formate und mit Robolectric das Speichern, erneute Öffnen und Exportieren der Testbilder. Die Simulation betrachtet nur die Ebene des Deckels. Berichte liegen unter `app/build/reports`.

Auf einem per USB-Debugging freigegebenen Gerät lässt sich die separate Debug-App neben der Release-Version testen.

```sh
adb devices
./gradlew installDebug
adb shell am start -n de.scanraum.debug/de.scanraum.MainActivity
adb logcat -s Scanraum AndroidRuntime
```

Für den Praxistest die Hülse und ein bekanntes Bauteil jeweils dreimal aus verschiedenen Startpositionen erfassen, die Maße und die Dauer ab Start der Berechnung notieren. Bei einer Abweichung die Einzelkonturen, Winkel und den Maßstab im betreffenden Projekt prüfen. Für eine reproduzierbare Diagnose das ZIP lokal sichern.

## Veröffentlichungen

GitHub Actions testet Änderungen und erstellt eine Debug-APK. Auf main baut und veröffentlicht der Workflow neue signierte Releases mit steigender Versionsnummer, sobald die Repository-Secrets `SCAN_P12` und `SCAN_PASSWORD` eingerichtet sind. Ohne diese Secrets kann nur die bereits lokal signierte Erstversion veröffentlicht werden.

Auf dem ursprünglichen Build-Mac liegen Schlüssel und Passwort im ignorierten Verzeichnis `.build/signing`. Separat sicher aufbewahren. Mit einer für dieses Repository berechtigten GitHub-CLI-Anmeldung richtet `python3 tools/release.py --configure-actions` beide Secrets ein. Anschließend den Android-Workflow starten. Für lokale Releases `SCAN_BUILD` auf die nächste freie Versionsnummer setzen und `python3 tools/release.py` ausführen. Die Pipeline prüft das Zertifikat der ersten Version vor jeder Veröffentlichung.
