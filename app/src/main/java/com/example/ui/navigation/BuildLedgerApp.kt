package com.example.ui.navigation

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Domain
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Domain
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.di.AppContainer
import com.example.domain.pdf.GeneratedPdfResult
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
import com.example.ui.reports.ReportsScreen
import com.example.ui.reports.ReportsViewModel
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
    TopLevelDestination(Routes.DASHBOARD, "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    TopLevelDestination(Routes.PROJECTS, "Projects", Icons.Filled.Domain, Icons.Outlined.Domain),
    TopLevelDestination(Routes.EXPENSES, "Expenses", Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    TopLevelDestination(Routes.CALCULATORS, "Calc", Icons.Filled.Calculate, Icons.Outlined.Calculate),
    TopLevelDestination(Routes.REPORTS, "Reports", Icons.Filled.Assessment, Icons.Outlined.Assessment)
)

@Composable
fun BuildLedgerApp(
    container: AppContainer,
    themeMode: ThemeMode,
    onCycleThemeMode: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val dashboardViewModel: DashboardViewModel = viewModel(factory = DashboardViewModel.factory(container.repository))
    val projectsViewModel: ProjectsViewModel = viewModel(factory = ProjectsViewModel.factory(container.repository))
    val expensesViewModel: ExpensesViewModel = viewModel(factory = ExpensesViewModel.factory(container.repository))
    val calculatorsViewModel: CalculatorsViewModel = viewModel()
    val reportsViewModel: ReportsViewModel = viewModel(factory = ReportsViewModel.factory(container.repository))

    var latestGeneratedPdf by remember { mutableStateOf<GeneratedPdfResult?>(null) }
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
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useNavigationRail) {
                    ModernFloatingBottomBar(
                        currentRoute = currentRoute,
                        onSelectRoute = ::navigateTopLevel
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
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
                                themeMode = themeMode,
                                onCycleThemeMode = onCycleThemeMode,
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
                                defaultCurrencyCode = dashState.currencyCode,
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
        }
    }
}

@Composable
private fun ModernFloatingBottomBar(
    currentRoute: String?,
    onSelectRoute: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
            shadowElevation = 10.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TopLevelDestinations.forEach { dest ->
                    val selected = currentRoute == dest.route
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                        label = "navPill"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "navContent"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(pillColor)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelectRoute(dest.route) }
                            )
                            .padding(vertical = 8.dp)
                            .testTag("nav_${dest.route}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                            contentDescription = dest.label,
                            tint = contentColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = dest.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
