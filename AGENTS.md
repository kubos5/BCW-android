# AGENTS.md: BCW per Android

Istruzioni per gli agenti AI (Claude Code, Codex e simili) e per chiunque lavori su questa repo. Rispondi e scrivi in italiano: testi dell'interfaccia, commenti, messaggi di commit e pull request.

## 1. Cos'è BCW

BCW (Better ClasseViVa) è un client alternativo per il registro elettronico Classeviva di Gruppo Spaggiari Parma. Non è affiliato a Spaggiari. Usa le stesse API REST dell'app ufficiale, con le stesse funzioni e qualcosa in più: orario settimanale personalizzabile, media e voto necessario per un obiettivo, voti ipotetici ("E se prendessi…"), compiti da segnare come fatti, notifiche e promemoria, widget, account BCW per sincronizzare tutto tra dispositivi.

Questa repo è la versione Android (Kotlin, Jetpack Compose, Material 3 Expressive). Le altre due versioni sono:

| Repo | Piattaforma | Stack | Ruolo |
| --- | --- | --- | --- |
| kubos5/BCW | iPhone e iPad | SwiftUI, iOS 26+ | Progetto principale: le funzioni nascono qui |
| kubos5/BCW-web | Web e PWA | HTML e JavaScript senza dipendenze né build | Stesso design di iOS in Material 3 Expressive, riferimento visivo e di dati |
| kubos5/BCW-android | Android (questa repo) | Kotlin, Compose | Porta su Android quello che c'è su iOS e web |
| kubos5/BCW-api | Backend | Cloudflare Workers + D1 | Account BCW e sincronizzazione |

Licenza MIT. Nome del pacchetto: `com.bcw.classeviva` (la debug della build GitHub aggiunge il suffisso `.debug`). Due build, GitHub e Play Store: vedi la regola 11 e `docs/play-store.md`.

## 2. Regole da ricordare sempre

1. L'ordine di lavoro del progetto è iOS, poi web, poi Android. Android non inventa funzioni: le porta. Una funzione solo Android va concordata con chi mantiene il progetto.
2. La specifica di ogni funzione sta nei file `CLAUDE.md` di kubos5/BCW (iOS) e kubos5/BCW-web, e nel README di kubos5/BCW. Prima di scrivere codice leggi come funziona lì, compresi i dettagli e le scelte dell'utente annotate.
3. I formati condivisi (JSON dell'orario, backup, chiavi delle impostazioni sincronizzate, dati della demo, colori del tema) devono restare identici nelle tre versioni. Vedi la sezione 3.4.
4. Tutto il testo visibile è in italiano. Le stringhe stanno quasi tutte direttamente nel codice Kotlin (`strings.xml` ne ha solo una decina).
5. Mai nero o bianco puri come sfondo: usa sempre i ruoli di colore del tema (`ui/theme/`).
6. Animazioni: solo le molle e le transizioni di Material 3 già in `ui/shell/Motion.kt` (asse condiviso per elementi allo stesso livello, con `AxisContent` dentro una pagina: arriva ai bordi dello schermo, mentre `AnimatedContent` da solo taglia al margine finché si anima; dissolvenza per contenuti senza relazione, espansione per le sezioni). Il passaggio tra le pagine di una scheda e il gesto indietro predittivo sono quelli delle app di sistema di Android (`PageMotion` e `PredictiveBack` in `Motion.kt`, richiesta dell'utente di dicembre 2026): non vanno sostituiti con l'asse condiviso. Il gesto indietro usa i valori del codice di Android 17 (`CrossActivityBackAnimation` e `DefaultCrossActivityBackAnimation` di AOSP, uguali da Android 15) e vale da tutti e due i bordi: dal sinistro la pagina va a destra fino a 8 dp dal bordo, dal destro resta al centro; al rilascio il movimento è lo stesso. Dalla registrazione di un Pixel 9 Pro (gesto dal bordo destro) viene solo l'assenza del velo nel tema scuro, che nel codice c'è. Niente curve fatte a mano. Rispetta "animazioni ridotte".
7. Una funzione per pull request, sempre verso `main`.
8. Non usare mai credenziali Classeviva vere in test, screenshot o commit. Per provare l'app usa la modalità demo.
9. Non committare `local.properties`, `keystore.properties`, `github-signing.properties`, keystore (`*.jks`, `*.keystore`), APK o AAB: sono già in `.gitignore`.
10. Se un comportamento nella specifica non è chiaro o iOS e web si contraddicono, non scegliere in silenzio: scrivilo nella descrizione della PR.
11. Due build dalla stessa base di codice (`BuildVariant`, varianti Gradle `github` e `playStore`), come su iOS (richiesta dell'utente, dicembre 2026). La build GitHub resta gratuita con tutto sbloccato, menu di debug e aggiornamento dalle release. Nella build del Play Store orario, funzioni intelligenti, widget e notifica "Lezione in corso" si sbloccano con BCW+, un acquisto unico con Google Play Billing (`PlayBilling`, prodotto `bcw_plus`); tutto il resto è gratis. Ciò che su iOS richiede BCW+ la richiede anche qui, e solo lì, più tutte le funzioni intelligenti, con le regole e con i modelli (dalla 5.0, scelta dell'utente: sezione 3.7): chiedi a `PlusStore.isUnlocked`, mai alla variante. Il codice che sta in una build sola va in `src/github` (menu di debug, installazione degli aggiornamenti, permesso `REQUEST_INSTALL_PACKAGES`) o in `src/playStore` (Google Play Billing), con le stesse firme nell'altra: il Play Store vieta alle app di aggiornarsi da sé, e su iOS il menu di debug nella build dell'App Store non c'è. Il menu di debug fa sembrare la build GitHub quella del Play Store (`DebugOverrides.plus`), con un negozio finto (`SimulatedBilling`). Non si portano le parti solo dell'App Store (acquisto promosso, `PurchaseIntent`, asset della pagina dell'App Store, `StoreAssets`, `FrozenClock`). In cima alle Impostazioni c'è il banner di `ui/screens/settings/PlusBanner.kt`: "Acquista BCW+" o il grazie nella build del Play Store, "Build GitHub" (stesso testo di iOS) nell'altra; gli ultimi due si nascondono con la X e si rimostrano da Impostazioni › Generale (chiave `showsPlusBanner`, come su iOS, non sincronizzata).

## 3. Come funziona

### 3.1 Struttura del codice

Quasi tutto sta in `app/src/main`; ciò che è di una build sola in `app/src/github` e `app/src/playStore` (elenco in fondo).

```
app/src/main/java/com/bcw/classeviva/
├── BCWApplication.kt     Crea AppModel, canali delle notifiche, aggiornamento in background
├── BCWActivity.kt        L'app, gestisce anche i collegamenti bcw:// (le altre attività: `IdentityLoginActivity`, `WidgetConfigActivity`). Nel launcher ci sono i suoi alias, uno per colore dell'icona (`MainActivity` è quello di serie)
├── data/                 Dati e logica, senza interfaccia
│   ├── Api.kt            Client Classeviva (OkHttp), Transport sostituibile, cache su disco, rinnovo token
│   ├── IdentityLogin.kt  Accesso con SPID o CIE: regole di navigazione della pagina di Classeviva e lettura del token
│   ├── RefreshFailures.kt Avviso delle sezioni che non si sono aggiornate
│   ├── AppModel.kt       Stato globale dell'app (stato di Compose), più account, sessione, sezioni, ArchiveModel
│   ├── Models.kt         Modelli con decodifica tollerante (l'API non è documentata)
│   ├── Cloud.kt          Account BCW: BCWServer, CloudAPI, CloudSync, SYNCED_PREFERENCES, SyncCategory
│   ├── Preferences.kt    Impostazioni: un documento JSON con le stesse chiavi di web e iOS
│   ├── GradeBook.kt      Medie, andamento, voto necessario, voti ipotetici
│   ├── News.kt           Rilevamento delle novità per le notifiche
│   ├── CalendarExport.kt Esportazione di compiti, verifiche ed eventi nel calendario
│   ├── SecureStore.kt    Credenziali e sessioni cifrate (AES-GCM, chiave nell'Android Keystore)
│   ├── Demo.kt           Server finto e deterministico per "Prova la demo"
│   ├── Justification.kt  Giustificazioni online degli account genitore: configurazione della scuola e richiesta
│   ├── Attendance.kt     Assenze dell'anno (Tu › Assenze e ritardi): giorni di assenza, percentuali e assenze consentite
│   ├── Holidays.kt       Vacanze e chiusure del calendario della scuola (Tu › Calendario scolastico, Lezione in corso)
│   ├── Plus.kt           Build (`BuildVariant`), BCW+ (`PlusStore`, `PlusBilling`): vedi la regola 11
│   ├── SimulatedBilling.kt Negozio finto di BCW+ (menu di debug e prove)
│   ├── Updates.kt        Note di rilascio e versioni nuove dalle release di GitHub
│   ├── smart/            Funzioni intelligenti (sezione 3.7): regole sui testi del registro
│   │   ├── SmartText.kt, SchoolSubjects.kt, TestTopic.kt   Date scritte a parole, materie, argomenti nei testi
│   │   ├── EventReader.kt, SmartAgenda.kt   Verifiche segnate come eventi, correzioni, prove spostate o annullate, lezione della prova
│   │   ├── SmartQuery.kt, SearchIndex.kt    Ricerca: frasi, errori di battitura, punteggi
│   │   ├── DaySummary.kt, StudyGuide.kt, StudyPlanner.kt, AverageForecast.kt, SmartModel.kt   Riassunto del giorno, cosa studiare, piano, previsione
│   │   ├── NoticeReader.kt, NoticeDates.kt, PdfText.kt   Scadenze delle circolari, promemoria, testo dei PDF
│   │   └── engine/       Modelli: SmartAssistant.kt (il motore scelto), SmartTuning.kt (le domande, i parametri e ciò che il modello vede), SmartPrompts.kt (le compone e legge le risposte), GeminiNano.kt, GemmaModel.kt (uso di Gemma 4 e i suoi file), ModelDownload.kt (il suo download, anche con BCW chiusa), GemmaBridge.kt (LiteRT-LM), CloudModel.kt
│   └── timetable/        Orario: modello (Timetable.kt), layout, generatore, giorno predefinito (TimetableLogic.kt), salvataggio e backup (TimetableStore.kt), file di Class Timetable (ClassTimetable.kt), fasi della lezione in corso (LivePlan.kt)
├── platform/             Parti di sistema: AppIcons.kt (icona dinamica), Notifications.kt (canali e promemoria), BackgroundRefresh.kt (WorkManager), LiveUpdates.kt (notifica "Lezione in corso", allarmi e BootReceiver), ModelNotification.kt (notifica del download di Gemma), NotificationArt.kt (le loro forme), Platform.kt (blocco biometrico)
├── widget/               Widget Glance sul modello di iOS: Widgets.kt (elenco `WidgetKind`, aggiornamento), WidgetPreviews.kt (anteprime nella scelta dei widget del launcher), WidgetSnapshot.kt (dati), WidgetStyle.kt e WidgetArt.kt (colori, sfondo, testi e forme disegnati come immagini), TimetableWidgets.kt (Orario, Lezione in corso), AgendaWidgets.kt (Compiti e verifiche, Prossima verifica), AverageWidget.kt (Media), WidgetConfigActivity.kt (Personalizza), RenderedWidget.kt (un widget vero dentro all'app)
├── ui/
│   ├── Root.kt           Radice: accesso, introduzione, shell, blocco, cambio di sessione
│   ├── shell/            Shell.kt (barre e navigazione), Page.kt (descrittore di pagina), Motion.kt, UiController.kt, ThemeReveal.kt e RecolorCanvas.kt (i cerchi dei colori, sezione 3.6)
│   ├── nav/Navigator.kt  Schede principali (Dashboard, Orario, Voti, Tu) e pila delle pagine aperte
│   ├── components/       Componenti riutilizzabili (liste segmentate, chip, badge voto, anelli, barra del calendario, grafici, forme, logo, anteprime delle notifiche, supporto, note di rilascio, card delle funzioni intelligenti in SmartCards.kt, SmartEvent.kt e NoticeDates.kt)
│   ├── screens/          Una cartella o un file per sezione: Dashboard, Grades, You, Search, Noticeboard, StudyScreens.kt (cosa studiare e piano), settings/ (anche LiveUpdateSettings.kt, PlusBanner.kt, SmartSettings.kt, EngineSettings.kt), timetable/, login/ (anche IdentityLoginActivity.kt), onboarding/ (anche BCWOrbit.kt), plus/
│   ├── theme/            ColorEngine.kt (schema colori Material da un accento), Theme.kt (ruoli, toni dei voti, colori delle materie) e ColorSwap.kt (da un tema a un altro, colore per colore)
│   ├── icons/            Icone Material Symbols come tracciati (le stesse del web)
│   └── viewer/           Anteprima dei file con zoom: FileViewer.kt (PDF, immagini, testo), OfficeViewer.kt e OfficeDocument.kt (Office, OpenDocument, RTF, CSV, iWork), LegacyOffice.kt (Office 97-2003)
└── util/                 Dates.kt (orologio sostituibile nei test), Json.kt, Text.kt

app/src/github/java/com/bcw/classeviva/       Solo nella build GitHub
├── data/DebugOverrides.kt   Prove del menu di debug (BCW+ simulata, ora simulata, rete lenta o assente, lezione nei widget, demo come account genitore)
├── data/smart/engine/SmartDebug.kt   Domande, parametri e dati del modello cambiati dal menu di debug, e le ultime domande
├── data/UpdateInstaller.kt, platform/InstallStatusReceiver.kt, ui/components/UpdateSheet.kt   Aggiornamento dentro all'app
├── data/PlusBillingFactory.kt   Negozio finto
└── ui/screens/settings/     DebugMenu.kt, DebugModel.kt, WidgetGallery.kt, GithubBuildSection.kt

app/src/playStore/java/com/bcw/classeviva/    Solo nella build del Play Store
├── data/PlayBilling.kt      BCW+ con Google Play Billing
├── data/PlusBillingFactory.kt   Google Play, o il negozio finto nella debug con il file `plus-simulate`
└── DebugOverrides.kt, SmartDebug.kt, UpdateSheet.kt, GithubOnly.kt   Versioni vuote di ciò che c'è solo nella build GitHub
```

### 3.2 Flusso dei dati

1. `Api.kt` parla con Classeviva attraverso un `Transport`. In modalità demo il trasporto è `DemoTransport` (`Demo.kt`) e nessuna richiesta esce dal telefono.
2. `AppModel` carica le sezioni, le tiene in stato di Compose e le salva nella cache su disco, separata per account, per l'uso offline.
3. Le schermate in `ui/screens/` leggono lo stato di `AppModel` e si ridisegnano da sole. Le azioni passano da metodi di `AppModel`.
4. Dopo ogni aggiornamento `AppModel` alimenta anche widget, promemoria, notifiche delle novità e notifica "Lezione in corso".
5. Con un account BCW, `CloudSync` unisce a tre vie le impostazioni elencate in `SYNCED_PREFERENCES` e l'orario di ogni account (vince il lato cambiato; se cambiano entrambi vince questo dispositivo; la prima volta il server).
6. Il cambio di sessione (altro account, demo) sfuma l'interfaccia, cambia i dati mentre non si vede e la fa riapparire quando i dati ci sono (al massimo 3 secondi).

### 3.3 API Classeviva

Il dettaglio degli endpoint, delle intestazioni e delle stranezze verificate (per esempio le POST senza dati vanno inviate con corpo vuoto, e `noticeboard/attach` richiede di aver prima letto la comunicazione) è nella sezione "API Classeviva" del `CLAUDE.md` di kubos5/BCW. Non duplicarlo qui. Se lo cambi in `Api.kt`, cambia anche lì.

Punti da non dimenticare:
- le credenziali non lasciano mai il dispositivo se non verso i server di Classeviva (e, con l'account BCW, verso BCW-api, che le cifra);
- gli anni precedenti hanno solo le pagelle dall'archivio `webYY.spaggiari.eu`; per il resto si apre il sito di Classeviva in una scheda del browser;
- le verifiche si riconoscono con un'euristica sul testo, perché Classeviva non ha un codice dedicato;
- ogni sezione è una richiesta a sé: se una non riesce, l'avviso in cima dice quale (`RegisterSection`, `refreshFailureMessage`) con la risposta di Classeviva, non solo la risposta (richiesta dell'utente, 5.0, dopo "Anno Scolastico non valido: 0").

Accesso con SPID o CIE (5.0, in beta, richiesta dell'utente; per ora solo su Android, su iOS e web da portare):
- `IdentityLoginActivity` apre `home/app/default/login_spid.php?mob=on`, la pagina dell'app ufficiale. Alla fine `mspidauth.php` ha il token in `#spid-patoken` (prima la stessa pagina fa scegliere il profilo) oppure rimanda a `eu.spaggiari.classevivastudente://spid-callback?spidToken=…`, dove il "+" è un più. BCW esegue JavaScript e legge solo su quella pagina, mai su quelle di SPID, CIE o del Ministero.
- Il token vale circa un minuto: `POST auth/spidlogin` con `{"pa": …, "rf": null}` dà il token dell'API nel corpo e la credenziale di rinnovo nell'intestazione `Z-Spid-Rauth`. Il rinnovo è `POST auth/spidrf` con `{"pa": …, "rf": …}` e senza `Z-Auth-Token`; la credenziale può cambiare a ogni rinnovo, quindi si salva subito (`onIdentityRenewed`, anche se chi ha chiesto il rinnovo non c'è più). `PATokenNotYetExpired` (primo minuto) non vuol dire scaduto; `RFTokenNotValid` e `InvalidPAToken` sì.
- La CIE passa all'app CieID (indirizzi con `/OpenApp` su `servizicie.interno.gov.it`), che restituisce nell'extra `URL` la pagina da cui continuare. Le app dei gestori SPID si aprono con `intent://` o schemi propri.
- L'attività sta in una scheda sua (`taskAffinity`): `BCWActivity` è `singleTask` e, tornando in BCW dall'icona dopo aver confermato in un'altra app, Android chiuderebbe la pagina.
- L'account (`Credentials.identity`) non ha una password: resta sul telefono, non si abbina all'account BCW (il server vuole nome utente e password) e non apre le pagelle degli anni passati. Si aggiunge anche con l'account BCW (richiesta dell'utente, 26/12/2026): sta nell'elenco accanto a quelli abbinati (`SavedAccount.staysOnDevice`, `AppModel.isLinked`), salvato con gli account del dispositivo, e il suo orario non si sincronizza. L'elenco del server non lo toglie e uscendo da BCW resta. Dove conta se un account è sul server usa `isLinked` o `isActiveLinked`, non `isCloud`. Lo stesso studente con password o con SPID è lo stesso account, con il suo orario.
- Provato dall'utente con SPID e CIE veri (23/12/2026). Il protocollo viene da https://github.com/ebordoni/classeviva-agent-diary e dalle note pubbliche di altri client.

### 3.4 Formati condivisi con iOS e web

Questi dati viaggiano tra le tre app (tramite backup o account BCW). Cambiarli da una parte sola rompe le altre.

- Orario: stesso JSON ovunque (minuti dalla mezzanotte, giorni con 1 = lunedì, UUID maiuscoli, date senza millisecondi). Il backup ha formato `com.bcw.timetable-backup`. Codice: `data/timetable/Timetable.kt`; riferimento nel web: `js/timetable.js`, in iOS: `Models/Timetable.swift`.
- Impostazioni: stesse chiavi e stessi valori di `js/prefs.js` (web) e `Store/Preferences.swift` (iOS). Quelle che si sincronizzano sono in `SYNCED_PREFERENCES` (`Cloud.kt`). Una chiave sincronizzata che le versioni vecchie non scrivono si ricava dal documento del server in `upgradedSettings` (`Cloud.kt`; per esempio `dashboardModeDesktop` da `dashboardMode`): così il server BCW, che conserva le impostazioni così come arrivano, non deve cambiare. Per cambiare un valore di serie a chi non l'ha mai toccato c'è `markDefaultsUpdate` in `Preferences.kt` (una volta sola per dispositivo, come `testRuleDefaults41` per l'orario). Una chiave nuova va in iOS, web e Android con lo stesso nome; se non si sincronizza (blocco, notifiche, promemoria, cose proprie di una piattaforma) resta fuori dall'elenco. Le chiavi nuove vanno nella categoria Impostazioni di `SyncCategory`. I campi che Android non usa (per esempio `appIconColor`) vanno conservati, non scartati.
- Ogni preferenza ha il suo stato di Compose (`Preferences.get`): chi ne legge una si aggiorna solo quando cambia quella. Prima lo stato era uno per tutto il documento e ogni scelta ricomponeva chiunque leggesse una preferenza qualsiasi. Per cambiarne più d'una insieme c'è `setAll` (un salvataggio solo).
- Funzioni intelligenti (dalla 5.0, per ora solo Android): si sincronizzano, nella categoria Impostazioni, `smartEvents`, `eventCorrections` (correzioni fatte a mano, per id dell'evento), `smartSummary`, `smartStudy`, `smartForecast`, `smartSearch`, `smartNotices`, `studyDaysOff` (giorni senza studio, 1 = lunedì), `studyLog` (sessioni fatte) e `subjectNames` (nomi scelti per le materie: nome del registro come lo dà `normalized` → nome). Restano sul telefono la scelta del motore, l'indirizzo e la chiave del servizio, il consenso e i promemoria delle circolari (`noticeReminders.<account>`). Quando iOS e il web le porteranno devono usare gli stessi nomi.
- Risposte del modello (`smartReadings`, dalla 5.0, richiesta dell'utente; `SmartReadings.kt`): ciò che il modello di un dispositivo ha capito arriva, con l'account BCW, a quelli che un modello non ce l'hanno (il web, un telefono con le sole regole). È una chiave delle impostazioni sincronizzate, quindi BCW-api non cambia, ma ha una voce sua in "Da sincronizzare" (`SyncCategory.smart`). Formato: `{"events": {"<id evento>": "<impronta>|<AAAA-MM-GG>|V"}, "similar": {"<id evento>": "<impronta>|<AAAA-MM-GG>|<id voto> <id voto>"}, "notices": {"<pubId>": "<impronta>|<AAAA-MM-GG>|P-E"}}`.
  - Impronta: FNV-1a a 64 bit del testo in UTF-8, in esadecimale minuscolo senza zeri davanti (`fingerprint`; valori di prova in `SmartReadingsTest`). Il testo è `notes` (senza spazi all'inizio e alla fine) per `events` e `similar`, le citazioni delle frasi in dubbio unite da `\n` per `notices`. Se il testo cambia la risposta non vale.
  - Giorno: quello dell'evento, o l'ultimo delle frasi in dubbio. Serve a togliere le risposte più vecchie di 30 giorni; al massimo 300, 100 e 100 per tipo, perché il documento delle impostazioni sul server arriva a 128 KB.
  - Lettere: V verifica, C compito, E altro; per le comunicazioni una per frase, P da pagare, C da consegnare, I adesione, E appuntamento, "-" niente. Nessun voto vicino = risposta vuota. Un "non lo so" non si manda.
  - Mai testi del registro: le frasi del riassunto, fatte con le parole degli avvisi, non si sincronizzano. Un tipo che non si conosce si conserva com'è.
  - Precedenza: correzioni a mano, regole, risposta del proprio modello, risposta sincronizzata (solo sui casi che le regole lasciano in dubbio, `SmartAgenda.uncertain`). Un dispositivo con un modello fa le sue domande come sempre e manda ciò che ha appena letto e ciò che manca; una risposta diversa già condivisa non la tocca, altrimenti due modelli si correggerebbero a vicenda.
  - Unione risposta per risposta (`SmartReadings.merge`), non sull'intera chiave: due dispositivi possono salvare insieme. Nella demo, senza account BCW e con domande cambiate dal menu di debug non parte niente; uscendo dall'account BCW si svuota.
- Demo: i dati finti sono generati con lo stesso algoritmo (`SeededRandom`, `StableID`) e producono gli stessi dati di `js/demo.js`.
- Colori: `ColorEngine` deve generare gli stessi ruoli del web (`js/theme.js` con material-color-utilities) per ogni accento, stile e contrasto.
- Collegamenti: `bcw://orario?giorno=AAAA-MM-GG`, `bcw://dashboard?giorno=AAAA-MM-GG`, `bcw://voti`. Solo Android: `bcw://modello` (la scelta del modello, dalla notifica del download di Gemma).

Questi punti sono controllati dai test di parità (sezione 4).

### 3.5 Equivalenze tra le tre versioni

Serve per trovare su Android il codice che corrisponde a un file cambiato su iOS o web.

| iOS (kubos5/BCW, cartella `BCW/`) | Web (kubos5/BCW-web) | Android (`app/src/main/java/com/bcw/classeviva/`) |
| --- | --- | --- |
| Networking/ClassevivaClient.swift | js/api.js | data/Api.kt |
| Networking/Keychain.swift | localStorage | data/SecureStore.kt |
| Networking/BCWClient.swift, Store/CloudSync.swift | js/cloud.js | data/Cloud.kt |
| Models/ (esclusa Timetable) | js/models.js | data/Models.kt |
| Models/Timetable.swift | js/timetable.js | data/timetable/Timetable.kt |
| Store/TimetableStore.swift | js/timetable.js | data/timetable/TimetableStore.kt |
| Store/TimetableGenerator.swift, layout dell'orario | js/timetable.js | data/timetable/TimetableLogic.kt |
| Store/AppModel.swift | js/store.js | data/AppModel.kt |
| Store/Preferences.swift | js/prefs.js | data/Preferences.kt |
| Store/GradeBook.swift | js/gradebook.js | data/GradeBook.kt |
| Store/DemoServer.swift | js/demo.js | data/Demo.kt |
| Store/NewsNotifications.swift | js/news.js | data/News.kt e platform/Notifications.kt |
| Store/Reminders.swift | js/reminders.js | platform/Notifications.kt (ReminderScheduler) |
| Store/ArchiveModel.swift | js/store.js | ArchiveModel in data/AppModel.kt |
| Calendario (EventKit) | js/calendar-export.js | data/CalendarExport.kt |
| Store/WidgetExporter, BCWWidgets, Shared/Widgets | non c'è | widget/ (WidgetSnapshot.kt per i dati, un file per gruppo di widget) |
| Features/Settings/WidgetGalleryView | non c'è | ui/screens/settings/WidgetGallery.kt (`src/github`), widget/RenderedWidget.kt |
| Store/LiveActivityManager, Shared/LiveActivity, TimetableActivityPlan | non c'è | platform/LiveUpdates.kt, data/timetable/LivePlan.kt, ui/screens/settings/LiveUpdateSettings.kt |
| PlusStore (StoreKit), PlusViews, PlusPaywallView, emblema di BCW+ | non c'è | data/Plus.kt, data/PlayBilling.kt (`src/playStore`), ui/screens/plus/Plus.kt, ui/screens/settings/PlusBanner.kt (regola 11) |
| BuildVariant, schema "BCW App Store", `APPSTORE` | non c'è | `BuildVariant` in data/Plus.kt, varianti `github` e `playStore` in app/build.gradle.kts |
| DebugMenuView.swift, DebugOverrides.swift | non c'è | ui/screens/settings/DebugMenu.kt, data/DebugOverrides.kt (`src/github`) |
| OnboardingBCWOrbit.swift | non c'è | ui/screens/onboarding/BCWOrbit.kt |
| Theme/ | css/bcw.css, js/theme.js | ui/theme/ |
| Components/, Design/ | js/components.js, css/bcw.css | ui/components/ e ui/shell/ |
| Features/Dashboard | js/views/dashboard.js | ui/screens/DashboardScreen.kt |
| Features/Timetable | js/views/timetable.js, timetable-sheets.js | ui/screens/timetable/ |
| Features/Grades | js/views/grades.js | ui/screens/GradesScreen.kt |
| Features/You (sottosezioni) | js/views/you.js, sections.js, noticeboard.js | ui/screens/YouScreen.kt, SectionScreens.kt, NoticeboardScreens.kt |
| Features/Search | js/views/search.js | ui/screens/SearchScreen.kt |
| Features/Settings | js/views/settings.js | ui/screens/settings/ |
| Features/Login | js/views/login.js | ui/screens/login/LoginScreen.kt |
| Features/Onboarding | js/onboarding.js | ui/screens/onboarding/Onboarding.kt |
| Resources/AppIcon*.icon, AppIconArt.swift, AppIconController | js/app-icon.js, icons/ | res/drawable/ic_launcher_*.xml, platform/AppIcons.kt |
| Features/Settings/NotificationViews.swift | non ancora (web 4.0.1) | ui/components/NotificationPreviews.kt, ui/screens/settings/SettingsScreen.kt |
| Features/Support/Support.swift | non ancora (web 4.0.1) | ui/components/Support.kt |
| Models/Justification.swift, Features/You/JustificationSheet.swift | non ancora (web 4.0.1) | data/Justification.kt, ui/screens/JustificationSheet.kt |
| Store/ClassTimetableImport.swift, Features/Timetable/ClassTimetableImportSheet.swift | non ancora (web 4.0.1) | data/timetable/ClassTimetable.kt, ui/screens/timetable/ClassTimetableImport.kt |
| non ancora | non ancora | data/smart/, ui/screens/StudyScreens.kt, ui/screens/settings/SmartSettings.kt e EngineSettings.kt (sezione 3.7) |
| Features/Updates/ReleaseSheet.swift | js/updates.js | ui/components/ReleaseSheet.kt, ReleaseNotes.kt |

I widget corrispondono per nome e funzione: Orario (`TimetableWidget`), Lezione in corso (`NowWidget`), Compiti e verifiche (`AgendaWidget`), Prossima verifica (`NextTestWidget`), Media (`AverageWidget`). Su Android ogni widget si ridimensiona: oltre alle misure di iOS ci sono le forme larghe e alte (solo Android), e lo sfondo si sceglie per ogni widget (tieni premuto › Personalizza, come "Modifica widget" di iOS). L'attività in diretta di iOS su Android è la notifica "Lezione in corso" (prima "Orario di oggi"), che da Android 16 diventa Live Update (`POST_PROMOTED_NOTIFICATIONS`); le sue fasi (conto alla rovescia, lezione, intervallo, lezioni finite) vengono da `LivePlan`, come `TimetableActivityPlan` di iOS. Nei giorni di vacanza (`isSchoolHoliday`: giorni feriali di chiusura e fine settimana dentro a una vacanza, non gli altri) non parte da sola, neanche per gli eventi con "Mostra" (5.0, richiesta dell'utente); si avvia a mano dalla card di oggi o con Impostazioni › Orario › Lezione in corso › "Anche nei giorni di vacanza" (`liveUpdatesOnHolidays`, spenta di serie, solo su questo dispositivo). In un processo appena avviato si aspetta la cache (`refreshWhenReady`), altrimenti comparirebbe per un attimo. iOS da allineare.

Se un file non compare in tabella, cerca l'equivalente per nome del tipo o della funzione (`grep -rn` sul nome in `app/src/main/java`).

### 3.6 Design

Material 3 Expressive come sul web: stessi colori generati da un accento (predefinito viola `#6750a4`, `DEFAULT_ACCENT`, dalla 5.0 su richiesta dell'utente: è il colore degli screenshot del sito; prima era Mattone `#a23e2f`, che resta tra i colori proposti; il viola ha preso il posto del vecchio "Viola" `#8a4fb0` e l'ordine dell'elenco non cambia; chi aggiorna con Mattone passa al viola una volta sola per dispositivo, `accentColorDefaults42` in `Preferences`, come `averageModeDefaults412`: con l'account BCW il cambio arriva anche al web e all'app iOS, e chi entra per la prima volta su un dispositivo in un account BCW fermo a Mattone riceve Mattone, perché lì vince il server; viola anche l'icona dell'app; iOS e web da allineare), font Google Sans Flex incluso in `res/font/` con asse ROND per titoli e numeri (licenza OFL in `FONT-LICENSE-GoogleSansFlex.txt`), icone Material Symbols Rounded, liste segmentate, forme espressive, barra di navigazione flottante con quattro schede (Dashboard, Orario, Voti, Tu; tre se l'Orario è nascosto). Su Android non esiste Liquid Glass: vale sempre lo stile Material.

Titoli in primo piano (richiesta dell'utente, dicembre 2026: seguire di più il design della landing page, kubos5/BCW-lp). Due stili, con il carattere dei titoli del sito (`assets/css/site.css`): Google Sans Flex con ROND 50, dimensione ottica 18 a ogni misura (è quella fissata nel font del sito) e nessuna spaziatura. `Theme.type.display`, per i titoli e i numeri grandi, ha i valori di `h1` e `h2` (peso 820, largo 110%); `Theme.type.title`, per i titoli piccoli e i pulsanti, quelli di `h3` (peso 750, largo 106%). Dimensioni e colori sono quelli di prima. L'arrotondamento segue Impostazioni › Aspetto: 50 con "titoli", 100 con "tutto", 0 senza. iOS e web da allineare.
- `display`: il giorno in grande di Dashboard e Orario (`DayHero`), i titoli di tutte le pagine (`AppBar`) e delle sezioni ("Nei prossimi giorni", `SectionHeader`), quelli degli stati vuoti (`EmptyState`, "Niente in programma"), il numero di `DateBadge`, la materia della card "Adesso", "Media generale", il nome nella pagina di una materia, la media nell'anello da 100 dp in su (`AverageRing`), sopra il grafico e nei pulsanti dei periodi, il nome in Tu, i numeri di `StatTile`, quelli delle card grandi di Calendario scolastico e Assenze e ritardi con le date della prossima vacanza, le iniziali di `Avatar`, il modello in uso in Funzioni intelligenti, i titoli dell'introduzione e il nome dell'account nella sua card. Inoltre i titoli dei fogli (`BCWSheet`, note di rilascio), la materia nel dettaglio di un evento, il titolo di una comunicazione e della guida di una verifica, le medie di Scrutini, della Previsione, dell'obiettivo e di "E se prendessi…", i voti nelle forme (`GradeBadge`), "Grazie!" e i banner di BCW+, "BCW è bloccata".
- I titoli dei dialoghi li dà `MaterialTheme.typography.headlineSmall` (22, come i fogli; con il carattere di prima era 24) e la data in grande del selettore `headlineLarge`: in un `AlertDialog` basta un `Text` senza stile.
- Nella settimana in alto di Dashboard e Orario solo il numero del giorno scelto è in `display` (scelta dell'utente): le iniziali, gli altri giorni e la vista Mese restano com'erano.
- `title`: i titoli delle sezioni della Dashboard (`SegmentedSection`) e i giorni di "Nei prossimi giorni", "Anteprima dell'orario", le medie nelle righe (Previsione, Materie) e i voti piccoli, "Puoi fare ancora N assenze", i nomi quando gli account dell'introduzione sono più di uno, e i pulsanti delle azioni principali.
- Logo (`BCWLogo`, richiesta dell'utente): la scritta come il marchio in cima alla landing page (`.brand`: peso 900, largo 112%, ROND 100, spaziatura -0,02), non come i titoli; la linea sta a circa un quarto della misura sotto le lettere (prima quasi al doppio). L'icona dell'app e quella delle notifiche hanno ancora i tracciati di prima.
- Barre vivaci dell'orario (modifica e anteprima): il pulsante principale è concentrico con la barra, 12 punti dal bordo su tre lati (`toolbarPadding`, `ToolbarPrimaryButton`; richiesta dell'utente).
- Espandendo un voto il biscotto e la freccia, centrati sulla riga, scivolano al posto nuovo (`slidesIntoPlace` in `Expressive.kt`, come su iOS): da usare dove una vista cambia posto perché cambia ciò che ha accanto.
- Accesso: il gruppo Classeviva / Account BCW è in `title`. Le note in basso sono quelle scelte dall'utente, senza descrizioni: affiliazione e "Rivedi l'introduzione", con l'account BCW anche "Usa un altro server BCW". Niente descrizioni neanche nel foglio "Aggiungi un account" (`AddAccountSheet`); restano (`notes`) abbinando il primo account e nel foglio dell'account BCW delle Impostazioni.
- Accesso nell'introduzione (testi scelti dall'utente): sotto "Accedi a Classeviva", al posto della spiegazione, il collegamento "Oppure accedi con un account BCW" (`StepLink`, con una freccia verso destra), che porta al passaggio dell'account BCW con il modulo di accesso già aperto (`bcwSignIn`); da lì "Indietro" torna a Classeviva. Con l'account BCW già aperto il collegamento non c'è. Nel modulo dell'account BCW (accesso e creazione), al posto della spiegazione, "Scopri di più" con la freccia verso l'esterno apre https://bcw.kubos5.com/account (`ACCOUNT_PAGE`): la pagina non esiste ancora, va pubblicata prima della 5.0 (kubos5/BCW-lp). Le frecce in fondo ai collegamenti sono di `ArrowText`. In fondo (`LoginFooter(replay = false)`) solo l'affiliazione, e nel modulo dell'account BCW anche "Usa un altro server BCW". L'avviso sugli account con SPID o CIE che non si abbinano resta, perché compare solo a chi ne ha uno.
- Widget: `Pen.display` e `Pen.title` hanno gli stessi valori dell'app. Li usano i titoli (giorno, "Media generale", "Compiti e verifiche", materia in corso o della prossima verifica, stati vuoti, widget bloccati), la media nell'anello, i voti e i giorni del mese; materie, orari e testi degli elenchi restano com'erano.
- Il pulsante pieno di un'azione principale è sempre `PrimaryButton`, mai `Button` di Material: è lui a mettere il carattere (`textSize` 16 per quelli alti 56 dp). Quelli tonali, con il bordo o solo testo sono azioni secondarie e tengono il carattere dei testi. Sul sito i pulsanti hanno un peso diverso (650, larghezza normale): qui l'utente li vuole come i titoli.
- Le cifre hanno la loro larghezza, come sul sito, mai `tnum`: con le cifre tutte larghe uguali l'1 e la virgola restano staccati (segnalato dall'utente sul grafico della media). Dove un numero cambia mentre lo si guarda si riserva la larghezza del più largo (`widestAverage` in `GradesScreen.kt`), così ciò che gli sta accanto non balla.
- È più largo del carattere di prima: un numero o un titolo su una riga va in `AutoShrinkText`, non tagliato con `maxLines` (sui telefoni da 320 dp la media in Tu diventava "7,5").
- Il resto ha ancora `style` e `numeral` (materie negli elenchi, orari delle lezioni, i giorni non scelti del calendario, i numeri grandi di Assenze e Calendario, il generatore): l'utente sceglie a mano a mano che cosa cambiare.

Icona dinamica (5.0, richiesta dell'utente, come sull'app iOS; `platform/AppIcons.kt`): l'icona dell'app segue il colore del tema, con un interruttore in Impostazioni › Aspetto (`dynamicIcon`, acceso di serie, solo su questo dispositivo; spento, l'icona è viola). Le icone sono dieci, una per colore proposto (`AppIcon`), con i ruoli del tema chiaro nello stile di serie: sfondo `primary-container`, scritta `on-surface`, barra `brand`, in `launcher_colors.xml`. Un colore scelto a mano prende l'icona con la tonalità più vicina, Ardesia se è quasi grigio (`AppIcon.nearest`, la regola di iOS); con "Colori del sistema" conta il colore dello sfondo del telefono.
- Ogni icona è un `activity-alias` di `BCWActivity` e ne resta acceso uno solo. Quello viola si chiama `MainActivity`, come l'attività di prima della 5.0, perché chi aggiorna non perda l'icona che ha sulla Home. I nomi degli alias non si cambiano e gli alias non si tolgono: Android ricorda quale è acceso anche dopo un aggiornamento, e senza un alias acceso BCW sparirebbe dal launcher. Un colore proposto nuovo vuole un alias nuovo (`AppIconTest`).
- Nel codice si apre sempre `BCWActivity`, mai un alias: può essere spento.
- Il cambio si fa quando BCW va in secondo piano (`AppIcons.whenLeaving`), non mentre la si usa. Da Android 13 tutti gli alias cambiano insieme; prima si accende quello nuovo e poi si spegne l'altro.
- Dal codice di Launcher3: da Android 10 l'icona sulla Home resta al suo posto; con Android 8 e 9 sparisce, quindi lì l'interruttore è spento di serie e lo dice. I launcher degli altri produttori possono fare diversamente: da provare su un Galaxy. Nelle app recenti e nelle impostazioni di Android resta l'icona viola (è quella dell'applicazione); con le icone a tema il colore lo sceglie Android.
- L'icona del Play Store (`docs/play-store/icona-512x512.png`) è invece quella della landing page, scritta bianca su sfondo scuro, come nelle immagini dell'App Store.

Cerchi dei colori (`ui.reveal(centro) { cambio }`, `ThemeReveal`; 5.0, richiesta dell'utente). Prima il tema cambiava sotto una fotografia della schermata che si apriva con un cerchio: fuori dal cerchio era tutto fermo e un secondo tocco cambiava i colori senza animazione. Ora niente fotografie:

- La schermata è composta una volta sola. A ogni fotogramma si disegna più volte: per intero con i colori più vecchi, poi dentro a ogni cerchio con quelli che il cerchio scopre. Animazioni, scorrimento e tocchi continuano da tutte e due le parti, sempre allo stesso punto. Un cerchio nuovo parte anche se altri si stanno allargando.
- Al tocco non si ricompone niente (secondo giro, richiesta dell'utente: sul Pixel 9 Pro la schermata restava ferma circa 80 ms prima di ogni cerchio). `BCWTheme` e `MaterialTheme` danno il tema con `staticCompositionLocalOf`, quindi un tema nuovo ricompone tutto. Finché ci sono cerchi ogni `Page` resta composta con i colori che aveva (`heldWhile`) e anche quelli nuovi li mette chi disegna; quando l'ultimo cerchio ha coperto lo schermo si ricompone una volta sola, con i colori che si vedono già. Per mezzo secondo si disegna ancora attraverso `RecolorCanvas`, perché i componenti che animano da sé il proprio colore ripartono da quello vecchio (`settle`). Forme, movimento e testi cambiano subito. Un dialogo aperto da una schermata sta in un'altra finestra, dove chi disegna non arriva: va in `ui.reveal.Current { }`, che ha il tema di adesso.
- Nel fotogramma del tocco deve succedere il meno possibile: i colori dei campioni si preparano aprendo la pagina (`themeColors` ricorda gli ultimi temi, `BCWColors.roles` le tabelle di `ColorSwap`), le impostazioni si cambiano con un salvataggio solo (`Preferences.setAll`) e il disegno dentro al cerchio comincia dal fotogramma dopo (`Circle.ready`). Rotazioni e misure che si animano (la forma in cima, i campioni) si leggono nel disegno (`graphicsLayer { }`, `MorphShape(rotation = { })`), così durante i cerchi non si ricompone nulla: lo conta `tapDoesNotRecomposeEverything`.
- I colori che mancano li mette `RecolorCanvas`, un `Canvas` che passa i comandi a quello vero cambiando i colori del `Paint`. Dice di non essere accelerato, così i livelli di Compose ripetono i loro comandi invece di passare il `RenderNode` già registrato; il disegno va comunque alla GPU. Ogni metodo che Compose o Android usano per disegnare o salvare lo stato va passato al canvas vero, anche quelli deprecati (`saveLayer` con i flag, `clipPath` con `Region.Op`) e `save(int)`, che non è più nell'SDK ma che `RippleDrawable` chiama: uno dimenticato sbilancia i salvataggi e chiude l'app.
- Dal colore al ruolo risale `ColorSwap`: per questo i ruoli del tema sono tutti diversi tra loro (`BCWColors.distinct()`, scarti di uno o due livelli su 255). I colori a metà di un'animazione si riconoscono dalle coppie di `ColorScheme.transitions()`: un'animazione tra altri due ruoli va aggiunta lì.
- Colori che non vengono dal tema e potrebbero coincidere con uno (i campioni dell'introduzione): `Modifier.keepsOwnColors()`.
- Le schermate intere (l'app e ogni apertura dell'introduzione) sono `ThemeReveal.Page`. L'introduzione chiusa resta composta, senza tocchi e fuori da TalkBack, finché un cerchio non la copre; l'app dentro al cerchio si usa subito. Coperta dall'introduzione, l'app riceve i colori nuovi quando l'introduzione si chiude, a cerchi finiti.
- Limiti, solo dove i colori li mette chi disegna (dentro ai cerchi) e per la durata del cerchio (1,15 s): niente ombre dei livelli, effetto elastico e onda del tocco (Android lo scrive nel registro: "STYLE_PATTERNED animation is not supported"), gradienti con i colori di prima, icone con i colori di prima fino ad Android 9.
- Con le animazioni ridotte il cambio è immediato. Prove in `ThemeRevealUiTest` (anche che la ricomposizione alla fine non si veda) e `ColorSwapTest`; sull'emulatore i cerchi si guardano con calma con `adb shell settings put global animator_duration_scale 20`.

### 3.7 Funzioni intelligenti

Nate su Android nella 5.0 su richiesta dell'utente (iOS le avrà dopo, con i modelli di Apple). Decisioni dell'utente: tutto sul telefono, niente da gestire sul server BCW; si sceglie tra solo regole, un modello sul telefono e un servizio online con la propria chiave (indirizzo e chiave di qualsiasi servizio compatibile con le API di OpenAI, senza guida a un servizio in particolare); nella build del Play Store sono tutte in BCW+, anche con le sole regole (in un primo momento lo erano solo i modelli).

BCW+: il controllo sta nelle preferenze (`smartEvents`, `smartSummary`, `smartSearch`, `smartNotices`, `smartStudy`, `smartForecast` valgono solo con `PlusStore.isUnlocked`; la scelta salvata non si tocca) e in `SmartAssistant`, non nelle schermate: una funzione nuova va fatta passare da lì. Senza BCW+ l'app mostra il registro com'è, Impostazioni › Funzioni intelligenti si vede spenta con l'invito (come Impostazioni › Orario) e niente viene notificato di colpo quando BCW+ arriva (`AppModel.plusChanged`). Restano gratis ciò che non legge i testi: rinominare a mano una materia e la card delle assenze.

Introduzione (richiesta dell'utente, `SmartSteps.kt`), dopo le notifiche e prima dell'accesso, così il download comincia presto: `Step.smart` ("BCW ti dà una mano") mostra che cosa fanno con un esempio che segue gli interruttori, o con l'invito a BCW+; `Step.model` ("Aggiungi un modello"), solo con BCW+, fa scegliere tra regole, i modelli che il telefono può usare e il servizio, scarica quello scelto senza fermare l'introduzione e mostra che cosa cambia. "Consigliato" è `SmartAssistant.recommended` (richiesta dell'utente): Gemini Nano se c'è, altrimenti Gemma 4; le regole solo se il telefono non regge nessuno dei due. Sotto gli esempi c'è scritto che i dati non sono veri, e le etichette di ciò che aggiunge un modello sono corte, due per riga. Gli esempi (`SmartSample`) passano dalle regole vere, e la risposta attribuita al modello è quella che Gemma 4 ha dato davvero: se li cambi, riprovali. Lo stato di un modello (`installOf`) è lo stesso delle Impostazioni.

Impostazioni › Funzioni intelligenti (`SmartSettings.kt`, disposizione chiesta dall'utente: prima era un elenco lungo di opzioni, note e stati). Due domande, una per blocco: chi legge il registro (`Reader`, la card in grande con il motore al lavoro, il suo stato in una riga e un pulsante solo) e che cosa fa per te (`Features`, sei riquadri con l'interruttore e un esempio al posto della descrizione, dall'elenco `SMART_FEATURES` in comune con l'introduzione). Scelta del motore, download, chiave, consenso, prova ed eliminazione stanno nella pagina Modello (`EngineSettings.kt`, `Page.SmartModel`): sotto le scelte c'è una card sola, quella del motore scelto, con i suoi comandi. Una funzione nuova è un riquadro in più in `SMART_FEATURES`; un'opzione del modello va nella pagina Modello, non qui. Senza BCW+ gli stessi riquadri hanno un lucchetto e aprono l'acquisto.

Principi:
- Le regole fanno tutto da sole e sono il valore di serie. Un modello aggiunge soltanto: legge i casi che le regole lasciano in dubbio, trova per significato. Se manca, sbaglia formato o non risponde, resta ciò che dicono le regole (`SmartAssistant`).
- Un modello non scrive mai voti o date che BCW poi mostra: risponde con lettere, numeri o parole singole (`SmartPrompts`), e ciò che non è nel formato si butta via. Scrive solo due cose, su richiesta dell'utente: i nomi corti delle materie, che valgono solo dopo che l'utente li ha visti, e come si dice un evento nel riassunto, solo con parole che nell'evento ci sono già (`EventPhrase.checked`). Piano e previsione sono calcoli.
- Un evento è una verifica solo quando è scritto chiaramente ("verifica", "compito in classe", "prova", "interrogazione", "tema"…); pagine ed esercizi da fare sono compiti (`EventReader`, richiesta dell'utente). Un modello può trasformare in verifica solo un evento che le regole lasciano in dubbio.
- Il registro non cambia mai: gli eventi letti in un altro modo hanno una piccola icona a destra del titolo (`SmartMark`; toccandola dice perché) e si correggono a mano (`eventCorrections`), con la precedenza su regole e modello. Niente testo in più sotto l'evento: per l'utente distraeva.
- Al posto della materia non compare mai il docente se le sue materie si conoscono: si ricava dal testo, dalle lezioni firmate e dagli argomenti (`SchoolSubjects`, `SubjectEvidence`), altrimenti "Matematica o Fisica", e si sceglie dal menu dell'evento.
- Il riassunto (`DaySummary`) parla solo di eventi, verifiche, compiti e voti, con parole sue: "ASSEMBLEA ISTITUTO" diventa "Domani c'è un'assemblea di istituto". Un evento che non si sa raccontare non si cita. Si spegne da Impostazioni › Dashboard, da Funzioni intelligenti o nell'introduzione.
- Nomi delle materie (Tu › Materie e docenti, `SubjectNames` e `SubjectNaming`): il nome scelto si mette in `AppModel` al posto di quello del registro, quindi vale ovunque; chi deve riconoscere una materia nei testi usa `Subject.registerName` e `AgendaEvent.registerSubject`. Rinominando cambiano anche i titoli dell'orario che avevano il nome di prima.
- Orario dalle lezioni (`makeTimetableDraft`): con un modello le ore le decide lui, un giorno per domanda, scegliendo tra le materie che a quell'ora ci sono state (`TimetableEvidence`). Le settimane gli arrivano già contate ("B 4 su 6"): contando le lettere di una riga i modelli del telefono sbagliano. Dove non risponde, toglie una materia che c'è quasi ogni settimana o contraddice tre settimane uguali di fila, decide l'algoritmo di sempre (`generateEntries`, uguale al web). Prima, per tutti e due, `EffectiveSubjects` riporta ogni ora alla materia del suo docente (richiesta dell'utente): supplenze (`Lesson.type`) e attività di tutti (educazione civica, orientamento, sostegno…) diventano la materia di chi a quell'ora insegna di solito la propria, o che insegna nelle altre ore. Le attività di tutti si riconoscono dal nome (`SchoolSubjects.isShared`) e dall'uso: le registrano almeno quattro docenti e nessuno ne fa la sua materia. Restano solo se quel docente non insegna altro. Al modello i docenti vanno come numeri ("docente 1"), mai con il nome.
- Schermata della generazione (`Generator.kt`, foglio e introduzione; disposizione chiesta dall'utente al posto dell'elenco di opzioni): in grande la prima ora e la durata, attaccata sotto la giornata che ne esce (`DayStrip`, un tocco tra due ore mette un intervallo), il resto in una frase con le scelte da toccare (`GenerationSentence`: una scelta per riga, sempre, in testa alla riga, così cambiandola il testo non va a capo in modo diverso); il pulsante resta in fondo (`footer` di `BCWSheet`). Opzioni nuove: nella frase, non in un elenco. Gli spazi stanno dentro le parti che si aprono (`Collapsible`), mai in uno `spacedBy` attorno: `SmartUiTest.generatorFrames` misura il foglio a ogni fotogramma.
- Previsione della media: disegnata nel grafico dell'andamento dopo l'ultimo voto (`ChartForecast`, anche trascinando ci si arriva) e in quello di una materia; sotto, `ForecastLink` apre `ForecastScreen` con la card, i voti contati e il loro peso (`AverageForecast.basis`), le materie e le prove in agenda (`forecastReport`).
- Con l'account BCW le risposte del modello arrivano anche ai dispositivi senza modello (`SmartAssistant.share` e `shared`, formato nella sezione 3.4). Una risposta nuova da condividere va aggiunta a `ReadingKind` solo se è fatta di lettere, numeri o id.
- `registerAgenda` è ciò che dice il registro, `agenda` ciò che si vede (letture e promemoria delle circolari compresi). Per sapere se i dati ci sono si guarda la prima.
- Una comunicazione da leggere non si apre mai da sola, perché aprirla la segna come letta: prima dell'apertura si legge solo il titolo. Gli allegati si scaricano da soli solo senza una rete a consumo; altrimenti c'è il pulsante.
- Niente link inventati: "Cosa studiare" propone il materiale dei docenti e ricerche pronte su YouTube e Google.
- Servizio online: solo https, chiave solo nel `SecureStore`, consenso con l'elenco di ciò che si manda prima del primo uso e di nuovo se cambia l'indirizzo. Non si mandano mai voti, file interi o credenziali. Se aggiungi un testo da mandare, aggiorna il consenso in `EngineSettings.kt` e aumenta `SmartAssistant.SENT`, così si chiede di nuovo.

Modelli sul telefono:
- Con il risparmio energetico acceso non lavorano (richiesta dell'utente; `SmartAssistant.isPaused`, da `PowerManager.isPowerSaveMode`): niente domande, una in corso si interrompe, Gemma esce dalla memoria e restano le regole con le letture già fatte. Finito il risparmio riprendono da soli. Il servizio online e le regole non si fermano. Per una risposta nuova si passa da `generator()`; per usare ciò che è già in memoria da `engine()`, che vale anche in pausa. La pausa si vede nella card di Funzioni intelligenti, nella pagina Modello, nella generazione dell'orario e nel menu di debug.
- Se il telefono può usarli tutti e due l'utente sceglie tra Gemini Nano (di serie) e Gemma 4 (`DeviceModel`, chiave `smartDeviceModel`, richiesta dell'utente); finché quello scelto non è pronto lavora l'altro. Un errore si mostra solo sotto il motore che l'ha dato (`errorOf`).
- Gemini Nano (ML Kit GenAI Prompt) dove Android ce l'ha. ML Kit si avvia solo quando serve e i suoi componenti per le statistiche sono tolti dal manifest: non rimetterli. Il download lo fa Android: BCW lo segue in `AppModel.scope`, non nella pagina (uscendo dalle Impostazioni la barra restava allo 0%, segnalato dall'utente), si aggancia anche a quello chiesto da un'altra app e ogni 4 secondi chiede ad Android se ha finito, perché a volte non lo dice. La percentuale c'è solo se Android dice il totale; altrimenti la barra è indeterminata, con i MB arrivati (`GeminiNano.Progress`).
- Gemini Nano in prova: i Galaxy S24 ce l'hanno, ma Google non lo apre alle altre app (non sono nell'elenco di ML Kit; segnalato da un amico dell'utente). Con l'anteprima per sviluppatori di AICore accesa può esserci un modello in prova (`ModelReleaseStage.PREVIEW`): BCW lo usa solo se quello definitivo manca (`GeminiNano.Variant`), dopo Gemma tra i consigliati, con risposte salvate a parte (`id`). Il menu di debug mostra che cosa risponde Android per ogni modello (`describe`). Funziona su un S24 Ultra vero (25/12/2026). Sui Galaxy S24 dove non compare (`canBeEnabled`, `PREVIEW_PHONES`), sotto il selettore, piccolo come una nota (richiesta dell'utente), c'è il collegamento al procedimento nelle domande del sito (`SupportFooterLink`, `SupportTopic.geminiNano`); Google non pubblica un elenco di questi telefoni, quindi uno nuovo si aggiunge solo quando è confermato.
- Gemma 4 E2B (Apache 2.0, la versione aperta di Gemini Nano), alleggerito per BCW (richiesta dell'utente: sotto 1 GB): 960 MB invece di 2,5 GB, dalla pagina Hugging Face dell'utente (https://huggingface.co/kubos5/bcw-gemma-4), con versione e SHA-256 fissati in `GemmaModel.kt`. Al primo avvio la libreria scrive altri 0,7 GB di pesi preparati, quindi 1,7 GB in tutto. Serve un processore arm64 e un telefono da 4 GB: al lavoro usa circa 1,2 GB di memoria, quasi tutti letti dal file, e dopo un minuto senza domande si chiude. Se BCW si chiude due volte mentre il modello parte, il modello resta fermo finché l'utente non lo sceglie di nuovo.
- Il download di Gemma (`ModelDownload.kt`) va avanti con BCW chiusa (richiesta dell'utente). Prima era un lavoro normale di WorkManager: Android lo ferma dopo dieci minuti, lo rimanda se BCW si usa poco e lo chiude con BCW togliendola dalle app recenti. Ora da Android 14 è un trasferimento avviato dall'utente (`ModelTransferService`, un `JobService` con `setUserInitiated`: niente limite di tempo né quote; WorkManager non li sa fare), prima un servizio in primo piano di WorkManager (`ModelDownloadWorker`), che è anche la riserva. Un trasferimento si può chiedere solo con BCW in vista o da un pulsante della sua notifica. Da Android 14 il worker non va mai in primo piano: servirebbe `FOREGROUND_SERVICE_DATA_SYNC`, da motivare nella Play Console. Aspetta il Wi-Fi se l'utente non sceglie la rete mobile, e si scarica sulla rete che Android ha dato al lavoro (`client(network)`), così se il Wi-Fi cade non passa a quella mobile.
- Che cosa vuole l'utente (`Wish`) resta salvato nelle preferenze `bcw.gemma`, e lo stato (`GemmaModel.State`) si ricava sempre da lì e dal file: non da ciò che dice Android. "Sospendi" tiene ciò che è arrivato, "Ferma" annulla e lo cancella, dopo una conferma che propone di sospendere (richiesta dell'utente: prima c'era solo "Ferma", che teneva i dati senza dirlo). Dopo un arresto forzato riparte quando si riapre BCW (`resumeIfLost`).
- La notifica del download (`ModelNotification.kt`, richiesta dell'utente) è un Live Update come "Lezione in corso": da Android 16 QPR1 la percentuale va nella barra di stato (sull'emulatore 36.1 Android la promuove, con "44%" come testo breve; la barra non si è vista disegnata, il telefono emulato era troppo lento), prima è una notifica con la barra. Ha Sospendi, Ferma e, da sospeso, Riprendi; un tocco apre la scelta del modello. Toglierla non ferma il download. Alla fine, in attesa della rete o se non riesce la sostituisce una normale. Canale `models`, senza suoni. Dalla notifica "Ferma" non chiede conferma. Si aggiorna al massimo ogni 3 secondi: Android ricomincia a prepararla a ogni aggiornamento e su un telefono lento non compariva mai. In `onStopJob` l'ultima notifica si lascia con un altro numero e non con `setNotification`, che arriverebbe a lavoro già chiuso: la notifica spariva senza dire che aspettava il Wi-Fi (visti tutti e due sull'emulatore).
- Come è alleggerito (`tools/gemma/alleggerisci.py`, con le istruzioni): i pesi sono quelli di Google, ma delle tabelle con una riga per token (più di metà del file) restano 49.152 token su 262.144, scelti dalle voci di Wikipedia in italiano e, meno, in inglese, francese, spagnolo, tedesco e latino, anche in maiuscolo. Il vocabolario tenuto copre il 98,9% dell'italiano provato; il resto si scrive con pezzi più corti. Senza immagini, audio e la funzione `verify`. Alle domande di BCW risponde come quello intero (43 avvisi su 47, 18 ore d'orario su 21 e 9 frasi di circolari su 10, con gli stessi errori); cambia solo dove una parola comincia con un token tolto. Attenzione ai token che la libreria mette attorno alle domande: senza "model" intero le risposte cambiavano.
- Perché proprio questo: i modelli già pronti attorno a 1 GB in italiano sbagliano troppo. Con le domande di BCW, avvisi giusti su 47: Qwen3 1.7B 20, Ternary Bonsai 1.7B 16, Gemma 3 1B 16, MiniCPM-V 1B 13, Falcon H1 0.5B 8, Qwen3.5 0.8B 7. In una prova precedente con 24 avvisi, Gemma 4 ne prendeva 19 e LFM3 1.7B (1 GB) 12.
- Le domande (`SmartTask` in `SmartTuning.kt`, con i posti dei dati tra graffe) sono state scritte provandole su Gemma 4 vero (avvisi da 14 a 22 giusti su 24 con quelle nuove) e valgono anche per Gemini Nano. Prima di cambiarne una provala su un modello vero: `litertlm-jvm` su Maven di Google è la stessa libreria per il computer e `GemmaBridge` funziona anche lì (le classi sono per Java 25; quelle di BCW vanno prese dalla variante `playStoreDebug`, che non ha Compose in mezzo). Le risposte arrivano con piccole varianti ("1. 1. Inglese", "1A", "domani c'è…"): chi legge deve accettarle.
- Menu di debug › Modello (richiesta dell'utente, `DebugModelScreen`): per ogni domanda il prompt, ciò che il modello vede (`SmartDetail`), i limiti (`SmartValue`) e una prova che mostra la domanda completa, la risposta e che cosa BCW ne ha capito; per tutte temperatura, Top-K, Top-P, contesto, processori e quanto Gemma resta in memoria; poi le ultime 40 domande, solo in memoria e solo con il menu visibile. Il codice normale legge sempre `SmartDebug.tuning` (nella build del Play Store è fisso ai valori di serie): una domanda o un limite nuovo va aggiunto lì, non scritto nel codice. Ciò che si cambia vale subito per le prove; il resto si rifà con "Rileggi tutto". Le risposte avute con domande cambiate stanno in un file a parte (`SmartTuning.mark`). I dettagli `local` (materia, docente e giorno di un avviso) non vanno mai al servizio online, perché il consenso non ne parla.
- LiteRT-LM è compilata con Kotlin e Java più nuovi di quelli del progetto, quindi è `runtimeOnly` senza dipendenze e si usa per nome (`GemmaBridge.kt`, regole in `proguard-rules.pro`); quando BCW passa a Kotlin 2.4 si può chiamare in modo normale. Si usa `Session`, non `Conversation`, che vorrebbe Gson. La libreria porta l'APK da circa 6 a circa 15 MB.

I PDF si leggono con `PdfText.kt`, scritto per BCW senza dipendenze: niente scansioni (servirebbe l'OCR) né file protetti da password.

## 4. Compilare e provare

Requisiti: JDK 17, Android SDK 36, Android Studio o solo la riga di comando. Minimo Android 8.0 (API 26); i Live Update richiedono Android 16.

```bash
./gradlew :app:compileGithubDebugKotlin :app:compilePlayStoreDebugKotlin   # compila le due build
./gradlew :app:testGithubDebugUnitTest :app:testPlayStoreDebugUnitTest     # prove automatiche
./gradlew :app:assembleGithubDebug         # APK di debug
./gradlew :app:installGithubDebug          # installa su telefono o emulatore
./gradlew :app:installPlayStoreDebug       # la build del Play Store, con BCW+
./gradlew launchDebug                      # installa e avvia la build GitHub (serve sdk.dir in local.properties)
./gradlew :app:assembleGithubRelease       # APK per le release di GitHub (con la chiave fissa se c'è github-signing.properties)
./gradlew :app:bundlePlayStoreRelease      # AAB per la Play Console (serve keystore.properties)
```

Tutte le build hanno ID `com.bcw.classeviva`, tranne la debug di GitHub (`com.bcw.classeviva.debug`). La debug del Play Store ha quello vero perché Google Play riconosce l'app dall'ID; quindi non sta accanto a una release (firme diverse: prima va disinstallata). Per provare a mano usa "Prova la demo" (nessun account necessario). Chiave di caricamento, Play Console, prodotto `bcw_plus` e prove dell'acquisto: `docs/play-store.md`.

Le prestazioni (apertura, animazioni, cambio scheda) si giudicano sulla release, non sulla debug: la debug è `debuggable` e senza R8, e con Compose è 3-4 volte più lenta (misurato il 19/11/2026 sul Galaxy S24 Ultra: apertura a freddo circa 800 ms in debug, circa 200 ms in release, con lo stesso codice). Senza `github-signing.properties` la release è firmata con la chiave di debug, quindi si installa anche da Android Studio scegliendo la variante `release`. All'avvio non mettere lavoro pesante sul thread principale: i colori del tema si generano in background (`BCWApplication`). Le schede principali aperte restano composte e quelle non ancora aperte si preparano da nascoste un secondo dopo l'avvio (`TabsContent` in `Shell.kt`): cambiare scheda non le ricostruisce.

`app/src/main/baseline-prof.txt` dice ad Android quale codice compilare in anticipo (interfaccia e preferenze di BCW; quelle delle librerie arrivano da sé). Senza, i primi tocchi dopo l'installazione girano interpretati. Le regole sono per pacchetto: una schermata nuova in `ui/` c'è già dentro. Installando un APK a mano Android le applica in secondo piano, quindi la prima apertura può essere ancora un po' più lenta.

### Prove automatiche

- `ThemeParityTest`: i colori generati da `ColorEngine` coincidono con quelli del web (riferimento `theme-ref.json`).
- `AppIconTest`: icona in ogni colore del tema, scelta di quella giusta e cambio nel launcher (una sola accesa); salva `icona-….png`. `AppUiTest.dynamicIcon` prova l'interruttore e il cambio uscendo dall'app.
- `Release50Test` e `AccentUpdateTest`: passaggio da Mattone a viola, una volta sola e anche con l'account BCW.
- `PredictiveBackTest`: misure del gesto indietro dai due bordi. `AppUiTest.backGestureEdges` ne salva i fotogrammi (`backgesture-left-…`, `backgesture-right-…`).
- `DemoParityTest`: dati della demo identici a quelli del web (riferimento `demo-ref.json`, prodotto da `js/demo.js` con `TZ=Europe/Rome` e orologio fissato all'8/11/2026 alle 10:00).
- `TimetableParityTest`: lettura e scrittura dell'orario, layout, generatore, palette, backup e giorno predefinito coincidono con `js/timetable.js` (riferimento `tt-ref.json`).
- `AppUiTest` (`src/testGithub`): avvia l'app vera con Robolectric (SDK 35, schermo 411 x 891 dp), percorre introduzione, demo, schede e Orario, e salva gli screenshot in `app/build/screenshots/`. Guardali: sono il modo di vedere cosa ha fatto la modifica.
- `ThemeRevealUiTest` (`src/testGithub`): i cerchi dei colori con l'orologio a mano: tre temi insieme sullo schermo, la forma in cima che continua a girare, tanti colori di seguito, chiaro e scuro, l'app usata dentro al cerchio mentre l'introduzione esce. Screenshot `reveal-…`. `ColorSwapTest`: i colori riconosciuti passando da un tema a un altro.
- `SmartUiTest` (`src/testGithub`): le funzioni intelligenti nella demo. Gli esempi in più (`DemoTransport.smartExamples`) ci sono solo lì e nell'app, non in `DemoParityTest`, che confronta la demo con quella del web.
- `GeminiNanoTest`: il download di Gemini Nano con un Android finto: totale che manca o arriva dopo, download chiesto da un'altra app, interruzioni, errori.
- `PlayStoreUiTest` (`src/testPlayStore`): la build del Play Store, con il negozio finto: cosa è bloccato senza BCW+ (orario, funzioni intelligenti, introduzione), acquisto, pagamento in attesa, rete assente, ripristino, codice, rimborso. Screenshot `play-…`. Gli aiuti comuni alle due sono in `AppUiHarness` (`src/test`).
- `ClassTimetableTest`: file di Class Timetable (lo stesso file d'esempio dell'autotest di iOS, una property list XML e una binaria) e importazione. `JustificationTest`: giustificazioni online, anche con la demo come account genitore. `NotificationTextsTest`: testi delle notifiche e dei promemoria con e senza "Nascondi i dettagli". `UpdatesTest`: versioni, release e testo delle note di rilascio. `HomeworkModuleTest`: compiti del modulo Compiti. `EffectiveSubjectsTest`: la materia del docente nell'orario generato. `LivePlanTest`: fasi della lezione in corso. `IdentityLoginTest` e `IdentityLoginUiTest`: accesso con SPID o CIE (scambio, rinnovo, scadenza, navigazione, CieID) con un server finto, anche con l'account BCW (`FakeBCW`, e `FakeKeyStore` perché Robolectric non ha il Keystore e gli account non si salverebbero). `RefreshFailuresTest` e `RefreshBannerUiTest`: avviso delle sezioni non aggiornate. `ClassevivaClientTest`: rinnovo del token con un server finto (un solo accesso anche con sette richieste insieme). `Release412Test`: media delle medie (anche nell'andamento) e suo passaggio di serie, viste della Dashboard per layout, assenze del Calendario scolastico. `EventReaderTest`, `SmartAgendaTest`, `SmartDatesTest`, `SmartSearchTest`, `StudyToolsTest`, `NoticeReaderTest`, `PdfTextTest`, `SmartEngineTest`: funzioni intelligenti, con testi scritti sul modello di quelli del registro e modelli finti (Gemini Nano e Gemma 4 con Robolectric non ci sono: vanno provati su un telefono). `GemmaModelTest`: il download di Gemma con un server finto (sospeso, fermato, interrotto da Android, non riuscito, eliminato e scaricato di nuovo) e i testi della sua notifica. `OfficeDocumentTest` e `LegacyOfficeTest`: anteprima dei documenti d'ufficio (i file di Office 97-2003 d'esempio sono in `resources/office`, salvati da LibreOffice).

Con Robolectric un campo di testo dentro a un `AlertDialog` non lascia mai Compose a riposo e la prova si blocca: nelle prove si imposta il valore direttamente (come in `attendance`) e il dialogo si prova sul telefono o sull'emulatore.

Solo nelle build di prova ci sono degli appigli per vedere ciò che senza un account vero non si vede (come le opzioni di avvio `-BCW…` di iOS): `OnboardingDebug` (account, account BCW ed errori di accesso finti nell'introduzione, li imposta `AppUiTest`), un file `demo-parent` nei dati dell'app (la demo diventa un account genitore, per le giustificazioni; nella build GitHub c'è anche l'interruttore del menu di debug) e `update-endpoint.txt` (un altro indirizzo per le release o, con `file:`, un file JSON locale: note di rilascio e aggiornamento senza pubblicare una release), e `model-endpoint.txt` (un altro server per il file di Gemma, per provare il download con una rete lenta o che cade; l'impronta deve essere sempre quella). `AppUiTest` spegne l'avviso delle versioni nuove, che con la rete aprirebbe il suo foglio sopra le schermate.

Nella build GitHub, anche nella release, c'è il menu di debug (richiesta dell'utente, come in iOS 4.1), nascosto di serie (nella build del Play Store non è compilato): si mostra da Impostazioni › Generale › Build GitHub › "Mostra il menu di debug" o con 7 tocchi su "Versione" in Impostazioni › Informazioni, e compare come Impostazioni › Debug. Contiene BCW+ come nella build del Play Store, ora simulata, rete lenta o assente, schermate da aprire (introduzione da un passaggio, BCW+, note di rilascio, avvisi), modello delle funzioni intelligenti (prompt, parametri, dati visti e prove: sezione 3.7), galleria dei widget, prova della lezione in corso, demo come account genitore (per le giustificazioni), notifiche di prova e diagnostica. Le prove cambiano solo come l'app si mostra: niente arriva a Classeviva o al server BCW.

I file `*-ref.json` in `app/src/test/resources/` sono il contratto con il web. Nella repo non c'è uno script che li rigeneri. Se il web cambia i dati di riferimento di proposito, rigenerali eseguendo i moduli JS del web nelle stesse condizioni (fuso Europe/Rome, data e ora fissate come sopra, stessi campi che il test legge) e poi adatta il codice Kotlin finché i test passano. Non modificare mai un riferimento a mano per far passare un test. Eccezione nota e documentata nel test: il separatore (`outline-variant`) dello stile Vivace con contrasto alto differisce leggermente tra le due librerie.

I test girano con `-Duser.timezone=Europe/Rome`. Per i test che dipendono dal tempo usa `Dates.clock`.

## 5. Allinearsi alle novità di iOS e web

Quando iOS e web escono con una nuova versione, Android deve raggiungerle. Segui questi passi in ordine.

### Passo 1: da dove si parte

1. Leggi la versione di Android: `versionName` in `app/build.gradle.kts` e l'ultima riga della tabella in "Registro degli allineamenti" (sezione 7). Quella è la versione di iOS e web già portata.
2. Guarda le versioni attuali delle altre repo. iOS ha un tag per ogni versione (`v3.3`, `v3.3.1`, …) e `MARKETING_VERSION` in `project.yml`. Il web non ha tag: ogni versione è un commit il cui messaggio comincia con "Versione X.Y.Z".
3. Se le versioni sono già uguali non c'è niente da fare, tranne eventuali correzioni elencate nel registro come "da recuperare".

### Passo 2: cosa è cambiato

Clona le due repo in una cartella temporanea e confronta dalla versione già portata a quella nuova (qui, come esempio, da 3.3 a 3.3.1).

```bash
git clone https://github.com/kubos5/BCW /tmp/bcw-ios
git clone https://github.com/kubos5/BCW-web /tmp/bcw-web

# iOS
git -C /tmp/bcw-ios log --oneline v3.3..v3.3.1
git -C /tmp/bcw-ios diff --stat v3.3 v3.3.1
git -C /tmp/bcw-ios diff v3.3 v3.3.1 -- CLAUDE.md README.md
git -C /tmp/bcw-ios diff v3.3 v3.3.1 -- BCW/Features BCW/Store BCW/Models BCW/Networking BCW/Components BCW/Design BCW/Theme

# Web: trova i commit di versione, poi confronta
git -C /tmp/bcw-web log --oneline --grep='^Versione'
git -C /tmp/bcw-web diff --stat <commit-versione-portata> <commit-versione-nuova>
git -C /tmp/bcw-web diff <commit-versione-portata> <commit-versione-nuova> -- CLAUDE.md README.md js css
```

Senza clonare: `gh api repos/kubos5/BCW/compare/v3.3...v3.3.1` oppure la pagina `https://github.com/kubos5/BCW/compare/v3.3...v3.3.1`.

Leggi nell'ordine:
1. il diff di `CLAUDE.md` (iOS e web): è il posto dove l'autore annota le richieste dell'utente, le scelte e le correzioni. Spiega il perché delle modifiche al codice, quindi leggilo per primo;
2. il diff di `README.md` di iOS: l'elenco delle funzioni è la specifica a cui tendere;
3. i messaggi dei commit;
4. il diff del codice, per i dettagli.

### Passo 3: classificare ogni modifica

Per ogni modifica scrivi a quale categoria appartiene.

- Funzione o comportamento visibile portabile: da portare.
- Formato o dato condiviso (JSON dell'orario, chiavi delle impostazioni, backup, demo, colori, endpoint): da portare per primo, perché un'incompatibilità rompe la sincronizzazione tra le app. Controlla anche `SYNCED_PREFERENCES` e i riferimenti dei test.
- Correzione di un bug nella logica condivisa (medie, orario, generatore, notifiche): controlla se Android ha lo stesso bug nel codice equivalente.
- Design: nuovi componenti, colori, forme, animazioni. Il web è il riferimento migliore (stessi componenti di Material 3). Porta lo stesso aspetto con gli strumenti di Compose e di `ui/components/`.
- Solo piattaforma: da ignorare (elenco sotto).

Una modifica può stare in più categorie. Una novità può anche essere già presente su Android: cerca prima di scrivere (vedi passo 4).

### Passo 4: cosa deve cambiare su Android

Per ogni modifica da portare:

1. Trova il codice equivalente con la tabella 3.5 e con `grep -rn` sul testo italiano della funzione (le stringhe sono in codice).
2. Leggi come Android risolve oggi quella cosa. Se la novità c'è già, non fare niente e annotalo nel registro.
3. Confronta la specifica nuova con il comportamento attuale. Se la funzione esisteva in versione diversa, la modifica è un'evoluzione: cambia il minimo necessario.
4. Individua tutti i punti toccati, perché una funzione di solito attraversa più strati: dati (`data/`), interfaccia (`ui/screens/`, `ui/components/`), impostazioni (`Preferences.kt`, `SettingsScreen.kt`, `SYNCED_PREFERENCES`), demo (`Demo.kt`), widget e notifica "Lezione in corso" (`widget/`, `platform/`, `data/timetable/LivePlan.kt`), BCW+ (`data/Plus.kt`, `ui/screens/plus/`, regola 11), introduzione (`Onboarding.kt`), ricerca (`SearchScreen.kt`) e test.

### Passo 5: portare

- Mantieni nomi di chiavi, valori predefiniti e testi uguali a iOS e web (i testi sono in italiano e di solito identici).
- Se serve dato di prova nuovo, aggiungilo a `Demo.kt` con lo stesso algoritmo di `js/demo.js`, altrimenti `DemoParityTest` fallisce.
- Se aggiungi una preferenza che si sincronizza, aggiungila a `Preferences.defaults` e a `SYNCED_PREFERENCES`, con la stessa chiave del web.
- Se la modifica tocca l'orario, mantieni la compatibilità del JSON in entrambe le direzioni (un backup di iOS o web si legge su Android e viceversa).
- Se la modifica tocca ciò che mostrano widget o notifica "Lezione in corso", aggiorna anche quelli.
- Rispetta Android: gesto indietro predittivo, barre di sistema (la barra di navigazione sta sopra quella di sistema), schermi larghi, rotazione, tema chiaro, scuro e dinamico, accessibilità (`contentDescription`).
- Una funzione per commit e per pull request.

### Passo 6: verificare

1. `./gradlew :app:compileGithubDebugKotlin :app:compilePlayStoreDebugKotlin`
2. `./gradlew :app:testGithubDebugUnitTest :app:testPlayStoreDebugUnitTest`. Se un test di parità fallisce, o hai sbagliato tu, o il web ha cambiato i dati: in questo secondo caso rigenera il riferimento come spiegato sopra.
3. Aggiungi o aggiorna una prova in `AppUiTest` per la schermata toccata e guarda gli screenshot in `app/build/screenshots/`. Controlla tema chiaro e scuro.
4. `./gradlew :app:installGithubDebug` su emulatore o telefono, apri la demo e verifica le schermate toccate, anche con animazioni ridotte.
5. Confronta a occhio con la demo del web (`node server.js` nella repo web, poi "Prova la demo") e con la descrizione del README di iOS.

### Passo 7: chiudere

1. Aggiorna `versionName` e `versionCode` in `app/build.gradle.kts` portandoli alla versione raggiunta di iOS e web. Per non rompere l'ordine delle versioni (oggi la 3.3 ha `versionCode` 33, quindi 3.3.1 come 331 supererebbe una futura 3.4 come 34), da ora conviene `MAGGIORE*10000 + MINORE*100 + PATCH` (3.3.1 diventa 30301).
2. Aggiungi una riga al registro (sezione 7): versione Android, tag iOS, commit del web, data e cosa è stato lasciato fuori e perché.
3. Se l'elenco delle funzioni nel README cambia, aggiornalo.
4. Se hai cambiato qualcosa di questo file (mappa dei percorsi, procedura), aggiornalo nella stessa PR.
5. Apri la pull request verso `main` (sezione 8).
6. Dopo l'unione, crea il tag `vX.Y.Z` e la release su GitHub come nelle altre repo: le note di rilascio che l'app mostra vengono da lì, in tutte e due le build. I due APK (`BCW_vX.Y.Z.apk` e `BCW_vX.Y.Z_PLAYSTORE.apk`) li compila e li allega il workflow `.github/workflows/release.yml`, firmati con la chiave fissa (`docs/firma.md`).

### Cose da ignorare quando si legge il diff di iOS

Liquid Glass e tutto ciò che riguarda `LiquidGlass`; Dynamic Island e `ActivityKit` (su Android c'è la notifica Live Update); WidgetKit, App Group, accessori della schermata di blocco; `AppIcon.icon` e l'avviso di iOS quando l'icona cambia (l'icona che segue il tema c'è: `AppIcons`); Portachiavi (`Keychain`) e Face ID (su Android sono SecureStore e BiometricPrompt, già fatti); `Info.plist`, `.xcodeproj`, `project.yml`, XcodeGen; layout iPad (`iPad`, `BCWWindowClass`); argomenti di avvio per le prove (`-BCWTab` e simili); autotest DEBUG di iOS; consigli su simulatori e `xcodebuild`; il Mac (non più supportato nemmeno su iOS). Cambiano invece sempre qualcosa per Android le sezioni di CLAUDE.md su orario, voti, Dashboard, account BCW, impostazioni, onboarding, notifiche delle novità e API.

### Cose da ignorare quando si legge il diff del web

Proxy, `server.js`, Cloudflare Worker, CORS, `config.json`, service worker, manifest, installazione come PWA, passkey (su Android c'è il blocco biometrico), `localStorage` e IndexedDB (su Android sono SharedPreferences e file), scorciatoie da tastiera di Alt, layout oltre 840 px adattato al desktop (su Android vale solo per tablet e schermi larghi, dove serve), `dom.js` e il morph del DOM. Il web resta però il riferimento per colori, forme, transizioni, testi, `calendarBar` e struttura delle pagine.

### Se qualcosa non torna

- iOS e web non coincidono: vale iOS per le funzioni, il web per i dati condivisi e i colori. Annotalo nella PR.
- Non sei sicuro se una funzione ha senso su Android: portala se è una funzione dell'app (voti, orario, bacheca, account), saltala se dipende da una capacità che Android non ha, e dillo.
- Il diff è enorme: dividi per funzione, una PR ciascuna, partendo dai formati condivisi.

### Prompt breve per l'agente

```text
Allinea BCW-android alle ultime novità di kubos5/BCW (iOS) e kubos5/BCW-web.
Segui AGENTS.md, sezione 5, passo per passo. Parti dalla versione indicata nel registro,
leggi i CLAUDE.md e i README delle altre repo, classifica le modifiche, portale una per volta
e apri una pull request in italiano per ciascuna funzione.
```

## 6. Manutenzione ordinaria

- Dipendenze: tutte le versioni sono in `gradle/libs.versions.toml` (Compose BOM, Material 3 `1.5.0-alpha`, Glance, WorkManager, OkHttp, kotlinx.serialization, material-color-utilities). Material 3 Expressive è ancora in alpha: leggi le note di rilascio prima di aggiornarlo e controlla gli screenshot dopo. Non cambiare `materialkolor-mcu` senza rifare passare `ThemeParityTest`: i colori devono coincidere con quelli del web.
- Aggiornare SDK: se alzi `compileSdk` o `targetSdk` (oggi 36) controlla permessi, notifiche, widget e Live Update, e che Robolectric supporti l'SDK dei test (oggi 35).
- Release: la build `release` è ridotta con R8 (`proguard-rules.pro`). Quella GitHub è firmata con la chiave fissa delle release (`github-signing.properties`, o i secret della repo nel workflow `.github/workflows/release.yml`; vedi `docs/firma.md`), e senza con la chiave di debug; quella del Play Store con la chiave di caricamento indicata in `keystore.properties`, fuori dalla repo (`docs/play-store.md`). La chiave fissa non va mai cambiata: gli APK firmati con un'altra non si installano sopra quelli di prima.
- Google Play Billing (`playBilling` in `libs.versions.toml`): Google smette di accettare le versioni vecchie dopo circa due anni. Prima di aggiornarla leggi le note di migrazione e riprova l'acquisto con un account di prova. Il codice usa l'artefatto `billing`, non `billing-ktx`, che porterebbe una versione di Kotlin più nuova di quella del progetto.
- Cambiamenti dell'API Classeviva: sono il motivo più probabile di una rottura improvvisa. Controlla `Api.kt` e `Models.kt`: la decodifica è volutamente tollerante (campi mancanti o di tipo diverso non devono far crashare l'app). Se trovi un cambio, sistema anche iOS e web, o segnalalo.
- Icona: le sorgenti del marchio sono nel web (`icons/icon.svg`, `js/app-icon.js`) e in iOS (`AppIcon.icon`). Se cambiano, aggiorna i tracciati in `launcher_paths.xml` (valgono per tutte le icone, anche per quella a tema) e `ic_notification.xml`.
- Immagini del Play Store, banner del README e `docs/screenshots.png`: `tools/grafica` (istruzioni nel suo `LEGGIMI.md`), con le schermate di `PhoneShots` e `TabletShots` (`src/testPlayStore`, solo con `BCW_STORE_SHOTS=1`) e lo stile vero di BCW-lp. Vanno rifatte quando cambia una schermata che mostrano.
- Icone dell'interfaccia: i tracciati in `ui/icons/IconPaths.kt` vengono da Material Symbols (come `js/icons.js` nel web). Per una nuova icona usa lo stesso tracciato del web.
- Widget e notifiche: `AppUiTest` disegna i widget veri (le stesse `RemoteViews` del launcher) e ne salva gli screenshot, e la galleria del menu di debug li mostra dentro all'app; il comportamento sul launcher (ridimensionamento, aggiornamenti, Personalizza, anteprime della galleria di Android 15) e le notifiche vanno provati su un dispositivo vero. I widget si aggiornano da `Widgets` quando `AppModel` cambia; per le anteprime della scelta dei widget vedi sotto.
- Anteprime nella scelta dei widget (`WidgetPreviews`, segnalato dall'utente: c'era solo l'icona). Da Android 16 `setWidgetPreview` salva l'anteprima su disco con i nomi delle risorse, risponde di sì subito e, se poi il salvataggio fallisce, non lo dice. Le `RemoteViews` di Glance (1.1.1) fallivano sempre, perché danno alle viste id creati al momento, senza nome. Ora l'anteprima è `layout/widget_preview`: il widget vero disegnato in due immagini, chiara e scura (`layout-night` sceglie quale), nel tema di BCW. Si rifà quando cambiano versione o tema, o se Android non ce l'ha (`generatedPreviewCategories`, al massimo ogni mezz'ora; Android ne accetta circa due all'ora per widget). Prima di aprire BCW e prima di Android 15 c'è `android:previewImage`, le stesse immagini nel tema di serie (`widget_preview_<tipo>.webp` in `drawable-xxhdpi` e `drawable-night-xxhdpi`).
- `WidgetPreviewsTest` salva e rilegge le anteprime con il codice vero di Android 16 (Robolectric, SDK 36) e controlla che le immagini di `previewImage` corrispondano ai widget. Se un widget cambia aspetto fallisce: si rifanno con `BCW_WIDGET_PREVIEWS=1 ./gradlew :app:testGithubDebugUnitTest --tests '*WidgetPreviewsTest*'`. Screenshot `widget-picker-…`.

## 7. Registro degli allineamenti

Una riga per ogni versione raggiunta. Riempila al passo 7.

| Android | iOS (tag) | Web (commit "Versione …") | Data | Note |
| --- | --- | --- | --- | --- |
| 3.3 | v3.3 | "Versione 3.3" | 08/11/2026 | Versione iniziale di BCW per Android. Punto di partenza dichiarato dal `versionName`; verificare al primo allineamento quale commit del web corrisponde |
| 3.3.1 | v3.3.1 | "Versione 3.3.1" | 09/11/2026 | "Rivedi l'introduzione" nell'accesso e sezione "Su GitHub" in gruppi, con le icone iOS, Android, backend e autore |
| 4.0 | v4.0 | — | 17/11/2026 | Compiti del modulo Compiti (`homeworks/index`), note di rilascio dopo l'aggiornamento e in Impostazioni, aggiornamento dentro all'app dalle release GitHub (iOS usa "Scarica da GitHub"), "Leggi tutto" nella Bacheca, "Obiettivo" ed "E se prendessi…" comprimibili e collegati nella pagina della materia, passaggio dell'orario saltato se l'orario c'è già (controllo dell'orario sul server al massimo 4 s), testi accorciati, mikqsdev in "Su GitHub". Niente BCW+ (richiesta dell'utente: non esiste su Android) e niente rifacimenti solo iOS (Liquid Glass, Dynamic Island, icone App Store). Il web non ha una versione 4.0 con queste funzioni. Recuperati il 19/11/2026: testi accorciati dell'account BCW, di Informazioni, di Forme e movimento e della sincronizzazione dell'orario, versione in monospazio (`ValueRow(monospaced)`), avviso in Notifiche se BCW è limitata in background (equivalente di "Aggiorna app in background" di iOS) |
| 4.1 | v4.1 (ramo `v4.1`, commit d435056; tag non ancora creato) | — (il web è alla 4.0.1) | 29/11/2026 | Introduzione (niente "Forme e movimento"; passaggio "Non perderti le cose importanti" con "Scegli le novità"; "Sei già dentro" per Classeviva, con uscita da uno o da tutti gli account, e per l'account BCW con "Rivedi impostazioni"; conferma di "Salta" con il cerchio dal pulsante del dialogo; colore di prima con il contorno; titoli centrati; fine senza nome per i genitori), "Nascondi i dettagli" (`notificationsHideDetails`, non sincronizzata, anche nei promemoria), Promemoria in una sottopagina con l'anteprima, notifiche per tipo appena arrivano i dati, "Hai bisogno di aiuto?" sotto gli errori di accesso (bcw.kubos5.com/support), importazione da Class Timetable (Impostazioni › Orario e un filtro per i file `.timetable`), giustificazioni online degli account genitore (provate solo con la demo, come su iOS), verifiche senza lezione nascoste di serie (`unmatched` di serie acceso, "Elimina tutte le regole" lo spegne). Su richiesta dell'utente anche le note di rilascio con l'aspetto di iOS e del web. Lasciati fuori: Liquid Glass (vetro di "Domani"/"Oggi", `tabReselection`), menu contestuali che sollevano la cella, ombre di dialoghi e menu e azioni vecchie dei fogli (problemi solo di SwiftUI), spaziatura della barra laterale (solo iPad: su Android la barra ha solo le quattro schede), BCW+ sull'avatar. Già su Android: "Esci dalla demo" nel cambio account, "Leggi tutto" con la sola icona, colori quattro per riga, `refreshAll` che aspetta quello in corso, piè di pagina dell'accesso senza salti |
| 4.1 (build 3) | v4.1 (ramo `v4.1`, commit ceddb1a, build 3; tag non ancora creato) | — (il web è alla 4.0.1) | 10/12/2026 | Settimana e mese in cima che cambiano colore con la barra, "Mostra in Orario" e "Mostra in Dashboard" con il dettaglio dell'evento da `bcw://orario?…&evento=`, ore uguali di seguito in una card sola, barre e anelli ondulati con l'onda che cresce, media dell'andamento toccando o trascinando, "Esci dalla demo" solo senza account salvati, "Server ufficiale di BCW", verifiche senza lezione nascoste anche aggiornando dalla 4.0 (`testRuleDefaults41`), introduzione (orbita delle funzioni dell'account BCW, "Consigliato", ora dei promemoria, "Salta" senza conferma rivedendola, "Lezione in corso" e "Verifiche nell'orario" disattivate senza la scheda Orario), notifica "Orario di oggi" riscritta come "Lezione in corso" (fasi di `LivePlan`, sottopagina, "Ora estesa"), widget riscritti sul modello di iOS (tolto il "Marchio" dei widget, sfondo per widget in Personalizza, forme larghe e alte solo Android, anteprime generate nella galleria da Android 15), menu di debug e BCW+ nascosta (regola 11). Su richiesta dell'utente anche: Wear OS tolto, transizioni e fogli senza sfarfallio, velo sotto il menu "+" dell'Orario, banner "BCW per Android" alto quanto il contenuto, revisione del codice (rinnovo del token, promemoria dopo il riavvio, Dashboard dopo la ricerca, animazioni ridotte). Lasciati fuori: Liquid Glass, iPad (barra laterale, menu dell'avatar, introduzione larga, anteprime dell'iPad), App Group, acquisto promosso e codici veri dell'App Store, animazioni lente del menu di debug (su Android ci sono le opzioni sviluppatore). iPhone in orizzontale: Android aveva già la barra di navigazione laterale da 600 dp di larghezza, anche con il telefono girato |
| 4.1.1 | v4.1 (come la riga sopra) | — | 13/12/2026 | Solo Android: build del Play Store con BCW+ e Google Play Billing accanto a quella GitHub (regola 11, `docs/play-store.md`), richiesta dell'utente. Il banner "BCW per Android" della build GitHub è diventato "Build GitHub", con il testo di iOS: "Le funzioni BCW+ sono automaticamente sbloccate su Android" non era più vero. Impostazioni › Orario senza BCW+ spente al 50% come su iOS. Corretto: i widget non rileggevano i dati se l'aggiornamento arrivava entro un minuto circa dal precedente (`Widgets.revision`). L'acquisto con Google Play vero è da provare quando `bcw_plus` esiste nella Play Console |
| 4.1.2 | v4.1 (come la riga sopra) | — | 17/12/2026 | Solo Android per ora, su richiesta dell'utente (iOS e web le avranno dopo). Media delle medie di serie (`averageMode` = `subjectAverages`; chi aveva ancora la media dei voti di serie passa una volta sola con `averageModeDefaults412`) e usata anche nell'andamento dei Voti; giorno dell'andamento sempre su una riga (`FittingText`); freccia di "Obiettivo" allineata a destra come "E se prendessi…"; funzione scelta sempre davanti nell'orbita dell'account BCW; "Lezione in corso" con la barra della sola lezione in corso, di serie (`liveActivityProgress`, non sincronizzata); menu di debug con la demo come account genitore; card delle assenze sotto "Anno scolastico" nel Calendario scolastico (dalla 5.0 in Tu › Assenze e ritardi; limite di serie un quarto dei giorni di lezione, uno diverso per account in `absenceLimits`, sincronizzata); vista della Dashboard a parte per il layout mobile (`dashboardMode`) e quello desktop (`dashboardModeDesktop`, sincronizzata); anteprima di Word, Excel, PowerPoint (anche 97-2003), OpenDocument, RTF, CSV e iWork ovunque si apre un file. BCW-api non è cambiato: conserva già le chiavi che non conosce, e con un server o un'app che non scrivono `dashboardModeDesktop` vale `dashboardMode` (`upgradedSettings`). Anche iOS calcola l'andamento con la media dei voti in modalità media delle medie. Corretto il 18/12/2026: "Obiettivo" nella pagina della materia e i giorni di "Nei prossimi giorni" si chiudevano con uno scatto, perché lo spazio sopra il contenuto stava fuori da `Collapsible` (`spacedBy` della colonna) e spariva in un fotogramma a fine chiusura; ora sta dentro, come in "E se prendessi…" (prova `goalCardCollapse`) |
| 5.0 (in lavorazione) | v4.1 (come la riga sopra) | — | 23/12/2026 | Solo Android per ora, su richiesta dell'utente: accesso a Classeviva con SPID o CIE, in beta (3.3); avviso in cima a Dashboard e Voti che dice quali sezioni non si sono aggiornate e che si vede anche quando compare a pagina già aperta (`RevealBanner`, prima restava nascosto sopra). Dal 26/12/2026 anche: SPID o CIE con l'account BCW (3.3), viola `#6750a4` come colore di serie, con il passaggio di chi aveva Mattone, e icona dell'app viola che segue il tema (3.6), gesto indietro dal bordo sinistro con i valori di Android 17 (regola 6) |
| 5.0 (funzioni intelligenti) | v4.1 (come sopra) | — | 22/12/2026 | Solo Android per ora, su richiesta dell'utente (sezione 3.7): eventi del registro letti per quello che sono (verifiche segnate come eventi, correzioni, prove spostate o annullate), verifiche messe nella lezione giusta, riassunto della giornata, nomi corti delle materie (proposti o scritti a mano), orario ricavato anche dal modello, "Cosa studiare" con materiale dei docenti e ricerche, piano di studio in Tu, previsione della media (nel grafico dell'andamento, con una pagina sui dati usati), nuova schermata per generare l'orario, ricerca che capisce frasi ed errori di battitura, scadenze delle circolari con promemoria, scelta del motore (solo regole, sul telefono con Gemini Nano o Gemma 4, in pausa con il risparmio energetico, servizio con la propria chiave), due passaggi nell'introduzione, modello da regolare nel menu di debug. Nella build del Play Store sono tutte in BCW+. Gemma 4 alleggerito provato dall'utente sul suo telefono il 23/12/2026. Non provati su un telefono vero: la barra del download di Gemini Nano, la pausa con il risparmio energetico (alcune marche ne hanno uno loro) e le circolari di un account vero |

Dopo la 4.1 (build 3) non resta niente da recuperare: controllato il 10/12/2026 sul ramo `v4.1` di iOS (commit ceddb1a); tra la 4.0 e la 4.0.1 di iOS ci sono solo gli asset dell'App Store e l'identificativo di BCW+, da non portare. Il web è ancora alla 4.0.1: quando arriverà alla 4.1, controlla la parità della demo (`evtTime`, `webJustifStatus`, `absences/librettowebconf`), il valore di serie di `unmatched` (oggi sul web è spento; il JSON scrive sempre il campo, quindi gli orari restano compatibili) e la chiave sincronizzata `plusAvatarStyle` (iOS e Android la sincronizzano già; `liveActivityExtendedTime` e `liveActivityTapAction` restano su ogni dispositivo). Le novità della 4.1.2 sono nate su Android: quando iOS e il web le porteranno, devono usare le stesse chiavi (`dashboardModeDesktop`, `absenceLimits` con l'id dell'account salvato o `demo`, `liveActivityProgress` con `lesson` e `day`) e lo stesso passaggio di serie di `averageMode`. Quando esce una nuova versione, ricomincia dal passo 2.

## 8. Come contribuire

La 5.0 si prepara sul ramo `v5.0`, che contiene tutto e solo ciò che esce (scelta dell'utente, 26/12/2026): novità della 4.1.2, funzioni intelligenti, accesso con SPID o CIE, avviso delle sezioni non aggiornate e gli altri ritocchi. Restano fuori, ognuna nel suo ramo e da non unire senza chiedere: BCW Companion per Wear OS (`v5.0-companion`) e gli altri registri, cioè didUP, Nuvola e Axios (`v5.0-registri`). I cerchi dei colori in parallelo e dal vivo (sezione 3.6) sono sul ramo `v5.0-animazioni`, da unire a `v5.0` quando l'utente li ha provati. Le correzioni per la 5.0 vanno su `v5.0`. Fino al 27/12/2026 la 5.0 si chiamava 4.2 (scelta dell'utente: ha molte novità insieme) e i rami `v4.2…` ora sono `v5.0…`. Le chiavi salvate con il 42 nel nome (`accentColorDefaults42`) non si rinominano: il passaggio si ripeterebbe dove è già stato fatto.

1. Parti da `main` aggiornato e crea un ramo con un prefisso: `feat/…` per una funzione, `fix/…` per una correzione, `docs/…` per documentazione e README (come nelle PR esistenti: `feat/widget-grades-brand`, `fix/accent-swatch`, `docs/readme`).
2. Fai modifiche piccole e mirate: una funzione per PR. Non mescolare il porting di una novità con un rifacimento.
3. Messaggi di commit in italiano, brevi, che dicono cosa cambia per l'utente, con un prefisso di ambito quando aiuta (per esempio "Widget: ultimi voti nella Media, marchio configurabile e stile M3 Expressive", "Gesto indietro predittivo: transizione nativa nella scheda Tu"). Per le versioni: "Versione 3.3.1: …".
4. Prima di aprire la PR: compila, esegui i test, guarda gli screenshot e prova la demo su emulatore o telefono.
5. La PR va verso `main`, con titolo e descrizione in italiano. Nella descrizione scrivi: cosa hai portato (con il riferimento a iOS e web, per esempio il commit o la sezione del CLAUDE.md), come l'hai adattato ad Android, cosa hai lasciato fuori e perché, come l'hai provato (comandi, dispositivo e screenshot).
6. Il README segue lo stile delle altre repo: niente trattini lunghi, niente grassetto o corsivo nelle parti aggiunte, tabelle solo se indispensabili, italiano.
7. Se trovi un problema in iOS o nel web mentre porti una funzione, segnalalo nella repo giusta invece di correggerlo solo qui.

Chi contribuisce con un agente AI deve rileggere il lavoro prima della PR: l'agente deve aver compilato e fatto passare i test, e nella descrizione va detto cosa è stato davvero provato su un dispositivo e cosa no.

## 9. Cose da sapere

- Niente Wear OS: l'app per orologio (modulo `:wear`, sincronizzazione con la Data Layer e Impostazioni › Smartwatch) è stata tolta a dicembre 2026 su richiesta dell'utente. Non va rimessa senza chiedere.
- Android non ha un `CLAUDE.md` proprio: questo file è la guida unica. Gli strumenti che leggono solo `CLAUDE.md` possono usare un file che contenga `@AGENTS.md`.
- L'app è fatta per studenti e famiglie: la privacy conta. Niente analytics, niente invio di dati a terzi, `allowBackup` spento, credenziali solo nel `SecureStore`.
- Lo stile di lavoro con l'autore: quando una scelta di design o di comportamento è una richiesta esplicita dell'utente, in iOS e nel web è annotata nel `CLAUDE.md` con la dicitura "richiesta dell'utente" o "scelta dell'utente". Su Android vanno rispettate come le altre.
- Aggiornamenti di questo file: quando è disponibile una nuova versione di AGENTS.md, l'agente chiede prima all'utente se scaricarla e sostituire quella locale. Non la sostituisce senza conferma. Dopo l'aggiornamento dice all'utente cosa ha scaricato e cosa ha cancellato: nessuna modifica ai file avviene senza che l'utente ne sia informato.
- Le funzioni "non verificate con un account reale" (elencate in `CLAUDE.md` di iOS) sono nello stesso stato su Android: se le provi con un account vero, dillo nella PR.

## 10. Link utili

- iOS: https://github.com/kubos5/BCW
- Web: https://github.com/kubos5/BCW-web (demo: https://kubos5.github.io/BCW-web)
- Android: https://github.com/kubos5/BCW-android
- Backend: https://github.com/kubos5/BCW-api
- Classeviva: https://web.spaggiari.eu
- Material 3: https://m3.material.io
- Licenza: MIT, vedi `LICENSE`
