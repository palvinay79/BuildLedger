package com.example.ui.calculators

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatPaint
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Hardware
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.calculator.CalculatorType
import com.example.domain.calculator.MeasurementUnit
import com.example.domain.util.Formatters
import com.example.ui.components.ModernSegmentedControl
import com.example.ui.expenses.ExpensePrefillDraft
import com.example.ui.theme.NumericSmallStyle
import java.util.Locale

private data class MixPreset(val label: String, val c: String, val s: String, val a: String, val dry: String)
private data class TilePreset(val label: String, val lIn: String, val wIn: String, val perBox: String)
private data class WallThicknessPreset(val label: String, val mm: String)
private data class SteelDensityPreset(val label: String, val kgPerSqFt: String)

private val CementMixPresets = listOf(
    MixPreset("Slab M20 (1:1.5:3)", "1", "1.5", "3", "1.54"),
    MixPreset("Concrete M15 (1:2:4)", "1", "2", "4", "1.54"),
    MixPreset("Plaster (1:4)", "1", "4", "0", "1.33"),
    MixPreset("Brickwork (1:6)", "1", "6", "0", "1.33")
)

private val SandMixPresets = listOf(
    MixPreset("Plaster (1:4)", "1", "4", "0", "1.33"),
    MixPreset("Brickwork (1:6)", "1", "6", "0", "1.33"),
    MixPreset("Concrete (1:2:4)", "1", "2", "4", "1.54"),
    MixPreset("Slab (1:1.5:3)", "1", "1.5", "3", "1.54")
)

private val ConcreteGradePresets = listOf(
    MixPreset("M15 (1:2:4)", "1", "2", "4", "1.54"),
    MixPreset("M20 (1:1.5:3)", "1", "1.5", "3", "1.54"),
    MixPreset("M25 (1:1:2)", "1", "1", "2", "1.54")
)

private val WallThicknessPresets = listOf(
    WallThicknessPreset("4.5\" Single Wall", "115"),
    WallThicknessPreset("9\" Full Wall", "230"),
    WallThicknessPreset("13.5\" Heavy", "345")
)

private val TileSizePresets = listOf(
    TilePreset("2×2 ft", "24", "24", "4"),
    TilePreset("2×4 ft", "48", "24", "2"),
    TilePreset("1×1 ft", "12", "12", "10"),
    TilePreset("16×16 in", "16", "16", "6")
)

private val SteelDensityPresets = listOf(
    SteelDensityPreset("Light Home (3.5)", "3.5"),
    SteelDensityPreset("Standard (4.0)", "4.0"),
    SteelDensityPreset("Heavy RCC (5.0)", "5.0")
)

private val RebarDiameters = listOf("8", "10", "12", "16", "20", "25")

private val QuickLabourTrades = listOf(
    "Mason" to 35.0,
    "Helper" to 20.0,
    "Electrician" to 40.0,
    "Plumber" to 40.0,
    "Painter" to 32.0,
    "Carpenter" to 38.0
)

private fun iconForCalculator(type: CalculatorType): ImageVector = when (type) {
    CalculatorType.CEMENT -> Icons.Filled.Layers
    CalculatorType.BRICKS -> Icons.Filled.ViewModule
    CalculatorType.SAND -> Icons.Filled.Landscape
    CalculatorType.CONCRETE -> Icons.Filled.Build
    CalculatorType.FLOORING -> Icons.Filled.GridView
    CalculatorType.PAINT -> Icons.Filled.FormatPaint
    CalculatorType.STEEL -> Icons.Filled.Hardware
    CalculatorType.LABOUR -> Icons.Filled.Groups
}

@Composable
fun CalculatorsScreen(
    viewModel: CalculatorsViewModel,
    defaultCurrencyCode: String,
    defaultMeasurementUnit: MeasurementUnit,
    onSaveDefaultMeasurementUnit: (MeasurementUnit) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currency = defaultCurrencyCode.ifBlank { state.currencyCode }
    val currencySymbol = Formatters.symbolFor(currency).trim()
    var showAdvanced by remember(state.selectedType) { mutableStateOf(false) }
    var unitMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(defaultMeasurementUnit) {
        viewModel.syncDefaultUnit(defaultMeasurementUnit)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Modern Clean Header with Live Unit Switcher Pill & Reset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.nav_calculators),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.calc_estimated_cost),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { unitMenuExpanded = true }
                            .testTag("calculator_unit_dropdown"),
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        shadowElevation = 1.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Straighten,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = state.unit.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Select measurement unit",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = unitMenuExpanded,
                        onDismissRequest = { unitMenuExpanded = false }
                    ) {
                        MeasurementUnit.entries.forEach { u ->
                            val selected = state.unit == u
                            val isDefault = defaultMeasurementUnit == u
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = u.displayName,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                        )
                                        if (isDefault) {
                                            Text(
                                                text = stringResource(R.string.setup_default_badge),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                },
                                trailingIcon = if (selected) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    viewModel.selectUnit(u)
                                    unitMenuExpanded = false
                                }
                            )
                        }
                        if (state.unit != defaultMeasurementUnit) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Set ${state.unit.displayName} as Profile Default",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                onClick = {
                                    onSaveDefaultMeasurementUnit(state.unit)
                                    unitMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = viewModel::resetToDefaults)
                        .testTag("calculator_reset_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Reset values",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        // 8 Material Type Pills with Icons
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(CalculatorType.entries) { type ->
                val selected = state.selectedType == type
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { viewModel.selectType(type) }
                        .testTag("calc_tab_${type.name.lowercase()}"),
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = iconForCalculator(type),
                            contentDescription = null,
                            tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = type.shortLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Quick 1-Tap Measurement Unit Strip (hidden on Labour since Labour has no dimensions)
        if (state.selectedType != CalculatorType.LABOUR) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Unit:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MeasurementUnit.entries.forEach { u ->
                    val selected = state.unit == u
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.selectUnit(u) }
                            .testTag("calc_unit_chip_${u.shortLabel}"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                        )
                    ) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = u.shortLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (state.selectedType) {
                    CalculatorType.CEMENT -> CementCalculatorView(
                        state = state,
                        currency = currency,
                        currencySymbol = currencySymbol,
                        showAdvanced = showAdvanced,
                        onToggleAdvanced = { showAdvanced = !showAdvanced },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.BRICKS -> BrickCalculatorView(
                        state = state,
                        currency = currency,
                        currencySymbol = currencySymbol,
                        showAdvanced = showAdvanced,
                        onToggleAdvanced = { showAdvanced = !showAdvanced },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.SAND -> SandCalculatorView(
                        state = state,
                        currency = currency,
                        currencySymbol = currencySymbol,
                        showAdvanced = showAdvanced,
                        onToggleAdvanced = { showAdvanced = !showAdvanced },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.CONCRETE -> ConcreteCalculatorView(
                        state = state,
                        currency = currency,
                        currencySymbol = currencySymbol,
                        showAdvanced = showAdvanced,
                        onToggleAdvanced = { showAdvanced = !showAdvanced },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.FLOORING -> FlooringCalculatorView(
                        state = state,
                        currency = currency,
                        currencySymbol = currencySymbol,
                        showAdvanced = showAdvanced,
                        onToggleAdvanced = { showAdvanced = !showAdvanced },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.PAINT -> PaintCalculatorView(
                        state = state,
                        currency = currency,
                        currencySymbol = currencySymbol,
                        showAdvanced = showAdvanced,
                        onToggleAdvanced = { showAdvanced = !showAdvanced },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.STEEL -> SteelCalculatorView(
                        state = state,
                        currency = currency,
                        currencySymbol = currencySymbol,
                        showAdvanced = showAdvanced,
                        onToggleAdvanced = { showAdvanced = !showAdvanced },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.LABOUR -> LabourCalculatorView(
                        state = state,
                        currency = currency,
                        currencySymbol = currencySymbol,
                        viewModel = viewModel,
                        onLogAsExpense = onLogAsExpense
                    )
                }

                Spacer(modifier = Modifier.height(104.dp))
            }
        }
    }
}

@Composable
private fun CementCalculatorView(
    state: CalculatorsUiState,
    currency: String,
    currencySymbol: String,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.cementEstimate
    val u = state.unit

    CalculatorInputCard(
        title = "Cement Calculator",
        subtitle = "Enter area dimensions or direct volume in ${u.displayName}"
    ) {
        ModernSegmentedControl(
            items = listOf(true, false),
            selectedItem = state.cementUseDimensions,
            itemLabel = { if (it) "By Size (L×W×D)" else "Direct Volume" },
            onItemSelected = { dim -> onUpdate { it.copy(cementUseDimensions = dim) } }
        )

        if (state.cementUseDimensions) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Length", state.cementLength, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(cementLength = v) }
                }
                UnitDecimalField("Width", state.cementWidth, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(cementWidth = v) }
                }
            }
            UnitDecimalField("Thickness / Depth", state.cementDepth, u.shortLabel) { v ->
                onUpdate { it.copy(cementDepth = v) }
            }
        } else {
            UnitDecimalField("Total Wet Volume", state.cementVolume, u.volumeLabel) { v ->
                onUpdate { it.copy(cementVolume = v) }
            }
        }

        QuickPresetRow(
            label = "Mix Preset",
            presets = CementMixPresets,
            selectedPredicate = {
                it.c == state.cementPart && it.s == state.cementSandPart && it.a == state.cementAggPart
            },
            presetLabel = { it.label },
            onSelect = { preset ->
                onUpdate {
                    it.copy(
                        cementPart = preset.c,
                        cementSandPart = preset.s,
                        cementAggPart = preset.a,
                        cementDryFactor = preset.dry
                    )
                }
            }
        )

        UnitDecimalField(
            label = "Price per 50kg Bag (Optional)",
            value = state.cementPricePerBag,
            prefixText = "$currencySymbol ",
            placeholder = "0.00"
        ) { v -> onUpdate { it.copy(cementPricePerBag = v) } }

        AdvancedSettingsSection(expanded = showAdvanced, onToggle = onToggleAdvanced) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Cement", state.cementPart, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(cementPart = v) } }
                UnitDecimalField("Sand", state.cementSandPart, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(cementSandPart = v) } }
                UnitDecimalField("Aggregate", state.cementAggPart, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(cementAggPart = v) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Dry Factor", state.cementDryFactor, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(cementDryFactor = v) } }
                UnitDecimalField("Bag Wt", state.cementBagWeightKg, "kg", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(cementBagWeightKg = v) } }
                UnitDecimalField("Wastage", state.cementWastagePct, "%", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(cementWastagePct = v) } }
            }
        }
    }

    EstimateHeroResultCard(
        primaryLabel = "Cement Required",
        primaryValue = "${est.bagsRequired} Bags",
        costHeadline = if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else null,
        rows = listOf(
            "Volume (${u.volumeLabel})" to "${Formatters.formatNumber(u.fromCubicMeters(est.wetVolumeM3), 2)} ${u.volumeLabel}",
            "Volume (Metric)" to "${Formatters.formatNumber(est.wetVolumeM3, 2)} m³",
            "Total Cement Weight" to "${Formatters.formatNumber(est.cementWeightKg, 0)} kg"
        ),
        onAddToExpense = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Cement",
                    itemName = "Portland Cement (${state.cementBagWeightKg}kg Bags)",
                    description = "Mix ${state.cementPart}:${state.cementSandPart}:${state.cementAggPart} (${Formatters.formatNumber(est.wetVolumeM3, 2)} m³)",
                    quantity = est.bagsRequired.toDouble().coerceAtLeast(1.0),
                    unit = "Bags",
                    ratePerUnit = state.cementPricePerBag.toDoubleOrNull() ?: 0.0
                )
            )
        }
    )
}

@Composable
private fun BrickCalculatorView(
    state: CalculatorsUiState,
    currency: String,
    currencySymbol: String,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.brickEstimate
    val u = state.unit

    CalculatorInputCard(
        title = "Brick Wall Calculator",
        subtitle = "Enter wall dimensions in ${u.displayName}"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UnitDecimalField("Wall Length", state.brickWallLength, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                onUpdate { it.copy(brickWallLength = v) }
            }
            UnitDecimalField("Wall Height", state.brickWallHeight, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                onUpdate { it.copy(brickWallHeight = v) }
            }
        }

        QuickPresetRow(
            label = "Wall Thickness",
            presets = WallThicknessPresets,
            selectedPredicate = { it.mm == state.brickWallThicknessMm },
            presetLabel = { it.label },
            onSelect = { preset -> onUpdate { it.copy(brickWallThicknessMm = preset.mm) } }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UnitDecimalField("Doors / Windows", state.brickOpeningsArea, u.areaLabel, modifier = Modifier.weight(1f)) { v ->
                onUpdate { it.copy(brickOpeningsArea = v) }
            }
            UnitDecimalField(
                label = "Price / Brick",
                value = state.brickPricePerUnit,
                prefixText = "$currencySymbol ",
                placeholder = "0.00",
                modifier = Modifier.weight(1f)
            ) { v -> onUpdate { it.copy(brickPricePerUnit = v) } }
        }

        AdvancedSettingsSection(expanded = showAdvanced, onToggle = onToggleAdvanced) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Wall Thick", state.brickWallThicknessMm, "mm", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(brickWallThicknessMm = v) } }
                UnitDecimalField("Mortar", state.brickMortarMm, "mm", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(brickMortarMm = v) } }
                UnitDecimalField("Wastage", state.brickWastagePct, "%", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(brickWastagePct = v) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Brick L", state.brickLengthMm, "mm", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(brickLengthMm = v) } }
                UnitDecimalField("Brick W", state.brickWidthMm, "mm", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(brickWidthMm = v) } }
                UnitDecimalField("Brick H", state.brickHeightMm, "mm", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(brickHeightMm = v) } }
            }
        }
    }

    EstimateHeroResultCard(
        primaryLabel = "Total Bricks Needed",
        primaryValue = "${Formatters.formatNumber(est.totalBricksWithWastage.toDouble(), 0)} Bricks",
        costHeadline = if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else null,
        rows = listOf(
            "Base Bricks (excl. wastage)" to Formatters.formatNumber(est.bricksWithoutWastage.toDouble(), 0),
            "Net Wall Volume" to "${Formatters.formatNumber(est.netWallVolumeM3, 2)} m³",
            "Mortar Required" to "${Formatters.formatNumber(est.mortarVolumeM3, 2)} m³"
        ),
        onAddToExpense = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Bricks",
                    itemName = "Masonry Bricks",
                    description = "Wall ${state.brickWallLength}${u.shortLabel} × ${state.brickWallHeight}${u.shortLabel} (${state.brickWallThicknessMm}mm)",
                    quantity = est.totalBricksWithWastage.toDouble().coerceAtLeast(1.0),
                    unit = "Bricks",
                    ratePerUnit = state.brickPricePerUnit.toDoubleOrNull() ?: 0.0
                )
            )
        }
    )
}

@Composable
private fun SandCalculatorView(
    state: CalculatorsUiState,
    currency: String,
    currencySymbol: String,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.sandEstimate
    val u = state.unit

    CalculatorInputCard(
        title = "Sand Calculator",
        subtitle = "Calculate sand in CFT, m³ & tons using ${u.displayName}"
    ) {
        ModernSegmentedControl(
            items = listOf(true, false),
            selectedItem = state.sandUseDimensions,
            itemLabel = { if (it) "By Size (L×W×D)" else "Direct Volume" },
            onItemSelected = { dim -> onUpdate { it.copy(sandUseDimensions = dim) } }
        )

        if (state.sandUseDimensions) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Length", state.sandLength, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(sandLength = v) }
                }
                UnitDecimalField("Width", state.sandWidth, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(sandWidth = v) }
                }
            }
            UnitDecimalField("Thickness / Depth", state.sandDepth, u.shortLabel) { v ->
                onUpdate { it.copy(sandDepth = v) }
            }
        } else {
            UnitDecimalField("Total Wet Volume", state.sandVolume, u.volumeLabel) { v ->
                onUpdate { it.copy(sandVolume = v) }
            }
        }

        QuickPresetRow(
            label = "Work Type",
            presets = SandMixPresets,
            selectedPredicate = {
                it.c == state.sandCementPart && it.s == state.sandPart && it.a == state.sandAggPart
            },
            presetLabel = { it.label },
            onSelect = { preset ->
                onUpdate {
                    it.copy(
                        sandCementPart = preset.c,
                        sandPart = preset.s,
                        sandAggPart = preset.a,
                        sandDryFactor = preset.dry
                    )
                }
            }
        )

        UnitDecimalField(
            label = "Price per CFT (Optional)",
            value = state.sandPricePerCft,
            prefixText = "$currencySymbol ",
            placeholder = "0.00"
        ) { v -> onUpdate { it.copy(sandPricePerCft = v) } }

        AdvancedSettingsSection(expanded = showAdvanced, onToggle = onToggleAdvanced) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Cement", state.sandCementPart, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(sandCementPart = v) } }
                UnitDecimalField("Sand", state.sandPart, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(sandPart = v) } }
                UnitDecimalField("Aggregate", state.sandAggPart, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(sandAggPart = v) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Dry Factor", state.sandDryFactor, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(sandDryFactor = v) } }
                UnitDecimalField("Density", state.sandDensityKgM3, "kg/m³", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(sandDensityKgM3 = v) } }
                UnitDecimalField("Wastage", state.sandWastagePct, "%", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(sandWastagePct = v) } }
            }
        }
    }

    EstimateHeroResultCard(
        primaryLabel = "Sand Required",
        primaryValue = "${Formatters.formatNumber(est.sandVolumeCft, 1)} CFT",
        costHeadline = if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else null,
        rows = listOf(
            "Volume (Metric)" to "${Formatters.formatNumber(est.sandVolumeM3, 2)} m³",
            "Approx. Weight" to "${Formatters.formatNumber(est.sandWeightTons, 2)} Tons"
        ),
        onAddToExpense = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Sand",
                    itemName = "River / Manufactured Sand",
                    description = "${Formatters.formatNumber(est.sandVolumeM3, 2)} m³ (${Formatters.formatNumber(est.sandWeightTons, 2)} tons)",
                    quantity = String.format(Locale.US, "%.1f", est.sandVolumeCft).toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0,
                    unit = "CFT",
                    ratePerUnit = state.sandPricePerCft.toDoubleOrNull() ?: 0.0
                )
            )
        }
    )
}

@Composable
private fun ConcreteCalculatorView(
    state: CalculatorsUiState,
    currency: String,
    currencySymbol: String,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.concreteEstimate
    val u = state.unit

    CalculatorInputCard(
        title = "Concrete Slab & Beam Calculator",
        subtitle = "Enter dimensions in ${u.displayName}"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UnitDecimalField("Length", state.concLength, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                onUpdate { it.copy(concLength = v) }
            }
            UnitDecimalField("Width", state.concWidth, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                onUpdate { it.copy(concWidth = v) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UnitDecimalField("Thickness / Depth", state.concDepth, u.shortLabel, modifier = Modifier.weight(1.2f)) { v ->
                onUpdate { it.copy(concDepth = v) }
            }
            UnitDecimalField("Count", state.concCount, "nos", modifier = Modifier.weight(0.8f)) { v ->
                onUpdate { it.copy(concCount = v) }
            }
        }

        QuickPresetRow(
            label = "Concrete Grade",
            presets = ConcreteGradePresets,
            selectedPredicate = {
                it.c == state.concCementPart && it.s == state.concSandPart && it.a == state.concAggPart
            },
            presetLabel = { it.label },
            onSelect = { preset ->
                onUpdate {
                    it.copy(
                        concCementPart = preset.c,
                        concSandPart = preset.s,
                        concAggPart = preset.a
                    )
                }
            }
        )

        UnitDecimalField(
            label = "Rate per m³ (Optional)",
            value = state.concPricePerM3,
            prefixText = "$currencySymbol ",
            placeholder = "0.00"
        ) { v -> onUpdate { it.copy(concPricePerM3 = v) } }

        AdvancedSettingsSection(expanded = showAdvanced, onToggle = onToggleAdvanced) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Cement", state.concCementPart, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(concCementPart = v) } }
                UnitDecimalField("Sand", state.concSandPart, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(concSandPart = v) } }
                UnitDecimalField("Aggregate", state.concAggPart, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(concAggPart = v) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Dry Factor", state.concDryFactor, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(concDryFactor = v) } }
                UnitDecimalField("Water Ratio", state.concWaterRatio, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(concWaterRatio = v) } }
            }
        }
    }

    EstimateHeroResultCard(
        primaryLabel = "Concrete Volume",
        primaryValue = "${Formatters.formatNumber(est.wetVolumeM3, 2)} m³",
        costHeadline = if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else null,
        rows = listOf(
            "In ${u.volumeLabel}" to "${Formatters.formatNumber(u.fromCubicMeters(est.wetVolumeM3), 1)} ${u.volumeLabel}",
            "Cement (50kg Bags)" to "${est.cementBags} Bags",
            "Sand" to "${Formatters.formatNumber(est.sandCft, 1)} CFT",
            "Aggregate (Gravel)" to "${Formatters.formatNumber(est.aggregateCft, 1)} CFT",
            "Water" to "${Formatters.formatNumber(est.waterLiters, 0)} Liters"
        ),
        onAddToExpense = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Concrete",
                    itemName = "Concrete Mix (${state.concCementPart}:${state.concSandPart}:${state.concAggPart})",
                    description = "${est.cementBags} cement bags eq. · ${state.concLength}×${state.concWidth}×${state.concDepth} ${u.shortLabel}",
                    quantity = String.format(Locale.US, "%.2f", est.wetVolumeM3).toDoubleOrNull()?.coerceAtLeast(0.1) ?: 1.0,
                    unit = "Cu.M",
                    ratePerUnit = state.concPricePerM3.toDoubleOrNull() ?: 0.0
                )
            )
        }
    )
}

@Composable
private fun FlooringCalculatorView(
    state: CalculatorsUiState,
    currency: String,
    currencySymbol: String,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.flooringEstimate
    val u = state.unit

    CalculatorInputCard(
        title = "Flooring & Tiles Calculator",
        subtitle = "Enter room size in ${u.displayName}"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UnitDecimalField("Room Length", state.floorLength, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                onUpdate { it.copy(floorLength = v) }
            }
            UnitDecimalField("Room Width", state.floorWidth, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                onUpdate { it.copy(floorWidth = v) }
            }
        }

        QuickPresetRow(
            label = "Standard Tile Size",
            presets = TileSizePresets,
            selectedPredicate = { it.lIn == state.tileLengthIn && it.wIn == state.tileWidthIn },
            presetLabel = { it.label },
            onSelect = { preset ->
                onUpdate {
                    it.copy(
                        tileLengthIn = preset.lIn,
                        tileWidthIn = preset.wIn,
                        tilesPerBox = preset.perBox
                    )
                }
            }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UnitDecimalField("Rooms", state.floorRoomCount, "nos", modifier = Modifier.weight(0.8f)) { v ->
                onUpdate { it.copy(floorRoomCount = v) }
            }
            UnitDecimalField(
                label = "Price / sq.ft",
                value = state.floorPricePerSqFt,
                prefixText = "$currencySymbol ",
                placeholder = "0.00",
                modifier = Modifier.weight(1.2f)
            ) { v -> onUpdate { it.copy(floorPricePerSqFt = v) } }
        }

        AdvancedSettingsSection(expanded = showAdvanced, onToggle = onToggleAdvanced) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Tile L", state.tileLengthIn, "in", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(tileLengthIn = v) } }
                UnitDecimalField("Tile W", state.tileWidthIn, "in", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(tileWidthIn = v) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Wastage", state.floorWastagePct, "%", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(floorWastagePct = v) } }
                UnitDecimalField("Tiles / Box", state.tilesPerBox, modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(tilesPerBox = v) } }
            }
        }
    }

    EstimateHeroResultCard(
        primaryLabel = "Total Flooring Area (incl. wastage)",
        primaryValue = "${Formatters.formatNumber(est.totalAreaWithWastageSqFt, 1)} sq.ft",
        costHeadline = if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else null,
        rows = listOf(
            "Area (Metric)" to "${Formatters.formatNumber(est.totalAreaSqM, 1)} m²",
            "Tiles Needed" to "${est.tilesRequired} Tiles",
            "Boxes Needed" to "${est.boxesRequired} Boxes"
        ),
        onAddToExpense = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Flooring",
                    itemName = "Flooring Tiles (${state.tileLengthIn}×${state.tileWidthIn} in)",
                    description = "${est.tilesRequired} tiles / ${est.boxesRequired} boxes incl. ${state.floorWastagePct}% wastage",
                    quantity = String.format(Locale.US, "%.1f", est.totalAreaWithWastageSqFt).toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0,
                    unit = "Sq.Ft",
                    ratePerUnit = state.floorPricePerSqFt.toDoubleOrNull() ?: 0.0
                )
            )
        }
    )
}

@Composable
private fun PaintCalculatorView(
    state: CalculatorsUiState,
    currency: String,
    currencySymbol: String,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.paintEstimate
    val u = state.unit

    CalculatorInputCard(
        title = "Wall Paint Calculator",
        subtitle = "Measure by room dimensions or enter total wall area in ${u.displayName}"
    ) {
        ModernSegmentedControl(
            items = listOf(true, false),
            selectedItem = state.paintByRoom,
            itemLabel = { if (it) "By Room Size" else "Direct Wall Area" },
            onItemSelected = { byRoom -> onUpdate { it.copy(paintByRoom = byRoom) } }
        )

        if (state.paintByRoom) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Room Length", state.paintRoomLength, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(paintRoomLength = v) }
                }
                UnitDecimalField("Room Width", state.paintRoomWidth, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(paintRoomWidth = v) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Wall Height", state.paintWallHeight, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(paintWallHeight = v) }
                }
                UnitDecimalField("Doors / Win", state.paintOpeningsArea, u.areaLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(paintOpeningsArea = v) }
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Wall Area", state.paintDirectArea, u.areaLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(paintDirectArea = v) }
                }
                UnitDecimalField("Doors / Win", state.paintOpeningsArea, u.areaLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(paintOpeningsArea = v) }
                }
            }
        }

        QuickPresetRow(
            label = "Paint Coats",
            presets = listOf("1", "2", "3"),
            selectedPredicate = { it == state.paintCoats },
            presetLabel = { "$it Coat${if (it == "1") "" else "s"}" },
            onSelect = { coats -> onUpdate { it.copy(paintCoats = coats) } }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Include 1 Coat of Wall Primer",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = state.includePrimer,
                onCheckedChange = { checked -> onUpdate { it.copy(includePrimer = checked) } }
            )
        }

        UnitDecimalField(
            label = "Price per Liter (Optional)",
            value = state.paintPricePerLiter,
            prefixText = "$currencySymbol ",
            placeholder = "0.00"
        ) { v -> onUpdate { it.copy(paintPricePerLiter = v) } }

        AdvancedSettingsSection(expanded = showAdvanced, onToggle = onToggleAdvanced) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Coverage", state.paintCoverageSqFtL, "ft²/L", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(paintCoverageSqFtL = v) } }
                UnitDecimalField("Wastage", state.paintWastagePct, "%", modifier = Modifier.weight(1f)) { v -> onUpdate { it.copy(paintWastagePct = v) } }
            }
        }
    }

    EstimateHeroResultCard(
        primaryLabel = "Finish Paint Needed",
        primaryValue = "${Formatters.formatNumber(est.paintLiters, 1)} Liters",
        costHeadline = if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else null,
        rows = listOf(
            "Net Paintable Area" to "${Formatters.formatNumber(est.netWallAreaSqFt, 0)} sq.ft",
            "Primer Needed" to if (state.includePrimer) "${Formatters.formatNumber(est.primerLiters, 1)} Liters" else "Not included"
        ),
        onAddToExpense = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Paint",
                    itemName = "Wall Paint (${state.paintCoats} Coats)",
                    description = "Over ${Formatters.formatNumber(est.netWallAreaSqFt, 0)} sq.ft${if (state.includePrimer) " + ${Formatters.formatNumber(est.primerLiters, 1)}L primer" else ""}",
                    quantity = String.format(Locale.US, "%.1f", est.paintLiters).toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0,
                    unit = "Liters",
                    ratePerUnit = state.paintPricePerLiter.toDoubleOrNull() ?: 0.0
                )
            )
        }
    )
}

@Composable
private fun SteelCalculatorView(
    state: CalculatorsUiState,
    currency: String,
    currencySymbol: String,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.steelEstimate
    val u = state.unit

    CalculatorInputCard(
        title = "Steel Reinforcement Calculator",
        subtitle = "Quick built-up area estimate or exact rebar bar count (${u.displayName})"
    ) {
        ModernSegmentedControl(
            items = listOf(false, true),
            selectedItem = state.steelByRebarMode,
            itemLabel = { if (it) "By Rebar Bars" else "By Floor Area" },
            onItemSelected = { rebar -> onUpdate { it.copy(steelByRebarMode = rebar) } }
        )

        if (!state.steelByRebarMode) {
            UnitDecimalField("Built-Up Area", state.steelArea, u.areaLabel) { v ->
                onUpdate { it.copy(steelArea = v) }
            }
            QuickPresetRow(
                label = "Structure Type (kg / sq.ft)",
                presets = SteelDensityPresets,
                selectedPredicate = { it.kgPerSqFt == state.steelKgPerSqFt },
                presetLabel = { it.label },
                onSelect = { preset -> onUpdate { it.copy(steelKgPerSqFt = preset.kgPerSqFt) } }
            )
        } else {
            QuickPresetRow(
                label = "Bar Diameter",
                presets = RebarDiameters,
                selectedPredicate = { it == state.steelBarDiameterMm },
                presetLabel = { "${it}mm" },
                onSelect = { dia -> onUpdate { it.copy(steelBarDiameterMm = dia) } }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitDecimalField("Bar Length", state.steelBarLength, u.shortLabel, modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(steelBarLength = v) }
                }
                UnitDecimalField("Number of Bars", state.steelBarCount, "bars", modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(steelBarCount = v) }
                }
            }
        }

        UnitDecimalField(
            label = "Price per Kg (Optional)",
            value = state.steelPricePerKg,
            prefixText = "$currencySymbol ",
            placeholder = "0.00"
        ) { v -> onUpdate { it.copy(steelPricePerKg = v) } }

        AdvancedSettingsSection(expanded = showAdvanced, onToggle = onToggleAdvanced) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!state.steelByRebarMode) {
                    UnitDecimalField("Factor", state.steelKgPerSqFt, "kg/ft²", modifier = Modifier.weight(1f)) { v ->
                        onUpdate { it.copy(steelKgPerSqFt = v) }
                    }
                }
                UnitDecimalField("Wastage", state.steelWastagePct, "%", modifier = Modifier.weight(1f)) { v ->
                    onUpdate { it.copy(steelWastagePct = v) }
                }
            }
        }
    }

    EstimateHeroResultCard(
        primaryLabel = "Total Steel Weight",
        primaryValue = "${Formatters.formatNumber(est.weightWithWastageTons, 2)} Tons",
        costHeadline = if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else null,
        rows = listOf(
            "Total Weight (kg)" to "${Formatters.formatNumber(est.weightWithWastageKg, 0)} kg",
            "Net Weight (excl. wastage)" to "${Formatters.formatNumber(est.totalWeightKg, 0)} kg"
        ),
        onAddToExpense = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Steel",
                    itemName = if (state.steelByRebarMode) "TMT Steel Bars (${state.steelBarDiameterMm}mm)" else "TMT Steel Reinforcement",
                    description = "Estimated ${Formatters.formatNumber(est.weightWithWastageTons, 2)} tons (${Formatters.formatNumber(est.weightWithWastageKg, 0)} kg)",
                    quantity = String.format(Locale.US, "%.1f", est.weightWithWastageKg).toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0,
                    unit = "Kg",
                    ratePerUnit = state.steelPricePerKg.toDoubleOrNull() ?: 0.0
                )
            )
        }
    )
}

@Composable
private fun LabourCalculatorView(
    state: CalculatorsUiState,
    currency: String,
    currencySymbol: String,
    viewModel: CalculatorsViewModel,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.labourEstimate
    CalculatorInputCard(
        title = "Labour Crew Calculator",
        subtitle = "Add workers, daily wages & project days"
    ) {
        state.labourRoles.forEachIndexed { idx, entry ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = entry.roleName,
                            onValueChange = { viewModel.updateLabourRole(idx, entry.copy(roleName = it)) },
                            label = { Text("Trade / Role") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        if (state.labourRoles.size > 1) {
                            IconButton(onClick = { viewModel.removeLabourRole(idx) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove role", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UnitDecimalField("Workers", entry.workers.toString(), modifier = Modifier.weight(0.9f)) { v ->
                            viewModel.updateLabourRole(idx, entry.copy(workers = v.toIntOrNull() ?: 0))
                        }
                        UnitDecimalField(
                            label = "Daily Rate",
                            value = entry.dailyRate.toBigDecimal().stripTrailingZeros().toPlainString(),
                            prefixText = "$currencySymbol ",
                            modifier = Modifier.weight(1.2f)
                        ) { v ->
                            viewModel.updateLabourRole(idx, entry.copy(dailyRate = v.toDoubleOrNull() ?: 0.0))
                        }
                        UnitDecimalField("Days", entry.days.toString(), modifier = Modifier.weight(0.9f)) { v ->
                            viewModel.updateLabourRole(idx, entry.copy(days = v.toIntOrNull() ?: 0))
                        }
                    }
                    Text(
                        text = "Subtotal: ${Formatters.formatCurrency(entry.subtotal, currency)}",
                        style = NumericSmallStyle,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        QuickPresetRow(
            label = "Quick Add Trade",
            presets = QuickLabourTrades,
            selectedPredicate = { false },
            presetLabel = { "+ ${it.first}" },
            onSelect = { (name, rate) -> viewModel.addLabourRole(name, rate) }
        )

        UnitDecimalField("Contingency / Overtime Buffer", state.labourContingencyPct, "%") { v ->
            viewModel.update { it.copy(labourContingencyPct = v) }
        }
    }

    EstimateHeroResultCard(
        primaryLabel = "Total Labour Cost",
        primaryValue = Formatters.formatCurrency(est.totalEstimatedCost, currency),
        costHeadline = null,
        rows = listOf(
            "Total Worker-Days" to "${est.totalWorkerDays} man-days",
            "Base Crew Wages" to Formatters.formatCurrency(est.baseLabourCost, currency),
            "Buffer (${state.labourContingencyPct}%)" to Formatters.formatCurrency(est.contingencyAmount, currency),
            "Avg. Daily Burn" to "${Formatters.formatCurrency(est.averageDailyBurn, currency)} / day"
        ),
        onAddToExpense = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Labour",
                    itemName = "Site Construction Labour Crew",
                    description = "${est.totalWorkerDays} worker-days across ${state.labourRoles.size} trades",
                    quantity = 1.0,
                    unit = "Lump Sum",
                    ratePerUnit = est.totalEstimatedCost
                )
            )
        }
    )
}
