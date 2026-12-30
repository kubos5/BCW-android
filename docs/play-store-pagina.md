# Pagina del Play Store di BCW

Testi e immagini da inserire nella Play Console (lingua: italiano), versione 4.1.1. Accanto a ogni testo c'è il limite di Google e la lunghezza attuale, spazi e a capo compresi. Per creare l'app, il prodotto e caricare il bundle: [play-store.md](play-store.md).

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

Descrizione completa (4000 caratteri, 3157)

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

FUNZIONI INTELLIGENTI (BCW+)
• Riconosce le verifiche e i compiti segnati come semplici eventi
• Riassunto della giornata in poche frasi
• Previsione della media a fine periodo
• Cosa studiare per una verifica e un piano di studio
• Ricerca con le frasi, come "voti sotto il 6"
• Scadenze trovate nelle comunicazioni che apri
• Se vuoi, un modello AI che lavora sul telefono o un servizio con la tua chiave

WIDGET E LEZIONE IN CORSO (BCW+)
• Widget per la schermata Home: orario, lezione in corso, compiti e verifiche, prossima verifica, media
• La lezione in corso nelle notifiche e nella schermata di blocco, con quanto manca e cosa c'è dopo; da Android 16 anche nella barra di stato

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
Orario, funzioni intelligenti, widget e lezione in corso nelle notifiche si sbloccano con BCW+, un acquisto unico, senza abbonamento. Tutto il resto è gratis.
```

La sezione "Funzioni intelligenti" e le funzioni intelligenti tra quelle di BCW+ valgono dalla 5.0: finché sul Play Store c'è la 4.1.x vanno tolte.

Altri campi

- Categoria: Istruzione.
- Sito web: `https://bcw.kubos5.com`. Assistenza: `https://bcw.kubos5.com/support`.
- Email di contatto: obbligatoria e visibile a tutti nella pagina, da scegliere.
- Norme sulla privacy: `https://bcw.kubos5.com/privacy`.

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

Descrizione (200 caratteri, 68)

```text
Orario, funzioni intelligenti, widget e lezione in corso, per sempre
```

## Per chi revisiona l'app

Nella Console: Contenuti dell'app › Accesso all'app (App access), indicando che una parte dell'app richiede l'accesso. Nome utente e password non servono: il testo qui sotto va nelle altre istruzioni. La guida di Google non indica una lingua; c'è anche la versione inglese, che conviene usare.

Nome delle istruzioni

```text
Demo senza account / Demo, no account needed
```

Istruzioni in inglese (821 caratteri)

```text
BCW is an unofficial client for the Italian school register Classeviva, so a real login needs an account issued by a school. No credentials are required to review the app:

1. Open BCW and tap "Salta introduzione", then "Salta".
2. On the sign-in screen tap "Prova la demo".

Every section then works with sample data and nothing is sent to Classeviva.

BCW+ (one-time purchase, product ID bcw_plus) unlocks the "Orario" tab, the smart features (Impostazioni > Funzioni intelligenti), the home screen widgets and the "Lezione in corso" notification. To reach it, open the "Orario" tab and tap "Scopri BCW+", or use the banner at the top of Impostazioni (gear icon in the "Tu" tab).

The BCW account is optional and only syncs settings and timetable. It can be deleted in Impostazioni > Account > "Elimina l'account BCW…".
```

Istruzioni in italiano (806 caratteri)

```text
BCW è un client non ufficiale del registro elettronico Classeviva: per entrare davvero serve l'account di una scuola. Per la revisione non servono credenziali:

1. Aprite BCW e toccate "Salta introduzione", poi "Salta".
2. Nella schermata di accesso toccate "Prova la demo".

Tutte le sezioni funzionano con dati di esempio e niente viene inviato a Classeviva.

BCW+ (acquisto unico, ID prodotto bcw_plus) sblocca la scheda Orario, le funzioni intelligenti (Impostazioni > Funzioni intelligenti), i widget e la notifica "Lezione in corso". Ci si arriva dalla scheda Orario con "Scopri BCW+" o dal banner in cima alle Impostazioni (ingranaggio nella scheda Tu).

L'account BCW è facoltativo e serve solo a sincronizzare impostazioni e orario. Si elimina da Impostazioni > Account > "Elimina l'account BCW…".
```

Chi revisiona può non avere modo di acquistare BCW+: si può creare un codice promozionale per `bcw_plus` e aggiungerlo alle istruzioni.

## Immagini

Sono in [play-store/](play-store/). Requisiti controllati il 27/12/2026 sulla [guida della Play Console](https://support.google.com/googleplay/android-developer/answer/9866151) e sulle [specifiche dell'icona](https://developer.android.com/distribute/google-play/resources/icon-design-specifications).

| Immagine | Richiesto | File |
| --- | --- | --- |
| Icona | 512 x 512, PNG a 32 bit, al massimo 1024 KB, quadrata e senza ombre (gli angoli li arrotonda Google) | `icona-512x512.png` |
| Immagine in primo piano | 1024 x 500, JPEG o PNG a 24 bit senza trasparenza | `in-primo-piano-1024x500.png` |
| Screenshot del telefono | da 2 a 8, JPEG o PNG a 24 bit senza trasparenza, lati tra 320 e 3840 px, al massimo 8 MB | `telefono-01` … `telefono-08`, 1440 x 2560 |
| Screenshot del tablet | almeno 4, in 16:9 o 9:16, lati tra 1080 e 7680 px, al massimo 8 MB | `tablet-01` … `tablet-04`, 2560 x 1440 |

Quelli del tablet valgono sia per i 7 sia per i 10 pollici. Gli screenshot del telefono sono in 9:16 e sopra i 1080 x 1920: con almeno quattro così l'app può comparire nei consigli del Play Store. Seguono anche le altre indicazioni di Google: niente prezzi, classifiche o inviti a scaricare, niente marchi di altri, testo in meno di un quinto dell'immagine, barra di stato pulita. Il telefono attorno alle schermate è la cornice della landing page, senza marca.

Testo alternativo (140 caratteri ciascuno), nell'ordine in cui caricarli:

| File | Testo alternativo | Caratteri |
| --- | --- | --- |
| `in-primo-piano-1024x500.png` | Il registro, migliorato: attorno al titolo i widget con la lezione in corso, l'orario di oggi e la media | 104 |
| `telefono-01-dashboard.png` | Dashboard sul giorno dopo, con il riassunto della giornata, una verifica e un compito | 85 |
| `telefono-02-voti.png` | Voti con la media generale 7,56 e le medie di trimestre e pentamestre | 69 |
| `telefono-03-e-se-prendessi.png` | E se prendessi un 9: la media di matematica passa da 7,17 a 7,43 | 64 |
| `telefono-04-orario.png` | Orario del lunedì ora per ora, con materie colorate, aule e la lezione di Italiano in corso | 91 |
| `telefono-05-lezione-in-corso.png` | Schermata di blocco con la notifica della lezione in corso e il tempo che manca | 79 |
| `telefono-06-widget.png` | I widget di orario, lezione in corso, media generale, compiti e verifiche | 73 |
| `telefono-07-piano-di-studio.png` | Piano di studio: cosa studiare oggi e domani per le prossime verifiche | 70 |
| `telefono-08-colori.png` | La stessa schermata in cinque colori: rosa, oro, viola, verde e blu | 67 |
| `tablet-01-orario.png` | Su tablet, l'orario di tutta la settimana con le verifiche segnate | 66 |
| `tablet-02-dashboard.png` | Su tablet, la Dashboard di domani con riassunto, verifiche ed eventi | 68 |
| `tablet-03-voti.png` | Su tablet, la media generale 7,56, le medie dei periodi e l'andamento | 69 |
| `tablet-04-bacheca.png` | Su tablet, la bacheca con le comunicazioni da leggere, da firmare e con adesione | 80 |

Come sono fatte: nello stile della landing page, con i suoi caratteri, la sua luce e la sua cornice, da `tools/grafica` (istruzioni in [LEGGIMI.md](../tools/grafica/LEGGIMI.md)). Le schermate sono quelle vere della build del Play Store 5.0 nella demo, in scuro e con il viola di serie, disegnate da Robolectric e ferme a lunedì 25 gennaio 2027, 10:40 (studentessa, docenti e voti sono inventati). L'orario è quello della demo, con aule e intervallo aggiunti e nomi brevi delle materie. Anche i widget e la notifica della lezione sono quelli veri; barra di stato, orologio e sfondo della schermata di blocco sono disegnati attorno.

Il piano di studio e il riassunto della giornata arrivano con la 5.0: queste immagini vanno caricate insieme a quella versione.

L'icona del Play Store è quella della landing page, scritta bianca su sfondo scuro. Sul telefono l'icona ha lo stesso marchio ma è viola chiaro e segue il colore del tema, come su iOS (AGENTS.md, sezione 3.6).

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
