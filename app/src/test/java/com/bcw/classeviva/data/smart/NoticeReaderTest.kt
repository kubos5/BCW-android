package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.Reminders
import com.bcw.classeviva.data.smart.engine.SmartPrompts
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le scadenze dalle circolari: frasi come le scrivono le segreterie, con date che contano e date che no. */
class NoticeReaderTest {
    private val published = LocalDate.of(2027, 1, 12)

    private fun read(text: String, title: String = "Circolare", day: LocalDate = published) =
        NoticeReader.read(title, listOf(text), day)

    /** "20/1 Da pagare € 25", una riga per data. */
    private fun lines(text: String, title: String = "Circolare", day: LocalDate = published) = read(text, title, day).dates.map { d ->
        "${d.day.dayOfMonth}/${d.day.monthValue}" + (d.to?.let { "-${it.dayOfMonth}/${it.monthValue}" } ?: "") + (d.time?.let { " $it" } ?: "") + " ${d.title}" + (d.amount?.let { " $it" } ?: "")
    }

    private val trip = """
        Milano, 12 gennaio 2027
        Prot. n. 1234/C27 del 11/01/2027
        Agli studenti e alle famiglie delle classi terze
        Oggetto: uscita didattica al Museo della Scienza
        Si comunica che venerdì 29 gennaio 2027 le classi terze parteciperanno all'uscita didattica al Museo della Scienza e della Tecnologia. La quota di partecipazione è di € 25,00 e va versata tramite PagoPA entro il 20 gennaio 2027.
        L'autorizzazione firmata va consegnata al coordinatore entro e non oltre lunedì 18 gennaio.
        Il Dirigente scolastico
    """.trimIndent()

    @Test fun uscita() {
        assertEquals(listOf("18/1 Da consegnare", "20/1 Da pagare € 25", "29/1 Uscita didattica"), lines(trip, "Circ. 45 – Uscita didattica al Museo della Scienza"))
        val first = read(trip).dates.first()
        assertEquals("L'autorizzazione firmata va consegnata al coordinatore entro e non oltre lunedì 18 gennaio", first.quote)
        assertEquals("Entro lunedì 18 gennaio", first.whenText())
        assertEquals("Entro 18 gen", first.shortWhen())
    }

    @Test fun scadenze() {
        assertEquals(listOf("22/1 12:00 Adesione"), lines("Le adesioni devono pervenire in segreteria... Chi è interessato può iscriversi compilando il modulo Google entro le ore 12:00 di venerdì 22 gennaio."))
        assertEquals(listOf("30/1 Adesione"), lines("Le iscrizioni ai corsi pomeridiani sono aperte dal 18 al 30 gennaio."))
        assertEquals(listOf("10/2 Da pagare € 100", "10/3 Da pagare € 250,50"), lines("L'acconto di € 100 va versato entro il 10 febbraio, il saldo di 250,50 euro entro il 10 marzo."))
        assertEquals(listOf("5/2 Da consegnare"), lines("Si prega di riconsegnare il tagliando firmato. Scadenza per la consegna del tagliando: 05/02/2027."))
        assertEquals(listOf("31/1 Scadenza"), lines("Il termine ultimo è fissato al 31 gennaio."))
        assertEquals(listOf("15/5 Da pagare"), lines("Il contributo volontario va versato entro il 15 maggio.", day = LocalDate.of(2026, 10, 10)))
        assertEquals(listOf("20/1 Da consegnare", "22/1 Da pagare € 25", "29/1 Uscita didattica"),
            lines("Chi partecipa all'uscita del 29 gennaio deve consegnare l'autorizzazione entro il 20 gennaio e versare 25 euro entro il 22."))
    }

    @Test fun appuntamenti() {
        assertEquals(listOf("22/1 Sciopero"), lines("Si informa che per l'intera giornata del 22 gennaio 2027 è stato proclamato uno sciopero del personale docente e ATA.", "Sciopero del comparto scuola"))
        assertEquals(listOf("21/1 15:00 Colloqui"), lines("I colloqui generali con le famiglie si terranno giovedì 21 gennaio dalle ore 15:00 alle ore 18:00."))
        assertEquals(listOf("8/2-12/2 Viaggio d'istruzione"), lines("Il viaggio d'istruzione a Praga si svolgerà dall'8 al 12 febbraio 2027."))
        assertEquals(listOf("8/2-12/2 Viaggio d'istruzione"), lines("Gita sulla neve da lunedì 8 a venerdì 12 febbraio: seguirà il programma."))
        assertEquals(listOf("26/1 10:00 Gara"), lines("La prima fase si svolgerà il 26 gennaio alle ore 10 in aula magna.", "Olimpiadi di matematica"))
        assertEquals(listOf("5/2 Uscita anticipata"), lines("Venerdì 5 febbraio le lezioni termineranno alle ore 11:00.").map { it.replace(" 11:00", "") })
        assertEquals(listOf("8/2-9/2 Niente lezioni"), lines("Si ricorda la sospensione delle lezioni dal 8 al 9 febbraio per il carnevale."))
    }

    @Test fun dateCheNonContano() {
        assertTrue(lines("Vista la circolare n. 12 del 10 novembre e il D.M. 5 febbraio 1998, si ricorda il divieto di fumo.").isEmpty())
        assertTrue(lines("Roma, lì 13/01/2027\nIl decreto del 3 marzo 2026 resta valido per l'a.s. 2026/27.").isEmpty())
        assertTrue(lines("Le verifiche si svolgono di norma il sabato. Gli alunni escono alle 13.15, esercizi 12/13.").isEmpty())
        assertTrue(lines("Il ritiro va fatto entro 5 giorni dalla comunicazione.").isEmpty())
        // Una data che le regole non sanno spiegare resta un dubbio, non una scadenza.
        val reading = read("Le famiglie riceveranno maggiori informazioni sul progetto lettura il 28 gennaio attraverso il sito della scuola.")
        assertTrue(reading.dates.isEmpty())
        assertEquals(listOf(LocalDate.of(2027, 1, 28)), reading.doubts.map { it.day })
    }

    /** Frasi scritte sul modello delle circolari di tutti i giorni: titoli, elenchi, periodi, orari, più importi. */
    @Test fun altreCircolari() {
        assertEquals(listOf("23/1 Adesione", "1/2 Corso"), lines("Si informano gli studenti che sono aperte le iscrizioni ai corsi Cambridge. I corsi avranno inizio lunedì 1 febbraio 2027 e termineranno il 30 aprile. Le domande dovranno essere inviate entro sabato 23 gennaio a segreteria@example.it."))
        assertEquals(listOf("26/1 Assemblea"), lines("Martedì 26 gennaio p.v. è indetta l'assemblea d'istituto. Al termine dell'assemblea gli studenti potranno lasciare la scuola."))
        assertEquals(listOf("8/2 Niente lezioni", "9/2 Niente lezioni", "10/2 Rientro a scuola"), lines("Come da delibera del Consiglio di Istituto del 28 giugno 2026, le lezioni saranno sospese lunedì 8 e martedì 9 febbraio 2027. Le lezioni riprenderanno mercoledì 10 febbraio."))
        assertEquals(listOf("15/2 Da pagare € 230", "10/3 18:00 Riunione", "15/3-19/3 Viaggio d'istruzione"), lines("I partecipanti al viaggio d'istruzione a Vienna (15-19 marzo 2027) sono invitati a versare il saldo di € 230,00 entro e non oltre il 15/02/2027. Riunione informativa il 10 marzo alle ore 18:00 in aula magna."))
        assertEquals(listOf("10/2 20:00 Adesione"), lines("Le iscrizioni alle classi prime si effettuano dalle ore 8:00 del 13 gennaio alle ore 20:00 del 10 febbraio 2027 sul portale Unica."))
        assertEquals(listOf("18/1 Da pagare € 14", "21/1 Spettacolo"), lines("Le classi 3A e 3B si recheranno al Teatro Carcano il 21/01. Costo del biglietto 14 €. La quota va consegnata al rappresentante di classe entro lunedì."))
        assertEquals(listOf("1/3-31/3 Prove Invalsi"), lines("Le prove si svolgeranno dal 1° al 31 marzo 2027.", "Prove INVALSI"))
        assertEquals(listOf("28/2 Da pagare"), lines("Il termine per il versamento della quota assicurativa di € 7,50 e del contributo di € 80,00 è fissato al 28/02/2027."))
    }

    @Test fun promemoria() {
        val dates = read(trip).dates
        val now = LocalDate.of(2027, 1, 17).atTime(9, 0)
        val event = NoticeReminder(5000, "Circ. 45 – Uscita didattica", dates[0]).event()
        val plan = Reminders.plan(listOf(event), 18, emptySet(), now)
        assertEquals(listOf("Entro domani: da consegnare" to "Circ. 45 – Uscita didattica"), plan.map { it.title to it.body })
        assertEquals(LocalDate.of(2027, 1, 17).atTime(18, 0), plan.single().fireAt)
        assertEquals("Domani: 1 promemoria della Bacheca", Reminders.plan(listOf(event), 18, emptySet(), now, hidingDetails = true).single().title)
        val trip = NoticeReminder(5000, "Circ. 45", dates[2])
        assertEquals("Domani: uscita didattica", Reminders.content(listOf(trip.event()), false).first)
        // Ogni data ha il suo promemoria, anche nella stessa circolare.
        assertEquals(3, dates.map { NoticeReminder(5000, "", it).id }.toSet().size)
    }

    @Test fun rispostaDelModello() {
        assertEquals(mapOf(0 to NoticeAction.event, 2 to NoticeAction.pay), SmartPrompts.readNoticeDates("1 E\n2 N\n3. P\n9 C", 3))
        assertTrue(SmartPrompts.readNoticeDates("Non ci sono scadenze.\n1 E\n1 P", 1).isEmpty())
    }

    @Test fun oraEFraseLunga() {
        val long = "Si comunica a tutti gli studenti delle classi quarte e quinte interessati ai percorsi per le competenze trasversali e per l'orientamento, compresi quelli che hanno già partecipato lo scorso anno alle attività proposte dai partner, che le domande vanno presentate entro le ore 13.30 del 3 febbraio 2027 all'indirizzo di posta della segreteria didattica"
        val d = read(long).dates.single()
        assertEquals(LocalTime.of(13, 30), d.time)
        assertTrue(d.quote.length <= 224 && d.quote.startsWith("…") && "3 febbraio 2027" in d.quote)
    }
}
