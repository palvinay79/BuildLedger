package com.example.ui.projects

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.MaterialItemEntity
import com.example.data.local.MaterialTxType
import com.example.data.local.PaymentStatus
import com.example.domain.calculator.MaterialStockSummary
import com.example.domain.util.Formatters
import com.example.ui.components.DatePickerOutlinedField
import com.example.ui.components.DropdownSelectorField
import com.example.ui.components.ModernPillChip
import com.example.ui.components.ModernSegmentedControl
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericMediumStyle

private data class MaterialPreset(
    val name: String,
    val unit: String,
    val iconKey: String,
    val lowThreshold: String
)

private val QuickMaterialPresets = listOf(
    MaterialPreset("Cement", "Bags", "cement", "20"),
    MaterialPreset("Steel", "Kg", "steel", "200"),
    MaterialPreset("Sand", "CFT", "sand", "100"),
    MaterialPreset("Bricks", "Pieces", "bricks", "500"),
    MaterialPreset("Tiles", "Sq.Ft", "flooring", "100"),
    MaterialPreset("Gravel", "CFT", "gravel", "100"),
    MaterialPreset("Paint", "Liters", "paint", "20"),
    MaterialPreset("Plywood", "Sheets", "woodwork", "10")
)

private val InventoryUnits = listOf(
    "Bags", "Kg", "CFT", "Pieces", "Sq.Ft", "Tons", "Cu.M", "Sq.M", "Liters", "Sheets", "Boxes", "Bundle", "Trips"
)

data class MaterialSavePayload(
    val item: MaterialItemEntity,
    val initialQuantity: Double = 0.0,
    val addToExpense: Boolean = false,
    val paymentStatus: String = PaymentStatus.PAID,
    val paymentMethod: String = "Cash",
    val purchaseDateMillis: Long = System.currentTimeMillis()
)

data class StockTxPayload(
    val quantity: Double,
    val unitPrice: Double,
    val supplier: String,
    val dateMillis: Long,
    val notes: String,
    val addToExpense: Boolean = false,
    val paymentStatus: String = PaymentStatus.PAID,
    val paymentMethod: String = "Cash"
)

@Composable
fun AddOrEditMaterialDialog(
    projectId: Long,
    editing: MaterialItemEntity?,
    currencyCode: String,
    onSave: (MaterialSavePayload) -> Unit,
    onDismiss: () -> Unit
) {
    val isNew = editing == null
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var unit by remember(editing) { mutableStateOf(editing?.unit ?: "Bags") }
    var iconKey by remember(editing) { mutableStateOf(editing?.iconKey ?: "misc") }
    var lowThreshold by remember(editing) {
        mutableStateOf(
            if (editing != null && editing.lowStockThreshold > 0.0) Formatters.formatNumber(editing.lowStockThreshold) else ""
        )
    }
    var openingQuantity by remember(editing) { mutableStateOf("") }
    var defaultSupplier by remember(editing) { mutableStateOf(editing?.defaultSupplier.orEmpty()) }
    var defaultUnitPrice by remember(editing) {
        mutableStateOf(
            if (editing != null && editing.lastUnitPrice > 0.0) Formatters.formatNumber(editing.lastUnitPrice) else ""
        )
    }
    var addToExpense by remember(editing) { mutableStateOf(false) }
    var paymentStatus by remember(editing) { mutableStateOf(PaymentStatus.PAID) }
    var paymentMethod by remember(editing) { mutableStateOf(Formatters.paymentMethods.first()) }
    var purchaseDateMillis by remember(editing) { mutableLongStateOf(System.currentTimeMillis()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val parsedQty = openingQuantity.toDoubleOrNull() ?: 0.0
    val parsedRate = defaultUnitPrice.toDoubleOrNull() ?: 0.0
    val initialTotalCost = parsedQty * parsedRate

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isNew) "Add Site Material" else "Edit Material",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isNew) {
                    Text(
                        text = "Quick Presets",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickMaterialPresets.forEach { preset ->
                            ModernPillChip(
                                label = "${preset.name} (${preset.unit})",
                                selected = name.equals(preset.name, ignoreCase = true),
                                onClick = {
                                    name = preset.name
                                    unit = preset.unit
                                    iconKey = preset.iconKey
                                    lowThreshold = preset.lowThreshold
                                    errorText = null
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorText = null
                    },
                    label = { Text("Material Name *") },
                    placeholder = { Text("e.g. Cement, TMT Steel, River Sand") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("material_name_input")
                )

                DropdownSelectorField(
                    label = "Measurement Unit",
                    selectedLabel = unit,
                    options = InventoryUnits,
                    optionLabel = { it },
                    onOptionSelected = { unit = it },
                    modifier = Modifier.fillMaxWidth()
                )

                if (isNew) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = openingQuantity,
                            onValueChange = {
                                openingQuantity = it.filter { c -> c.isDigit() || c == '.' }
                                errorText = null
                            },
                            label = { Text("Opening Qty ($unit)") },
                            placeholder = { Text("e.g. 50") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("material_opening_qty_input")
                        )
                        OutlinedTextField(
                            value = defaultUnitPrice,
                            onValueChange = {
                                defaultUnitPrice = it.filter { c -> c.isDigit() || c == '.' }
                                errorText = null
                            },
                            label = { Text("Unit Rate (${Formatters.symbolFor(currencyCode).trim()})") },
                            placeholder = { Text("0.00") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("material_unit_rate_input")
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = defaultUnitPrice,
                        onValueChange = { defaultUnitPrice = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Unit Rate (${Formatters.symbolFor(currencyCode).trim()})") },
                        placeholder = { Text("0.00") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = lowThreshold,
                        onValueChange = { lowThreshold = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Low Alert ($unit)") },
                        placeholder = { Text("e.g. 20") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = defaultSupplier,
                        onValueChange = { defaultSupplier = it },
                        label = { Text("Supplier") },
                        placeholder = { Text("Optional") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (isNew) {
                    AddToExpenseCheckboxSection(
                        checked = addToExpense,
                        onCheckedChange = {
                            addToExpense = it
                            errorText = null
                        },
                        totalCost = initialTotalCost,
                        currencyCode = currencyCode,
                        paymentStatus = paymentStatus,
                        onPaymentStatusChange = { paymentStatus = it },
                        paymentMethod = paymentMethod,
                        onPaymentMethodChange = { paymentMethod = it },
                        checkboxTestTag = "add_material_to_expense_checkbox"
                    )
                    if (addToExpense) {
                        DatePickerOutlinedField(
                            label = "Purchase Date",
                            dateMillis = purchaseDateMillis,
                            onDateSelected = { purchaseDateMillis = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isEmpty()) {
                        errorText = "Enter a material name"
                        return@Button
                    }
                    if (isNew && addToExpense && (parsedQty <= 0.0 || parsedRate <= 0.0)) {
                        errorText = "Enter Opening Qty and Unit Rate to add to project expenses"
                        return@Button
                    }
                    val resolvedIcon = if (iconKey == "misc") inferIconKey(trimmed) else iconKey
                    val item = (editing ?: MaterialItemEntity(
                        projectId = projectId,
                        name = trimmed,
                        unit = unit
                    )).copy(
                        name = trimmed,
                        unit = unit,
                        iconKey = resolvedIcon,
                        lowStockThreshold = lowThreshold.toDoubleOrNull() ?: 0.0,
                        defaultSupplier = defaultSupplier.trim(),
                        lastUnitPrice = parsedRate
                    )
                    onSave(
                        MaterialSavePayload(
                            item = item,
                            initialQuantity = if (isNew) parsedQty else 0.0,
                            addToExpense = isNew && addToExpense,
                            paymentStatus = paymentStatus,
                            paymentMethod = paymentMethod,
                            purchaseDateMillis = purchaseDateMillis
                        )
                    )
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("save_material_button")
            ) {
                Text(
                    text = if (isNew) "Add Material" else "Save",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun StockTransactionDialog(
    summary: MaterialStockSummary,
    txType: String,
    currencyCode: String,
    onSubmit: (StockTxPayload) -> Unit,
    onDismiss: () -> Unit
) {
    val isPurchase = txType == MaterialTxType.PURCHASE
    val semantic = LocalSemanticColors.current
    var quantityText by remember { mutableStateOf("") }
    var unitPriceText by remember {
        mutableStateOf(
            if (isPurchase && summary.material.lastUnitPrice > 0.0) {
                Formatters.formatNumber(summary.material.lastUnitPrice)
            } else ""
        )
    }
    var supplierText by remember { mutableStateOf(if (isPurchase) summary.material.defaultSupplier else "") }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var notes by remember { mutableStateOf("") }
    var addToExpense by remember { mutableStateOf(isPurchase) }
    var paymentStatus by remember { mutableStateOf(PaymentStatus.PAID) }
    var paymentMethod by remember { mutableStateOf(Formatters.paymentMethods.first()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val parsedQty = quantityText.toDoubleOrNull() ?: 0.0
    val parsedPrice = unitPriceText.toDoubleOrNull() ?: 0.0
    val totalPurchaseCost = parsedQty * parsedPrice
    val exceedsCurrentStock = !isPurchase && parsedQty > summary.currentStock + 0.0001

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isPurchase) {
                    "Purchase ${summary.material.name}"
                } else {
                    "Consume ${summary.material.name}"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Current On-Site Stock",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${Formatters.formatNumber(summary.currentStock)} ${summary.material.unit}",
                            style = NumericMediumStyle,
                            fontWeight = FontWeight.Bold,
                            color = if (summary.currentStock <= 0.0) semantic.unpaid else semantic.paid,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                OutlinedTextField(
                    value = quantityText,
                    onValueChange = {
                        quantityText = it.filter { c -> c.isDigit() || c == '.' }
                        errorText = null
                    },
                    label = { Text("Quantity (${summary.material.unit}) *") },
                    placeholder = { Text(if (isPurchase) "e.g. 50" else "e.g. 12") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stock_tx_quantity_input")
                )

                if (exceedsCurrentStock) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.partialContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = semantic.partial,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Usage exceeds tracked stock (${Formatters.formatNumber(summary.currentStock)} ${summary.material.unit}).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (isPurchase) {
                    OutlinedTextField(
                        value = unitPriceText,
                        onValueChange = {
                            unitPriceText = it.filter { c -> c.isDigit() || c == '.' }
                            errorText = null
                        },
                        label = { Text("Purchase Price per ${summary.material.unit} (${Formatters.symbolFor(currencyCode).trim()})") },
                        placeholder = { Text("0.00") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stock_tx_price_input")
                    )

                    if (totalPurchaseCost > 0.0) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Total Purchase Value",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = Formatters.formatCurrency(totalPurchaseCost, currencyCode),
                                    style = NumericMediumStyle,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = supplierText,
                        onValueChange = { supplierText = it },
                        label = { Text("Supplier Name") },
                        placeholder = { Text("e.g. Apex Cement Distributors") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stock_tx_supplier_input")
                    )

                    AddToExpenseCheckboxSection(
                        checked = addToExpense,
                        onCheckedChange = {
                            addToExpense = it
                            errorText = null
                        },
                        totalCost = totalPurchaseCost,
                        currencyCode = currencyCode,
                        paymentStatus = paymentStatus,
                        onPaymentStatusChange = { paymentStatus = it },
                        paymentMethod = paymentMethod,
                        onPaymentMethodChange = { paymentMethod = it },
                        checkboxTestTag = "purchase_to_expense_checkbox"
                    )
                }

                DatePickerOutlinedField(
                    label = if (isPurchase) "Purchase Date" else "Consumption Date",
                    dateMillis = dateMillis,
                    onDateSelected = { dateMillis = it },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(if (isPurchase) "Delivery / Bill Note" else "Site Usage Note") },
                    placeholder = {
                        Text(if (isPurchase) "e.g. Challan #412, Site Gate 1" else "e.g. First floor column casting")
                    },
                    maxLines = 2,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = quantityText.toDoubleOrNull()
                    if (qty == null || qty <= 0.0) {
                        errorText = "Enter a quantity greater than 0"
                        return@Button
                    }
                    if (isPurchase && addToExpense && parsedPrice <= 0.0) {
                        errorText = "Enter a purchase price or uncheck 'Add to project expenses'"
                        return@Button
                    }
                    onSubmit(
                        StockTxPayload(
                            quantity = qty,
                            unitPrice = parsedPrice,
                            supplier = supplierText.trim(),
                            dateMillis = dateMillis,
                            notes = notes.trim(),
                            addToExpense = isPurchase && addToExpense,
                            paymentStatus = paymentStatus,
                            paymentMethod = paymentMethod
                        )
                    )
                },
                colors = if (isPurchase) {
                    ButtonDefaults.buttonColors()
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = semantic.partial,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("stock_tx_submit_button")
            ) {
                Text(
                    text = if (isPurchase) "Add Stock" else "Log Usage",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun AddToExpenseCheckboxSection(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    totalCost: Double,
    currencyCode: String,
    paymentStatus: String,
    onPaymentStatusChange: (String) -> Unit,
    paymentMethod: String,
    onPaymentMethodChange: (String) -> Unit,
    checkboxTestTag: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (checked) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            1.dp,
            if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onCheckedChange(!checked) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.testTag(checkboxTestTag)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Add to project expenses",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (checked && totalCost > 0.0) {
                            "Will log ${Formatters.formatCurrency(totalCost, currencyCode)} to this project's expense list"
                        } else {
                            "Automatically record this purchase in this project's expenses"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (checked) {
                ModernSegmentedControl(
                    items = listOf(PaymentStatus.PAID, PaymentStatus.UNPAID),
                    selectedItem = paymentStatus,
                    itemLabel = { PaymentStatus.label(it) },
                    onItemSelected = onPaymentStatusChange
                )

                DropdownSelectorField(
                    label = "Payment Method",
                    selectedLabel = paymentMethod,
                    options = Formatters.paymentMethods,
                    optionLabel = { it },
                    onOptionSelected = onPaymentMethodChange,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialHistorySheet(
    summary: MaterialStockSummary,
    currencyCode: String,
    onDeleteTransaction: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${summary.material.name} Ledger",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Current Stock: ${Formatters.formatNumber(summary.currentStock)} ${summary.material.unit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${summary.transactions.size} entries",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (summary.transactions.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No purchases or consumption logged for ${summary.material.name} yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(summary.transactions, key = { it.id }) { tx ->
                        val isPurchase = tx.type == MaterialTxType.PURCHASE
                        val accent = if (isPurchase) semantic.paid else semantic.partial
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = accent.copy(alpha = 0.14f),
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPurchase) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
                                        contentDescription = MaterialTxType.label(tx.type),
                                        tint = accent,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "${if (isPurchase) "+" else "-"}${Formatters.formatNumber(tx.quantity)} ${summary.material.unit}",
                                        style = NumericMediumStyle,
                                        fontWeight = FontWeight.Bold,
                                        color = accent
                                    )
                                    val meta = buildList {
                                        add(Formatters.formatDate(tx.transactionDateMillis))
                                        if (tx.supplierName.isNotBlank()) add(tx.supplierName)
                                        if (isPurchase && tx.unitPrice > 0.0) {
                                            add("${Formatters.formatCurrency(tx.unitPrice, currencyCode)}/${summary.material.unit}")
                                        }
                                    }.joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (tx.notes.isNotBlank()) {
                                        Text(
                                            text = tx.notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                if (isPurchase && tx.totalCost > 0.0) {
                                    Text(
                                        text = Formatters.formatCompactCurrency(tx.totalCost, currencyCode),
                                        style = NumericMediumStyle,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteTransaction(tx.id) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete transaction",
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

private fun inferIconKey(name: String): String {
    val lower = name.lowercase()
    return when {
        lower.contains("cement") -> "cement"
        lower.contains("steel") || lower.contains("iron") || lower.contains("rebar") -> "steel"
        lower.contains("sand") -> "sand"
        lower.contains("brick") || lower.contains("block") -> "bricks"
        lower.contains("tile") || lower.contains("marble") || lower.contains("granite") -> "flooring"
        lower.contains("gravel") || lower.contains("aggregate") -> "gravel"
        lower.contains("paint") -> "paint"
        lower.contains("wood") || lower.contains("ply") -> "woodwork"
        lower.contains("pipe") || lower.contains("plumb") -> "plumbing"
        lower.contains("wire") || lower.contains("cable") -> "electrical"
        else -> "misc"
    }
}
