package me.hassandev.phantom.ui.calendar

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav

@Serializable
object CalendarRoute

/** This feature's destinations. Add detail screens here, with their routes above. */
fun NavGraphBuilder.calendarGraph(nav: Nav, repo: PhantomRepository) {
    composable<CalendarRoute> { CalendarScreen(nav, repo) }
}
