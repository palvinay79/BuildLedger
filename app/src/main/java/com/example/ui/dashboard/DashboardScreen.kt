package com.example.ui.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddBusiness
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Foundation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ads.BuildLedgerBannerAd
import com.example.data.auth.AuthSession
import com.example.data.local.ExpenseWithDetails
import com.example.domain.util.Formatters
import com.example.ui.components.CategoryBreakdownChartCard
import com.example.ui.components.CategorySquircleBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ModernPillChip
import com.example.ui.components.MonthlyExpenseChartCard
import com.example.ui.components.PaymentStatusBadge
import com.example.ui.components.SectionHeader
import com.example.ui.theme.BlueprintHeroAccent
import com.example.ui.theme.BlueprintHeroAmber
import com.example.ui.theme.BlueprintHeroCobaltGlow
import com.example.ui.theme.BlueprintHeroDeep
import com.example.ui.theme.BlueprintHeroNavy
import com.example.ui.theme.BlueprintHeroSlate
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    session: AuthSession,
    onOpenAccountSettings: () -> Unit,
    onCreateProject: () -> Unit,
    onAddExpense: (Long?) -> Unit,
    onOpenProjects: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenCalculators: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenExpenseDetail: (Long) -> Unit,
    unreadNotificationCount: Int = 0,
    onOpenNotifications: () -> Unit = {},
    canRequestAds: Boolean = false
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantic = LocalSemanticColors.current
    val firstName = session.fullName.trim().substringBefore(" ").ifBlank { "Builder" }

    val ambientCopper = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val ambientCobalt = MaterialTheme.colorScheme.secondary.copy(alpha = 0.06f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(ambientCopper, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.05f),
                        radius = size.width * 0.72f
                    ),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.88f, size.height * 0.05f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(ambientCobalt, Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.12f),
                        radius = size.width * 0.58f
                    ),
                    radius = size.width * 0.58f,
                    center = Offset(size.width * 0.12f, size.height * 0.12f)
                )
            }
    ) {
        val isWide = maxWidth >= 720.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Sleek Editorial Top Header with Notifications + Account Avatar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 12.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(42.dp),
                            shape = RoundedCornerShape(13.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            shadowElevation = 2.dp
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_buildledger_cap_fg_1795771104337),
                                contentDescription = "BuildLedger: Construction",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (state.activeProjectsCount > 0) {
                                    stringResource(R.string.dashboard_greeting, firstName, state.activeProjectsCount)
                                } else {
                                    stringResource(R.string.app_tagline)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Notification Center Bell with Unread Badge
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("dashboard_notifications_button")
                        ) {
                            Surface(
                                modifier = Modifier
                                    .size(40.dp)
                                    .align(Alignment.Center)
                                    .clip(CircleShape)
                                    .clickable(onClick = onOpenNotifications),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
                                shadowElevation = 2.dp
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Notifications,
                                        contentDescription = stringResource(R.string.nav_notifications),
                                        tint = if (unreadNotificationCount > 0) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            if (unreadNotificationCount > 0) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .testTag("dashboard_unread_badge"),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.error,
                                    shadowElevation = 2.dp
                                ) {
                                    Text(
                                        text = if (unreadNotificationCount > 9) "9+" else unreadNotificationCount.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 4.5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }

                        // Account & Settings Avatar Button with Luminous Copper Ring
                        Surface(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenAccountSettings)
                                .testTag("account_settings_button"),
                            shape = CircleShape,
                            color = BlueprintHeroNavy,
                            border = BorderStroke(
                                2.dp,
                                Brush.linearGradient(listOf(BlueprintHeroAccent, BlueprintHeroAmber))
                            ),
                            shadowElevation = 3.dp
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        Brush.linearGradient(
                                            listOf(BlueprintHeroSlate, BlueprintHeroDeep)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = session.initials,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // Modern Project Scope Pill Filter
            if (state.projects.isNotEmpty()) {
                item {
                    val allActiveLabel = stringResource(R.string.dashboard_all_active, state.activeProjectsCount)
                    val archivedSuffix = stringResource(R.string.projects_filter_archived)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            ModernPillChip(
                                label = allActiveLabel,
                                selected = state.selectedProjectId == null,
                                onClick = { viewModel.selectProject(null) },
                                modifier = Modifier.testTag("dashboard_filter_all")
                            )
                        }
                        items(state.projects, key = { it.id }) { project ->
                            ModernPillChip(
                                label = if (project.isArchived) "${project.name} · $archivedSuffix" else project.name,
                                selected = state.selectedProjectId == project.id,
                                onClick = { viewModel.selectProject(project.id) }
                            )
                        }
                    }
                }
            }

            // Flagship Architectural Hero Card with Radial Budget Gauge
            item {
                ExecutiveHeroCard(
                    state = state,
                    onAddExpense = { onAddExpense(state.selectedProjectId) },
                    onCreateProject = onCreateProject
                )
            }

            // Unified 3-Stat Telemetry Strip (Projects | Budget | Remaining)
            item {
                val currency = state.currencyCode
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    shadowElevation = 1.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp, horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TelemetryColumn(
                            label = stringResource(R.string.nav_projects),
                            value = "${state.totalProjectsCount}",
                            caption = stringResource(R.string.dashboard_active_count, state.activeProjectsCount),
                            modifier = Modifier
                                .weight(0.8f)
                                .clickable(onClick = onOpenProjects)
                        )
                        VerticalDivider(
                            modifier = Modifier.height(38.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                        TelemetryColumn(
                            label = stringResource(R.string.dashboard_total_budget),
                            value = Formatters.formatCompactCurrency(state.totalBudget, currency),
                            caption = if (state.hasMixedCurrencies) stringResource(R.string.dashboard_mixed_currency) else currency,
                            modifier = Modifier.weight(1.1f)
                        )
                        VerticalDivider(
                            modifier = Modifier.height(38.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                        TelemetryColumn(
                            label = if (state.remainingBudget >= 0) {
                                stringResource(R.string.dashboard_remaining)
                            } else {
                                stringResource(R.string.dashboard_over_budget)
                            },
                            value = Formatters.formatCompactCurrency(state.remainingBudget, currency),
                            caption = if (state.isOverBudget) {
                                stringResource(R.string.dashboard_alert)
                            } else {
                                stringResource(R.string.dashboard_available)
                            },
                            valueColor = if (state.isOverBudget) semantic.unpaid else semantic.paid,
                            modifier = Modifier.weight(1.1f)
                        )
                    }
                }
            }

            // Bento Cashflow Split: Paid vs Unpaid Cards
            item {
                val paidShare = if (state.totalExpenses > 0.0) {
                    ((state.paidExpenses / state.totalExpenses) * 100.0).toInt()
                } else 0

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CashflowBentoCard(
                        title = stringResource(R.string.dashboard_paid_expenses),
                        amount = Formatters.formatCompactCurrency(state.paidExpenses, state.currencyCode),
                        badgeText = stringResource(R.string.dashboard_settled_pct, paidShare),
                        accentColor = semantic.paid,
                        badgeBg = semantic.paidContainer.copy(alpha = 0.65f),
                        icon = Icons.Filled.CheckCircle,
                        modifier = Modifier.weight(1f)
                    )
                    CashflowBentoCard(
                        title = stringResource(R.string.dashboard_unpaid_expenses),
                        amount = Formatters.formatCompactCurrency(state.unpaidExpenses, state.currencyCode),
                        badgeText = if (state.unpaidExpenses > 0.0) {
                            stringResource(R.string.dashboard_pending)
                        } else {
                            stringResource(R.string.dashboard_all_clear)
                        },
                        accentColor = if (state.unpaidExpenses > 0.0) semantic.unpaid else semantic.paid,
                        badgeBg = if (state.unpaidExpenses > 0.0) {
                            semantic.unpaidContainer.copy(alpha = 0.65f)
                        } else {
                            semantic.paidContainer.copy(alpha = 0.65f)
                        },
                        icon = Icons.Filled.PendingActions,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Quick Action Studio Shortcuts
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickStudioTile(
                        label = stringResource(R.string.dashboard_quick_expense),
                        icon = Icons.Filled.Add,
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = { onAddExpense(state.selectedProjectId) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickStudioTile(
                        label = stringResource(R.string.dashboard_quick_project),
                        icon = Icons.Filled.AddBusiness,
                        accent = MaterialTheme.colorScheme.secondary,
                        onClick = onCreateProject,
                        modifier = Modifier.weight(1f)
                    )
                    QuickStudioTile(
                        label = stringResource(R.string.nav_calculators),
                        icon = Icons.Filled.Calculate,
                        accent = MaterialTheme.colorScheme.tertiary,
                        onClick = onOpenCalculators,
                        modifier = Modifier.weight(1f)
                    )
                    QuickStudioTile(
                        label = stringResource(R.string.action_pdf_report),
                        icon = Icons.Filled.Assessment,
                        accent = Color(0xFF7C3AED),
                        onClick = onOpenReports,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Empty Onboarding Prompt if no projects yet
            if (state.projects.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = stringResource(R.string.empty_projects_title),
                        body = stringResource(R.string.empty_projects_body),
                        actionLabel = stringResource(R.string.action_create_project),
                        actionTestTag = "empty_create_project_button",
                        onAction = onCreateProject
                    )
                }
            }

            // Interactive Visual Analytics (Side-by-side on wide screens)
            item {
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MonthlyExpenseChartCard(
                            points = state.monthlyPoints,
                            currencyCode = state.currencyCode,
                            modifier = Modifier.weight(1f)
                        )
                        CategoryBreakdownChartCard(
                            slices = state.categorySlices,
                            currencyCode = state.currencyCode,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MonthlyExpenseChartCard(
                            points = state.monthlyPoints,
                            currencyCode = state.currencyCode
                        )
                        CategoryBreakdownChartCard(
                            slices = state.categorySlices,
                            currencyCode = state.currencyCode
                        )
                    }
                }
            }

            // Recent Transactions Grouped Modern Ledger Card
            item {
                SectionHeader(
                    title = stringResource(R.string.dashboard_recent_activity),
                    actionLabel = if (state.recentTransactions.isNotEmpty()) stringResource(R.string.action_see_all) else null,
                    onActionClick = onOpenExpenses
                )
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    shadowElevation = 1.dp
                ) {
                    if (state.recentTransactions.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ReceiptLong,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.dashboard_no_transactions),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.dashboard_no_transactions_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            state.recentTransactions.forEachIndexed { idx, detail ->
                                RecentLedgerRow(
                                    detail = detail,
                                    currencyCode = state.currencyCode,
                                    onClick = { onOpenExpenseDetail(detail.expense.id) }
                                )
                                if (idx < state.recentTransactions.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (canRequestAds) {
                item(key = "dashboard_banner_ad") {
                    BuildLedgerBannerAd(
                        canRequestAds = true,
                        testTag = "dashboard_banner_ad"
                    )
                }
            }
        }
    }
}

@Composable
private fun ExecutiveHeroCard(
    state: DashboardUiState,
    onAddExpense: () -> Unit,
    onCreateProject: () -> Unit
) {
    val activeScopeName = state.selectedProjectId?.let { id ->
        state.projects.firstOrNull { it.id == id }?.name
    } ?: stringResource(R.string.dashboard_portfolio_expenditure)

    val animatedRatio by animateFloatAsState(
        targetValue = state.utilizationRatio.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 220f),
        label = "heroGaugeRatio"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        color = BlueprintHeroDeep,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.24f),
                    BlueprintHeroAccent.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.06f)
                )
            )
        ),
        shadowElevation = 12.dp
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_construction_hero_1795685687967),
                contentDescription = "Architectural construction banner",
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
                alpha = 0.16f
            )
            // 2026 Ambient Obsidian Mesh + Dual Specular Halos
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                BlueprintHeroDeep.copy(alpha = 0.96f),
                                BlueprintHeroNavy.copy(alpha = 0.86f),
                                BlueprintHeroSlate.copy(alpha = 0.76f)
                            )
                        )
                    )
                    .drawBehind {
                        // Top-right warm copper aura
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    BlueprintHeroAccent.copy(alpha = 0.34f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.92f, size.height * 0.08f),
                                radius = size.width * 0.56f
                            ),
                            radius = size.width * 0.56f,
                            center = Offset(size.width * 0.92f, size.height * 0.08f)
                        )
                        // Bottom-left blueprint cobalt aura
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    BlueprintHeroCobaltGlow.copy(alpha = 0.24f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.08f, size.height * 0.95f),
                                radius = size.width * 0.48f
                            ),
                            radius = size.width * 0.48f,
                            center = Offset(size.width * 0.08f, size.height * 0.95f)
                        )
                        // Subtle architectural blueprint grid overlay
                        val step = 36.dp.toPx()
                        var x = step
                        while (x < size.width) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.035f),
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = 1f
                            )
                            x += step
                        }
                        var y = step
                        while (y < size.height) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.035f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1f
                            )
                            y += step
                        }
                    }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (state.isOverBudget) Color(0xFFF87171) else BlueprintHeroAmber
                                        )
                                )
                                Text(
                                    text = activeScopeName.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.7.sp),
                                    color = Color(0xFFFED7AA),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = Formatters.formatCurrency(state.totalExpenses, state.currencyCode),
                            style = NumericDisplayStyle.copy(fontSize = 31.sp, lineHeight = 36.sp),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                R.string.dashboard_of_budget,
                                Formatters.formatCompactCurrency(state.totalBudget, state.currencyCode)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.70f)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    // Animated Dual-Glow Radial Utilization Gauge
                    Box(
                        modifier = Modifier.size(76.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val ringStart = if (state.isOverBudget) Color(0xFFEF4444) else BlueprintHeroAccent
                        val ringEnd = if (state.isOverBudget) Color(0xFFFCA5A5) else BlueprintHeroAmber
                        Canvas(modifier = Modifier.size(76.dp)) {
                            val stroke = 7.dp.toPx()
                            drawArc(
                                color = Color.White.copy(alpha = 0.12f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = stroke)
                            )
                            val sweep = (animatedRatio * 360f).coerceAtLeast(if (animatedRatio > 0f) 8f else 0f)
                            if (sweep > 0f) {
                                // Soft glow outer halo
                                drawArc(
                                    color = ringStart.copy(alpha = 0.30f),
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    style = Stroke(width = stroke + 5.dp.toPx(), cap = StrokeCap.Round)
                                )
                                drawArc(
                                    brush = Brush.sweepGradient(listOf(ringStart, ringEnd, ringStart)),
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${(state.utilizationRatio * 100f).toInt().coerceAtLeast(0)}%",
                                style = NumericMediumStyle.copy(fontSize = 15.sp),
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = stringResource(R.string.dashboard_used),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }
                }

                // Dual 2026 Luminous Pill CTAs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onAddExpense)
                            .testTag("dashboard_add_expense_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Transparent,
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(BlueprintHeroAccent, BlueprintHeroAmber)
                                    )
                                )
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.action_add_expense),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onCreateProject)
                            .testTag("dashboard_create_project_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.11f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddBusiness,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.action_new_project),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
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
}

@Composable
private fun TelemetryColumn(
    label: String,
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            style = NumericMediumStyle,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            maxLines = 1
        )
    }
}

@Composable
private fun CashflowBentoCard(
    title: String,
    amount: String,
    badgeText: String,
    accentColor: Color,
    badgeBg: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.78f)),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.10f), Color.Transparent),
                            center = Offset(size.width * 0.92f, size.height * 0.12f),
                            radius = size.width * 0.65f
                        ),
                        radius = size.width * 0.65f,
                        center = Offset(size.width * 0.92f, size.height * 0.12f)
                    )
                }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = accentColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.24f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(0.75.dp, accentColor.copy(alpha = 0.24f))
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = amount,
                    style = NumericMediumStyle.copy(fontSize = 18.sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickStudioTile(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 13.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.24f))
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                colors = listOf(accent.copy(alpha = 0.18f), accent.copy(alpha = 0.06f))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accent,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecentLedgerRow(
    detail: ExpenseWithDetails,
    currencyCode: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .testTag("recent_expense_${detail.expense.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CategorySquircleBadge(
            iconKey = detail.category?.iconKey ?: "",
            categoryName = detail.displayCategoryName,
            colorHex = detail.displayCategoryColor
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = detail.expense.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(
                    detail.displayCategoryName,
                    detail.project?.name,
                    Formatters.formatShortDate(detail.expense.expenseDateMillis)
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = Formatters.formatCurrency(detail.expense.totalAmount, currencyCode),
                style = NumericMediumStyle,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            PaymentStatusBadge(status = detail.expense.paymentStatus)
        }

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.size(18.dp)
        )
    }
}
