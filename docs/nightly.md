# Nightly

Una nightly è la build GitHub di una funzione ancora in lavorazione, pubblicata come pre-release. Chi ha BCW la installa da Impostazioni › Debug › Nightly scegliendo che cosa provare (per esempio le funzioni AI, oppure l'accesso con SPID e CIE), la riceve aggiornata e torna alla stabile quando vuole, sempre con i suoi dati. Solo nella build GitHub: in quella del Play Store il codice non c'è.

## Pubblicarne una

Actions › Nightly › Run workflow, e si compila il modulo:

- "Use workflow from": lascia `main`. Non è il ramo del codice.
- Ramo: quello da cui prendere il codice, per esempio `v5.0-registri`.
- Categoria: un codice breve in minuscolo, per esempio `ai` o `spid-cie`. Le nightly della stessa categoria sono versioni successive della stessa prova; una categoria nuova è una prova nuova nell'elenco dell'app.
- Nome: ciò che legge l'utente, per esempio "Funzioni AI". Serve la prima volta; lasciandolo vuoto resta quello della nightly precedente della categoria.
- Che cosa provare: una frase, mostrata sotto il nome. Facoltativa.

Dopo qualche minuto la pre-release è pronta, con l'APK firmato con la chiave fissa (`docs/firma.md`) e l'elenco dei commit dalla nightly precedente della categoria, o dall'ultima stabile se è la prima. Le nightly partono solo a mano (scelta dell'utente, 28/12/2026): nessun push le fa partire.

Le note si possono correggere su GitHub. Il testo prima di "Cosa è cambiato" è la frase mostrata sotto il nome. In cima c'è una riga nascosta (`<!-- bcw-nightly: … -->`) con nome, ramo, commit e versione: la leggono l'app e la nightly successiva, quindi non va tolta. Senza, l'app mostra la categoria al posto del nome.

## Chiudere una prova

Quando una funzione esce o si abbandona, cancella su GitHub le pre-release della sua categoria, con i loro tag: la voce sparisce dall'elenco dell'app. Chi ha installato quella nightly la tiene finché non passa a un'altra o alla stabile; alla prima stabile più recente BCW propone di installarla.

Il workflow tiene le ultime 3 build di ogni categoria e cancella le altre. Le versioni di BCW fino alla 4.1.2 leggono solo le prime 20 release: con troppe nightly non vedrebbero più le stabili. Dalla 5.0 ne leggono 50.

## Versioni

- Tag: `nightly-<categoria>-<numero>`. Il numero è quello dell'esecuzione del workflow, unico per tutte le categorie e sempre crescente.
- `versionName`: quello del ramo più la nightly, per esempio `5.0-nightly.ai.12`.
- `versionCode`: quello dell'ultima stabile pubblicata, non quello del ramo. Android rifiuta un APK con un `versionCode` più basso di quello installato, e l'unico modo per passare da una prova all'altra e tornare alla stabile senza disinstallare, quindi senza perdere i dati, è che siano uguali. Finché la stabile è precedente alla 5.0 vale 50000, il primo numero con le nightly.
- Dopo una stabile nuova le nightly compilate prima non si installano più sopra di lei, e l'app le nasconde: vanno rifatte. Prima unisci la stabile nel ramo della prova.

Il canale non è un'impostazione: è la build installata. Una nightly sa la sua categoria e il suo numero (`BuildConfig.NIGHTLY_…`), segue le pre-release di quella categoria e propone anche una stabile più recente di quella da cui è partita. Una stabile segue solo le stabili.

## I rami

Il workflow che conta è quello su `main`, dove GitHub lo mostra; il codice da compilare viene dal ramo scritto nel modulo. Il ramo deve saper compilare le nightly (`BCW_NIGHTLY_CATEGORY` in `app/build.gradle.kts`): se è nato prima, unisci `v5.0` (o `main`, dopo la 5.0). Se manca, il workflow si ferma e lo dice.

Il tag di una nightly non punta al commit del ramo ma a uno fatto apposta, con lo stesso codice e i workflow di `main`: il token di Actions non può pubblicare commit che cambiano i workflow. Il commit vero è scritto nelle note.

Non rinominare `nightly.yml`: GitHub ricomincerebbe a contare da 1 e l'app prenderebbe le build nuove per vecchie.

## Provare senza pubblicare

La stessa build si compila in locale con le variabili che usa il workflow:

```bash
BCW_NIGHTLY_CATEGORY=ai BCW_NIGHTLY_NUMBER=12 BCW_NIGHTLY_NAME="Funzioni AI" BCW_NIGHTLY_BASE=5.0 ./gradlew :app:assembleGithubDebug
```

Con la debug un file `update-endpoint.txt` nei dati dell'app sostituisce l'elenco delle release con quello di un server locale (`AGENTS.md`, sezione 4): così si provano elenco, installazione e ritorno alla stabile.
