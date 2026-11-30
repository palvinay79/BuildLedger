package com.example.ui.expenses

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.CategoryEntity
import com.example.data.local.PaymentStatus
import com.example.domain.ai.ScannedReceiptItem
import com.example.domain.ai.ScannedReceiptResult
import com.example.domain.calculator.ExpenseCalculator
import com.example.domain.util.Formatters
import com.example.ui.components.DatePickerOutlinedField
import com.example.ui.components.DropdownSelectorField
import com.example.ui.theme.BlueprintHeroAccent
import com.example.ui.theme.BlueprintHeroNavy
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle
import java.io.File
import java.util.UUID
import kotlin.math.abs

@Composable
fun AiBillScannerCard(
    onCaptureWithCamera: () -> Unit,
    onPickBillFromGallery: () -> Unit,
    cameraNotice: String? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = BlueprintHeroNavy,
        shadowElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BlueprintHeroAccent.copy(alpha = 0.22f),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.DocumentScanner,
                            contentDescription = null,
                            tint = Color(0xFFFDBA74),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "AI Bill Scanner",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = BlueprintHeroAccent.copy(alpha = 0.28f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color(0xFFFDBA74),
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = "OCR",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFDBA74),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    Text(
                        text = "Snap a supplier bill to auto-fill vendor, bill date, tax & all line items.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCaptureWithCamera,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlueprintHeroAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .testTag("scan_receipt_camera_button")
                ) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Take Photo",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onPickBillFromGallery,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .testTag("scan_receipt_gallery_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Upload Bill",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!cameraNotice.isNullOrBlank()) {
                Text(
                    text = cameraNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFDE68A)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptScannerReviewSheet(
    scanState: ReceiptScanUiState,
    currencyCode: String,
    categories: List<CategoryEntity>,
    onRetryScan: (String) -> Unit,
    onFillForm: (ScannedReceiptResult) -> Unit,
    onConfirmAndSave: (ScannedReceiptResult) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        when (scanState) {
            ReceiptScanUiState.Idle -> Unit

            is ReceiptScanUiState.Scanning -> {
                ScanningProgressContent(
                    imagePath = scanState.imagePath,
                    onCancel = onDismiss
                )
            }

            is ReceiptScanUiState.Error -> {
                ScanErrorContent(
                    imagePath = scanState.imagePath,
                    message = scanState.message,
                    onRetry = { onRetryScan(scanState.imagePath) },
                    onDismiss = onDismiss
                )
            }

            is ReceiptScanUiState.ReviewReady -> {
                ReceiptReviewConfirmContent(
                    initialResult = scanState.result,
                    currencyCode = currencyCode,
                    categories = categories,
                    onRescan = { onRetryScan(scanState.result.imagePath) },
                    onFillForm = onFillForm,
                    onConfirmAndSave = onConfirmAndSave,
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@Composable
private fun ScanningProgressContent(
    imagePath: String,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsyncImage(
            model = File(imagePath),
            contentDescription = "Captured bill image",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
        )
        CircularProgressIndicator(
            modifier = Modifier.size(34.dp),
            strokeWidth = 3.dp
        )
        Text(
            text = "Scanning Supplier Bill with AI…",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Extracting supplier details, bill number, date, tax & every material line item.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onCancel) {
            Text("Cancel", maxLines = 1, softWrap = false)
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun ScanErrorContent(
    imagePath: String,
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(40.dp)
        )
        Text(
            text = "Could Not Read Bill",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(12.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
            ) {
                Text("Enter Manually", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            Button(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .testTag("retry_receipt_scan_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Retry Scan", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

private data class EditableScannedLine(
    val id: String,
    val materialName: String,
    val description: String,
    val qtyText: String,
    val unit: String,
    val rateText: String,
    val included: Boolean
) {
    val qty: Double get() = qtyText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val rate: Double get() = rateText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val lineTotal: Double get() = ExpenseCalculator.roundMoney(qty * rate)
}

@Composable
private fun ReceiptReviewConfirmContent(
    initialResult: ScannedReceiptResult,
    currencyCode: String,
    categories: List<CategoryEntity>,
    onRescan: () -> Unit,
    onFillForm: (ScannedReceiptResult) -> Unit,
    onConfirmAndSave: (ScannedReceiptResult) -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LocalSemanticColors.current

    var supplierName by remember(initialResult) { mutableStateOf(initialResult.supplierName) }
    var supplierContact by remember(initialResult) { mutableStateOf(initialResult.supplierContact) }
    var billNumber by remember(initialResult) { mutableStateOf(initialResult.billNumber) }
    var billDateMillis by remember(initialResult) {
        mutableLongStateOf(initialResult.billDateMillis ?: System.currentTimeMillis())
    }
    var selectedCategory by remember(initialResult, categories) {
        val matched = categories.firstOrNull {
            it.name.equals(initialResult.suggestedCategory, ignoreCase = true)
        }?.name ?: initialResult.suggestedCategory.ifBlank { categories.firstOrNull()?.name.orEmpty() }
        mutableStateOf(matched)
    }
    var taxPctText by remember(initialResult) {
        mutableStateOf(if (initialResult.taxPercentage > 0.0) cleanDecimal(initialResult.taxPercentage) else "")
    }
    var discountText by remember(initialResult) {
        mutableStateOf(if (initialResult.discountAmount > 0.0) cleanDecimal(initialResult.discountAmount) else "")
    }
    var transportText by remember(initialResult) {
        mutableStateOf(if (initialResult.transportationCharges > 0.0) cleanDecimal(initialResult.transportationCharges) else "")
    }
    var lines by remember(initialResult) {
        mutableStateOf(
            if (initialResult.items.isNotEmpty()) {
                initialResult.items.map { item ->
                    EditableScannedLine(
                        id = item.id,
                        materialName = item.materialName,
                        description = item.description,
                        qtyText = cleanDecimal(item.quantity),
                        unit = item.unit,
                        rateText = if (item.rate > 0.0) cleanDecimal(item.rate) else "",
                        included = item.included
                    )
                }
            } else {
                listOf(
                    EditableScannedLine(
                        id = UUID.randomUUID().toString(),
                        materialName = "",
                        description = "",
                        qtyText = "1",
                        unit = "Pieces",
                        rateText = "",
                        included = true
                    )
                )
            }
        )
    }

    val activeLines = lines.filter { it.included && it.materialName.isNotBlank() }
    val breakdown = ExpenseCalculator.calculate(
        lineTotals = activeLines.map { it.lineTotal },
        discount = discountText.toDoubleOrNull() ?: 0.0,
        taxPercentage = taxPctText.toDoubleOrNull() ?: 0.0,
        transportationCharges = transportText.toDoubleOrNull() ?: 0.0,
        paymentStatus = PaymentStatus.PAID,
        partialPaidInput = 0.0
    )

    fun buildReviewedResult(): ScannedReceiptResult = initialResult.copy(
        supplierName = supplierName.trim(),
        supplierContact = supplierContact.trim(),
        billNumber = billNumber.trim(),
        billDateMillis = billDateMillis,
        suggestedCategory = selectedCategory.trim(),
        items = lines.map { row ->
            ScannedReceiptItem(
                id = row.id,
                materialName = row.materialName.trim(),
                description = row.description.trim(),
                quantity = row.qty.coerceAtLeast(0.001),
                unit = row.unit,
                rate = row.rate,
                printedLineTotal = row.lineTotal,
                included = row.included
            )
        },
        discountAmount = discountText.toDoubleOrNull() ?: 0.0,
        taxPercentage = taxPctText.toDoubleOrNull() ?: 0.0,
        transportationCharges = transportText.toDoubleOrNull() ?: 0.0
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = File(initialResult.imagePath),
                contentDescription = "Scanned bill thumbnail",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Review Scanned Bill",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${activeLines.size} item${if (activeLines.size == 1) "" else "s"} ready · Edit any field before saving",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onRescan,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Rescan", maxLines = 1, softWrap = false)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Scrollable Review Form Body
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = supplierName,
                onValueChange = { supplierName = it },
                label = { Text("Supplier Name") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scan_review_supplier_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = billNumber,
                    onValueChange = { billNumber = it },
                    label = { Text("Bill / Inv No.") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("scan_review_bill_no_input")
                )
                DatePickerOutlinedField(
                    label = "Bill Date",
                    dateMillis = billDateMillis,
                    onDateSelected = { billDateMillis = it },
                    modifier = Modifier.weight(1f)
                )
            }

            if (categories.isNotEmpty()) {
                DropdownSelectorField(
                    label = "Category",
                    selectedLabel = selectedCategory.ifBlank { categories.first().name },
                    options = categories.map { it.name },
                    optionLabel = { it },
                    onOptionSelected = { selectedCategory = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Line items header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Extracted Items (${lines.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        lines = lines + EditableScannedLine(
                            id = UUID.randomUUID().toString(),
                            materialName = "",
                            description = "",
                            qtyText = "1",
                            unit = "Pieces",
                            rateText = "",
                            included = true
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Add Row", maxLines = 1, softWrap = false)
                }
            }

            lines.forEachIndexed { idx, row ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (row.included) {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f)
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Checkbox(
                                checked = row.included,
                                onCheckedChange = { checked ->
                                    lines = lines.toMutableList().also { it[idx] = row.copy(included = checked) }
                                },
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Item #${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = Formatters.formatCurrency(row.lineTotal, currencyCode),
                                style = NumericSmallStyle,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (lines.size > 1) {
                                IconButton(
                                    onClick = {
                                        lines = lines.filterIndexed { i, _ -> i != idx }
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Remove scanned item",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = row.materialName,
                            onValueChange = { v ->
                                lines = lines.toMutableList().also { it[idx] = row.copy(materialName = v) }
                            },
                            label = { Text("Material / Item Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = row.qtyText,
                                onValueChange = { v ->
                                    if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,3}$"))) {
                                        lines = lines.toMutableList().also { it[idx] = row.copy(qtyText = v) }
                                    }
                                },
                                label = { Text("Qty") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(0.75f)
                            )
                            DropdownSelectorField(
                                label = "Unit",
                                selectedLabel = row.unit,
                                options = Formatters.measurementUnits,
                                optionLabel = { it },
                                onOptionSelected = { u ->
                                    lines = lines.toMutableList().also { it[idx] = row.copy(unit = u) }
                                },
                                modifier = Modifier.weight(0.95f)
                            )
                            OutlinedTextField(
                                value = row.rateText,
                                onValueChange = { v ->
                                    if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                        lines = lines.toMutableList().also { it[idx] = row.copy(rateText = v) }
                                    }
                                },
                                label = { Text("Rate") },
                                prefix = { Text(Formatters.symbolFor(currencyCode).trim()) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.1f)
                            )
                        }
                    }
                }
            }

            // Tax, Discount & Transport row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = taxPctText,
                    onValueChange = { v ->
                        if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,2}$"))) taxPctText = v
                    },
                    label = { Text("Tax %") },
                    suffix = { Text("%") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(0.85f)
                )
                OutlinedTextField(
                    value = discountText,
                    onValueChange = { v ->
                        if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,2}$"))) discountText = v
                    },
                    label = { Text("Discount") },
                    prefix = { Text(Formatters.symbolFor(currencyCode).trim()) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = transportText,
                    onValueChange = { v ->
                        if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,2}$"))) transportText = v
                    },
                    label = { Text("Transport") },
                    prefix = { Text(Formatters.symbolFor(currencyCode).trim()) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            // Totals verification card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ReviewAmountRow("Items Subtotal", Formatters.formatCurrency(breakdown.subtotal, currencyCode))
                    if (breakdown.taxAmount > 0.0 || initialResult.printedTaxAmount > 0.0) {
                        ReviewAmountRow(
                            "Tax (${Formatters.formatNumber(breakdown.taxPercentage)}%)",
                            Formatters.formatCurrency(breakdown.taxAmount, currencyCode)
                        )
                    }
                    if (breakdown.discount > 0.0) {
                        ReviewAmountRow("Discount", "- ${Formatters.formatCurrency(breakdown.discount, currencyCode)}")
                    }
                    if (breakdown.transportationCharges > 0.0) {
                        ReviewAmountRow("Transport", Formatters.formatCurrency(breakdown.transportationCharges, currencyCode))
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 3.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Calculated Total",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = Formatters.formatCurrency(breakdown.grandTotal, currencyCode),
                            style = NumericMediumStyle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (initialResult.printedTotalAmount > 0.0) {
                        val diff = abs(breakdown.grandTotal - initialResult.printedTotalAmount)
                        val matches = diff <= 1.0
                        Text(
                            text = if (matches) {
                                "Matches printed bill total (${Formatters.formatCurrency(initialResult.printedTotalAmount, currencyCode)})"
                            } else {
                                "Printed bill total: ${Formatters.formatCurrency(initialResult.printedTotalAmount, currencyCode)} — check rates or tax above"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (matches) semantic.paid else semantic.partial
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Sticky Confirmation Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { onFillForm(buildReviewedResult()) },
                enabled = activeLines.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("scan_apply_to_form_button")
            ) {
                Text(
                    text = "Fill Form",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = { onConfirmAndSave(buildReviewedResult()) },
                enabled = activeLines.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1.15f)
                    .heightIn(min = 48.dp)
                    .testTag("scan_confirm_save_button")
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Confirm & Save",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun ReviewAmountRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = NumericSmallStyle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun cleanDecimal(value: Double): String {
    return value.toBigDecimal().stripTrailingZeros().toPlainString()
}
