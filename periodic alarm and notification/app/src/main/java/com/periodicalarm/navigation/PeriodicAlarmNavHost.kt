package com.periodicalarm.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.periodicalarm.feature.alarmedit.ALARM_ID_ARG
import com.periodicalarm.feature.alarmedit.AlarmEditRoute
import com.periodicalarm.feature.alarmedit.NEW_ALARM_ID
import com.periodicalarm.feature.alarmlist.AlarmListRoute

// ─────────────────────────────────────────────────────────────────────────────
// Routes
// ─────────────────────────────────────────────────────────────────────────────

private object Routes {
    const val ALARM_LIST = "alarm_list"
    const val ALARM_EDIT = "alarm_edit/{$ALARM_ID_ARG}"

    fun alarmEdit(alarmId: Long = NEW_ALARM_ID) = "alarm_edit/$alarmId"
}

// ─────────────────────────────────────────────────────────────────────────────
// NavHost entry point
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun PeriodicAlarmNavHost(
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = Routes.ALARM_LIST,
    ) {
        composable(route = Routes.ALARM_LIST) {
            AlarmListRoute(
                onAddAlarm = {
                    navController.navigate(Routes.alarmEdit())
                },
                onEditAlarm = { alarmId ->
                    navController.navigate(Routes.alarmEdit(alarmId))
                },
            )
        }

        composable(
            route = Routes.ALARM_EDIT,
            arguments = listOf(
                navArgument(ALARM_ID_ARG) {
                    type = NavType.LongType
                    defaultValue = NEW_ALARM_ID
                }
            ),
        ) {
            AlarmEditRoute(
                onNavigateBack = {
                    navController.popBackStack()
                },
            )
        }
    }
}
