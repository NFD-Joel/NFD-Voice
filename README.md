# NFD Voice

Sprache zu Text für Android, komplett auf dem Handy und ohne Google (GrapheneOS). **Stand:** 0.3, frühe Version.

- Einsprechen und kopieren, teilen oder verbessern. Sprachen dürfen von Satz zu Satz wechseln (Deutsch, Spanisch, Englisch, Portugiesisch, Französisch, Italienisch)
- Tastatur zum Einsprechen in jeder App
- Sprachnachrichten und Aufnahmen aus anderen Apps in Text verwandeln: einfach mit NFD Voice teilen
- **Klaus**, der Assistent: sagen, fertig. „Morgen um 15 Uhr Zahnarzt“, „lista de compras: pan, leche“, „setz Butter auf die Einkaufsliste“, „erinnere mich am Montag an die Miete“, „50.000 nafta“, „weck mich um halb sieben“, „timer 10 minutes“, „öffne den Kalender“. Er trägt direkt in NFD Calendar, Notes, Budget oder Clock ein und meldet es oben im Bild: antippen zum Bearbeiten, Undo zum Zurücknehmen. Ist er unsicher, fragt er. Auf Wunsch füllt er die App nur aus. Start mit beiden Lautstärketasten, über eine Kachel, ein eigenes Icon oder als digitaler Assistent
- Andere Apps können Sprache abfragen, zum Beispiel [NFD Budget](https://github.com/NFD-Joel/NFD-Budget)

**Kein Internet.** Die App hat die Berechtigung dafür nicht, Ton wird nie gespeichert. Das Mikrofon läuft nur, solange du es siehst.

Das Sprachmodell steckt in der App, deshalb ist sie rund 410 MB groß. Beim Verstehen braucht sie etwa 1 GB Arbeitsspeicher und gibt ihn danach wieder frei.

Modell: [Whisper small](https://github.com/openai/whisper) (MIT) in der Fassung von [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0), gerechnet mit [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT).

## Installieren

In [Obtainium](https://github.com/ImranR98/Obtainium) die Adresse dieses Repos eintragen: `https://github.com/NFD-Joel/NFD-Voice`

## Wer darf eintragen?

Nur NFD Voice, erkannt an seiner Signatur. Andere Apps können in Calendar, Notes, Budget und Clock nichts ungefragt speichern.

## Für Entwickler

Eigene App anbinden: Activity mit der Aktion `com.xaytag.voice.LISTEN` für ein Ergebnis starten. `words` (Text) nennt Beispiele, was gesagt werden könnte, `title` die Überschrift. Zurück kommt `result` als JSON: je Sprechpause ein Stück mit Lesarten, die sicherste zuerst. `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` geht auch.

Aufbau und Gestaltung stehen im [Profil der NFD-Apps](https://github.com/NFD-Joel/app-template/blob/main/NFD-APPS.md). Entwickelt wird auf `dev`, jeder Push auf `main` ist ein Release. Die Stimmen in den Tests sind künstlich, alle Beträge erfunden. Vor dem Bauen einmal `bash scripts/model.sh`.
