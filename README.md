<p align="center">
  <img width="1920" height="480" alt="android" src="https://github.com/user-attachments/assets/034ce1b3-8d7f-42b1-b4a3-6386543a0716" />
</p>


<h1 align="center">BCW: Classeviva, in Material Design</h1>

<p align="center">
  <strong>Un client per iOS, Android e Web per il registro elettronico <a href="https://web.spaggiari.eu">Classeviva</a> di Spaggiari</strong>
</p>

<p align="center">
  BCW non è affiliata a Gruppo Spaggiari Parma S.p.A.
</p>

<p align="center">
  <a href="https://github.com/kubos5/BCW">BCW per iOS</a> ·
  <a href="https://github.com/kubos5/BCW-web">BCW per Web</a> ·
  <strong><a href="https://github.com/kubos5/BCW-android">BCW per Android</a></strong> ·
  <a href="https://github.com/kubos5/BCW-api">Backend</a> ·
  <a href="https://github.com/kubos5/BCW-lp">Landing Page</a>
</p>

<br><br>

## Installazione

1. scarica l'ultima versione dalle [release](https://github.com/kubos5/BCW-android/releases/latest)
2. installa l'APK su un dispositivo Android
3. fatto!

### BCW Companion, per orologi con Wear OS

In lavorazione: uscirà in una versione futura, non nella 4.2. BCW sull'orologio: la lezione in corso, l'orario, i compiti da spuntare, i voti, le note e le assenze, con riquadri e complicazioni. Serve Wear OS 3 o più.

1. quando sarà uscita, scarica `BCW_vX.Y.Z_WEAR.zip` dalla stessa release ed estrailo
2. installa `BCW_vX.Y.Z_WEAR.apk` sull'orologio, per esempio con `adb install` e il debug wireless (Impostazioni › Opzioni sviluppatore)
3. apri BCW Companion e tocca "Accedi con il telefono", oppure accedi direttamente dall'orologio

Per collegarsi, l'app del telefono e quella dell'orologio devono venire dalla stessa parte: tutte e due da GitHub o tutte e due dal Play Store.

### Le due build

Come su iOS, BCW per Android ha due build dallo stesso codice:

- GitHub: quella delle release qui sopra. Gratuita, con tutte le funzioni sbloccate, il menu di debug e l'aggiornamento dentro all'app.
- Play Store: orario, widget, lezione in corso e BCW Companion si sbloccano con BCW+, un acquisto unico di 2,99 €. Tutto il resto è gratuito e le versioni nuove le installa il Play Store.

Le due build hanno firme diverse: per passare dall'una all'altra bisogna prima disinstallare BCW. L'orario si porta con un backup (Impostazioni › Orario) o con un account BCW.

Alternativamente, puoi compilare manualmente:

### Installazione manuale con Android Studio

1. installa [Android Studio](https://developer.android.com/studio)
2. clona
    ```
    https://github.com/kubos5/BCW-android
    ```
3. esegui su un telefono connesso via USB o su un simulatore

Da terminale:

```bash
./gradlew :app:assembleGithubDebug     # build GitHub
./gradlew :app:assemblePlayStoreDebug  # build del Play Store
./gradlew :wear:assembleGithubDebug    # BCW Companion per Wear OS
```

Per firmare e pubblicare la build del Play Store: [docs/play-store.md](docs/play-store.md).

Per firmare gli APK delle release di GitHub, con la chiave fissa e il workflow che li allega: [docs/firma.md](docs/firma.md).

**Requisiti:** Android 8.0 (API 26) o più; Live Updates da Android 16; Wear OS 3 (API 30) per BCW Companion; per compilare JDK 17 e SDK 36.

### Prove

```bash
./gradlew :app:testGithubDebugUnitTest :app:testPlayStoreDebugUnitTest
./gradlew :wear:testGithubDebugUnitTest :wear:testPlayStoreDebugUnitTest
```

Confrontano demo, orario e colori del tema con la versione web, e avviano le app vere con Robolectric salvando gli screenshot in `app/build/screenshots` e `wear/build/screenshots`.

---

## Mantieni il passo con il progetto principale

BCW-android dipende da [**kubos5/BCW**](https://github.com/kubos5/BCW), il progetto principale per iPhone e iPad: le funzioni nascono lì e qui vengono portate su Android. Per aggiornare questa versione con agenti AI (Claude Code, Codex, o l'agente che preferisci), usa questo prompt:

```text
Aggiorna BCW-android con le ultime novità della repo principale kubos5/BCW.

1. Guarda cosa c'è di nuovo in kubos5/BCW (gh api repos/kubos5/BCW/commits):
   - leggi gli ultimi commit e i file che toccano (gh api repos/kubos5/BCW/commits/<sha>)
   - concentrati su Features/ e Store/: sono le funzioni visibili e i dati che le alimentano
   - il README di kubos5/BCW descrive ogni funzione in italiano: è la specifica a cui tendere

2. Per ogni novità che ha senso su Android (salta Liquid Glass, Dynamic Island e
   le altre cose proprie di iOS):
   - leggi come funziona nella repo principale e come l'app Android risolve oggi la
     stessa cosa (cerca in app/src/main/java/com/bcw/classeviva/, e in core/ per dati e logica, la
     parte corrispondente; l'app per Wear OS è in wear/)
   - portala su Android con gli strumenti di questa repo: Compose e Material 3
     Expressive in ui/ (Design e Components sono l'equivalente di Design/ e
     Components/ dell'app iOS), i dati in data/, le parti di sistema in platform/
   - rispetto i criteri dell'app: transizioni di Material 3 (asse condiviso,
     dissolvenza), colori del tema, animazioni ridotte per chi le disattiva,
     testi in italiano

3. Fai funzionare tutto:
   - compila: ./gradlew :app:compileGithubDebugKotlin :app:compilePlayStoreDebugKotlin
     :wear:compileGithubDebugKotlin :wear:compilePlayStoreDebugKotlin
   - prova: ./gradlew :app:testGithubDebugUnitTest :app:testPlayStoreDebugUnitTest
     :wear:testGithubDebugUnitTest :wear:testPlayStoreDebugUnitTest
   - installa e guarda: ./gradlew :app:installGithubDebug poi avvia l'app su emulatore
     o telefono, e verifica le schermate toccate dalla novità
   - aggiorna il README se la novità cambia una funzione elencata

4. Apri una pull request verso main con un titolo e una descrizione in italiano,
   una funzione per PR, dicendo cosa hai portato dalla repo principale e come l'hai
   adattata ad Android.

5. Per facilitare il processo, ho deciso di aggiungere il file AGENTS.md, contenente indicazioni chiare perchè l'agente di codice possa avere una maggiore comprensione del contesto.
```
## Licenza

Distribuita con licenza MIT. Vedi [LICENSE](LICENSE).

---

<a href="https://star-history.com/#kubos5/BCW-android&Timeline">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=kubos5/BCW-android&type=Timeline&theme=dark" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=kubos5/BCW-android&type=Timeline" />
   <img alt="Grafico degli stargazers nel tempo" src="https://api.star-history.com/svg?repos=kubos5/BCW-android&type=Timeline" width="600" />
 </picture>
</a>
