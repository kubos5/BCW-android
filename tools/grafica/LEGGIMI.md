# Grafica di BCW per Android

Fa le immagini del Play Store, l'icona, il banner del README e `docs/screenshots.png` nello stile della landing page: colori, caratteri, titoli, cornice del telefono e luce sono i file veri di [kubos5/BCW-lp](https://github.com/kubos5/BCW-lp), non copie.

## 1. Le schermate

```bash
BCW_STORE_SHOTS=1 ./gradlew :app:testPlayStoreDebugUnitTest --tests '*Shots*'
```

`PhoneShots` e `TabletShots` (`app/src/testPlayStore/java/com/bcw/classeviva/shots`) avviano con Robolectric la build del Play Store nella demo, in scuro e con il viola `#6750A4`, ferma a lunedì 25 gennaio 2027 alle 10:40, e salvano i PNG `store-…` in `app/build/screenshots`. Senza `BCW_STORE_SHOTS=1` non girano, quindi le prove normali non cambiano.

Sono l'app, i widget (le stesse `RemoteViews` del launcher) e la notifica veri. La notifica la disegna Android 16 di Robolectric, che non ha l'aspetto dei Pixel: `pixelLook` le mette Google Sans Flex e toglie il tutto maiuscolo.

## 2. Le immagini

Servono Node, Playwright con Chromium e BCW-lp accanto a questa repo (o il suo percorso in `BCW_LP`).

```bash
node tools/grafica/componi.mjs                  # tutte, al loro posto nella repo
node tools/grafica/componi.mjs /tmp/bozze       # tutte, in un'altra cartella
node tools/grafica/componi.mjs "" telefono-4    # solo le scene che cominciano così
```

- `scena.js`: titoli e disposizione di ogni scena, e l'ora della barra di stato (la stessa di `StoreShots`).
- `scena.css`: solo ciò che non è già in `site.css` della landing page.
- `componi.mjs`: misure e file di ogni scena.

La luce è quella di `light.js` ferma al suo primo istante, quindi le immagini vengono uguali ogni volta. Nelle scene pari è allo specchio: accanto, nella pagina del Play Store, quella di un'immagine continua nella successiva.

## Icona

È quella della landing page (`assets/img/favicon.svg`), scritta bianca e barra viola, con la sua luce sullo sfondo. Da qui escono l'icona del Play Store (a 32 bit) e lo sfondo di quella dell'app (`drawable-nodpi/ic_launcher_background.webp`); scritta e barra dell'app sono i vettori `ic_launcher_foreground.xml` e `ic_launcher_monochrome.xml`, con i colori in `values/colors.xml`.
