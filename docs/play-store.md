# BCW sul Play Store

BCW per Android ha due build dalla stessa base di codice, come BCW per iOS:

| | GitHub (`github`) | Play Store (`playStore`) |
| --- | --- | --- |
| Orario, widget, lezione in corso, BCW Companion (Wear OS) | sbloccati | con BCW+, un acquisto unico |
| Tutto il resto | gratis | gratis |
| Menu di debug | sì, nascosto di serie | no |
| Versioni nuove | avviso e installazione dentro all'app | le installa il Play Store |
| Formato | APK nelle release di GitHub | AAB nella Play Console |

Hanno lo stesso ID (`com.bcw.classeviva`) ma firme diverse: sullo stesso telefono ne sta una sola, e per passare dall'una all'altra bisogna disinstallare (prima conviene esportare un backup dell'orario o usare un account BCW).

## 1. La chiave di caricamento

Si crea una volta sola. Il comando chiede la password e i dati del certificato; il file va tenuto fuori dalla repo, con una copia al sicuro.

```powershell
keytool -genkeypair -v -keystore bcw-upload.jks -alias bcw -keyalg RSA -keysize 4096 -validity 10000
```

Poi serve un file `keystore.properties` nella cartella principale della repo (è in `.gitignore`: non va mai committato). Nel percorso usa `/`, non `\`.

```properties
storeFile=C:/percorso/bcw-upload.jks
storePassword=la password scelta
keyAlias=bcw
keyPassword=la password scelta
```

Questa chiave firma solo ciò che si carica: la firma definitiva la mette Google (firma dell'app di Google Play). Se si perde, si può chiedere di sostituirla dalla Play Console.

## 2. Il file da caricare

```bash
./gradlew :app:bundlePlayStoreRelease
```

Il risultato è `app/build/outputs/bundle/playStoreRelease/app-playStore-release.aab`. Senza `keystore.properties` la build riesce lo stesso ma è firmata con la chiave delle release di GitHub (`docs/firma.md`) o con quella di debug, che non vanno caricate.

A ogni caricamento `bcwCode` in `gradle/libs.versions.toml` deve crescere: `MAGGIORE*10000 + MINORE*100 + PATCH`. La 4.2 è 40200.

BCW Companion per Wear OS è un file a parte, da caricare nella traccia di Wear OS (sezione 7):

```bash
./gradlew :wear:bundlePlayStoreRelease
```

Il risultato è `wear/build/outputs/bundle/playStoreRelease/wear-playStore-release.aab`, con lo stesso ID, la stessa chiave e un `versionCode` più alto di 50 (la 4.2 è 40250): nella Console ogni file ne vuole uno diverso.

## 3. L'app nella Play Console

1. Crea l'app: nome "BCW: registro elettronico", italiano, app, gratuita. L'ID `com.bcw.classeviva` si fissa con il primo caricamento e non si può più cambiare.
2. Completa il profilo pagamenti (serve per vendere BCW+).
3. Carica l'AAB in Test interno. Serve anche per creare l'acquisto: la Console lo permette solo dopo una build con il permesso `com.android.vending.BILLING`.
4. Contenuti dell'app:
   - norme sulla privacy: `https://bcw.kubos5.com/privacy`
   - accesso all'app: serve un account di una scuola, ma chi revisiona può toccare "Prova la demo" nella schermata di accesso
   - annunci: no
   - eliminazione dell'account (l'account BCW si crea nell'app): si fa da Impostazioni › Account › "Elimina l'account BCW…"; come pagina web va bene una sezione della privacy che lo spiega, per esempio `https://bcw.kubos5.com/privacy#diritti`
   - sicurezza dei dati: vedi sotto
   - pubblico di destinazione: sotto i 13 anni valgono anche le norme per le famiglie di Google Play

Prima di pubblicare va aggiornata la pagina della privacy: la sezione "BCW+ e aggiornamenti" oggi dice che BCW+ si acquista con l'App Store. Va aggiunto Google Play (il pagamento lo gestisce Google, BCW riceve solo la conferma dell'acquisto).

### Sicurezza dei dati

Senza un account BCW l'app parla solo con Classeviva. Con un account BCW (facoltativo) il server di BCW riceve:

- nome e identificativo utente: nome del profilo, scuola, codice, nome utente
- credenziali di Classeviva, cifrate
- impostazioni e orario, con le foto e i file allegati

Tutto serve solo al funzionamento dell'app e alla gestione dell'account, viaggia cifrato (HTTPS), non è condiviso con terzi e si può eliminare dall'app. Non ci sono analisi né pubblicità. La libreria di Google Play Billing, solo in questa build, può mandare a Google dati tecnici sul proprio funzionamento.

## 4. BCW+

Monetizza con Play › Prodotti › Prodotti una tantum:

1. ID prodotto `bcw_plus`. È scritto nel codice (`PlayBilling.PRODUCT_ID`) e nella Console non si può cambiare né riusare.
2. Nome "BCW+", descrizione "Orario, widget, lezione in corso e BCW Companion, per sempre".
3. Un'opzione di acquisto (non un noleggio), a 2,99 € in Italia.
4. Attiva l'opzione di acquisto: finché non è attiva l'app dice che BCW+ non è disponibile.

Il prezzo mostrato nell'app arriva dal Play Store; "2,99 €" nel codice si vede solo finché il Play Store non ha mai risposto.

I codici si creano in Monetizza con Play › Codici promozionali e si riscattano nel Play Store: dall'app ci si arriva con "Riscatta un codice".

Come funziona nel codice: `data/Plus.kt` (`PlusStore`, lo stato), `src/playStore/…/PlayBilling.kt` (Google Play Billing), `data/SimulatedBilling.kt` (il negozio finto per le prove). Non c'è un server: l'acquisto è quello che dice il Play Store per l'account Google del telefono. Un acquisto va confermato a Google entro tre giorni, altrimenti viene rimborsato: BCW lo fa appena arriva e, se non riesce, ci riprova a ogni controllo.

## 5. Provare l'acquisto

Senza la Play Console, con il negozio finto (solo nella build di debug):

```bash
./gradlew :app:installPlayStoreDebug
adb shell "run-as com.bcw.classeviva sh -c 'mkdir -p files && echo success > files/plus-simulate'"
```

Al posto di `success`: `pending` (pagamento da approvare), `offline` (il Play Store non risponde), `refunded` (rimborsato). Vale dal prossimo avvio; per tornare a Google Play cancella il file.

Con Google Play vero:

1. Aggiungi gli account Google di prova in Impostazioni › Test delle licenze della Play Console: pagano con carte finte, anche con quelle che rifiutano o che approvano dopo qualche minuto.
2. Aggiungi gli stessi account ai tester del Test interno e apri il link di invito sul telefono.
3. Installa BCW dal Play Store. Una volta che l'app è nella Console va bene anche `installPlayStoreDebug`, che ha lo stesso ID.

Da provare: acquisto riuscito, rifiutato e in attesa; riavvio senza rete; "Ripristina acquisti" su un secondo telefono; un codice; un rimborso dalla Console (BCW+ torna bloccata al controllo successivo).

## 6. Pubblicare

Gli account sviluppatore personali creati dopo il 13 novembre 2023 devono fare un test chiuso con almeno 12 tester iscritti per 14 giorni di fila prima di chiedere l'accesso alla produzione ([requisiti](https://support.google.com/googleplay/android-developer/answer/14151465)). Quindi: Test interno, Test chiuso per due settimane, richiesta di accesso, Produzione.

Dopo ogni versione pubblica anche la release su GitHub con il tag `vX.Y.Z`: le note di rilascio che BCW mostra dopo un aggiornamento vengono da lì, in tutte e due le build. Gli APK li allega il workflow delle release (`docs/firma.md`).

Dalla 4.1.1 la build GitHub è firmata con una chiave fissa (`docs/firma.md`), così chi ha già BCW riesce ad aggiornarla. Google sta anche introducendo la [verifica degli sviluppatori](https://developer.android.com/developer-verification/guides) per le app installate fuori dal Play Store (in quattro Paesi dal 30 settembre 2026, negli altri dal 2027): oltre alla chiave del Play Store andrà registrata quella della build GitHub.

## 7. BCW Companion per Wear OS

In lavorazione: uscirà in una versione futura, non nella 4.2.

Sta nella stessa scheda dell'app per il telefono: stesso ID, stessa firma, stesso prodotto `bcw_plus`. Passi e requisiti controllati il 21/12/2026 nelle guide di Google sulla [pubblicazione](https://developer.android.com/training/wearables/packaging) e sulla [qualità delle app per Wear OS](https://developer.android.com/docs/quality-guidelines/wear-app-quality).

1. Test e rilascio › Impostazioni avanzate › Fattori di forma › Aggiungi fattore di forma › Wear OS.
2. Carica `wear-playStore-release.aab` nella traccia di Wear OS, prima in un test chiuso.
3. Nella scheda dello Store aggiungi almeno uno screenshot dell'orologio: quadrato, solo la schermata dell'app, senza cornici, scritte aggiunte o trasparenze. Google consiglia di mostrare anche un riquadro.
4. Nella descrizione cita Wear OS, i riquadri e le complicazioni (testo pronto in [play-store-pagina.md](play-store-pagina.md)).
5. Accetta le norme di revisione di Wear OS nelle Impostazioni avanzate, poi avvia il lancio. Google revisiona l'app dell'orologio a parte.

Le regole di Google che hanno deciso qualcosa nel codice:

- sull'orologio non si può chiedere di scrivere nome utente e password (WO-P6): in questa build si accede solo con il telefono, che chiede conferma, o si prova la demo. Per questo il manifest dichiara che l'app non è autonoma (`com.google.android.wearable.standalone` falso)
- sfondo nero, testi da almeno 12 sp e zone da toccare da almeno 48 dp; nessun testo tagliato con il carattere più grande
- schermata iniziale con l'icona da 48 dp su nero
- riquadri con un'anteprima e con l'invito ad accedere quando non c'è un account

BCW+ comprata sul telefono sblocca anche l'orologio appena i due si collegano; comprata sull'orologio, la ritrova il telefono con lo stesso account Google. L'acquisto dall'orologio va provato con Google Play vero, come nella sezione 5.

Nella sicurezza dei dati non cambia niente: gli account passano dal telefono all'orologio dell'utente con il Data Layer di Google Play Services e non vanno a BCW né a terzi.
