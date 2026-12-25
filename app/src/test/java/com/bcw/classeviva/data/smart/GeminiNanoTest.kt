package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.smart.engine.GeminiNano
import com.bcw.classeviva.data.smart.engine.GeminiNano.State
import com.bcw.classeviva.data.smart.engine.GeminiNano.Step
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Il download di Gemini Nano, che fa Android: BCW lo segue e dice solo ciò che sa. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GeminiNanoTest {
    private class FakeSystem(var state: State) : GeminiNano.System {
        var steps: Flow<Step> = flow { awaitCancellation() }
        var asked = 0
        override suspend fun status() = state
        override fun download(): Flow<Step> { asked++; return steps }
    }

    private var ready = 0
    private fun TestScope.nano(system: FakeSystem) = GeminiNano(RuntimeEnvironment.getApplication(), backgroundScope, system) { ready++ }

    @Test
    fun progress() = runTest {
        val system = FakeSystem(State.downloadable)
        val halfway = CompletableDeferred<Unit>()
        val end = CompletableDeferred<Unit>()
        system.steps = flow {
            emit(Step.Started(2_000)); emit(Step.Downloaded(500)); halfway.await()
            emit(Step.Downloaded(1_500)); end.await(); system.state = State.ready; emit(Step.Done)
        }
        val nano = nano(system)
        nano.check()
        assertEquals(State.downloadable, nano.state)
        nano.download(); runCurrent()
        system.state = State.downloading
        assertEquals(State.downloading, nano.state)
        assertEquals(0.25f, nano.progress.fraction)
        // Riaprire le Impostazioni o toccare di nuovo non fa ripartire niente.
        nano.check(); nano.download(); runCurrent()
        assertEquals(1, system.asked)
        halfway.complete(Unit); runCurrent()
        assertEquals(0.75f, nano.progress.fraction)
        end.complete(Unit); runCurrent()
        assertEquals(State.ready, nano.state)
        assertEquals("Il motore si mette al lavoro da solo", 1, ready)
    }

    @Test
    fun unknownTotal() = runTest {
        val system = FakeSystem(State.downloading)
        val total = CompletableDeferred<Unit>()
        system.steps = flow { emit(Step.Started(0)); emit(Step.Downloaded(700)); total.await(); emit(Step.Started(1_400)); emit(Step.Downloaded(700)); awaitCancellation() }
        val nano = nano(system)
        // L'ha chiesto Android o un'altra app: si segue lo stesso.
        nano.check(); runCurrent()
        assertEquals(State.downloading, nano.state)
        assertNull("Senza un totale non c'è una percentuale, nemmeno 0", nano.progress.fraction)
        assertEquals(700L, nano.progress.done)
        total.complete(Unit); runCurrent()
        assertEquals(0.5f, nano.progress.fraction)
        assertNull("Un totale sbagliato non vale", GeminiNano.Progress(1_500, 1_400).fraction)
        // Android ha finito ma non l'ha detto: BCW se ne accorge da solo.
        system.state = State.ready
        advanceTimeBy(5_000); runCurrent()
        assertEquals(State.ready, nano.state)
        assertEquals(1, ready)
    }

    /** La pagina, aprendosi, chiede ad Android come sta: se intanto si tocca "Scarica" la sua risposta è vecchia e non deve togliere la barra. */
    @Test
    fun lateAnswer() = runTest {
        val answer = CompletableDeferred<Unit>()
        val nano = GeminiNano(RuntimeEnvironment.getApplication(), backgroundScope, object : GeminiNano.System {
            override suspend fun status(): State { answer.await(); return State.downloadable }
            override fun download(): Flow<Step> = flow { emit(Step.Started(1_000)); emit(Step.Downloaded(100)); awaitCancellation() }
        }) { ready++ }
        launch { nano.check() }; runCurrent()
        nano.download(); runCurrent()
        answer.complete(Unit); runCurrent()
        assertEquals(State.downloading, nano.state)
        assertEquals(0.1f, nano.progress.fraction)
    }

    @Test
    fun interruptions() = runTest {
        val system = FakeSystem(State.downloading)
        system.steps = flow { throw IllegalStateException("occupato") }
        val nano = nano(system)
        nano.check(); runCurrent()
        assertEquals("Android scarica ancora: si aspetta", State.downloading, nano.state)
        assertNull(nano.failure)
        system.steps = flow { emit(Step.Started(1_000)); emit(Step.Downloaded(100)); awaitCancellation() }
        advanceTimeBy(5_000); runCurrent()
        assertEquals(0.1f, nano.progress.fraction)

        val broken = FakeSystem(State.downloadable)
        broken.steps = flow { emit(Step.Started(1_000)); emit(Step.Failed(IllegalStateException("rete"))) }
        val other = nano(broken)
        launch { other.check() }; runCurrent()
        other.download(); runCurrent()
        assertEquals(State.downloadable, other.state)
        assertEquals("Gemini Nano non si è scaricato.", other.failure)
        other.download()
        assertNull("Riprovando l'errore sparisce", other.failure)
    }
}
