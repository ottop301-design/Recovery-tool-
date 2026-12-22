# Recovery Tool 2.0 – Testversion

Installierbare Android-Testversion und Web-App. Die APK wird per GitHub Actions gebaut und bei Releases veröffentlicht.

Training, persönliche Sportarten, Wochenplan, Schlaf und subjektive Erholung werden lokal gespeichert. Keine medizinischen Messwerte. Datensicherung in den Einstellungen.

Android-Funktionsupdates: index.html (data-version) und version.json (Version und SHA-256 der exakten index.html) gemeinsam aktualisieren. Die native Hülle lädt nur diese Dateien vom festen Repository über HTTPS und überprüft die Prüfsumme. Für Browser-Updates muss zusätzlich die Cache-Version in sw.js erhöht werden. Native APK-Updates benötigen dauerhaft dieselbe Signatur; die erste Test-APK wird als Debug-Build signiert.
