package com.bcw.classeviva.wear

import com.bcw.classeviva.data.Phase
import kotlinx.coroutines.launch
import kotlin.test.assertFalse

/** BCW Companion con la demo e il suo orario, che si creano solo nella build GitHub. */
abstract class DemoUiHarness : WearUiHarness() {
    protected fun openDemo() {
        rule.runOnUiThread { model.startDemo() }
        waitFor("i dati della demo") { model.phase == Phase.signedIn && model.grades.isNotEmpty() && model.agenda.isNotEmpty() && !model.isChangingSession }
        var created = false
        rule.runOnUiThread { model.scope.launch { createDemoTimetable(model); created = true } }
        waitFor("l'orario della demo") { created }
        assertFalse(model.timetable.isEmpty)
        settle()
    }
}
