# Firma degli APK di GitHub

Android installa un APK sopra BCW, anche con l'aggiornamento dentro all'app, solo se è firmato con la stessa chiave della versione installata. Fino alla 4.1 ogni release era firmata con la chiave di debug del computer o della sessione che l'aveva compilata, diversa ogni volta: per aggiornare bisognava disinstallare. Dalla 4.1.1 la chiave è fissa.

## La chiave

È quella che ha firmato la 4.1.1, così chi ha la 4.1.1 aggiorna sopra senza fare nulla:

- certificato "CN=Android Debug, O=Android, C=US", valido fino all'11/12/2056
- SHA-256 `67:38:0C:3C:5B:69:A8:B5:1E:94:C8:44:37:32:32:CF:5C:F7:8D:03:66:A1:2B:B5:4C:09:32:4E:EC:86:62:4D`
- alias `androiddebugkey`

Il file del keystore sta fuori dalla repo, con una copia al sicuro: se si perde, gli APK successivi non si installano più sopra quelli di prima. Non va mai committato (`*.keystore`, `*.jks` e `github-signing.properties` sono in `.gitignore`).

Le password si cambiano così (poi vanno aggiornati i secret e `github-signing.properties`); niente barre rovesciate, che nei file `.properties` hanno un significato:

```bash
keytool -storepasswd -keystore bcw-android-4.1.1.keystore
keytool -keypasswd -alias androiddebugkey -keystore bcw-android-4.1.1.keystore
```

La chiave del Play Store è un'altra cosa: lì la firma definitiva la mette Google (vedi `docs/play-store.md`), quindi per passare tra la versione del Play Store e un APK di GitHub bisogna comunque disinstallare.

## Le release, con il workflow

`.github/workflows/release.yml` (Actions › APK della release) parte quando si pubblica una release su GitHub. Compila la build GitHub e quella del Play Store firmate con la chiave fissa, controlla che `versionName` sia quella del tag e che il certificato sia quello qui sopra, e allega alla release `BCW_vX.Y.Z.apk`, `BCW_vX.Y.Z_PLAYSTORE.apk` e `BCW_vX.Y.Z_WEAR.zip`. L'aggiornamento dentro all'app prende il primo `.apk` senza `PLAYSTORE` né `WEAR`.

Lo zip contiene i due APK di BCW Companion per Wear OS: `BCW_vX.Y.Z_WEAR.apk` e `BCW_vX.Y.Z_WEAR_PLAYSTORE.apk`. Non sono allegati come `.apk` perché le versioni fino alla 4.1.2 saltano solo i nomi con `PLAYSTORE`: potrebbero prendere l'app dell'orologio, che ha lo stesso ID e la stessa firma, e installarla sopra a quella del telefono.

1. Aggiorna `bcw` e `bcwCode` in `gradle/libs.versions.toml`, apri la pull request e uniscila.
2. Pubblica la release: tag `vX.Y.Z` su `main`, titolo "BCW per Android vX.Y.Z", note di rilascio.
3. Dopo qualche minuto i file compaiono nella release. Fino ad allora la release non ha APK.

Per rifare gli APK di una release: Actions › APK della release › Run workflow, con il tag. Se il workflow si ferma, il motivo è nel riepilogo (secret mancante, versione diversa dal tag, chiave diversa).

### Secret della repo

Si impostano una volta sola in Settings › Secrets and variables › Actions › New repository secret:

- `BCW_GITHUB_KEYSTORE`: il keystore in base64. Sul Mac: `base64 -i bcw-android-4.1.1.keystore | pbcopy`, poi incolla.
- `BCW_GITHUB_STORE_PASSWORD`: la password del keystore
- `BCW_GITHUB_KEY_ALIAS`: `androiddebugkey`
- `BCW_GITHUB_KEY_PASSWORD`: la password della chiave

## Compilare in locale con la chiave

Un file `github-signing.properties` nella cartella principale della repo (nel percorso usa `/`):

```properties
storeFile=/percorso/bcw-android-4.1.1.keystore
storePassword=la password del keystore
keyAlias=androiddebugkey
keyPassword=la password della chiave
```

Con il file, `./gradlew :app:assembleGithubRelease :wear:assembleGithubRelease` firma con la chiave fissa. Telefono e orologio vanno firmati con la stessa chiave: con chiavi diverse non si collegano. Senza, firma con la chiave di debug di quel computer: la build si installa, ma non sopra gli APK delle release. La build del Play Store usa la chiave di caricamento se c'è `keystore.properties`, altrimenti questa.
