package com.bcw.classeviva.wear.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AnimatedPage
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.DatePicker
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.timetable.EntryBlock
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.data.timetable.jumpTitle
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.plural
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.data.WatchTimetable
import com.bcw.classeviva.wear.data.rememberClock
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.Symbol
import com.bcw.classeviva.wear.ui.components.WearItem
import com.bcw.classeviva.wear.ui.components.WearScreen
import com.bcw.classeviva.wear.ui.theme.onColor
import com.bcw.classeviva.wear.ui.theme.tintColors
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Il giorno mostrato nell'Orario, condiviso con la pagina che lo sceglie dal calendario. */
class TimetableDay {
    var shown by mutableStateOf<LocalDate?>(null)

    /** Giorno scelto dal calendario, da mostrare tornando all'Orario. */
    var requested by mutableStateOf<LocalDate?>(null)
}

val LocalTimetableDay = staticCompositionLocalOf { TimetableDay() }

/**
 * L'orario, un giorno per pagina (si cambia scorrendo di lato). Sul bordo il pulsante che torna al giorno
 * predefinito; toccando il nome del giorno si apre il calendario di Wear OS.
 */
@Composable
fun TimetableScreen() {
    val model = LocalModel.current
    val shared = LocalTimetableDay.current
    val scope = rememberCoroutineScope()
    val year = remember { Dates.schoolYear() }
    val first = year.start
    val count = remember { Dates.daysBetween(year.start, year.end).toInt() + 1 }
    fun page(day: LocalDate) = Dates.daysBetween(first, day).toInt().coerceIn(0, count - 1)
    val now by rememberClock()
    val defaultDay = WatchTimetable.defaultDay(model, Dates.fromEpochMillis(now))
    val pager = rememberPagerState(initialPage = remember { page(shared.requested ?: defaultDay) }) { count }
    LaunchedEffect(shared.requested) {
        shared.requested?.let { pager.scrollToPage(page(it)) }
        shared.requested = null
    }
    LaunchedEffect(pager.currentPage) { shared.shown = first.plusDays(pager.currentPage.toLong()) }
    HorizontalPagerScaffold(pagerState = pager) {
        HorizontalPager(state = pager) { index ->
            AnimatedPage(pageIndex = index, pagerState = pager) {
                val day = first.plusDays(index.toLong())
                DayScreen(day, Dates.fromEpochMillis(now).let { if (it.toLocalDate() == day) Dates.minuteOfDay(it) else null }, defaultDay) {
                    scope.launch {
                        // Da lontano non si scorrono tutte le pagine in mezzo.
                        val target = page(defaultDay)
                        if (kotlin.math.abs(target - pager.currentPage) > 3) pager.scrollToPage(target) else pager.animateScrollToPage(target)
                    }
                }
            }
        }
    }
}

/** Un giorno dell'orario. `minute`: il minuto di adesso, se il giorno è oggi. */
@Composable
private fun DayScreen(day: LocalDate, minute: Int?, defaultDay: LocalDate, jump: () -> Unit) {
    val model = LocalModel.current
    val nav = LocalNav.current
    val store = model.timetable
    val content = store.dayContent(day, model.events(day))
    val groups = WatchTimetable.groups(content.layout)
    val lessons = content.entries.count { !it.isBreak }
    val showsTests = model.preferences.timetableShowsTests
    val holiday = model.calendarStatus(day)?.isHoliday == true
    val subtitle = when {
        holiday -> "Vacanza"
        lessons == 0 -> Fmt.dayMonth(day)
        else -> "${plural(lessons, "1 lezione", "# lezioni")} · ${TimeOfDay.string(content.layout.clusters.minOf { it.start })}–${TimeOfDay.string(content.layout.clusters.maxOf { it.end })}"
    }
    WearScreen(edgeButton = if (day == defaultDay) null else ({
        EdgeButton(onClick = jump, buttonSize = EdgeButtonSize.Small) { Text(jumpTitle(defaultDay)) }
    })) {
        item("day") {
            Button(
                onClick = { nav.go(Route.DATE) }, modifier = height(top = ButtonDefaults.minimumVerticalListContentPadding), transformation = transformation,
                colors = ButtonDefaults.childButtonColors(),
                secondaryLabel = { Text(subtitle) },
                icon = { Symbol("calendarMonth", tint = MaterialTheme.colorScheme.primary) },
            ) { Text(dayTitle(day)) }
        }
        if (store.isEmpty) {
            empty("timetable", "Nessun orario", "Crea l'orario in BCW sul telefono o sul web: qui compare da solo.")
        } else if (groups.isEmpty()) {
            empty(if (holiday) "beach" else "timetable", "Nessuna lezione")
        }
        groups.forEachIndexed { index, group ->
            // Al posto di un intervallo o di un'ora libera solo uno stacco.
            if (index > 0) item("gap-$index") { Spacer(Modifier.height(6.dp)) }
            for (block in group) item(block.id) {
                val marked = block.entries.any { entry ->
                    val badges = content.badges[entry.id]
                    badges != null && badges.isTest && (showsTests || !badges.isRegisterTest)
                }
                val current = block.entries.firstOrNull { minute != null && it.start <= minute && minute < it.end } ?: block.entries.first()
                LessonCard(block, minute != null && block.start <= minute && minute < block.end, marked) { nav.go(Route.lesson(current.id, day)) }
            }
        }
        if (showsTests && content.unmatchedTests.isNotEmpty()) {
            section("Verifiche senza lezione")
            items(content.unmatchedTests, { "test-${it.id}" }) { test -> EventRow(test) { nav.go(Route.event(test.id)) } }
        }
    }
}

/** Il nome del giorno: "Oggi", "Domani", "Lunedì 11". */
fun dayTitle(day: LocalDate): String =
    if (Dates.isToday(day) || Dates.isTomorrow(day) || Dates.isYesterday(day)) Fmt.relativeDayName(day) else Fmt.weekdayLongDay(day)

/** Una lezione nella tinta della materia; quella in corso è piena. */
@Composable
private fun WearItem.LessonCard(block: EntryBlock, isNow: Boolean, isTest: Boolean, onClick: () -> Unit) {
    val entry = block.entries.first()
    val tint = tintColors(LocalModel.current.timetable.tint(entry))
    val ink = if (isNow) tint.onColor else tint.onContainer
    Card(
        onClick = onClick, modifier = cardModifier, transformation = transformation,
        colors = CardDefaults.cardColors(containerColor = if (isNow) tint.color else tint.container, contentColor = ink),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${TimeOfDay.string(block.start)}–${TimeOfDay.string(block.end)}", color = if (isNow) ink else tint.color,
                style = MaterialTheme.typography.labelMedium, maxLines = 1,
            )
            if (isTest) Symbol("testFill", 16.dp, if (isNow) ink else tint.color, "Verifica")
        }
        Text(entry.displayTitle, style = MaterialTheme.typography.titleMedium, maxLines = 3)
        val details = listOf(if (isNow) "In corso" else "", entry.room, entry.teacher).filter { it.isNotEmpty() }.joinToString(" · ")
        if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall, maxLines = 2, color = ink.copy(alpha = 0.85f))
    }
}

/** Il calendario di Wear OS, tra l'inizio e la fine dell'anno scolastico. */
@Composable
fun DayPickerScreen() {
    val nav = LocalNav.current
    val shared = LocalTimetableDay.current
    val year = remember { Dates.schoolYear() }
    // Senza l'ora in alto, che finirebbe sopra l'etichetta della colonna: il selettore occupa tutto lo schermo.
    ScreenScaffold(timeText = {}) {
        DatePicker(
            initialDate = (shared.shown ?: Dates.today()).coerceIn(year.start, year.end),
            onDatePicked = {
                shared.requested = it
                nav.back()
            },
            minValidDate = year.start, maxValidDate = year.end,
        )
    }
}
