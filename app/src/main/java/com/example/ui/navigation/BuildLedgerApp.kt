package com.example.ui.navigation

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import com.example.data.auth.AuthSession
import com.example.di.AppContainer
import com.example.domain.calculator.MeasurementUnit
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
import com.example.ui.settings.MeasurementUnitSheet
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.launch

object Routes {
    const val DASHBOARD = "dashboard"
    const val PROJECTS = "projects"
    const val PROJECT_DETAIL = "project_detail/{projectId}"
    const val PROJECT_FORM = "project_form?projectId={projectId}"
    const val EXPENSES = "expenses"
    const val EXPENSE_DETAIL = "expense_detail/{expenseId}"
    const val EXPENSE_FORM = "expense_form?expenseId={expenseId}&projectId={projectId}"
    const val CALCULATORS = "calculators"
    const val REPORTS = "reports"
    const val PDF_PREVIEW = "pdf_preview"

    fun projectDetail(projectId: Long) = "project_detail/$projectId"
    fun projectForm(projectId: Long? = null) =
        if (projectId != null) "project_form?projectId=$projectId" else "project_form?projectId=-1"

    fun expenseDetail(expenseId: Long) = "expense_detail/$expenseId"
    fun expenseForm(expenseId: Long? = null, projectId: Long? = null) =
        "expense_form?expenseId=${expenseId ?: -1L}&projectId=${projectId ?: -1L}"
}

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TopLevelDestinations = listOf(
    TopLevelDestination(Routes.DASHBOARD, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    TopLevelDestination(Routes.PROJECTS, "Projects", Icons.Filled.Domain, Icons.Outlined.Domain),
    TopLevelDestination(Routes.EXPENSES, "Expenses", Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    TopLevelDestination(Routes.CALCULATORS, "Calc", Icons.Filled.Calculate, Icons.Outlined.Calculate),
    TopLevelDestination(Routes.REPORTS, "Reports", Icons.Filled.Assessment, Icons.Outlined.Assessment)
)

@Composable
fun BuildLedgerApp(
    container: AppContainer,
    session: AuthSession,
    themeMode: ThemeMode,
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

    androidx.compose.runtime.LaunchedEffect(session.uid, session.isGoogleAccount) {
        container.cloudSyncEngine.updateAccountMode(session.isGoogleAccount)
        if (session.isGoogleAccount) {
            container.cloudSyncEngine.syncAll()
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
            receiptScannerService = container.receiptScannerService
        )
    )
    val calculatorsViewModel: CalculatorsViewModel = viewModel()
    val reportsViewModel: ReportsViewModel = viewModel(factory = ReportsViewModel.factory(container.repository))

    var latestGeneratedPdf by remember { mutableStateOf<GeneratedPdfResult?>(null) }
    var showCurrencySheet by remember { mutableStateOf(false) }
    var showMeasurementSheet by remember { mutableStateOf(false) }
    var showAccountSheet by remember { mutableStateOf(false) }
    val dashState by dashboardViewModel.uiState.collectAsStateWithLifecycle()

    val topLevelRoutes = remember { TopLevelDestinations.map { it.route }.toSet() }
    val showTopLevelNav = currentRoute in topLevelRoutes

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = if (showTopLevelNav && !useNavigationRail) 88.dp else 12.dp)
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (showTopLevelNav && useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            Spacer(modifier = Modifier.height(12.dp))
                            TopLevelDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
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
                                    activeCurrencyCode = activeCurrencyCode,
                                    themeMode = themeMode,
                                    onCycleThemeMode = onCycleThemeMode,
                                    onOpenCurrencySheet = { showCurrencySheet = true },
                                    onOpenAccountSettings = { showAccountSheet = true },
                                    onCreateProject = { navController.navigate(Routes.projectForm()) },
                                    onAddExpense = { projId ->
                                        if (dashState.projects.isEmpty()) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Create a project first before recording expenses.")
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
                                    onOpenExpenseDetail = { id -> navController.navigate(Routes.expenseDetail(id)) }
                                )
                            }

                            composable(Routes.PROJECTS) {
                                ProjectsScreen(
                                    viewModel = projectsViewModel,
                                    onCreateProject = { navController.navigate(Routes.projectForm()) },
                                    onEditProject = { id -> navController.navigate(Routes.projectForm(id)) },
                                    onOpenProjectDetail = { id -> navController.navigate(Routes.projectDetail(id)) }
                                )
                            }

                            composable(
                                route = Routes.PROJECT_DETAIL,
                                arguments = listOf(navArgument("projectId") { type = NavType.LongType })
                            ) { entry ->
                                val projectId = entry.arguments?.getLong("projectId") ?: -1L
                                ProjectDetailScreen(
                                    projectId = projectId,
                                    viewModel = projectsViewModel,
                                    siteManagementViewModel = siteManagementViewModel,
                                    onNavigateBack = { navController.popBackStack() },
                                    onEditProject = { id -> navController.navigate(Routes.projectForm(id)) },
                                    onAddExpense = { id -> navController.navigate(Routes.expenseForm(projectId = id)) },
                                    onOpenExpenseDetail = { id -> navController.navigate(Routes.expenseDetail(id)) },
                                    onGenerateProjectReportPdf = { project, expenses ->
                                        scope.launch {
                                            runCatching {
                                                container.pdfGenerator.generateExpenseReportPdf(
                                                    project = project,
                                                    reportPeriodLabel = "Project Summary",
                                                    expenses = expenses,
                                                    currencyCode = project.currencyCode
                                                )
                                            }.onSuccess { result ->
                                                latestGeneratedPdf = result
                                                navController.navigate(Routes.PDF_PREVIEW)
                                            }.onFailure { err ->
                                                snackbarHostState.showSnackbar("PDF generation failed: ${err.message}")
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
                                    availableCurrencies = availableCurrencies,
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
                                    viewModel = expensesViewModel,
                                    onNavigateBack = { navController.popBackStack() },
                                    onEditExpense = { id -> navController.navigate(Routes.expenseForm(expenseId = id)) },
                                    onGenerateBillPdf = { detail ->
                                        scope.launch {
                                            runCatching {
                                                container.pdfGenerator.generateExpenseBillPdf(detail)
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
                                            snackbarHostState.showSnackbar("Default measurement set to ${unit.displayName}")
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
                                    }
                                )
                            }

                            composable(Routes.PDF_PREVIEW) {
                                PdfPreviewScreen(
                                    pdfResult = latestGeneratedPdf,
                                    onNavigateBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                }

                // Instagram / YouTube-inspired Translucent Floating Glass Tab Bar Overlay
                if (showTopLevelNav && !useNavigationRail) {
                    TranslucentFloatingTabBar(
                        currentRoute = currentRoute,
                        onSelectRoute = ::navigateTopLevel,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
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
                    snackbarHostState.showSnackbar("Default currency set to $code")
                }
            },
            onAddCustomCurrency = { code, symbol, name, onResult ->
                scope.launch {
                    val result = container.currencyRepository.addCustomCurrency(code, symbol, name)
                    result.onSuccess { added ->
                        container.authRepository.syncPreferredCurrency(added.code)
                        onResult(null)
                        snackbarHostState.showSnackbar("Added ${added.code} (${added.symbol.trim()})")
                    }.onFailure { err ->
                        onResult(err.message ?: "Could not add currency")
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
                    snackbarHostState.showSnackbar("Default measurement set to ${unit.displayName}")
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
                                err.localizedMessage ?: "Cloud sync paused — data is safe on device."
                            )
                        }
                }
            },
            onOpenCurrencySheet = { showCurrencySheet = true },
            onOpenMeasurementSheet = { showMeasurementSheet = true },
            onSaveProfile = { fullName, country, phone, onDone ->
                scope.launch {
                    container.authRepository.updateProfile(fullName, country, phone)
                        .onSuccess { onDone(null) }
                        .onFailure { err -> onDone(err.message ?: "Could not update profile") }
                }
            },
            onSignOut = {
                scope.launch {
                    container.authRepository.signOut(context)
                    onSignOut()
                }
            },
            onDismiss = { showAccountSheet = false }
        )
    }
}

@Composable
private fun TranslucentFloatingTabBar(
    currentRoute: String?,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val glassSurface = if (isDark) {
        Color(0xFF141B26).copy(alpha = 0.84f)
    } else {
        Color.White.copy(alpha = 0.84f)
    }
    val glassBorder = if (isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    val scrimBottom = MaterialTheme.colorScheme.background.copy(alpha = 0.78f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, scrimBottom)
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
            shape = RoundedCornerShape(32.dp),
            color = glassSurface,
            border = BorderStroke(1.dp, glassBorder),
            shadowElevation = 14.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TopLevelDestinations.forEach { dest ->
                    val selected = currentRoute == dest.route
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.12f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
                        label = "tabScale"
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
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelectRoute(dest.route) }
                            )
                            .padding(vertical = 6.dp)
                            .testTag("nav_${dest.route}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                            contentDescription = dest.label,
                            tint = contentColor,
                            modifier = Modifier
                                .size(24.dp)
                                .scale(iconScale)
                        )
                        Text(
                            text = dest.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .size(if (selected) 4.dp else 0.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }
    }
}
