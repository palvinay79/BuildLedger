package com.example.ui.calculators

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.calculator.CalculatorType
import com.example.domain.util.Formatters
import com.example.ui.components.ModernPillChip
import com.example.ui.components.ModernSegmentedControl
import com.example.ui.expenses.ExpensePrefillDraft
import com.example.ui.theme.BlueprintHeroAccent
import com.example.ui.theme.BlueprintHeroNavy
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle

@Composable
fun CalculatorsScreen(
    viewModel: CalculatorsViewModel,
    defaultCurrencyCode: String,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currency = defaultCurrencyCode.ifBlank { state.currencyCode }
    var showAssumptions by remember(state.selectedType) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Modern Editorial Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = "Calculators",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "8 material & labour estimators with editable assumptions",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Sleek Pill Selector Strip
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(CalculatorType.entries) { type ->
                ModernPillChip(
                    label = type.shortLabel,
                    selected = state.selectedType == type,
                    onClick = { viewModel.selectType(type) },
                    modifier = Modifier.testTag("calc_tab_${type.name.lowercase()}")
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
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
                // Estimate Disclaimer Pill Banner
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = LocalSemanticColors.current.partialContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, LocalSemanticColors.current.partial.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = null,
                            tint = LocalSemanticColors.current.partial,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "ESTIMATE ONLY: Quantities and costs are engineering approximations based on your assumptions. Verify with your site engineer before ordering.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                when (state.selectedType) {
                    CalculatorType.CEMENT -> CementCalculatorView(
                        state = state,
                        currency = currency,
                        showAssumptions = showAssumptions,
                        onToggleAssumptions = { showAssumptions = !showAssumptions },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.BRICKS -> BrickCalculatorView(
                        state = state,
                        currency = currency,
                        showAssumptions = showAssumptions,
                        onToggleAssumptions = { showAssumptions = !showAssumptions },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.SAND -> SandCalculatorView(
                        state = state,
                        currency = currency,
                        showAssumptions = showAssumptions,
                        onToggleAssumptions = { showAssumptions = !showAssumptions },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.CONCRETE -> ConcreteCalculatorView(
                        state = state,
                        currency = currency,
                        showAssumptions = showAssumptions,
                        onToggleAssumptions = { showAssumptions = !showAssumptions },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.FLOORING -> FlooringCalculatorView(
                        state = state,
                        currency = currency,
                        showAssumptions = showAssumptions,
                        onToggleAssumptions = { showAssumptions = !showAssumptions },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.PAINT -> PaintCalculatorView(
                        state = state,
                        currency = currency,
                        showAssumptions = showAssumptions,
                        onToggleAssumptions = { showAssumptions = !showAssumptions },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.STEEL -> SteelCalculatorView(
                        state = state,
                        currency = currency,
                        showAssumptions = showAssumptions,
                        onToggleAssumptions = { showAssumptions = !showAssumptions },
                        onUpdate = viewModel::update,
                        onLogAsExpense = onLogAsExpense
                    )

                    CalculatorType.LABOUR -> LabourCalculatorView(
                        state = state,
                        currency = currency,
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
    showAssumptions: Boolean,
    onToggleAssumptions: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.cementEstimate
    CalculatorCard(title = "Cement Quantity Estimator") {
        DecimalField("Wet Concrete / Mortar Volume (m³)", state.cementVolumeM3) { v ->
            onUpdate { it.copy(cementVolumeM3 = v) }
        }
        Text("Mix Ratio (Cement : Sand : Aggregate)", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DecimalField("Cement", state.cementPart, Modifier.weight(1f)) { v -> onUpdate { it.copy(cementPart = v) } }
            DecimalField("Sand", state.cementSandPart, Modifier.weight(1f)) { v -> onUpdate { it.copy(cementSandPart = v) } }
            DecimalField("Aggregate", state.cementAggPart, Modifier.weight(1f)) { v -> onUpdate { it.copy(cementAggPart = v) } }
        }
        DecimalField("Price per Bag (Optional, $currency)", state.cementPricePerBag) { v ->
            onUpdate { it.copy(cementPricePerBag = v) }
        }
        AssumptionsToggle(showAssumptions, onToggleAssumptions)
        if (showAssumptions) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Dry Factor", state.cementDryFactor, Modifier.weight(1f)) { v -> onUpdate { it.copy(cementDryFactor = v) } }
                DecimalField("Bag Wt (kg)", state.cementBagWeightKg, Modifier.weight(1f)) { v -> onUpdate { it.copy(cementBagWeightKg = v) } }
                DecimalField("Wastage %", state.cementWastagePct, Modifier.weight(1f)) { v -> onUpdate { it.copy(cementWastagePct = v) } }
            }
        }
    }
    EstimateResultCard(
        primaryLabel = "Estimated Cement Bags",
        primaryValue = "${est.bagsRequired} Bags",
        rows = listOf(
            "Dry Volume" to "${Formatters.formatNumber(est.dryVolumeM3)} m³",
            "Cement Volume" to "${Formatters.formatNumber(est.cementVolumeM3)} m³",
            "Weight (incl. wastage)" to "${Formatters.formatNumber(est.cementWeightKg, 1)} kg",
            "Estimated Cost" to if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else "Enter rate above"
        ),
        onLog = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Cement",
                    itemName = "Portland Cement (${state.cementBagWeightKg}kg Bags)",
                    description = "Estimated for ${state.cementVolumeM3} m³ (Mix ${state.cementPart}:${state.cementSandPart}:${state.cementAggPart})",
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
    showAssumptions: Boolean,
    onToggleAssumptions: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.brickEstimate
    CalculatorCard(title = "Brick Quantity Estimator") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DecimalField("Wall Length (m)", state.brickWallLengthM, Modifier.weight(1f)) { v -> onUpdate { it.copy(brickWallLengthM = v) } }
            DecimalField("Wall Height (m)", state.brickWallHeightM, Modifier.weight(1f)) { v -> onUpdate { it.copy(brickWallHeightM = v) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DecimalField("Thickness (mm)", state.brickWallThicknessMm, Modifier.weight(1f)) { v -> onUpdate { it.copy(brickWallThicknessMm = v) } }
            DecimalField("Openings (m²)", state.brickOpeningsM2, Modifier.weight(1f)) { v -> onUpdate { it.copy(brickOpeningsM2 = v) } }
        }
        DecimalField("Price per Brick (Optional, $currency)", state.brickPricePerUnit) { v ->
            onUpdate { it.copy(brickPricePerUnit = v) }
        }
        AssumptionsToggle(showAssumptions, onToggleAssumptions)
        if (showAssumptions) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Brick L (mm)", state.brickLengthMm, Modifier.weight(1f)) { v -> onUpdate { it.copy(brickLengthMm = v) } }
                DecimalField("Brick W (mm)", state.brickWidthMm, Modifier.weight(1f)) { v -> onUpdate { it.copy(brickWidthMm = v) } }
                DecimalField("Brick H (mm)", state.brickHeightMm, Modifier.weight(1f)) { v -> onUpdate { it.copy(brickHeightMm = v) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Mortar Joint (mm)", state.brickMortarMm, Modifier.weight(1f)) { v -> onUpdate { it.copy(brickMortarMm = v) } }
                DecimalField("Wastage %", state.brickWastagePct, Modifier.weight(1f)) { v -> onUpdate { it.copy(brickWastagePct = v) } }
            }
        }
    }
    EstimateResultCard(
        primaryLabel = "Estimated Total Bricks",
        primaryValue = "${Formatters.formatNumber(est.totalBricksWithWastage.toDouble(), 0)} Bricks",
        rows = listOf(
            "Net Wall Volume" to "${Formatters.formatNumber(est.netWallVolumeM3)} m³",
            "Base Bricks (excl. wastage)" to Formatters.formatNumber(est.bricksWithoutWastage.toDouble(), 0),
            "Estimated Mortar Volume" to "${Formatters.formatNumber(est.mortarVolumeM3)} m³",
            "Estimated Cost" to if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else "Enter rate above"
        ),
        onLog = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Bricks",
                    itemName = "Clay / Red Masonry Bricks",
                    description = "Wall ${state.brickWallLengthM}m × ${state.brickWallHeightM}m × ${state.brickWallThicknessMm}mm",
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
    showAssumptions: Boolean,
    onToggleAssumptions: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.sandEstimate
    CalculatorCard(title = "Sand Quantity Estimator") {
        DecimalField("Wet Mortar / Concrete Volume (m³)", state.sandVolumeM3) { v ->
            onUpdate { it.copy(sandVolumeM3 = v) }
        }
        Text("Mix Ratio (Cement : Sand : Aggregate)", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DecimalField("Cement", state.sandCementPart, Modifier.weight(1f)) { v -> onUpdate { it.copy(sandCementPart = v) } }
            DecimalField("Sand", state.sandPart, Modifier.weight(1f)) { v -> onUpdate { it.copy(sandPart = v) } }
            DecimalField("Aggregate", state.sandAggPart, Modifier.weight(1f)) { v -> onUpdate { it.copy(sandAggPart = v) } }
        }
        DecimalField("Price per CFT (Optional, $currency)", state.sandPricePerCft) { v ->
            onUpdate { it.copy(sandPricePerCft = v) }
        }
        AssumptionsToggle(showAssumptions, onToggleAssumptions)
        if (showAssumptions) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Dry Factor", state.sandDryFactor, Modifier.weight(1f)) { v -> onUpdate { it.copy(sandDryFactor = v) } }
                DecimalField("Density kg/m³", state.sandDensityKgM3, Modifier.weight(1f)) { v -> onUpdate { it.copy(sandDensityKgM3 = v) } }
                DecimalField("Wastage %", state.sandWastagePct, Modifier.weight(1f)) { v -> onUpdate { it.copy(sandWastagePct = v) } }
            }
        }
    }
    EstimateResultCard(
        primaryLabel = "Estimated Sand Required",
        primaryValue = "${Formatters.formatNumber(est.sandVolumeCft, 1)} CFT",
        rows = listOf(
            "Sand Volume (m³)" to "${Formatters.formatNumber(est.sandVolumeM3)} m³",
            "Estimated Weight" to "${Formatters.formatNumber(est.sandWeightTons)} Tons",
            "Dry Mix Volume" to "${Formatters.formatNumber(est.dryVolumeM3)} m³",
            "Estimated Cost" to if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else "Enter rate above"
        ),
        onLog = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Sand",
                    itemName = "River / Manufactured Sand",
                    description = "Estimated ${Formatters.formatNumber(est.sandVolumeM3)} m³ (${Formatters.formatNumber(est.sandWeightTons)} tons)",
                    quantity = String.format("%.1f", est.sandVolumeCft).toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0,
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
    showAssumptions: Boolean,
    onToggleAssumptions: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.concreteEstimate
    CalculatorCard(title = "Concrete Volume & Mix Estimator") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DecimalField("Length (m)", state.concLengthM, Modifier.weight(1f)) { v -> onUpdate { it.copy(concLengthM = v) } }
            DecimalField("Width (m)", state.concWidthM, Modifier.weight(1f)) { v -> onUpdate { it.copy(concWidthM = v) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DecimalField("Depth / Thick (m)", state.concDepthM, Modifier.weight(1f)) { v -> onUpdate { it.copy(concDepthM = v) } }
            DecimalField("No. of Members", state.concCount, Modifier.weight(1f)) { v -> onUpdate { it.copy(concCount = v) } }
        }
        DecimalField("Rate per m³ (Optional, $currency)", state.concPricePerM3) { v ->
            onUpdate { it.copy(concPricePerM3 = v) }
        }
        AssumptionsToggle(showAssumptions, onToggleAssumptions)
        if (showAssumptions) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Cement", state.concCementPart, Modifier.weight(1f)) { v -> onUpdate { it.copy(concCementPart = v) } }
                DecimalField("Sand", state.concSandPart, Modifier.weight(1f)) { v -> onUpdate { it.copy(concSandPart = v) } }
                DecimalField("Aggregate", state.concAggPart, Modifier.weight(1f)) { v -> onUpdate { it.copy(concAggPart = v) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Dry Factor", state.concDryFactor, Modifier.weight(1f)) { v -> onUpdate { it.copy(concDryFactor = v) } }
                DecimalField("W/C Ratio", state.concWaterRatio, Modifier.weight(1f)) { v -> onUpdate { it.copy(concWaterRatio = v) } }
            }
        }
    }
    EstimateResultCard(
        primaryLabel = "Estimated Concrete Volume",
        primaryValue = "${Formatters.formatNumber(est.wetVolumeM3)} m³",
        rows = listOf(
            "Dry Volume" to "${Formatters.formatNumber(est.dryVolumeM3)} m³",
            "Cement (50kg bags)" to "${est.cementBags} Bags",
            "Sand" to "${Formatters.formatNumber(est.sandM3)} m³ (${Formatters.formatNumber(est.sandCft, 1)} CFT)",
            "Coarse Aggregate" to "${Formatters.formatNumber(est.aggregateM3)} m³ (${Formatters.formatNumber(est.aggregateCft, 1)} CFT)",
            "Water" to "${Formatters.formatNumber(est.waterLiters, 0)} Liters",
            "Estimated Cost" to if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else "Enter rate above"
        ),
        onLog = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Concrete",
                    itemName = "Ready-Mix / Site Concrete",
                    description = "Mix ${state.concCementPart}:${state.concSandPart}:${state.concAggPart} (${est.cementBags} cement bags eq.)",
                    quantity = String.format("%.2f", est.wetVolumeM3).toDoubleOrNull()?.coerceAtLeast(0.1) ?: 1.0,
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
    showAssumptions: Boolean,
    onToggleAssumptions: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.flooringEstimate
    CalculatorCard(title = "Flooring Area & Tile Estimator") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DecimalField("Room Length (ft)", state.floorLengthFt, Modifier.weight(1f)) { v -> onUpdate { it.copy(floorLengthFt = v) } }
            DecimalField("Room Width (ft)", state.floorWidthFt, Modifier.weight(1f)) { v -> onUpdate { it.copy(floorWidthFt = v) } }
        }
        DecimalField("Price per Sq.Ft (Optional, $currency)", state.floorPricePerSqFt) { v ->
            onUpdate { it.copy(floorPricePerSqFt = v) }
        }
        AssumptionsToggle(showAssumptions, onToggleAssumptions)
        if (showAssumptions) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Tile L (in)", state.tileLengthIn, Modifier.weight(1f)) { v -> onUpdate { it.copy(tileLengthIn = v) } }
                DecimalField("Tile W (in)", state.tileWidthIn, Modifier.weight(1f)) { v -> onUpdate { it.copy(tileWidthIn = v) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Wastage %", state.floorWastagePct, Modifier.weight(1f)) { v -> onUpdate { it.copy(floorWastagePct = v) } }
                DecimalField("Tiles / Box", state.tilesPerBox, Modifier.weight(1f)) { v -> onUpdate { it.copy(tilesPerBox = v) } }
            }
        }
    }
    EstimateResultCard(
        primaryLabel = "Total Flooring Area (incl. wastage)",
        primaryValue = "${Formatters.formatNumber(est.totalAreaWithWastageSqFt, 1)} Sq.Ft",
        rows = listOf(
            "Net Area" to "${Formatters.formatNumber(est.netAreaSqFt, 1)} Sq.Ft (${Formatters.formatNumber(est.totalAreaSqM, 1)} m²)",
            "Estimated Tiles Needed" to "${est.tilesRequired} Tiles",
            "Estimated Boxes" to "${est.boxesRequired} Boxes",
            "Estimated Cost" to if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else "Enter rate above"
        ),
        onLog = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Flooring",
                    itemName = "Flooring Tiles (${state.tileLengthIn}×${state.tileWidthIn} in)",
                    description = "${est.tilesRequired} tiles / ${est.boxesRequired} boxes incl. ${state.floorWastagePct}% wastage",
                    quantity = String.format("%.1f", est.totalAreaWithWastageSqFt).toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0,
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
    showAssumptions: Boolean,
    onToggleAssumptions: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.paintEstimate
    CalculatorCard(title = "Wall Paint Quantity Estimator") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DecimalField("Gross Wall Area (Sq.Ft)", state.paintAreaSqFt, Modifier.weight(1f)) { v -> onUpdate { it.copy(paintAreaSqFt = v) } }
            DecimalField("Openings (Sq.Ft)", state.paintOpeningsSqFt, Modifier.weight(1f)) { v -> onUpdate { it.copy(paintOpeningsSqFt = v) } }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Include 1 Coat of Wall Primer", style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = state.includePrimer,
                onCheckedChange = { checked -> onUpdate { it.copy(includePrimer = checked) } }
            )
        }
        DecimalField("Price per Liter (Optional, $currency)", state.paintPricePerLiter) { v ->
            onUpdate { it.copy(paintPricePerLiter = v) }
        }
        AssumptionsToggle(showAssumptions, onToggleAssumptions)
        if (showAssumptions) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Coats", state.paintCoats, Modifier.weight(1f)) { v -> onUpdate { it.copy(paintCoats = v) } }
                DecimalField("Coverage SqFt/L", state.paintCoverageSqFtL, Modifier.weight(1.2f)) { v -> onUpdate { it.copy(paintCoverageSqFtL = v) } }
                DecimalField("Wastage %", state.paintWastagePct, Modifier.weight(1f)) { v -> onUpdate { it.copy(paintWastagePct = v) } }
            }
        }
    }
    EstimateResultCard(
        primaryLabel = "Estimated Finish Paint",
        primaryValue = "${Formatters.formatNumber(est.paintLiters, 1)} Liters",
        rows = listOf(
            "Net Paintable Area" to "${Formatters.formatNumber(est.netWallAreaSqFt, 1)} Sq.Ft",
            "Total Coated Area" to "${Formatters.formatNumber(est.totalCoatedAreaSqFt, 1)} Sq.Ft",
            "Estimated Primer" to "${Formatters.formatNumber(est.primerLiters, 1)} Liters",
            "Estimated Cost" to if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else "Enter rate above"
        ),
        onLog = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Paint",
                    itemName = "Interior / Exterior Wall Paint",
                    description = "${state.paintCoats} coats over ${Formatters.formatNumber(est.netWallAreaSqFt, 0)} sq.ft",
                    quantity = String.format("%.1f", est.paintLiters).toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0,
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
    showAssumptions: Boolean,
    onToggleAssumptions: () -> Unit,
    onUpdate: ((CalculatorsUiState) -> CalculatorsUiState) -> Unit,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.steelEstimate
    CalculatorCard(title = "Steel Reinforcement Estimator") {
        ModernSegmentedControl(
            items = listOf(false, true),
            selectedItem = state.steelByRebarMode,
            itemLabel = { if (it) "By Rebar (D²/162.2)" else "By Built-Up Area" },
            onItemSelected = { rebar -> onUpdate { it.copy(steelByRebarMode = rebar) } }
        )
        if (!state.steelByRebarMode) {
            DecimalField("Built-up Area (Sq.Ft)", state.steelAreaSqFt) { v -> onUpdate { it.copy(steelAreaSqFt = v) } }
            DecimalField("Steel Factor (kg / Sq.Ft)", state.steelKgPerSqFt) { v -> onUpdate { it.copy(steelKgPerSqFt = v) } }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Diameter (mm)", state.steelBarDiameterMm, Modifier.weight(1f)) { v -> onUpdate { it.copy(steelBarDiameterMm = v) } }
                DecimalField("Bar Length (m)", state.steelBarLengthM, Modifier.weight(1f)) { v -> onUpdate { it.copy(steelBarLengthM = v) } }
                DecimalField("Bar Count", state.steelBarCount, Modifier.weight(1f)) { v -> onUpdate { it.copy(steelBarCount = v) } }
            }
        }
        DecimalField("Price per Kg (Optional, $currency)", state.steelPricePerKg) { v ->
            onUpdate { it.copy(steelPricePerKg = v) }
        }
        AssumptionsToggle(showAssumptions, onToggleAssumptions)
        if (showAssumptions) {
            DecimalField("Cutting & Lapping Wastage %", state.steelWastagePct) { v -> onUpdate { it.copy(steelWastagePct = v) } }
        }
    }
    EstimateResultCard(
        primaryLabel = "Estimated Steel Weight (incl. wastage)",
        primaryValue = "${Formatters.formatNumber(est.weightWithWastageTons, 2)} Tons",
        rows = listOf(
            "Total Weight (kg)" to "${Formatters.formatNumber(est.weightWithWastageKg, 1)} kg",
            "Net Weight (excl. wastage)" to "${Formatters.formatNumber(est.totalWeightKg, 1)} kg",
            "Estimated Cost" to if (est.estimatedCost > 0) Formatters.formatCurrency(est.estimatedCost, currency) else "Enter rate above"
        ),
        onLog = {
            onLogAsExpense(
                ExpensePrefillDraft(
                    categoryName = "Steel",
                    itemName = "TMT Steel Reinforcement Bars",
                    description = "Estimated ${Formatters.formatNumber(est.weightWithWastageTons, 2)} metric tons",
                    quantity = String.format("%.1f", est.weightWithWastageKg).toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0,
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
    viewModel: CalculatorsViewModel,
    onLogAsExpense: (ExpensePrefillDraft) -> Unit
) {
    val est = state.labourEstimate
    CalculatorCard(title = "Labour Crew Cost Estimator") {
        state.labourRoles.forEachIndexed { idx, entry ->
            Surface(
                shape = MaterialTheme.shapes.medium,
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
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.labourRoles.size > 1) {
                            IconButton(onClick = { viewModel.removeLabourRole(idx) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove role", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DecimalField("Workers", entry.workers.toString(), Modifier.weight(1f)) { v ->
                            viewModel.updateLabourRole(idx, entry.copy(workers = v.toIntOrNull() ?: 0))
                        }
                        DecimalField("Rate/Day", entry.dailyRate.toBigDecimal().stripTrailingZeros().toPlainString(), Modifier.weight(1.2f)) { v ->
                            viewModel.updateLabourRole(idx, entry.copy(dailyRate = v.toDoubleOrNull() ?: 0.0))
                        }
                        DecimalField("Days", entry.days.toString(), Modifier.weight(1f)) { v ->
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

        TextButton(onClick = viewModel::addLabourRole) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Add Trade / Crew Role")
        }

        DecimalField("Overtime / Contingency Buffer %", state.labourContingencyPct) { v ->
            viewModel.update { it.copy(labourContingencyPct = v) }
        }
    }

    EstimateResultCard(
        primaryLabel = "Total Estimated Labour Cost",
        primaryValue = Formatters.formatCurrency(est.totalEstimatedCost, currency),
        rows = listOf(
            "Total Worker-Days" to "${est.totalWorkerDays} man-days",
            "Base Crew Wages" to Formatters.formatCurrency(est.baseLabourCost, currency),
            "Contingency (${state.labourContingencyPct}%)" to Formatters.formatCurrency(est.contingencyAmount, currency),
            "Avg. Daily Burn Rate" to "${Formatters.formatCurrency(est.averageDailyBurn, currency)} / day"
        ),
        onLog = {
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

@Composable
private fun CalculatorCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun AssumptionsToggle(expanded: Boolean, onToggle: () -> Unit) {
    TextButton(onClick = onToggle, contentPadding = PaddingValues(0.dp)) {
        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (expanded) "Hide Engineering Assumptions" else "Adjust Engineering Assumptions")
    }
}

@Composable
private fun EstimateResultCard(
    primaryLabel: String,
    primaryValue: String,
    rows: List<Pair<String, String>>,
    onLog: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = BlueprintHeroNavy,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = primaryLabel.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFFDBA74),
                fontWeight = FontWeight.Bold
            )
            Text(
                text = primaryValue,
                style = NumericDisplayStyle.copy(fontSize = 28.sp, lineHeight = 34.sp),
                color = Color.White,
                modifier = Modifier.testTag("calculator_primary_result")
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = Color.White.copy(alpha = 0.14f)
            )
            rows.forEach { (k, v) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(k, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.72f))
                    Text(v, style = NumericMediumStyle, color = Color.White)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onLog,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("calculator_log_as_expense"),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BlueprintHeroAccent,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Filled.PostAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Log Estimate as Expense", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DecimalField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,3}$"))) {
                onValueChange(input)
            }
        },
        label = { Text(label, maxLines = 1) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
    )
}
