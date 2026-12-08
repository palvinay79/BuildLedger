package com.example.ui.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Domain
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Domain
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.data.auth.AuthSession
import com.example.data.local.NotificationDestinationType
import com.example.di.AppContainer
import com.example.domain.calculator.MeasurementUnit
import com.example.domain.notifications.NotificationNavTarget
import com.example.domain.pdf.GeneratedPdfResult
import com.example.domain.util.Formatters
import com.example.ui.calculators.CalculatorsScreen
import com.example.ui.calculators.CalculatorsViewModel
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.dashboard.DashboardViewModel
import com.example.ui.expenses.ExpenseDetailScreen
import com.example.ui.expenses.ExpenseFormScreen
import com.example.ui.expenses.ExpensesScreen
import com.example.ui.expenses.ExpensesViewModel
import com.example.ui.notifications.NotificationSettingsScreen
import com.example.ui.notifications.NotificationsScreen
import com.example.ui.notifications.NotificationsViewModel
import com.example.ui.notifications.ReminderDetailScreen
import com.example.ui.notifications.ReminderFormScreen
import com.example.ui.pdf.PdfPreviewScreen
import com.example.ui.projects.ProjectDetailScreen
import com.example.ui.projects.ProjectFormScreen
import com.example.ui.projects.ProjectsScreen
import com.example.ui.projects.ProjectsViewModel
import com.example.ui.projects.SiteManagementViewModel
import com.example.ui.reports.ReportsScreen
import com.example.ui.reports.ReportsViewModel
import com.example.ui.settings.AccountSettingsSheet
import com.example.ui.settings.CurrencySwitcherSheet
import com.example.ui.settings.DeleteAccountDialog
import com.example.ui.settings.LanguageSettingsScreen
import com.example.ui.settings.MeasurementUnitSheet
import com.example.ui.settings.PrivacyPolicyDialog
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.launch

object Routes {
    const val DASHBOARD = "dashboard"
    const val PROJECTS = "projects"
    const val PROJECT_DETAIL = "project_detail/{projectId}?tab={tab}"
    const val PROJECT_FORM = "project_form?projectId={projectId}"
    const val EXPENSES = "expenses"
    const val EXPENSE_DETAIL = "expense_detail/{expenseId}"
    const val EXPENSE_FORM = "expense_form?expenseId={expenseId}&projectId={projectId}"
    const val CALCULATORS = "calculators"
    const val REPORTS = "reports"
    const val PDF_PREVIEW = "pdf_preview"
    const val NOTIFICATIONS = "notifications"
    const val NOTIFICATION_SETTINGS = "notification_settings"
    const val LANGUAGE_SETTINGS = "language_settings"
    const val REMINDER_FORM = "reminder_form?reminderId={reminderId}"
    const val REMINDER_DETAIL = "reminder_detail/{reminderId}"

    fun projectDetail(projectId: Long, tab: String = "OVERVIEW") =
        "project_detail/$projectId?tab=$tab"

    fun projectForm(projectId: Long? = null) =
        if (projectId != null) "project_form?projectId=$projectId" else "project_form?projectId=-1"

    fun expenseDetail(expenseId: Long) = "expense_detail/$expenseId"
    fun expenseForm(expenseId: Long? = null, projectId: Long? = null) =
        "expense_form?expenseId=${expenseId ?: -1L}&projectId=${projectId ?: -1L}"

    fun reminderForm(reminderId: Long? = null) =
        "reminder_form?reminderId=${reminderId ?: -1L}"

    fun reminderDetail(reminderId: Long) = "reminder_detail/$reminderId"
}

private data class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TopLevelDestinations = listOf(
    TopLevelDestination(Routes.DASHBOARD, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    TopLevelDestination(Routes.PROJECTS, R.string.nav_projects, Icons.Filled.Domain, Icons.Outlined.Domain),
    TopLevelDestination(Routes.EXPENSES, R.string.nav_expenses, Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    TopLevelDestination(Routes.CALCULATORS, R.string.nav_calc, Icons.Filled.Calculate, Icons.Outlined.Calculate),
    TopLevelDestination(Routes.REPORTS, R.string.nav_reports, Icons.Filled.Assessment, Icons.Outlined.Assessment)
)

@Composable
fun BuildLedgerApp(
    container: AppContainer,
    session: AuthSession,
    themeMode: ThemeMode,
    pendingNavTarget: NotificationNavTarget? = null,
    onConsumeNavTarget: () -> Unit = {},
    onCycleThemeMode: () -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val activeCurrencyCode by container.currencyRepository.activeCurrencyCode
        .collectAsStateWithLifecycle(initialValue = "USD")
    val availableCurrencies by container.currencyRepository.allCurrencies
        .collectAsStateWithLifecycle(initialValue = Formatters.builtInCurrencies)
    val preferredMeasurementUnit by container.themePreferences.preferredMeasurementUnit
        .collectAsStateWithLifecycle(initialValue = MeasurementUnit.FEET)
    val syncStatus by container.cloudSyncEngine.status.collectAsStateWithLifecycle()
    val adConsentState by container.adsConsentManager.state.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(session.uid, session.isGoogleAccount) {
        container.cloudSyncEngine.setAuthenticatedUser(session.uid, session.isGoogleAccount)
        container.notificationRepository.onUserSessionStarted(session.uid)
        container.cloudSyncEngine.syncAll()
    }

    androidx.compose.runtime.LaunchedEffect(adConsentState.canRequestAds, adConsentState.isSdkInitialized) {
        if (adConsentState.canLoadAds) {
            container.interstitialAdManager.preload(canRequestAds = true)
        } else if (!adConsentState.canRequestAds) {
            container.interstitialAdManager.clearPreloadedAd()
        }
    }

    val dashboardViewModel: DashboardViewModel = viewModel(
        factory = DashboardViewModel.factory(
            repository = container.repository,
            preferredCurrencyFlow = container.currencyRepository.activeCurrencyCode
        )
    )
    val projectsViewModel: ProjectsViewModel = viewModel(factory = ProjectsViewModel.factory(container.repository))
    val siteManagementViewModel: SiteManagementViewModel = viewModel(
        factory = SiteManagementViewModel.factory(container.siteManagementRepository)
    )
    val expensesViewModel: ExpensesViewModel = viewModel(
        factory = ExpensesViewModel.factory(
            repository = container.repository,
            receiptScannerService = container.receiptScannerService,
            preferredCurrencyFlow = container.currencyRepository.activeCurrencyCode
        )
    )
    val calculatorsViewModel: CalculatorsViewModel = viewModel()
    val reportsViewModel: ReportsViewModel = viewModel(
        factory = ReportsViewModel.factory(
            repository = container.repository,
            preferredCurrencyFlow = container.currencyRepository.activeCurrencyCode
        )
    )
    val notificationsViewModel: NotificationsViewModel = viewModel(
        key = "notifications_${session.uid}",
        factory = NotificationsViewModel.factory(
            userId = session.uid,
            notificationRepository = container.notificationRepository,
            constructionRepository = container.repository
        )
    )

    var latestGeneratedPdf by remember { mutableStateOf<GeneratedPdfResult?>(null) }
    var showCurrencySheet by remember { mutableStateOf(false) }
    var showMeasurementSheet by remember { mutableStateOf(false) }
    var showAccountSheet by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    val dashState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    val unreadNotificationCount by container.notificationRepository
        .observeUnreadCount(session.uid)
        .collectAsStateWithLifecycle(initialValue = 0)

    fun navigateFromNotification(
        destinationType: String,
        projectId: Long?,
        relatedRecordId: String,
        notificationSyncId: String
    ) {
        scope.launch {
            if (notificationSyncId.isNotBlank()) {
                container.notificationRepository.markNotificationReadBySyncId(session.uid, notificationSyncId)
            }
            when (destinationType) {
                NotificationDestinationType.EXPENSE -> {
                    val expenseId = relatedRecordId.toLongOrNull()
                    val expense = expenseId?.let { container.database.expenseDao().getExpenseById(it) }
                    if (expense != null) {
                        navController.navigate(Routes.expenseDetail(expense.expense.id))
                    } else if (projectId != null && container.database.projectDao().getProjectById(projectId) != null) {
                        navController.navigate(Routes.projectDetail(projectId, "OVERVIEW"))
                    } else {
                        snackbarHostState.showSnackbar(context.getString(R.string.error_linked_expense_removed))
                    }
                }

                NotificationDestinationType.MATERIALS -> {
                    if (projectId != null && container.database.projectDao().getProjectById(projectId) != null) {
                        navController.navigate(Routes.projectDetail(projectId, "MATERIALS"))
                    } else {
                        snackbarHostState.showSnackbar(context.getString(R.string.error_linked_project_removed))
                    }
                }

                NotificationDestinationType.LABOUR -> {
                    if (projectId != null && container.database.projectDao().getProjectById(projectId) != null) {
                        navController.navigate(Routes.projectDetail(projectId, "LABOUR"))
                    } else {
                        snackbarHostState.showSnackbar(context.getString(R.string.error_linked_project_removed))
                    }
                }

                NotificationDestinationType.PROJECT -> {
                    if (projectId != null && container.database.projectDao().getProjectById(projectId) != null) {
                        navController.navigate(Routes.projectDetail(projectId, "OVERVIEW"))
                    } else {
                        snackbarHostState.showSnackbar(context.getString(R.string.error_linked_project_removed))
                    }
                }

                NotificationDestinationType.REMINDER -> {
                    val bySync = relatedRecordId.takeIf { it.isNotBlank() }?.let {
                        container.notificationRepository.getReminderBySyncId(it)
                    }
                    val byId = relatedRecordId.toLongOrNull()?.let {
                        container.notificationRepository.getReminderById(it)
                    }
                    val target = bySync ?: byId
                    if (target != null && target.userId == session.uid) {
                        navController.navigate(Routes.reminderDetail(target.id))
                    } else {
                        navController.navigate(Routes.NOTIFICATIONS)
                    }
                }

                else -> {
                    navController.navigate(Routes.NOTIFICATIONS)
                }
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(pendingNavTarget) {
        val target = pendingNavTarget ?: return@LaunchedEffect
        onConsumeNavTarget()
        navigateFromNotification(
            destinationType = target.destinationType,
            projectId = target.projectId,
            relatedRecordId = target.relatedRecordId,
            notificationSyncId = target.notificationSyncId
        )
    }

    val topLevelRoutes = remember { TopLevelDestinations.map { it.route }.toSet() }
    val showTopLevelNav = currentRoute in topLevelRoutes

    fun performTopLevelNavigation(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateTopLevel(route: String) {
        val activeRoute = navController.currentDestination?.route
        if (route == activeRoute) return
        val isNonCriticalTabSwitch = route != Routes.CALCULATORS && activeRoute != null
        if (isNonCriticalTabSwitch && adConsentState.canLoadAds) {
            container.interstitialAdManager.showIfReady(
                activity = context.findActivity(),
                canRequestAds = adConsentState.canLoadAds,
                bypassTransitionCount = false,
                onContinue = { performTopLevelNavigation(route) }
            )
        } else {
            performTopLevelNavigation(route)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            },
            bottomBar = {
                if (showTopLevelNav && !useNavigationRail) {
                    TranslucentFloatingTabBar(
                        currentRoute = currentRoute,
                        onSelectRoute = { route -> navigateTopLevel(route) }
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .clipToBounds()
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (showTopLevelNav && useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            Spacer(modifier = Modifier.height(12.dp))
                            TopLevelDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                val destLabel = stringResource(dest.labelRes)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = destLabel
                                        )
                                    },
                                    label = { Text(destLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("rail_${dest.route}")
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        NavHost(
                            navController = navController,
                            startDestination = Routes.DASHBOARD
                        ) {
                            composable(Routes.DASHBOARD) {
                                DashboardScreen(
                                    viewModel = dashboardViewModel,
                                    session = session,
                                    onOpenAccountSettings = { showAccountSheet = true },
                                    onCreateProject = { navController.navigate(Routes.projectForm()) },
                                    onAddExpense = { projId ->
                                        if (dashState.projects.isEmpty()) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(context.getString(R.string.dashboard_create_project_first_msg))
                                            }
                                            navController.navigate(Routes.projectForm())
                                        } else {
                                            navController.navigate(Routes.expenseForm(projectId = projId))
                                        }
                                    },
                                    onOpenProjects = { navigateTopLevel(Routes.PROJECTS) },
                                    onOpenExpenses = { navigateTopLevel(Routes.EXPENSES) },
                                    onOpenCalculators = { navigateTopLevel(Routes.CALCULATORS) },
                                    onOpenReports = { navigateTopLevel(Routes.REPORTS) },
                                    onOpenExpenseDetail = { id -> navController.navigate(Routes.expenseDetail(id)) },
                                    unreadNotificationCount = unreadNotificationCount,
                                    onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                                    canRequestAds = adConsentState.canLoadAds
                                )
                            }

                            composable(Routes.PROJECTS) {
                                ProjectsScreen(
                                    viewModel = projectsViewModel,
                                    activeCurrencyCode = activeCurrencyCode,
                                    onCreateProject = { navController.navigate(Routes.projectForm()) },
                                    onEditProject = { id -> navController.navigate(Routes.projectForm(id)) },
                                    onOpenProjectDetail = { id -> navController.navigate(Routes.projectDetail(id)) },
                                    canRequestAds = adConsentState.canLoadAds
                                )
                            }

                            composable(
                                route = Routes.PROJECT_DETAIL,
                                arguments = listOf(
                                    navArgument("projectId") { type = NavType.LongType },
                                    navArgument("tab") {
                                        type = NavType.StringType
                                        defaultValue = "OVERVIEW"
                                    }
                                )
                            ) { entry ->
                                val projectId = entry.arguments?.getLong("projectId") ?: -1L
                                val initialTab = entry.arguments?.getString("tab") ?: "OVERVIEW"
                                ProjectDetailScreen(
                                    projectId = projectId,
                                    activeCurrencyCode = activeCurrencyCode,
                                    viewModel = projectsViewModel,
                                    siteManagementViewModel = siteManagementViewModel,
                                    initialTab = initialTab,
                                    onNavigateBack = { navController.popBackStack() },
                                    onEditProject = { id -> navController.navigate(Routes.projectForm(id)) },
                                    onAddExpense = { id -> navController.navigate(Routes.expenseForm(projectId = id)) },
                                    onOpenExpenseDetail = { id -> navController.navigate(Routes.expenseDetail(id)) },
                                    onGenerateProjectReportPdf = { project, expenses ->
                                        scope.launch {
                                            runCatching {
                                                container.pdfGenerator.generateExpenseReportPdf(
                                                    project = project,
                                                    reportPeriodLabel = context.getString(R.string.pdf_project_summary),
                                                    expenses = expenses,
                                                    currencyCode = activeCurrencyCode
                                                )
                                            }.onSuccess { result ->
                                                latestGeneratedPdf = result
                                                navController.navigate(Routes.PDF_PREVIEW)
                                            }.onFailure { err ->
                                                snackbarHostState.showSnackbar(
                                                    context.getString(R.string.pdf_generation_failed, err.message ?: "")
                                                )
                                            }
                                        }
                                    },
                                    onShowMessage = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    }
                                )
                            }

                            composable(
                                route = Routes.PROJECT_FORM,
                                arguments = listOf(navArgument("projectId") {
                                    type = NavType.LongType
                                    defaultValue = -1L
                                })
                            ) { entry ->
                                val rawId = entry.arguments?.getLong("projectId") ?: -1L
                                val projectId = rawId.takeIf { it > 0L }
                                ProjectFormScreen(
                                    projectId = projectId,
                                    defaultCurrencyCode = activeCurrencyCode,
                                    viewModel = projectsViewModel,
                                    onNavigateBack = { navController.popBackStack() },
                                    onProjectSaved = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.EXPENSES) {
                                ExpensesScreen(
                                    viewModel = expensesViewModel,
                                    onAddExpense = { projId -> navController.navigate(Routes.expenseForm(projectId = projId)) },
                                    onOpenExpenseDetail = { id -> navController.navigate(Routes.expenseDetail(id)) },
                                    onCreateProject = { navController.navigate(Routes.projectForm()) }
                                )
                            }

                            composable(
                                route = Routes.EXPENSE_DETAIL,
                                arguments = listOf(navArgument("expenseId") { type = NavType.LongType })
                            ) { entry ->
                                val expenseId = entry.arguments?.getLong("expenseId") ?: -1L
                                ExpenseDetailScreen(
                                    expenseId = expenseId,
                                    activeCurrencyCode = activeCurrencyCode,
                                    viewModel = expensesViewModel,
                                    onNavigateBack = { navController.popBackStack() },
                                    onEditExpense = { id -> navController.navigate(Routes.expenseForm(expenseId = id)) },
                                    onGenerateBillPdf = { detail ->
                                        scope.launch {
                                            runCatching {
                                                container.pdfGenerator.generateExpenseBillPdf(
                                                    detail = detail,
                                                    currencyCodeOverride = activeCurrencyCode
                                                )
                                            }.onSuccess { result ->
                                                latestGeneratedPdf = result
                                                navController.navigate(Routes.PDF_PREVIEW)
                                            }.onFailure { err ->
                                                snackbarHostState.showSnackbar("PDF generation failed: ${err.message}")
                                            }
                                        }
                                    }
                                )
                            }

                            composable(
                                route = Routes.EXPENSE_FORM,
                                arguments = listOf(
                                    navArgument("expenseId") {
                                        type = NavType.LongType
                                        defaultValue = -1L
                                    },
                                    navArgument("projectId") {
                                        type = NavType.LongType
                                        defaultValue = -1L
                                    }
                                )
                            ) { entry ->
                                val expId = (entry.arguments?.getLong("expenseId") ?: -1L).takeIf { it > 0L }
                                val projId = (entry.arguments?.getLong("projectId") ?: -1L).takeIf { it > 0L }
                                ExpenseFormScreen(
                                    expenseId = expId,
                                    preselectedProjectId = projId,
                                    activeCurrencyCode = activeCurrencyCode,
                                    viewModel = expensesViewModel,
                                    onNavigateBack = { navController.popBackStack() },
                                    onCreateProject = { navController.navigate(Routes.projectForm()) },
                                    onExpenseSaved = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.CALCULATORS) {
                                CalculatorsScreen(
                                    viewModel = calculatorsViewModel,
                                    defaultCurrencyCode = activeCurrencyCode,
                                    defaultMeasurementUnit = preferredMeasurementUnit,
                                    onSaveDefaultMeasurementUnit = { unit ->
                                        scope.launch {
                                            container.authRepository.syncPreferredMeasurementUnit(unit)
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.settings_measurement_set_msg, unit.displayName)
                                            )
                                        }
                                    },
                                    onLogAsExpense = { prefill ->
                                        expensesViewModel.setPrefillFromCalculator(prefill)
                                        navController.navigate(Routes.expenseForm(projectId = dashState.selectedProjectId))
                                    }
                                )
                            }

                            composable(Routes.REPORTS) {
                                ReportsScreen(
                                    viewModel = reportsViewModel,
                                    onExportReportPdf = { project, periodLabel, expenses, currencyCode ->
                                        scope.launch {
                                            runCatching {
                                                container.pdfGenerator.generateExpenseReportPdf(
                                                    project = project,
                                                    reportPeriodLabel = periodLabel,
                                                    expenses = expenses,
                                                    currencyCode = currencyCode
                                                )
                                            }.onSuccess { result ->
                                                latestGeneratedPdf = result
                                                navController.navigate(Routes.PDF_PREVIEW)
                                            }.onFailure { err ->
                                                snackbarHostState.showSnackbar("PDF generation failed: ${err.message}")
                                            }
                                        }
                                    },
                                    canRequestAds = adConsentState.canLoadAds
                                )
                            }

                            composable(Routes.PDF_PREVIEW) {
                                PdfPreviewScreen(
                                    pdfResult = latestGeneratedPdf,
                                    onNavigateBack = {
                                        container.interstitialAdManager.showIfReady(
                                            activity = context.findActivity(),
                                            canRequestAds = adConsentState.canLoadAds,
                                            bypassTransitionCount = true,
                                            onContinue = { navController.popBackStack() }
                                        )
                                    }
                                )
                            }

                            composable(Routes.NOTIFICATIONS) {
                                NotificationsScreen(
                                    viewModel = notificationsViewModel,
                                    onNavigateBack = { navController.popBackStack() },
                                    onOpenSettings = { navController.navigate(Routes.NOTIFICATION_SETTINGS) },
                                    onCreateReminder = { navController.navigate(Routes.reminderForm()) },
                                    onOpenReminderDetail = { remId ->
                                        navController.navigate(Routes.reminderDetail(remId))
                                    },
                                    onNotificationClick = { notification ->
                                        navigateFromNotification(
                                            destinationType = notification.destinationType,
                                            projectId = notification.projectId,
                                            relatedRecordId = notification.relatedRecordId,
                                            notificationSyncId = notification.syncId
                                        )
                                    },
                                    onShowMessage = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    }
                                )
                            }

                            composable(Routes.NOTIFICATION_SETTINGS) {
                                NotificationSettingsScreen(
                                    viewModel = notificationsViewModel,
                                    onNavigateBack = { navController.popBackStack() },
                                    onShowMessage = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    }
                                )
                            }

                            composable(Routes.LANGUAGE_SETTINGS) {
                                LanguageSettingsScreen(
                                    activeCurrencyCode = activeCurrencyCode,
                                    onNavigateBack = { navController.popBackStack() },
                                    onLanguageChanged = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    }
                                )
                            }

                            composable(
                                route = Routes.REMINDER_FORM,
                                arguments = listOf(
                                    navArgument("reminderId") {
                                        type = NavType.LongType
                                        defaultValue = -1L
                                    }
                                )
                            ) { entry ->
                                val remId = (entry.arguments?.getLong("reminderId") ?: -1L).takeIf { it > 0L }
                                ReminderFormScreen(
                                    reminderId = remId,
                                    viewModel = notificationsViewModel,
                                    onNavigateBack = { navController.popBackStack() },
                                    onSaved = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                        navController.popBackStack()
                                    }
                                )
                            }

                            composable(
                                route = Routes.REMINDER_DETAIL,
                                arguments = listOf(
                                    navArgument("reminderId") { type = NavType.LongType }
                                )
                            ) { entry ->
                                val remId = entry.arguments?.getLong("reminderId") ?: -1L
                                ReminderDetailScreen(
                                    reminderId = remId,
                                    viewModel = notificationsViewModel,
                                    onNavigateBack = { navController.popBackStack() },
                                    onEditReminder = { id -> navController.navigate(Routes.reminderForm(id)) },
                                    onOpenProject = { pid -> navController.navigate(Routes.projectDetail(pid)) },
                                    onShowMessage = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCurrencySheet) {
        CurrencySwitcherSheet(
            activeCurrencyCode = activeCurrencyCode,
            currencies = availableCurrencies,
            onSelectCurrency = { code ->
                scope.launch {
                    container.authRepository.syncPreferredCurrency(code)
                    container.repository.updateAllProjectsCurrency(code)
                    snackbarHostState.showSnackbar(context.getString(R.string.settings_currency_set_msg, code))
                }
            },
            onAddCustomCurrency = { code, symbol, name, onResult ->
                scope.launch {
                    val result = container.currencyRepository.addCustomCurrency(code, symbol, name)
                    result.onSuccess { added ->
                        container.authRepository.syncPreferredCurrency(added.code)
                        container.repository.updateAllProjectsCurrency(added.code)
                        onResult(null)
                        snackbarHostState.showSnackbar("${added.code} (${added.symbol.trim()})")
                    }.onFailure { err ->
                        onResult(err.message ?: context.getString(R.string.error_could_not_add_currency))
                    }
                }
            },
            onDeleteCustomCurrency = { code ->
                scope.launch {
                    container.currencyRepository.deleteCustomCurrency(code)
                }
            },
            onDismiss = { showCurrencySheet = false }
        )
    }

    if (showMeasurementSheet) {
        MeasurementUnitSheet(
            activeUnit = preferredMeasurementUnit,
            onSelectUnit = { unit ->
                scope.launch {
                    container.authRepository.syncPreferredMeasurementUnit(unit)
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.settings_measurement_set_msg, unit.displayName)
                    )
                }
            },
            onDismiss = { showMeasurementSheet = false }
        )
    }

    if (showAccountSheet) {
        AccountSettingsSheet(
            session = session,
            syncStatus = syncStatus,
            activeCurrencyCode = activeCurrencyCode,
            activeMeasurementUnit = preferredMeasurementUnit,
            themeMode = themeMode,
            onSelectThemeMode = onSelectThemeMode,
            onSyncNow = {
                scope.launch {
                    container.cloudSyncEngine.syncAll()
                        .onSuccess { msg ->
                            snackbarHostState.showSnackbar(msg)
                        }
                        .onFailure { err ->
                            snackbarHostState.showSnackbar(
                                err.localizedMessage ?: context.getString(R.string.settings_cloud_paused_detail)
                            )
                        }
                }
            },
            onOpenCurrencySheet = { showCurrencySheet = true },
            onOpenMeasurementSheet = { showMeasurementSheet = true },
            onOpenLanguageSettings = { navController.navigate(Routes.LANGUAGE_SETTINGS) },
            onOpenNotificationSettings = { navController.navigate(Routes.NOTIFICATION_SETTINGS) },
            isPrivacyOptionsRequired = adConsentState.isPrivacyOptionsRequired,
            onOpenPrivacyOptions = {
                val activity = context.findActivity()
                if (activity != null) {
                    container.adsConsentManager.showPrivacyOptionsForm(activity) { err ->
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                err ?: context.getString(R.string.settings_ad_privacy_updated)
                            )
                        }
                    }
                }
            },
            onOpenPrivacyPolicy = { showPrivacyPolicyDialog = true },
            onSaveProfile = { fullName, country, phone, onDone ->
                scope.launch {
                    container.authRepository.updateProfile(fullName, country, phone)
                        .onSuccess { onDone(null) }
                        .onFailure { err ->
                            onDone(err.message ?: context.getString(R.string.error_could_not_update_profile))
                        }
                }
            },
            onSignOut = {
                scope.launch {
                    container.notificationRepository.onUserSessionEnded(session.uid)
                    container.authRepository.signOut(context)
                    onSignOut()
                }
            },
            onRequestDeleteAccount = { showDeleteAccountDialog = true },
            onDismiss = { showAccountSheet = false }
        )
    }

    if (showDeleteAccountDialog) {
        DeleteAccountDialog(
            accountEmail = session.email,
            onConfirmDelete = { password, onResult ->
                scope.launch {
                    val result = container.authRepository.deleteAccount(password)
                    result.onSuccess {
                        container.notificationRepository.onUserSessionEnded(session.uid)
                        showDeleteAccountDialog = false
                        onResult(null)
                        onSignOut()
                    }.onFailure { err ->
                        onResult(err.message ?: context.getString(R.string.error_could_not_update_profile))
                    }
                }
            },
            onDismiss = { showDeleteAccountDialog = false }
        )
    }

    if (showPrivacyPolicyDialog) {
        PrivacyPolicyDialog(
            isPrivacyOptionsRequired = adConsentState.isPrivacyOptionsRequired,
            onOpenPrivacyOptions = {
                val activity = context.findActivity()
                if (activity != null) {
                    container.adsConsentManager.showPrivacyOptionsForm(activity) { err ->
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                err ?: context.getString(R.string.settings_ad_privacy_updated)
                            )
                        }
                    }
                }
            },
            onDismiss = { showPrivacyPolicyDialog = false }
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun TranslucentFloatingTabBar(
    currentRoute: String?,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnSelectRoute by rememberUpdatedState(onSelectRoute)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val glassSurface = if (isDark) {
        Color(0xFF0E1626).copy(alpha = 0.90f)
    } else {
        Color(0xFFFFFFFF).copy(alpha = 0.90f)
    }
    val specularRim = Brush.verticalGradient(
        colors = if (isDark) {
            listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f))
        } else {
            listOf(Color.White.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.09f))
        }
    )
    val scrimBottom = MaterialTheme.colorScheme.background.copy(alpha = 0.86f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, scrimBottom)
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 448.dp),
            shape = RoundedCornerShape(30.dp),
            color = glassSurface,
            border = BorderStroke(1.dp, specularRim),
            shadowElevation = if (isDark) 18.dp else 14.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TopLevelDestinations.forEach { dest ->
                    val selected = currentRoute == dest.route
                    val destLabel = stringResource(dest.labelRes)
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.10f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
                        label = "tabScale"
                    )
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.20f else 0.12f)
                        } else {
                            Color.Transparent
                        },
                        label = "tabPillBg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        },
                        label = "tabTint"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(pillBg)
                            .semantics { semanticsSelected = selected }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = { latestOnSelectRoute(dest.route) }
                            )
                            .padding(vertical = 7.dp, horizontal = 2.dp)
                            .testTag("nav_${dest.route}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                    ) {
                        Icon(
                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                            contentDescription = destLabel,
                            tint = contentColor,
                            modifier = Modifier
                                .size(22.dp)
                                .scale(iconScale)
                        )
                        Text(
                            text = destLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
