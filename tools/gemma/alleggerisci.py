"""Gemma 4 E2B alleggerito per BCW: stessi pesi, meno parole.

Più di metà del file di Google sono due tabelle con una riga per ognuno dei 262.144 token del vocabolario (tutte le
lingue, il codice, gli emoji). Qui restano solo i token che servono in italiano, in ordine e con lo stesso punteggio:
il tokenizer divide le parole come prima e, dove i token sono gli stessi, il modello risponde le stesse cose. Si tolgono
anche immagini, audio e il modello che indovina le parole in anticipo, che BCW non usa.

    pip install litert-lm-builder==0.21.0 sentencepiece numpy
    curl -LO https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm
    litert-lm-peek --litertlm_file gemma-4-E2B-it.litertlm --dump_files_dir intero
    python alleggerisci.py taglia intero token.bits leggero
    litert-lm-builder toml --path leggero/model.toml output --path gemma-4-bcw-1.litertlm

`token.bits` ha un bit per ogni token di Google. Per sceglierli di nuovo: `python alleggerisci.py scegli intero testi
token.bits`, dove `testi` ha un file di testo per lingua (it.txt, en.txt, fr.txt, es.txt, de.txt, la.txt: si sono usate
le voci di Wikipedia, 70 MB in italiano) e, se c'è, domande.txt con le domande di `SmartPrompts`.

Con un file nuovo cambiano `ID`, `BYTES`, `SHA256` e `URL` in `GemmaModel.kt`.
"""
import os
import re
import sys

import numpy as np

INTERO = 262144  # token di Google
TENUTI = 49152  # multiplo di 512: ogni tabella resta allineata a 64 KB
RIGA, RIGA_STRATO = 384, 128  # byte per token: 1536 valori da 2 bit e 256 da 4 bit
NORMALE = 1  # tipo dei token che sono pezzi di parole, in SentencePiece
PESI_LINGUE = {"it": 1, "en": 0.15, "fr": 0.08, "es": 0.08, "de": 0.08, "la": 0.12}


def sezione(cartella, tipo, nome):
    trovate = [f for f in os.listdir(cartella) if re.fullmatch(rf"Section\d+_{tipo}(_tf_lite_{nome})?\.\w+", f)]
    assert len(trovate) == 1, (tipo, nome, trovate)
    return os.path.join(cartella, trovate[0])


def tokenizer(cartella):
    from sentencepiece import SentencePieceProcessor, sentencepiece_model_pb2
    percorso = sezione(cartella, "SP_Tokenizer", "")
    modello = sentencepiece_model_pb2.ModelProto()
    with open(percorso, "rb") as f:
        modello.ParseFromString(f.read())
    return modello, SentencePieceProcessor(model_file=percorso)


# --- Scegliere i token


def scegli(intero, testi, uscita):
    modello, divide = tokenizer(intero)
    pezzi = [p.piece for p in modello.pieces]
    tipi = np.array([p.type for p in modello.pieces])
    posto = {p: i for i, p in enumerate(pezzi) if tipi[i] == NORMALE}
    uso = np.zeros(INTERO)

    def conta(righe, peso):
        n = np.zeros(INTERO)
        for r in righe:
            np.add.at(n, divide.encode(r), 1)
        uso[:] += peso * n / max(n.sum(), 1)

    for lingua, peso in PESI_LINGUE.items():
        with open(os.path.join(testi, lingua + ".txt")) as f:
            righe = f.read().split("\n")
        conta(righe, peso)
        if lingua == "it":
            # I docenti scrivono spesso in maiuscolo: MATEMATICA, Verifica Di Storia.
            conta([r.upper() for r in righe[: len(righe) // 20]], 0.35)
            conta([r.title() for r in righe[: len(righe) // 20]], 0.2)
    # Le parole che la libreria mette attorno alle domande: senza "model" intero le risposte cambiano.
    with open(os.path.join(intero, "LlmMetadataProto.pbtext")) as f:
        obbligati = [f"<|turn>{r}\n" for r in ("user", "model", "system")] + ["<|channel>thought\n<channel|>"] + f.read().split("\n")
    domande = os.path.join(testi, "domande.txt")
    if os.path.exists(domande):
        with open(domande) as f:
            obbligati += f.read().split("\n")
    for r in obbligati:
        uso[divide.encode(r)] += 1

    def passaggi(token):
        """I pezzi da cui si arriva a questo unendo le lettere due a due: senza, il token non si userebbe mai."""
        lettere, passati = list(pezzi[token]), set()
        while len(lettere) > 1:
            coppie = [(posto[a + b], i) for i, (a, b) in enumerate(zip(lettere, lettere[1:])) if a + b in posto]
            if not coppie:
                break
            unito, i = min(coppie)
            lettere[i : i + 2] = [pezzi[unito]]
            passati.add(unito)
        return passati | {posto[c] for c in pezzi[token] if c in posto}

    # I primi token (comandi, a capo, byte) devono tenere il loro numero: la libreria li cerca così.
    primo = int(np.argmax(tipi == NORMALE))
    tieni = set(range(primo)) | {i for i in range(INTERO) if tipi[i] != NORMALE and not re.fullmatch(r"<unused\d+>", pezzi[i])}
    tieni |= {i for p, i in posto.items() if len(p) == 1 and (ord(p) < 0x250 or 0x370 <= ord(p) < 0x400 or 0x2010 <= ord(p) < 0x2300 or p == "▁")}
    for token in np.argsort(-uso):
        nuovi = (passaggi(int(token)) | {int(token)}) - tieni if tipi[token] == NORMALE else set()
        if len(tieni) + len(nuovi) <= TENUTI:
            tieni |= nuovi
        if len(tieni) == TENUTI:
            break
    bit = np.zeros(INTERO, np.uint8)
    bit[sorted(tieni)] = 1
    np.packbits(bit).tofile(uscita)


# --- Tagliare il modello


def taglia(intero, scelti, uscita):
    import flatbuffers
    from litert_lm_builder import tflite_schema_py_generated as tfl

    token = np.flatnonzero(np.unpackbits(np.fromfile(scelti, np.uint8)))
    assert len(token) == TENUTI
    os.makedirs(uscita, exist_ok=True)

    def scrivi(nome):
        return open(os.path.join(uscita, nome), "wb")

    def leggi(nome):
        with open(sezione(intero, "TFLiteModel", nome), "rb") as f:
            return tfl.ModelT.InitFromPackedBuf(bytearray(f.read()), 0)

    def salva(modello, nome):
        b = flatbuffers.Builder(1 << 20)
        b.Finish(modello.Pack(b), b"TFL3")
        with scrivi(nome) as f:
            f.write(b.Output())

    def pesi(nome):
        return np.memmap(sezione(intero, "TFLiteWeights", nome), np.uint8, "r")

    def riduci(modello):
        """Dove una misura o un limite era il numero di token di Google, mette quello nuovo."""
        for grafo in modello.subgraphs:
            for t in grafo.tensors:
                dati = modello.buffers[t.buffer].data
                if t.type == tfl.TensorType.INT32 and dati is not None and bytes(dati) == np.int32(INTERO).tobytes():
                    modello.buffers[t.buffer].data = np.frombuffer(np.int32(TENUTI).tobytes(), np.uint8)
                if t.shape is None or INTERO not in t.shape:
                    continue
                for campo in ("shape", "shapeSignature"):
                    if getattr(t, campo) is not None:
                        setattr(t, campo, np.array([TENUTI if d == INTERO else d for d in getattr(t, campo)], np.int32))
                for campo in ("scale", "zeroPoint", "min", "max"):
                    valori = getattr(t.quantization, campo, None)
                    if valori is not None and len(valori) == INTERO:
                        setattr(t.quantization, campo, np.asarray(valori)[token])
        return modello

    vocabolario, _ = tokenizer(intero)
    pezzi = [vocabolario.pieces[i] for i in token]
    del vocabolario.pieces[:]
    vocabolario.pieces.extend(pezzi)
    vocabolario.trainer_spec.vocab_size = TENUTI
    with scrivi("tokenizer.spiece") as f:
        f.write(vocabolario.SerializeToString())

    parole = riduci(leggi("embedder"))
    parole.externalBuffers[0].length = TENUTI * RIGA
    salva(parole, "embedder.tflite")
    with scrivi("embedder.weight") as f:
        f.write(pesi("embedder").reshape(INTERO, RIGA)[token].tobytes())

    strati, originali = riduci(leggi("per_layer_embedder")), pesi("per_layer_embedder")
    with scrivi("per_layer.weight") as f:
        for i, b in enumerate(strati.externalBuffers):
            assert (b.offset, b.length) == (i * INTERO * RIGA_STRATO, INTERO * RIGA_STRATO)
            f.write(originali[b.offset : b.offset + b.length].reshape(INTERO, RIGA_STRATO)[token].tobytes())
            b.offset, b.length = i * TENUTI * RIGA_STRATO, TENUTI * RIGA_STRATO
    salva(strati, "per_layer.tflite")

    decoder = riduci(leggi("prefill_decode"))
    togli_firma(decoder, b"verify")
    for b in decoder.externalBuffers:
        if b.length == INTERO * RIGA:  # la tabella delle parole serve anche per scegliere la parola dopo
            b.length = TENUTI * RIGA
    salva(decoder, "decoder.tflite")

    with open(os.path.join(uscita, "model.toml"), "w") as f:
        f.write(descrizione(os.path.abspath(intero)))


def togli_firma(modello, nome):
    """Toglie una funzione del modello e i sottografi che servivano solo a lei."""
    modello.signatureDefs = [s for s in modello.signatureDefs if s.signatureKey != nome]

    def richiami(grafo):
        opzioni = [o.builtinOptions2 for o in modello.subgraphs[grafo].operators]
        return [o for o in opzioni if hasattr(o, "decompositionSubgraphIndex")]

    usati, da_vedere = set(), [s.subgraphIndex for s in modello.signatureDefs]
    while da_vedere:
        grafo = da_vedere.pop()
        if grafo not in usati:
            usati.add(grafo)
            da_vedere += [o.decompositionSubgraphIndex for o in richiami(grafo)]
    nuovo = {vecchio: i for i, vecchio in enumerate(sorted(usati))}
    for grafo in usati:
        for o in richiami(grafo):
            o.decompositionSubgraphIndex = nuovo[o.decompositionSubgraphIndex]
    for s in modello.signatureDefs:
        s.subgraphIndex = nuovo[s.subgraphIndex]
    modello.subgraphs = [modello.subgraphs[g] for g in sorted(usati)]

    tensori = [t for g in modello.subgraphs for t in g.tensors]
    con_dati = tensori + list(modello.metadata or [])
    usati = sorted({0} | {t.buffer for t in con_dati})
    nuovo = {vecchio: i for i, vecchio in enumerate(usati)}
    modello.buffers = [modello.buffers[b] for b in usati]
    for t in con_dati:
        t.buffer = nuovo[t.buffer]
    esterni = {t.externalBuffer for t in tensori}
    modello.externalBuffers = [b for b in modello.externalBuffers if b.id in esterni]


def descrizione(intero):
    def voce(tipo, nome, percorso, altro=""):
        return f'\n[[section]]\n{altro}model_type = "{nome}"\nsection_type = "{tipo}"\ndata_path = "{percorso}"\n'

    fp16 = 'additional_metadata = [\n  { key = "prefer_activation_type", value_type = "String", value = "fp16" },\n]\n'
    return (
        "[system_metadata]\nentries = [\n"
        '  { key = "author", value_type = "String", value = "BCW (Better ClasseViVa)" },\n'
        '  { key = "base_model", value_type = "String", value = "litert-community/gemma-4-E2B-it-litert-lm (Apache 2.0)" },\n'
        f'  {{ key = "changes", value_type = "String", value = "Vocabulary reduced to {TENUTI} tokens, text only" }},\n]\n'
        f'\n[[section]]\nsection_type = "LlmMetadata"\ndata_path = "{intero}/LlmMetadataProto.pbtext"\n'
        '\n[[section]]\nsection_type = "SP_Tokenizer"\ndata_path = "tokenizer.spiece"\n'
        + voce("TFLiteModel", "embedder", "embedder.tflite")
        + voce("TFLiteModel", "per_layer_embedder", "per_layer.tflite")
        + voce("TFLiteModel", "prefill_decode", "decoder.tflite", fp16)
        + voce("TFLiteWeights", "embedder", "embedder.weight")
        + voce("TFLiteWeights", "per_layer_embedder", "per_layer.weight")
        + voce("TFLiteWeights", "prefill_decode", sezione(intero, "TFLiteWeights", "prefill_decode"))
    )


if __name__ == "__main__":
    {"scegli": scegli, "taglia": taglia}[sys.argv[1]](*sys.argv[2:])
