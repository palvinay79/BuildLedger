package com.example.ui.calculators

import androidx.lifecycle.ViewModel
import com.example.domain.calculator.CalculatorType
import com.example.domain.calculator.ConstructionCalculators
import com.example.domain.calculator.LabourRoleEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

data class CalculatorsUiState(
    val selectedType: CalculatorType = CalculatorType.CEMENT,
    val currencyCode: String = "USD",

    // 1. Cement
    val cementVolumeM3: String = "10",
    val cementPart: String = "1",
    val cementSandPart: String = "2",
    val cementAggPart: String = "4",
    val cementDryFactor: String = "1.54",
    val cementBagWeightKg: String = "50",
    val cementWastagePct: String = "5",
    val cementPricePerBag: String = "",

    // 2. Bricks
    val brickWallLengthM: String = "10",
    val brickWallHeightM: String = "3",
    val brickWallThicknessMm: String = "230",
    val brickOpeningsM2: String = "2",
    val brickLengthMm: String = "190",
    val brickWidthMm: String = "90",
    val brickHeightMm: String = "90",
    val brickMortarMm: String = "10",
    val brickWastagePct: String = "5",
    val brickPricePerUnit: String = "",

    // 3. Sand
    val sandVolumeM3: String = "10",
    val sandCementPart: String = "1",
    val sandPart: String = "4",
    val sandAggPart: String = "0",
    val sandDryFactor: String = "1.33",
    val sandDensityKgM3: String = "1600",
    val sandWastagePct: String = "5",
    val sandPricePerCft: String = "",

    // 4. Concrete
    val concLengthM: String = "6",
    val concWidthM: String = "4",
    val concDepthM: String = "0.15",
    val concCount: String = "1",
    val concCementPart: String = "1",
    val concSandPart: String = "1.5",
    val concAggPart: String = "3",
    val concDryFactor: String = "1.54",
    val concWaterRatio: String = "0.5",
    val concPricePerM3: String = "",

    // 5. Flooring
    val floorLengthFt: String = "20",
    val floorWidthFt: String = "15",
    val tileLengthIn: String = "24",
    val tileWidthIn: String = "24",
    val floorWastagePct: String = "10",
    val tilesPerBox: String = "4",
    val floorPricePerSqFt: String = "",

    // 6. Paint
    val paintAreaSqFt: String = "1200",
    val paintOpeningsSqFt: String = "120",
    val paintCoats: String = "2",
    val paintCoverageSqFtL: String = "120",
    val primerCoverageSqFtL: String = "140",
    val includePrimer: Boolean = true,
    val paintWastagePct: String = "5",
    val paintPricePerLiter: String = "",

    // 7. Steel
    val steelByRebarMode: Boolean = false,
    val steelAreaSqFt: String = "1500",
    val steelKgPerSqFt: String = "4.0",
    val steelBarDiameterMm: String = "12",
    val steelBarLengthM: String = "12",
    val steelBarCount: String = "50",
    val steelWastagePct: String = "5",
    val steelPricePerKg: String = "",

    // 8. Labour
    val labourRoles: List<LabourRoleEntry> = listOf(
        LabourRoleEntry(id = "mason", roleName = "Mason", workers = 2, dailyRate = 35.0, days = 15),
        LabourRoleEntry(id = "helper", roleName = "Helper / General", workers = 4, dailyRate = 20.0, days = 15),
        LabourRoleEntry(id = "carpenter", roleName = "Carpenter / Barbender", workers = 1, dailyRate = 38.0, days = 10)
    ),
    val labourContingencyPct: String = "5"
) {
    val cementEstimate
        get() = ConstructionCalculators.calculateCement(
            wetVolumeM3 = cementVolumeM3.toDoubleOrNull() ?: 0.0,
            cementPart = cementPart.toDoubleOrNull() ?: 1.0,
            sandPart = cementSandPart.toDoubleOrNull() ?: 2.0,
            aggregatePart = cementAggPart.toDoubleOrNull() ?: 4.0,
            dryFactor = cementDryFactor.toDoubleOrNull() ?: 1.54,
            bagWeightKg = cementBagWeightKg.toDoubleOrNull() ?: 50.0,
            wastagePercent = cementWastagePct.toDoubleOrNull() ?: 0.0,
            pricePerBag = cementPricePerBag.toDoubleOrNull() ?: 0.0
        )

    val brickEstimate
        get() = ConstructionCalculators.calculateBricks(
            wallLengthM = brickWallLengthM.toDoubleOrNull() ?: 0.0,
            wallHeightM = brickWallHeightM.toDoubleOrNull() ?: 0.0,
            wallThicknessMm = brickWallThicknessMm.toDoubleOrNull() ?: 230.0,
            openingsAreaM2 = brickOpeningsM2.toDoubleOrNull() ?: 0.0,
            brickLengthMm = brickLengthMm.toDoubleOrNull() ?: 190.0,
            brickWidthMm = brickWidthMm.toDoubleOrNull() ?: 90.0,
            brickHeightMm = brickHeightMm.toDoubleOrNull() ?: 90.0,
            mortarThicknessMm = brickMortarMm.toDoubleOrNull() ?: 10.0,
            wastagePercent = brickWastagePct.toDoubleOrNull() ?: 0.0,
            pricePerBrick = brickPricePerUnit.toDoubleOrNull() ?: 0.0
        )

    val sandEstimate
        get() = ConstructionCalculators.calculateSand(
            wetVolumeM3 = sandVolumeM3.toDoubleOrNull() ?: 0.0,
            cementPart = sandCementPart.toDoubleOrNull() ?: 1.0,
            sandPart = sandPart.toDoubleOrNull() ?: 4.0,
            aggregatePart = sandAggPart.toDoubleOrNull() ?: 0.0,
            dryFactor = sandDryFactor.toDoubleOrNull() ?: 1.33,
            densityKgPerM3 = sandDensityKgM3.toDoubleOrNull() ?: 1600.0,
            wastagePercent = sandWastagePct.toDoubleOrNull() ?: 0.0,
            pricePerCft = sandPricePerCft.toDoubleOrNull() ?: 0.0
        )

    val concreteEstimate
        get() = ConstructionCalculators.calculateConcrete(
            lengthM = concLengthM.toDoubleOrNull() ?: 0.0,
            widthM = concWidthM.toDoubleOrNull() ?: 0.0,
            depthM = concDepthM.toDoubleOrNull() ?: 0.0,
            memberCount = concCount.toIntOrNull() ?: 1,
            cementPart = concCementPart.toDoubleOrNull() ?: 1.0,
            sandPart = concSandPart.toDoubleOrNull() ?: 1.5,
            aggregatePart = concAggPart.toDoubleOrNull() ?: 3.0,
            dryFactor = concDryFactor.toDoubleOrNull() ?: 1.54,
            waterCementRatio = concWaterRatio.toDoubleOrNull() ?: 0.5,
            pricePerM3 = concPricePerM3.toDoubleOrNull() ?: 0.0
        )

    val flooringEstimate
        get() = ConstructionCalculators.calculateFlooring(
            roomLengthFt = floorLengthFt.toDoubleOrNull() ?: 0.0,
            roomWidthFt = floorWidthFt.toDoubleOrNull() ?: 0.0,
            tileLengthInches = tileLengthIn.toDoubleOrNull() ?: 24.0,
            tileWidthInches = tileWidthIn.toDoubleOrNull() ?: 24.0,
            wastagePercent = floorWastagePct.toDoubleOrNull() ?: 10.0,
            tilesPerBox = tilesPerBox.toIntOrNull() ?: 4,
            pricePerSqFt = floorPricePerSqFt.toDoubleOrNull() ?: 0.0
        )

    val paintEstimate
        get() = ConstructionCalculators.calculatePaint(
            grossWallAreaSqFt = paintAreaSqFt.toDoubleOrNull() ?: 0.0,
            openingsDeductionSqFt = paintOpeningsSqFt.toDoubleOrNull() ?: 0.0,
            coats = paintCoats.toIntOrNull() ?: 2,
            paintCoverageSqFtPerLiter = paintCoverageSqFtL.toDoubleOrNull() ?: 120.0,
            primerCoverageSqFtPerLiter = primerCoverageSqFtL.toDoubleOrNull() ?: 140.0,
            includePrimer = includePrimer,
            wastagePercent = paintWastagePct.toDoubleOrNull() ?: 5.0,
            pricePerLiter = paintPricePerLiter.toDoubleOrNull() ?: 0.0
        )

    val steelEstimate
        get() = if (steelByRebarMode) {
            ConstructionCalculators.calculateSteelByRebar(
                barDiameterMm = steelBarDiameterMm.toDoubleOrNull() ?: 12.0,
                singleBarLengthM = steelBarLengthM.toDoubleOrNull() ?: 12.0,
                barCount = steelBarCount.toIntOrNull() ?: 0,
                wastagePercent = steelWastagePct.toDoubleOrNull() ?: 5.0,
                pricePerKg = steelPricePerKg.toDoubleOrNull() ?: 0.0
            )
        } else {
            ConstructionCalculators.calculateSteelByBuiltUpArea(
                builtUpAreaSqFt = steelAreaSqFt.toDoubleOrNull() ?: 0.0,
                kgPerSqFtAssumption = steelKgPerSqFt.toDoubleOrNull() ?: 4.0,
                wastagePercent = steelWastagePct.toDoubleOrNull() ?: 5.0,
                pricePerKg = steelPricePerKg.toDoubleOrNull() ?: 0.0
            )
        }

    val labourEstimate
        get() = ConstructionCalculators.calculateLabour(
            entries = labourRoles,
            contingencyPercent = labourContingencyPct.toDoubleOrNull() ?: 0.0
        )
}

class CalculatorsViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(CalculatorsUiState())
    val uiState: StateFlow<CalculatorsUiState> = _uiState.asStateFlow()

    fun update(transform: (CalculatorsUiState) -> CalculatorsUiState) {
        _uiState.update(transform)
    }

    fun selectType(type: CalculatorType) {
        _uiState.update { it.copy(selectedType = type) }
    }

    fun addLabourRole() {
        _uiState.update { state ->
            state.copy(
                labourRoles = state.labourRoles + LabourRoleEntry(
                    id = UUID.randomUUID().toString(),
                    roleName = "Skilled Worker",
                    workers = 1,
                    dailyRate = 25.0,
                    days = 10
                )
            )
        }
    }

    fun updateLabourRole(index: Int, updated: LabourRoleEntry) {
        _uiState.update { state ->
            val list = state.labourRoles.toMutableList()
            if (index in list.indices) list[index] = updated
            state.copy(labourRoles = list)
        }
    }

    fun removeLabourRole(index: Int) {
        _uiState.update { state ->
            if (state.labourRoles.size <= 1) state
            else state.copy(labourRoles = state.labourRoles.filterIndexed { i, _ -> i != index })
        }
    }
}
