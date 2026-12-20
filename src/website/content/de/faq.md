---
title: "Häufig gestellte Fragen | Pillsner"
description: "Antworten auf die häufigsten Fragen zu Pillsner: ob es ein Medizinprodukt ist, ob es offline funktioniert, was auf einem neuen Handy passiert und wie deine Daten privat bleiben."
slug: "faq"
type: "faq"
params:
  hero:
    eyebrow: "FAQ"
    heading: "Häufig gestellte Fragen"
    lead: "Die häufigsten Fragen, klar beantwortet. Wenn deine nicht dabei ist, sag uns Bescheid — die Links am Fuß jeder Seite führen zu einem echten Issue-Tracker."
  questions:
    - question: "Ist Pillsner ein Medizinprodukt?"
      answer:
        - "Nein. Pillsner ist eine Erinnerung und ein Nachweis, kein Medizinprodukt und keine Quelle medizinischer Beratung. Es prüft keine Dosen, Wechselwirkungen oder irgendetwas anderes, das eine Apothekerin oder ein Arzt prüfen würde."
        - "Verlass dich auch nie darauf als deine einzige Erinnerung: Ein Handy kann ausgeschaltet, lautlos oder leer sein. Pillsner sagt das im Haftungsausschluss, den es zeigt, bevor du dein erstes Medikament hinzufügst."
    - question: "Funktioniert Pillsner offline?"
      answer:
        - "Immer. Pillsner beansprucht überhaupt keine Internetberechtigung, es funktioniert also im Flugmodus genauso wie zu Hause. Nichts, was es tut, braucht eine Verbindung."
    - question: "Kostet es etwas, und gibt es Werbung?"
      answer:
        - "Pillsner ist kostenlos, hat keine Werbung, kein Abo und keine In-App-Käufe. Es ist quelloffen, und der Code liegt auf GitHub für jeden zum Nachlesen."
    - question: "Brauche ich ein Konto?"
      answer:
        - "Nein. Es gibt keine Anmeldung, kein Profil und kein Passwort. Du installierst die App und fängst an, Medikamente hinzuzufügen."
    - question: "Kommt die Erinnerung an, wenn mein Handy schläft?"
      answer:
        - "Ja. Pillsner setzt seine Erinnerungen als echte, exakte Alarme, die Android auch im Ruhezustand des Handys zustellt. Deshalb setzt ein geplantes Medikament auch ein Alarmsymbol in deine Statusleiste."
        - "Falls eine Dosis doch einmal fällig wird und keine Erinnerung kam, sagt der Startbildschirm dir das und weist dich auf die Hintergrundeinstellungen hin, die es verursacht haben."
    - question: "Was passiert, wenn ich ein neues Handy bekomme?"
      answer:
        - "Nimm deine Daten mit. Öffne auf dem alten Handy die Einstellungen und tippe auf Daten exportieren: Pillsner speichert deine Medikamente, Zeitpläne, deinen Vorrat und deinen Verlauf in einer Datei, gesperrt mit einer Passphrase, die du selbst wählst. Lege diese Datei dort ab, wo das neue Handy sie erreicht, tippe dort auf Daten importieren und gib dieselbe Passphrase ein."
        - "Der Import ersetzt nach deiner Bestätigung alles auf dem neuen Handy durch den Inhalt der Datei. Eine vergessene Passphrase lässt sich nicht wiederherstellen, bewahre sie also gut auf. Sprache, Design und App-Sperre sind nicht in der Datei; du richtest sie auf dem neuen Handy neu ein."
        - "Wenn Androids eigenes Backup für dein Google-Konto eingeschaltet ist, spielt Android die Daten von Pillsner möglicherweise auch von selbst auf dein neues Handy zurück. Die App-Sperre ist auch von diesem Backup ausgenommen."
    - question: "Kann ich ein Medikament löschen?"
      answer:
        - "Ein Medikament wird nie gelöscht; eines abzusetzen deaktiviert es. Das Medikament, seine Zeitpläne und jede Dosis, die es erzeugt hat, bleiben auf deinem Gerät, damit dein Verlauf weiterhin Sinn ergibt."
        - "Wenn du alles loswerden willst, haben die Einstellungen eine Schaltfläche App zurücksetzen, die jedes Medikament, jeden Zeitplan und jede Dosis dauerhaft löscht."
    - question: "Was ist der Unterschied zwischen einer übersprungenen und einer verpassten Dosis?"
      answer:
        - "Eine übersprungene Dosis ist eine, die du bewusst mit Werde ich nicht beantwortet hast. Eine verpasste Dosis ist eine, die du nie beantwortet hast und die verpasst wird, wenn die nächste Dosis fällig ist oder 24 Stunden später, je nachdem, was zuerst eintritt."
    - question: "Ich habe für eine Dosis die falsche Antwort gegeben. Kann ich sie ändern?"
      answer:
        - "Ja, für Dosen der letzten 14 Tage. Öffne das Medikament, wähle Nutzungsverlauf aus seinem Menü und tippe unter Letzte Dosen auf die Dosis. Wähle Eingenommen oder Nicht eingenommen und tippe auf Speichern."
        - "Eingenommen erfasst die Dosis als zur geplanten Zeit genommen; Nicht eingenommen erfasst sie als übersprungen. Wenn du den Vorrat verfolgst, bucht Pillsner die Tabletten passend zurück oder zieht sie ab. Die Dosis wird als korrigiert markiert, damit der Verlauf ehrlich bleibt."
    - question: "Verfolgt Pillsner den Bestand oder erinnert es mich daran, ein Folgerezept zu bestellen?"
      answer:
        - "Den Vorrat verfolgt es, wenn du das möchtest. Füge einem Medikament Vorrat hinzu, und Pillsner zieht jede Dosis ab, die du nimmst, beginnend mit der Charge, die zuerst abläuft. Reicht der Rest nicht für die kommende Woche, warnt es dich, damit du rechtzeitig ein Folgerezept besorgen kannst."
        - "Es bestellt nie etwas und kontaktiert keine Apotheke: Pillsner hat überhaupt keinen Internetzugang. Die Warnung ist ein Anstoß; bestellen musst du selbst."
    - question: "Meine Dosis ist kleiner als eine Tablette. Wie zählt Pillsner das?"
      answer:
        - "Als ganze Tablette. Eine angebrochene Tablette kann nicht zurück in die Packung, also zählt jeder Teil einer Tablette, den du verwendest, als ganze Tablette. Eine Dosis von 40 mg aus Tabletten zu 500 mg zieht eine Tablette von deinem Vorrat ab."
        - "Hast du auch Tabletten, deren Stärke genau zur Dosis passt, nimmt Pillsner die Dosis von diesen, damit keine Tablette verschwendet wird. Teilst du Tabletten absichtlich und nimmst die andere Hälfte später, zählt jede Dosis trotzdem als ganze Tablette, sodass Pillsner dich lieber etwas zu früh als zu spät warnt."
    - question: "Kann Pillsner das Etikett meines Medikaments lesen?"
      answer:
        - "Ja, wenn du ein Medikament hinzufügst. Tippe auf Etikett scannen und richte die Kamera auf das Apothekenetikett oder die Packung, oder wähle ein Foto, das du schon gemacht hast. Pillsner trägt den Namen, die Dosis, wie oft du es nimmst, und die Daten ein, die es lesen kann."
        - "Prüfe jedes Feld, bevor du speicherst: Ein Scan nimmt dir Tipparbeit ab, ersetzt aber nicht deinen Blick. Der Text wird auf deinem Handy gelesen, ohne Verbindung, und weder das Bild noch der Text wird aufbewahrt."
    - question: "Gibt es einen Dunkelmodus?"
      answer:
        - "Ja. Pillsner folgt standardmäßig der hellen oder dunklen Einstellung deines Handys. Unter Design in den Einstellungen kannst du stattdessen Hell oder Dunkel wählen. Die Uhren-App behält ihr eigenes Aussehen."
    - question: "Welche Sprachen spricht Pillsner?"
      answer:
        - "Englisch, Niederländisch, Deutsch, Französisch, Spanisch und Portugiesisch. Die App folgt von selbst der Sprache deines Handys, und du kannst sie in den Einstellungen übersteuern."
    - question: "Brauche ich eine Wear-OS-Uhr?"
      answer:
        - "Nein. Die Uhren-App ist optional. Ohne Uhr funktioniert alles vom Handy aus; mit einer siehst du zusätzlich die Dosen, die in den nächsten sechs Stunden anstehen, an deinem Handgelenk."
    - question: "Wie lange behält Pillsner meinen Verlauf?"
      answer:
        - "Ein rollierendes Jahr. Dosen, die älter als ein Jahr sind, werden automatisch entfernt; deine Medikamente und ihre Zeitpläne bleiben davon unberührt."
  cta:
    heading: "Immer noch nicht weiter?"
    body: "Sag uns, was schiefgelaufen ist, oder was du dir von Pillsner wünschst."
---
