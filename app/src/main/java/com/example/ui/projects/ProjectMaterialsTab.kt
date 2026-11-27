package com.example.ui.projects

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.MaterialItemEntity
import com.example.data.local.MaterialTxType
import com.example.domain.calculator.MaterialStockSummary
import com.example.domain.calculator.SiteInventoryOverview
import com.example.domain.util.Formatters
import com.example.ui.components.CategoryIcons
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ModernPillChip
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle

private enum class InventoryFilter(val label: String) {
    ALL("All Materials"),
    IN_STOCK("In Stock"),
    LOW_STOCK("Low Stock")
}

@Composable
fun ProjectMaterialsTab(
    projectId: Long,
    currencyCode: String,
    viewModel: SiteManagementViewModel,
    onNotify: (String) -> Unit = {}
) {
    LaunchedEffect(projectId) {
        viewModel.ensureStarterMaterials(projectId)
    }

    val inventoryFlow = remember(projectId) { viewModel.observeInventory(projectId) }
    val overview by inventoryFlow.collectAsStateWithLifecycle()

    var selectedFilter by remember { mutableStateOf(InventoryFilter.ALL) }
    var showAddMaterialDialog by remember { mutableStateOf(false) }
    var editingMaterial by remember { mutableStateOf<MaterialItemEntity?>(null) }
    var stockTxTarget by remember { mutableStateOf<Pair<MaterialStockSummary, String>?>(null) }
    var historyMaterialId by remember { mutableStateOf<Long?>(null) }
    var deleteMaterialTarget by remember { mutableStateOf<MaterialItemEntity?>(null) }

    val filteredItems = remember(overview.items, selectedFilter) {
        when (selectedFilter) {
            InventoryFilter.ALL -> overview.items
            InventoryFilter.IN_STOCK -> overview.items.filter { it.currentStock > 0.0 }
            InventoryFilter.LOW_STOCK -> overview.items.filter { it.isLowStock || (it.totalPurchased > 0.0 && it.currentStock <= 0.0) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InventoryObsidianSummaryCard(
                overview = overview,
                currencyCode = currencyCode,
                onAddMaterial = { showAddMaterialDialog = true }
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InventoryFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        InventoryFilter.ALL -> overview.items.size
                        InventoryFilter.IN_STOCK -> overview.items.count { it.currentStock > 0.0 }
                        InventoryFilter.LOW_STOCK -> overview.lowStockCount
                    }
                    ModernPillChip(
                        label = "${filter.label} ($count)",
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        modifier = Modifier.testTag("materials_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        if (filteredItems.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (overview.items.isEmpty()) "No Materials Tracked" else "No Matching Materials",
                    body = if (overview.items.isEmpty()) {
                        "Add site materials like Cement, Steel, Sand, Bricks, or Tiles to monitor purchases, usage, and available on-site stock."
                    } else {
                        "No materials match this filter right now. Tap '+ Purchase' on any item to record incoming stock."
                    },
                    showIllustration = false,
                    actionLabel = if (overview.items.isEmpty()) "Add Material" else "Show All",
                    onAction = {
                        if (overview.items.isEmpty()) {
                            showAddMaterialDialog = true
                        } else {
                            selectedFilter = InventoryFilter.ALL
                        }
                    }
                )
            }
        } else {
            items(filteredItems, key = { it.material.id }) { summary ->
                MaterialStockCard(
                    summary = summary,
                    currencyCode = currencyCode,
                    onPurchase = { stockTxTarget = summary to MaterialTxType.PURCHASE },
                    onConsume = { stockTxTarget = summary to MaterialTxType.CONSUME },
                    onViewHistory = { historyMaterialId = summary.material.id },
                    onEdit = { editingMaterial = summary.material },
                    onDelete = { deleteMaterialTarget = summary.material }
                )
            }
        }
    }

    if (showAddMaterialDialog || editingMaterial != null) {
        AddOrEditMaterialDialog(
            projectId = projectId,
            editing = editingMaterial,
            currencyCode = currencyCode,
            onSave = { payload ->
                viewModel.saveMaterial(
                    item = payload.item,
                    initialQuantity = payload.initialQuantity,
                    addToExpense = payload.addToExpense,
                    paymentStatus = payload.paymentStatus,
                    paymentMethod = payload.paymentMethod,
                    purchaseDateMillis = payload.purchaseDateMillis
                ) {
                    if (payload.addToExpense) {
                        onNotify("${payload.item.name} added to inventory & project expenses")
                    }
                }
                showAddMaterialDialog = false
                editingMaterial = null
            },
            onDismiss = {
                showAddMaterialDialog = false
                editingMaterial = null
            }
        )
    }

    stockTxTarget?.let { (summary, txType) ->
        StockTransactionDialog(
            summary = summary,
            txType = txType,
            currencyCode = currencyCode,
            onSubmit = { payload ->
                if (txType == MaterialTxType.PURCHASE) {
                    viewModel.recordMaterialPurchase(
                        materialId = summary.material.id,
                        projectId = projectId,
                        quantity = payload.quantity,
                        unitPrice = payload.unitPrice,
                        supplierName = payload.supplier,
                        dateMillis = payload.dateMillis,
                        notes = payload.notes,
                        addToExpense = payload.addToExpense,
                        paymentStatus = payload.paymentStatus,
                        paymentMethod = payload.paymentMethod
                    ) {
                        if (payload.addToExpense) {
                            onNotify("${summary.material.name} purchase added to project expenses")
                        }
                    }
                } else {
                    viewModel.recordMaterialConsumption(
                        materialId = summary.material.id,
                        projectId = projectId,
                        quantity = payload.quantity,
                        dateMillis = payload.dateMillis,
                        notes = payload.notes
                    )
                }
                stockTxTarget = null
            },
            onDismiss = { stockTxTarget = null }
        )
    }

    historyMaterialId?.let { targetId ->
        val liveSummary = overview.items.firstOrNull { it.material.id == targetId }
        if (liveSummary != null) {
            MaterialHistorySheet(
                summary = liveSummary,
                currencyCode = currencyCode,
                onDeleteTransaction = { txId -> viewModel.deleteMaterialTransaction(txId) },
                onDismiss = { historyMaterialId = null }
            )
        }
    }

    deleteMaterialTarget?.let { item ->
        ConfirmActionDialog(
            title = "Delete ${item.name}?",
            message = "Remove \"${item.name}\" and all its purchase & consumption logs from this project?",
            confirmLabel = "Delete",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteMaterial(item.id)
                deleteMaterialTarget = null
            },
            onDismiss = { deleteMaterialTarget = null }
        )
    }
}

@Composable
private fun InventoryObsidianSummaryCard(
    overview: SiteInventoryOverview,
    currencyCode: String,
    onAddMaterial: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.Transparent,
        shadowElevation = 4.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF151C28), Color(0xFF1E293B), Color(0xFF28221D))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Inventory2,
                            contentDescription = null,
                            tint = Color(0xFFFB923C),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "ON-SITE MATERIAL STOCK",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        onClick = onAddMaterial,
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFFEA580C),
                        modifier = Modifier.testTag("add_material_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Add material",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Add Material",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Est. Remaining Stock Value",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                    Text(
                        text = Formatters.formatCurrency(overview.estimatedStockValue, currencyCode),
                        style = NumericDisplayStyle,
                        color = Color.White
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DarkStatPill(
                        label = "Total Purchased",
                        value = Formatters.formatCompactCurrency(overview.totalPurchaseSpend, currencyCode),
                        accent = Color(0xFF34D399),
                        modifier = Modifier.weight(1f)
                    )
                    DarkStatPill(
                        label = "Tracked",
                        value = "${overview.totalMaterialsCount} items",
                        accent = Color(0xFF60A5FA),
                        modifier = Modifier.weight(0.75f)
                    )
                    DarkStatPill(
                        label = "Low Stock",
                        value = "${overview.lowStockCount}",
                        accent = if (overview.lowStockCount > 0) Color(0xFFF87171) else Color(0xFF94A3B8),
                        modifier = Modifier.weight(0.7f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = NumericSmallStyle,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MaterialStockCard(
    summary: MaterialStockSummary,
    currencyCode: String,
    onPurchase: () -> Unit,
    onConsume: () -> Unit,
    onViewHistory: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    var menuExpanded by remember { mutableStateOf(false) }
    val material = summary.material
    val accentColor = materialAccentColor(material.iconKey)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("material_card_${material.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            if (summary.isLowStock) semantic.unpaid.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        ),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = CategoryIcons.forKey(material.iconKey, material.name),
                        contentDescription = material.name,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = material.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Text(
                                text = material.unit,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (material.defaultSupplier.isNotBlank() || summary.averageUnitPrice > 0.0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (material.defaultSupplier.isNotBlank()) {
                                Icon(
                                    imageVector = Icons.Filled.Storefront,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            val sub = buildList {
                                if (material.defaultSupplier.isNotBlank()) add(material.defaultSupplier)
                                if (summary.averageUnitPrice > 0.0) {
                                    add("${Formatters.formatCurrency(summary.averageUnitPrice, currencyCode)}/${material.unit}")
                                }
                            }.joinToString(" · ")
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = "Tap + Purchase to log incoming stock",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = Formatters.formatNumber(summary.currentStock),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = when {
                            summary.currentStock < 0.0 || summary.isLowStock -> semantic.unpaid
                            summary.currentStock > 0.0 -> semantic.paid
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(
                        text = "in stock",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Material options"
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("History (${summary.transactions.size})") },
                            leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onViewHistory()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Material") },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            if (summary.isLowStock) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = semantic.unpaidContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = semantic.unpaid,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Low stock alert: below ${Formatters.formatNumber(material.lowStockThreshold)} ${material.unit}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = semantic.unpaid
                        )
                    }
                }
            }

            // Stock level visual bar + Purchased / Consumed metrics
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    if (summary.remainingRatio > 0.005f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(summary.remainingRatio)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (summary.isLowStock) semantic.unpaid else accentColor
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Purchased: ${Formatters.formatNumber(summary.totalPurchased)} ${material.unit}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Consumed: ${Formatters.formatNumber(summary.totalConsumed)} ${material.unit}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Action Buttons: + Purchase | - Use | History
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPurchase,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("material_purchase_${material.id}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Purchase",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onConsume,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("material_consume_${material.id}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Filled.Remove, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Consume",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onViewHistory,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("material_history_${material.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = "View stock history",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun materialAccentColor(iconKey: String): Color = when (iconKey.lowercase()) {
    "cement" -> Color(0xFF546E7A)
    "steel" -> Color(0xFF2B5B84)
    "sand" -> Color(0xFFD97706)
    "bricks" -> Color(0xFFC8521D)
    "flooring" -> Color(0xFF7C3AED)
    "gravel" -> Color(0xFF6B7280)
    "paint" -> Color(0xFF9333EA)
    "woodwork" -> Color(0xFFA16207)
    else -> Color(0xFF0F766E)
}
