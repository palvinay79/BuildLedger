package com.example.ui.expenses

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.core.content.ContextCompat
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.PaymentStatus
import com.example.domain.calculator.ExpenseLineDraft
import com.example.domain.util.Formatters
import com.example.domain.util.ReceiptFileHelper
import com.example.ui.components.DatePickerOutlinedField
import com.example.ui.components.DropdownSelectorField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ModernSegmentedControl
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseFormScreen(
    expenseId: Long?,
    preselectedProjectId: Long?,
    activeCurrencyCode: String = "USD",
    viewModel: ExpensesViewModel,
    onNavigateBack: () -> Unit,
    onCreateProject: () -> Unit,
    onExpenseSaved: (Long) -> Unit
) {
    val context = LocalContext.current
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val suppliers by viewModel.suppliers.collectAsStateWithLifecycle()
    val receiptScanState by viewModel.receiptScanState.collectAsStateWithLifecycle()
    val semantic = LocalSemanticColors.current

    var form by remember { mutableStateOf(ExpenseFormState()) }
    var initialized by remember(expenseId, preselectedProjectId) { mutableStateOf(false) }
    var showCategoryManager by remember { mutableStateOf(false) }
    var pendingCameraPath by remember { mutableStateOf<String?>(null) }
    var cameraNotice by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { viewModel.clearReceiptScan() }
    }

    LaunchedEffect(expenseId, preselectedProjectId, projects.size, categories.size) {
        if (!initialized && (projects.isNotEmpty() || expenseId != null) && categories.isNotEmpty()) {
            form = viewModel.loadFormState(
                expenseId = expenseId,
                preselectedProjectId = preselectedProjectId,
                availableProjects = projects,
                availableCategories = categories
            )
            initialized = true
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val copiedPath = ReceiptFileHelper.copyUriToInternalStorage(context, uri)
            if (copiedPath != null) {
                form = form.copy(receiptImagePath = copiedPath)
            }
        }
    }

    val scanGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            cameraNotice = null
            val copiedPath = ReceiptFileHelper.copyUriToInternalStorage(context, uri)
            if (copiedPath != null) {
                form = form.copy(receiptImagePath = copiedPath)
                viewModel.scanReceiptImage(copiedPath, categories)
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedPath = pendingCameraPath
        pendingCameraPath = null
        if (success && capturedPath != null) {
            cameraNotice = null
            form = form.copy(receiptImagePath = capturedPath)
            viewModel.scanReceiptImage(capturedPath, categories)
        } else if (capturedPath != null) {
            runCatching { File(capturedPath).delete() }
        }
    }

    fun launchCameraCapture() {
        val target = ReceiptFileHelper.createCameraCaptureTarget(context)
        if (target == null) {
            cameraNotice = "Could not prepare camera storage. Try Upload Bill instead."
            return
        }
        val (file, uri) = target
        pendingCameraPath = file.absolutePath
        runCatching {
            takePictureLauncher.launch(uri)
        }.onFailure {
            pendingCameraPath = null
            runCatching { file.delete() }
            cameraNotice = "Camera unavailable on this device. Use Upload Bill instead."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraNotice = null
            launchCameraCapture()
        } else {
            cameraNotice = "Camera permission denied. You can still scan using Upload Bill."
        }
    }

    fun requestCameraAndScan() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            launchCameraCapture()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val selectedProject = projects.firstOrNull { it.id == form.projectId }
    val currency = activeCurrencyCode.trim().uppercase().ifBlank { "USD" }
    val isEditing = expenseId != null && expenseId > 0L
    val breakdown = form.breakdown

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isEditing) stringResource(R.string.expense_edit_title) else stringResource(R.string.expense_record_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        if (projects.isEmpty() && !isEditing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateCard(
                    title = stringResource(R.string.empty_projects_title),
                    body = stringResource(R.string.dashboard_create_project_first_msg),
                    actionLabel = stringResource(R.string.action_create_project),
                    onAction = onCreateProject
                )
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // AI Receipt / Bill Scanner Banner
                AiBillScannerCard(
                    onCaptureWithCamera = { requestCameraAndScan() },
                    onPickBillFromGallery = {
                        scanGalleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    cameraNotice = cameraNotice
                )

                // Section 1: Project, Date & Category
                Text(
                    text = stringResource(R.string.expense_classification),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                DropdownSelectorField(
                    label = stringResource(R.string.expense_project_label),
                    selectedLabel = selectedProject?.name ?: stringResource(R.string.expense_select_project),
                    options = projects,
                    optionLabel = { it.name },
                    onOptionSelected = { proj ->
                        form = form.copy(projectId = proj.id, projectError = null)
                    },
                    errorText = form.projectError,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    DatePickerOutlinedField(
                        label = stringResource(R.string.expense_date),
                        dateMillis = form.expenseDateMillis,
                        onDateSelected = { form = form.copy(expenseDateMillis = it) },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = form.referenceNumber,
                        onValueChange = { form = form.copy(referenceNumber = it) },
                        label = { Text(stringResource(R.string.expense_ref_no)) },
                        placeholder = { Text("INV-104") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("expense_ref_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DropdownSelectorField(
                        label = stringResource(R.string.expense_category),
                        selectedLabel = form.categoryName.ifBlank { stringResource(R.string.expense_select_category) },
                        options = categories,
                        optionLabel = { it.name },
                        onOptionSelected = { cat ->
                            form = form.copy(categoryId = cat.id, categoryName = cat.name, categoryError = null)
                        },
                        errorText = form.categoryError,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { showCategoryManager = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("expense_form_add_category")
                    ) {
                        Text(stringResource(R.string.expense_custom_category), maxLines = 1, softWrap = false)
                    }
                }

                // Section 2: Multiple Line Items
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.expense_line_items, form.items.size),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            form = form.copy(
                                items = form.items + ExpenseLineDraft(id = UUID.randomUUID().toString()),
                                itemsError = null
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("add_line_item_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.expense_add_item), maxLines = 1, softWrap = false)
                    }
                }

                form.itemsError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                form.items.forEachIndexed { index, draft ->
                    ExpenseLineItemCard(
                        index = index,
                        draft = draft,
                        currencyCode = currency,
                        canRemove = form.items.size > 1,
                        onUpdate = { updated ->
                            val newList = form.items.toMutableList()
                            newList[index] = updated
                            form = form.copy(items = newList, itemsError = null)
                        },
                        onRemove = {
                            if (form.items.size > 1) {
                                form = form.copy(items = form.items.filterIndexed { i, _ -> i != index })
                            }
                        }
                    )
                }

                // Section 3: Pricing Breakdown (Discount, Tax %, Transport -> Live Total)
                Text(
                    text = "Charges & Tax Breakdown",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = form.discountText,
                        onValueChange = { v ->
                            if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                form = form.copy(discountText = v)
                            }
                        },
                        label = { Text("Discount") },
                        prefix = { Text(Formatters.symbolFor(currency)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = form.taxPercentageText,
                        onValueChange = { v ->
                            if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                form = form.copy(taxPercentageText = v)
                            }
                        },
                        label = { Text("Tax %") },
                        suffix = { Text("%") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                    OutlinedTextField(
                        value = form.transportText,
                        onValueChange = { v ->
                            if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                form = form.copy(transportText = v)
                            }
                        },
                        label = { Text("Transport") },
                        prefix = { Text(Formatters.symbolFor(currency)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Live Calculated Total Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SummaryLine("Items Subtotal", Formatters.formatCurrency(breakdown.subtotal, currency))
                        if (breakdown.discount > 0.0) {
                            SummaryLine("Discount", "- ${Formatters.formatCurrency(breakdown.discount, currency)}")
                        }
                        if (breakdown.taxAmount > 0.0) {
                            SummaryLine(
                                "Tax (${Formatters.formatNumber(breakdown.taxPercentage)}%)",
                                Formatters.formatCurrency(breakdown.taxAmount, currency)
                            )
                        }
                        if (breakdown.transportationCharges > 0.0) {
                            SummaryLine("Transportation", Formatters.formatCurrency(breakdown.transportationCharges, currency))
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Total Amount", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = Formatters.formatCurrency(breakdown.grandTotal, currency),
                                style = NumericDisplayStyle,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("expense_calculated_total")
                            )
                        }
                    }
                }

                // Section 4: Supplier Details
                Text(
                    text = "Supplier Details",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                if (suppliers.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(suppliers.take(8), key = { it.id }) { sup ->
                            SuggestionChip(
                                onClick = {
                                    form = form.copy(
                                        supplierName = sup.name,
                                        supplierContact = sup.contactNumber
                                    )
                                },
                                label = { Text(sup.name) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = form.supplierName,
                        onValueChange = { form = form.copy(supplierName = it) },
                        label = { Text("Supplier Name") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1.1f)
                            .testTag("expense_supplier_input")
                    )
                    OutlinedTextField(
                        value = form.supplierContact,
                        onValueChange = { form = form.copy(supplierContact = it) },
                        label = { Text("Supplier Contact") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.weight(0.9f)
                    )
                }

                // Section 5: Payment Status & Method
                Text(
                    text = "Payment",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                DropdownSelectorField(
                    label = "Payment Method",
                    selectedLabel = form.paymentMethod,
                    options = Formatters.paymentMethods,
                    optionLabel = { it },
                    onOptionSelected = { form = form.copy(paymentMethod = it) },
                    modifier = Modifier.fillMaxWidth()
                )

                ModernSegmentedControl(
                    items = PaymentStatus.all,
                    selectedItem = form.paymentStatus,
                    itemLabel = { status ->
                        when (status) {
                            PaymentStatus.PARTIALLY_PAID -> "Partial"
                            else -> PaymentStatus.label(status)
                        }
                    },
                    onItemSelected = { status ->
                        form = form.copy(paymentStatus = status, paymentError = null)
                    }
                )

                if (form.paymentStatus == PaymentStatus.PARTIALLY_PAID) {
                    OutlinedTextField(
                        value = form.paidAmountText,
                        onValueChange = { v ->
                            if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                form = form.copy(paidAmountText = v, paymentError = null)
                            }
                        },
                        label = { Text("Amount Paid So Far *") },
                        prefix = { Text(Formatters.symbolFor(currency)) },
                        supportingText = {
                            Text(
                                text = form.paymentError ?: "Balance Due: ${Formatters.formatCurrency(breakdown.unpaidAmount, currency)}",
                                color = if (form.paymentError != null) MaterialTheme.colorScheme.error else semantic.unpaid
                            )
                        },
                        isError = form.paymentError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Section 6: Description, Notes & Optional Bill/Receipt Photo
                OutlinedTextField(
                    value = form.description,
                    onValueChange = { form = form.copy(description = it) },
                    label = { Text("Expense Summary / Description") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = form.notes,
                    onValueChange = { form = form.copy(notes = it) },
                    label = { Text("Notes") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                // Zero-permission Android Photo Picker for Bill / Receipt Photo
                Text(
                    text = "Bill / Receipt Photo (Optional)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                if (form.receiptImagePath != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = File(form.receiptImagePath!!),
                                contentDescription = "Attached bill or receipt photo",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(MaterialTheme.shapes.small),
                                contentScale = ContentScale.Crop
                            )
                            FilledTonalButton(
                                onClick = {
                                    form.receiptImagePath?.let { path ->
                                        viewModel.scanReceiptImage(path, categories)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .testTag("scan_attached_receipt_button")
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Scan Attached Bill with AI",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                ) {
                                    Text(
                                        text = "Replace Photo",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = { form = form.copy(receiptImagePath = null) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                ) {
                                    Text(
                                        text = "Remove",
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                    FilledTonalButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("attach_receipt_button")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Attach Bill / Receipt Image",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Button(
                    onClick = {
                        viewModel.saveExpense(
                            form = form,
                            onSaved = onExpenseSaved,
                            onValidationError = { updated -> form = updated }
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("save_expense_button")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEditing) "Update Expense" else "Save Expense",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showCategoryManager) {
        CategoryManagerDialog(
            categories = categories,
            onAddCategory = { name, color, callback ->
                viewModel.addCustomCategory(name, color) { res ->
                    res.onSuccess { newId ->
                        form = form.copy(categoryId = newId, categoryName = name.trim(), categoryError = null)
                    }
                    callback(res)
                }
            },
            onDeleteCategory = { cat -> viewModel.deleteCategory(cat) },
            onDismiss = { showCategoryManager = false }
        )
    }

    if (receiptScanState !is ReceiptScanUiState.Idle) {
        ReceiptScannerReviewSheet(
            scanState = receiptScanState,
            currencyCode = currency,
            categories = categories,
            onRetryScan = { path -> viewModel.scanReceiptImage(path, categories) },
            onFillForm = { reviewed ->
                form = viewModel.applyScannedReceiptToForm(
                    currentForm = form,
                    reviewed = reviewed,
                    availableCategories = categories
                )
                viewModel.clearReceiptScan()
            },
            onConfirmAndSave = { reviewed ->
                val updatedForm = viewModel.applyScannedReceiptToForm(
                    currentForm = form,
                    reviewed = reviewed,
                    availableCategories = categories
                )
                form = updatedForm
                viewModel.clearReceiptScan()
                viewModel.saveExpense(
                    form = updatedForm,
                    onSaved = onExpenseSaved,
                    onValidationError = { errored -> form = errored }
                )
            },
            onDismiss = { viewModel.clearReceiptScan() }
        )
    }
}

@Composable
private fun ExpenseLineItemCard(
    index: Int,
    draft: ExpenseLineDraft,
    currencyCode: String,
    canRemove: Boolean,
    onUpdate: (ExpenseLineDraft) -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Item #${index + 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = Formatters.formatCurrency(draft.lineTotal, currencyCode),
                        style = NumericMediumStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (canRemove) {
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "Remove item",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = draft.itemName,
                onValueChange = { onUpdate(draft.copy(itemName = it)) },
                label = { Text("Item Name *") },
                placeholder = { Text("e.g., OPC 53 Grade Cement") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("line_item_name_$index")
            )

            OutlinedTextField(
                value = draft.description,
                onValueChange = { onUpdate(draft.copy(description = it)) },
                label = { Text("Item Description / Grade") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft.quantityText,
                    onValueChange = { v ->
                        if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,3}$"))) {
                            onUpdate(draft.copy(quantityText = v))
                        }
                    },
                    label = { Text("Qty *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.8f)
                        .testTag("line_item_qty_$index")
                )
                DropdownSelectorField(
                    label = "Unit",
                    selectedLabel = draft.unit,
                    options = Formatters.measurementUnits,
                    optionLabel = { it },
                    onOptionSelected = { onUpdate(draft.copy(unit = it)) },
                    modifier = Modifier.weight(0.95f)
                )
                OutlinedTextField(
                    value = draft.rateText,
                    onValueChange = { v ->
                        if (v.isEmpty() || v.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            onUpdate(draft.copy(rateText = v))
                        }
                    },
                    label = { Text("Rate *") },
                    prefix = { Text(Formatters.symbolFor(currencyCode)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.1f)
                        .testTag("line_item_rate_$index")
                )
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = NumericSmallStyle,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
