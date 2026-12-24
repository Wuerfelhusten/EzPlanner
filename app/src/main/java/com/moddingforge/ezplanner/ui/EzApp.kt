package com.moddingforge.ezplanner.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import com.moddingforge.ezplanner.ui.components.UpdateBanner
import com.moddingforge.ezplanner.ui.components.WhatsNewPopup
import com.moddingforge.ezplanner.update.Updater
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.annotation.StringRes
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.moddingforge.ezplanner.R
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination

import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.moddingforge.ezplanner.data.EzRepository
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.ui.screens.analytics.AnalyticsScreen
import com.moddingforge.ezplanner.ui.screens.booking.BookSheet
import com.moddingforge.ezplanner.ui.screens.booking.TransactionEditScreen
import com.moddingforge.ezplanner.ui.screens.depot.DepotScreen
import com.moddingforge.ezplanner.ui.screens.depot.HoldingEditScreen
import com.moddingforge.ezplanner.ui.screens.depot.HoldingScreen
import com.moddingforge.ezplanner.ui.screens.history.HistoryScreen
import com.moddingforge.ezplanner.ui.screens.orders.OrderEditScreen
import com.moddingforge.ezplanner.ui.screens.orders.OrdersScreen
import com.moddingforge.ezplanner.ui.screens.overview.OverviewScreen
import com.moddingforge.ezplanner.ui.screens.pots.PotDetailScreen
import com.moddingforge.ezplanner.ui.screens.pots.PotEditScreen
import com.moddingforge.ezplanner.ui.screens.review.YearReviewScreen
import com.moddingforge.ezplanner.ui.screens.settings.SettingsScreen
import com.moddingforge.ezplanner.ui.screens.setup.SetupScreen
import kotlinx.coroutines.launch
import com.moddingforge.ezplanner.ui.screens.settings.ArrangeScreen
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle

val LocalRepository = staticCompositionLocalOf<EzRepository> { error("No repository") }
val LocalUpdater = staticCompositionLocalOf<Updater> { error("No updater") }

private enum class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector) {
    Overview("overview", R.string.nav_overview, Icons.Default.Home),
    Analytics(Routes.ANALYTICS, R.string.nav_analytics, Icons.Default.PieChart),
    History(Routes.HISTORY, R.string.nav_history, Icons.AutoMirrored.Filled.ListAlt),
    Orders(Routes.ORDERS, R.string.nav_orders, Icons.Default.Repeat),
}

object Routes {
    const val ANALYTICS = "analytics"
    const val HISTORY = "history"
    const val ORDERS = "orders"
    fun newTransaction(kind: TxKind, potId: Long? = null) = "tx?kind=${kind.name}&potId=${potId ?: 0}"
    /** Buying (EXPENSE) or selling (FROM_DEPOT). */
    fun trade(kind: TxKind, holdingId: Long) = "tx?kind=${kind.name}&holdingId=$holdingId"
    const val DEPOT = "depot"
    fun holding(id: Long) = "holding/$id"
    fun editHolding(id: Long) = "holdingEdit/$id"
    fun editTransaction(id: Long) = "tx?id=$id"
    fun newOrder(potId: Long? = null) = if (potId != null) "order?potId=$potId" else "order"
    fun editOrder(id: Long) = "order?id=$id"
    fun pot(id: Long) = "pot/$id"
    fun newPot(kind: PotKind) = "potEdit?kind=${kind.name}"
    fun editPot(id: Long) = "potEdit?id=$id"
    const val SETTINGS = "settings"
    fun settings(section: String) = "settings/$section"
    const val ARRANGE = "arrange"
    fun review(year: Int) = "review/$year"
}

/** The app, or the setup on the very first start. */
@Composable
fun EzApp() {
    val repo = LocalRepository.current
    // Outlives the setup screen, which disappears as soon as the first answer is stored.
    val scope = rememberCoroutineScope()
    val needsSetup by repo.needsSetup.collectAsStateWithLifecycle(null)
    when (needsSetup) {
        null -> Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
        true -> SetupScreen { scope.launch { repo.finishSetup(it) } }
        false -> MainApp()
    }
}

@Composable
private fun MainApp() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    var showBookSheet by rememberSaveable { mutableStateOf(false) }
    val showBar = Tab.entries.any { it.route == currentRoute }

    // Bookings the app keeps itself: the budget-debt pot and pots archived on reaching their goal.
    val repo = LocalRepository.current
    val transactions by repo.transactions.collectAsStateWithLifecycle(emptyList())
    val settings by repo.settings.collectAsStateWithLifecycle(null)
    val potBalances by repo.potBalances.collectAsStateWithLifecycle(emptyMap())
    LaunchedEffect(transactions, settings?.budget, settings?.budgetDebt) {
        if (settings != null) repo.syncBudgetDebt()
    }
    LaunchedEffect(potBalances) { repo.archiveReachedGoals(potBalances) }

    Scaffold(
        // Each screen handles its own insets (top bar, keyboard); only the bottom bar is padded here.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Column {
            UpdateBanner(LocalUpdater.current)
            if (showBar) {
                NavigationBar {
                    Tab.entries.forEachIndexed { i, tab ->
                        // Booking sits in the middle: always in reach and never on top of a list.
                        if (i == Tab.entries.size / 2) {
                            BookButton(
                                onClick = { showBookSheet = true },
                                onLongClick = { nav.navigate(Routes.newTransaction(TxKind.EXPENSE)) },
                            )
                        }
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { nav.switchTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
            }
        },
    ) { padding ->
        WhatsNewPopup(LocalUpdater.current, onShow = nav::open)
        BookSheet(showBookSheet, onDismiss = { showBookSheet = false }, onOpen = { nav.navigate(it) })
        NavHost(
            navController = nav,
            startDestination = Tab.Overview.route,
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        ) {
            composable(Tab.Overview.route) { OverviewScreen(nav) }

            composable(Tab.Analytics.route) { AnalyticsScreen(nav) }
            composable(Tab.History.route) { HistoryScreen(nav) }
            composable(Tab.Orders.route) { OrdersScreen(nav) }

            composable(
                "tx?id={id}&kind={kind}&potId={potId}&holdingId={holdingId}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("kind") { type = NavType.StringType; defaultValue = TxKind.EXPENSE.name },
                    navArgument("potId") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("holdingId") { type = NavType.LongType; defaultValue = 0L },
                ),
            ) { entry ->
                val args = entry.arguments!!
                TransactionEditScreen(
                    nav = nav,
                    id = args.getLong("id"),
                    initialKind = TxKind.valueOf(args.getString("kind") ?: TxKind.EXPENSE.name),
                    initialPotId = args.getLong("potId").takeIf { it != 0L },
                    initialHoldingId = args.getLong("holdingId").takeIf { it != 0L },
                )
            }
            composable(Routes.DEPOT) { DepotScreen(nav) }
            composable("holding/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                HoldingScreen(nav, entry.arguments!!.getLong("id"))
            }
            composable("holdingEdit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                HoldingEditScreen(nav, entry.arguments!!.getLong("id"))
            }
            composable(
                "order?id={id}&potId={potId}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("potId") { type = NavType.LongType; defaultValue = 0L },
                ),
            ) { entry ->
                val args = entry.arguments!!
                OrderEditScreen(nav, args.getLong("id"), args.getLong("potId").takeIf { it != 0L })
            }
            composable(
                "pot/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry -> PotDetailScreen(nav, entry.arguments!!.getLong("id")) }
            composable(
                "potEdit?id={id}&kind={kind}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("kind") { type = NavType.StringType; defaultValue = PotKind.SAVINGS.name },
                ),
            ) { entry ->
                val args = entry.arguments!!
                PotEditScreen(nav, args.getLong("id"), PotKind.valueOf(args.getString("kind") ?: PotKind.SAVINGS.name))
            }
            composable(Routes.SETTINGS) { SettingsScreen(nav) }
            composable(
                "settings/{section}",
                arguments = listOf(navArgument("section") { type = NavType.StringType }),
            ) { entry -> SettingsScreen(nav, entry.arguments?.getString("section")) }
            composable(Routes.ARRANGE) { ArrangeScreen(nav) }
            composable(
                "review/{year}",
                arguments = listOf(navArgument("year") { type = NavType.IntType }),
            ) { entry -> YearReviewScreen(nav, entry.arguments!!.getInt("year")) }
        }
    }
}

/** Same size as the tabs next to it. Long press skips the choice and opens an expense. */
@Composable
private fun RowScope.BookButton(onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .combinedClickable(
                role = Role.Button,
                onLongClickLabel = stringResource(R.string.booking_action_expense),
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .padding(top = 12.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(56.dp).height(32.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, contentDescription = null) }
        }
        Text(stringResource(R.string.nav_book), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** Opens [route]; a tab is switched to instead of being stacked on top. */
fun NavController.open(route: String) = if (Tab.entries.any { it.route == route }) switchTab(route) else navigate(route)

private fun NavController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
