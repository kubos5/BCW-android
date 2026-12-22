# Pagina del Play Store di BCW

Testi e immagini da inserire nella Play Console (lingua: italiano), versione con BCW Companion per Wear OS, che uscirà dopo la 4.2: finché non esce, le parti che la riguardano non vanno nella scheda (le immagini sono ancora della 4.1.1). Accanto a ogni testo c'è il limite di Google e la lunghezza attuale, spazi e a capo compresi. Per creare l'app, il prodotto e caricare il bundle: [play-store.md](play-store.md).

I testi partono da quelli dell'App Store (`Config/AppStore/Testi della pagina.md` in kubos5/BCW), adattati ad Android.

## Scheda dello Store

Nella Console: la scheda dello Store principale (Main store listing).

Nome dell'app (30 caratteri, 25)

```text
BCW: registro elettronico
```

Descrizione breve (80 caratteri, 67)

```text
Voti, compiti, verifiche e orario di Classeviva. App non ufficiale.
```

Descrizione completa (4000 caratteri, 3039)

```text
BCW è il registro elettronico ridisegnato: voti, compiti, verifiche, orario e comunicazioni in un'app veloce, chiara e bella da usare, in stile Material 3 Expressive.

BCW è un'app non ufficiale per il registro elettronico Classeviva: non è affiliata a Gruppo Spaggiari Parma S.p.A. né approvata da essa. Per entrare serve l'account Classeviva della tua scuola; senza account puoi provarla con la demo.

DASHBOARD
• Si apre sul giorno dopo, con compiti, verifiche ed eventi
• Nei prossimi giorni, come un'agenda
• Compiti da segnare come fatti
• Assenze, ritardi e uscite del giorno; per i giorni passati anche le lezioni
• Vista lista o calendario

VOTI
• Media generale e medie dei periodi: trimestre, pentamestre, quadrimestri
• Andamento della media nel tempo
• Ultimi voti, filtrabili per materia e periodo
• Obiettivo: il voto che ti serve per arrivare alla media che vuoi
• E se prendessi…: come cambierebbero le medie con uno o più voti ipotetici

ORARIO (BCW+)
• Il tuo orario settimanale, in lista o giorno per giorno
• La lezione in corso e la prossima, con il tempo che manca
• Note, file e verifiche per ogni ora o giorno
• Colori, palette e intervalli in evidenza
• Una bozza creata in automatico dalle lezioni registrate
• Eventi da spostare e ridimensionare trascinandoli

WIDGET E LEZIONE IN CORSO (BCW+)
• Widget per la schermata Home: orario, lezione in corso, compiti e verifiche, prossima verifica, media
• La lezione in corso nelle notifiche e nella schermata di blocco, con quanto manca e cosa c'è dopo; da Android 16 anche nella barra di stato

BCW COMPANION PER WEAR OS (BCW+)
• La lezione in corso e l'orario sull'orologio, con il tempo che manca
• Compiti da spuntare, voti, note e assenze al polso
• Riquadri per orario, compiti e media, complicazioni per il quadrante
• Accedi con un tocco dal telefono, poi funziona da sola

TUTTO IL REGISTRO
• Bacheca con allegati, adesioni e firme
• Note disciplinari e annotazioni
• Assenze e ritardi, scrutini e pagelle
• Materiale didattico dei docenti, con cartelle e filtri
• Agenda, materie, libri di testo e pagelle degli anni precedenti
• Ricerca in tutto il registro
• Gli ultimi dati scaricati si vedono anche offline

SU MISURA
• Dieci temi, un colore a tua scelta o i colori del telefono, in chiaro o scuro
• Notifiche per voti, comunicazioni, note, assenze e compiti, anche senza mostrare i dettagli
• Promemoria di compiti e verifiche all'ora che preferisci
• Blocco dell'app con lo sblocco del telefono

PIÙ ACCOUNT, UN SOLO ACCESSO
• Più account, anche da genitore con più figli
• Con l'account BCW, facoltativo, impostazioni, aspetto, orario e file si sincronizzano su tutti i tuoi dispositivi, anche su iPhone, iPad e web

PRIVACY
Niente pubblicità né strumenti di analisi. Senza account BCW le credenziali restano sul telefono e vanno solo a Classeviva. Il codice è pubblico su GitHub.

BCW+
Orario, widget, lezione in corso nelle notifiche e BCW Companion per Wear OS si sbloccano con BCW+, un acquisto unico, senza abbonamento. Tutto il resto è gratis.
```

Altri campi

- Categoria: Istruzione.
- Sito web: `https://bcw.kubos5.com`. Assistenza: `https://bcw.kubos5.com/support`.
- Email di contatto: obbligatoria e visibile a tutti nella pagina, da scegliere.
- Norme sulla privacy: `https://bcw.kubos5.com/privacy`.

## Novità della versione con BCW Companion

Novità (500 caratteri, 386)

```text
BCW arriva sull'orologio con BCW Companion per Wear OS.

• La lezione in corso, l'orario, i compiti da spuntare, i voti, le note e le assenze
• Riquadri e complicazioni
• Accedi con un tocco dal telefono, poi l'orologio funziona da solo
• Impostazioni e orario si sincronizzano; dal telefono li trovi in Impostazioni › Companion

BCW Companion fa parte di BCW+: se l'hai già, è inclusa.
```

## Novità della 4.1.1

Nella Console si scrivono tra `<it-IT>` e `</it-IT>`, quando si crea la release. Novità (500 caratteri, 472)

```text
BCW ora è anche sul Play Store.

• Orario, widget e lezione in corso si sbloccano con BCW+, un acquisto unico; il resto è gratis
• Widget rifatti e ridimensionabili, con lo sfondo a scelta
• La lezione in corso nelle notifiche, con il tempo che manca e gli intervalli
• Notifiche anche senza mostrare i dettagli
• Importazione dell'orario da Class Timetable
• Introduzione rinnovata

Se usavi la versione di GitHub, esporta un backup dell'orario prima di passare a questa.
```

L'ultima frase serve perché le due build hanno firme diverse: chi ha quella di GitHub deve disinstallarla per mettere questa.

## BCW+

Nella Console: Monetizza con Play › Prodotti › Prodotti una tantum, ID `bcw_plus`. La guida di Google indica al massimo 55 caratteri per il nome (25 consigliati) e 200 per la descrizione.

Nome (55 caratteri, 4)

```text
BCW+
```

Descrizione (200 caratteri, 60)

```text
Orario, widget, lezione in corso e BCW Companion, per sempre
```

## Per chi revisiona l'app

Nella Console: Contenuti dell'app › Accesso all'app (App access), indicando che una parte dell'app richiede l'accesso. Nome utente e password non servono: il testo qui sotto va nelle altre istruzioni. La guida di Google non indica una lingua; c'è anche la versione inglese, che conviene usare.

Nome delle istruzioni

```text
Demo senza account / Demo, no account needed
```

Istruzioni in inglese (864 caratteri)

```text
BCW is an unofficial client for the Italian school register Classeviva, so a real login needs an account issued by a school. No credentials are required to review the app:

1. Open BCW and tap "Salta introduzione", then "Salta".
2. On the sign-in screen tap "Prova la demo".

Every section then works with sample data and nothing is sent to Classeviva.

BCW+ (one-time purchase, product ID bcw_plus) unlocks the "Orario" tab, the home screen widgets and the "Lezione in corso" notification. To reach it, open the "Orario" tab and tap "Scopri BCW+", or use the banner at the top of Impostazioni (gear icon in the "Tu" tab). The Wear OS app (BCW Companion) is part of BCW+ too: once unlocked, tap "Prova la demo" on the watch.

The BCW account is optional and only syncs settings and timetable. It can be deleted in Impostazioni > Account > "Elimina l'account BCW…".
```

Istruzioni in italiano (859 caratteri)

```text
BCW è un client non ufficiale del registro elettronico Classeviva: per entrare davvero serve l'account di una scuola. Per la revisione non servono credenziali:

1. Aprite BCW e toccate "Salta introduzione", poi "Salta".
2. Nella schermata di accesso toccate "Prova la demo".

Tutte le sezioni funzionano con dati di esempio e niente viene inviato a Classeviva.

BCW+ (acquisto unico, ID prodotto bcw_plus) sblocca la scheda Orario, i widget e la notifica "Lezione in corso". Ci si arriva dalla scheda Orario con "Scopri BCW+" o dal banner in cima alle Impostazioni (ingranaggio nella scheda Tu). Anche l'app per Wear OS (BCW Companion) fa parte di BCW+: una volta sbloccata, sull'orologio toccate "Prova la demo".

L'account BCW è facoltativo e serve solo a sincronizzare impostazioni e orario. Si elimina da Impostazioni > Account > "Elimina l'account BCW…".
```

Chi revisiona può non avere modo di acquistare BCW+: si può creare un codice promozionale per `bcw_plus` e aggiungerlo alle istruzioni.

## Immagini

Sono in [play-store/](play-store/). Requisiti controllati il 13/12/2026 sulla [guida della Play Console](https://support.google.com/googleplay/android-developer/answer/9866151) e sulle [specifiche dell'icona](https://developer.android.com/distribute/google-play/resources/icon-design-specifications).

| Immagine | Richiesto | File |
| --- | --- | --- |
| Icona | 512 x 512, PNG a 32 bit, al massimo 1024 KB, quadrata e senza ombre (gli angoli li arrotonda Google) | `icona-512x512.png` |
| Immagine in primo piano | 1024 x 500, JPEG o PNG a 24 bit senza trasparenza | `in-primo-piano-1024x500.png` |
| Screenshot del telefono | da 2 a 8, JPEG o PNG a 24 bit senza trasparenza, lati tra 320 e 3840 px, al massimo 8 MB | `telefono-01` … `telefono-08`, 1440 x 2560 |

Gli screenshot sono in 9:16 e sopra i 1080 x 1920: con almeno quattro così l'app può comparire nei consigli del Play Store. Seguono anche le altre indicazioni di Google: niente cornici di telefoni, niente prezzi, classifiche o inviti a scaricare, testo in meno di un quinto dell'immagine, barra di stato pulita.

Per Wear OS manca ancora almeno uno screenshot dell'orologio, da fare su un orologio o un emulatore con la demo (Android Studio ha gli screenshot "Play Store Compatible"): quadrato, solo la schermata dell'app, senza cornici né scritte aggiunte.

Testo alternativo (140 caratteri ciascuno), nell'ordine in cui caricarli:

| File | Testo alternativo | Caratteri |
| --- | --- | --- |
| `in-primo-piano-1024x500.png` | Il tuo registro, finalmente bello: i widget con la lezione in corso e la media generale | 87 |
| `telefono-01-dashboard.png` | Dashboard con la settimana in alto, la verifica e il compito di domani | 70 |
| `telefono-02-voti.png` | Voti con la media generale 7,43, le medie dei periodi e il grafico dell'andamento | 81 |
| `telefono-03-e-se-prendessi.png` | E se prendessi un 9: la media della materia passa da 7,55 a 7,67 | 64 |
| `telefono-04-orario.png` | Orario del lunedì con la lezione di Italiano in corso, gli intervalli e le aule | 79 |
| `telefono-05-widget.png` | Schermata Home con i widget di orario, lezione in corso, media, compiti e verifiche | 83 |
| `telefono-06-lezione-in-corso.png` | Schermata di blocco con la notifica della lezione in corso e il tempo che manca | 79 |
| `telefono-07-tu.png` | Scheda Tu con media, assenze, ritardi, uscite e le cose ancora da vedere | 72 |
| `telefono-08-aspetto.png` | La stessa app in verde, in blu scuro e in viola, con i dieci temi disponibili | 77 |

Come sono fatte: schermate vere della build del Play Store 4.1.1 in modalità demo, su un emulatore con Android 17 fermo a lunedì 16 novembre 2026, 10:15 (studentessa, docenti e voti sono inventati). L'orario è quello generato dalla demo, con nomi brevi, aule e intervalli aggiunti. Le parti in evidenza sono pezzi veri delle schermate, ingranditi (la pillola con i minuti, nella sesta, è la barra di stato della Home). Due ritocchi: il widget "Compiti e verifiche" era nella seconda pagina della Home ed è stato messo sotto agli altri, al posto delle icone di altre app; dalla barra di stato della schermata di blocco sono stati tolti la scritta della modalità aereo e il simbolo dell'utente.

## Privacy: testo da sostituire

Proposta per la sezione "BCW+ e aggiornamenti" di `https://bcw.kubos5.com/privacy` (`privacy/index.html` in kubos5/BCW-lp, `<section id="acquisti">`). Da pubblicare prima dell'app.

Oggi il primo paragrafo dice:

```html
<p>BCW+ si acquista con l'App Store. Il pagamento lo gestisce Apple: BCW riceve solo la conferma che l'acquisto c'è, per sbloccare le funzioni, mai i dati di pagamento o del tuo account Apple.</p>
<p>Le versioni scaricate da GitHub controllano ogni tanto se ne è uscita una nuova, chiedendo a <code>api.github.com</code> l'elenco delle versioni pubblicate. La richiesta non contiene dati tuoi.</p>
```

Nuovo testo della sezione:

```html
<p>BCW+ si acquista con l'App Store su iPhone e iPad e con Google Play su Android. Il pagamento lo gestisce il negozio, cioè Apple o Google: BCW riceve solo la conferma che l'acquisto c'è, per sbloccare le funzioni, mai i dati di pagamento o del tuo account Apple o Google. La conferma resta sul dispositivo e non arriva al server di BCW.</p>
<p>Nella versione di Google Play, il componente di Google che gestisce l'acquisto può mandare a Google dati tecnici sul proprio funzionamento.</p>
<p>Le versioni scaricate da GitHub controllano ogni tanto se ne è uscita una nuova, chiedendo a <code>api.github.com</code> l'elenco delle versioni pubblicate. Quelle dell'App Store e di Google Play le aggiorna il negozio: chiedono lo stesso elenco solo per mostrare le note di rilascio, dopo un aggiornamento o quando le apri dalle Impostazioni. La richiesta non contiene dati tuoi.</p>
```

Nella sezione "Servizi esterni" (`id="servizi"`), dopo la voce Apple:

```html
<div>
  <dt><a href="https://policies.google.com/privacy">Google</a></dt>
  <dd>Google Play e acquisto di BCW+ su Android.</dd>
</div>
```

In cima alla pagina va cambiata anche la data ("Aggiornata l'11 dicembre 2026").
