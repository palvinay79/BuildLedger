package com.example.ui.calculators

import androidx.lifecycle.ViewModel
import com.example.domain.calculator.CalculatorType
import com.example.domain.calculator.ConstructionCalculators
import com.example.domain.calculator.LabourRoleEntry
import com.example.domain.calculator.MeasurementUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

data class CalculatorsUiState(
    val selectedType: CalculatorType = CalculatorType.CEMENT,
    val unit: MeasurementUnit = MeasurementUnit.FEET,
    val currencyCode: String = "USD",

    // 1. Cement (supports simple L x W x Thickness OR direct volume)
    val cementUseDimensions: Boolean = true,
    val cementLength: String = "20",
    val cementWidth: String = "15",
    val cementDepth: String = "0.5",
    val cementVolume: String = "150",
    val cementPart: String = "1",
    val cementSandPart: String = "1.5",
    val cementAggPart: String = "3",
    val cementDryFactor: String = "1.54",
    val cementBagWeightKg: String = "50",
    val cementWastagePct: String = "5",
    val cementPricePerBag: String = "",

    // 2. Bricks (Length & Height in active unit, wall thickness with easy presets)
    val brickWallLength: String = "30",
    val brickWallHeight: String = "10",
    val brickWallThicknessMm: String = "230",
    val brickOpeningsArea: String = "20",
    val brickLengthMm: String = "190",
    val brickWidthMm: String = "90",
    val brickHeightMm: String = "90",
    val brickMortarMm: String = "10",
    val brickWastagePct: String = "5",
    val brickPricePerUnit: String = "",

    // 3. Sand (supports simple L x W x Thickness OR direct volume)
    val sandUseDimensions: Boolean = true,
    val sandLength: String = "20",
    val sandWidth: String = "15",
    val sandDepth: String = "0.5",
    val sandVolume: String = "150",
    val sandCementPart: String = "1",
    val sandPart: String = "4",
    val sandAggPart: String = "0",
    val sandDryFactor: String = "1.33",
    val sandDensityKgM3: String = "1600",
    val sandWastagePct: String = "5",
    val sandPricePerCft: String = "",

    // 4. Concrete (Length, Width, Thickness in active unit)
    val concLength: String = "20",
    val concWidth: String = "15",
    val concDepth: String = "0.5",
    val concCount: String = "1",
    val concCementPart: String = "1",
    val concSandPart: String = "1.5",
    val concAggPart: String = "3",
    val concDryFactor: String = "1.54",
    val concWaterRatio: String = "0.5",
    val concPricePerM3: String = "",

    // 5. Flooring (Room dimensions in active unit + room count + tile size presets)
    val floorLength: String = "20",
    val floorWidth: String = "15",
    val floorRoomCount: String = "1",
    val tileLengthIn: String = "24",
    val tileWidthIn: String = "24",
    val floorWastagePct: String = "10",
    val tilesPerBox: String = "4",
    val floorPricePerSqFt: String = "",

    // 6. Paint (Room dimensions OR direct wall area in active unit)
    val paintByRoom: Boolean = true,
    val paintRoomLength: String = "16",
    val paintRoomWidth: String = "12",
    val paintWallHeight: String = "10",
    val paintDirectArea: String = "560",
    val paintOpeningsArea: String = "40",
    val paintCoats: String = "2",
    val paintCoverageSqFtL: String = "120",
    val primerCoverageSqFtL: String = "140",
    val includePrimer: Boolean = true,
    val paintWastagePct: String = "5",
    val paintPricePerLiter: String = "",

    // 7. Steel (Area in active unit OR rebar bars with bar length in active unit)
    val steelByRebarMode: Boolean = false,
    val steelArea: String = "1500",
    val steelKgPerSqFt: String = "4.0",
    val steelBarDiameterMm: String = "12",
    val steelBarLength: String = "40",
    val steelBarCount: String = "50",
    val steelWastagePct: String = "5",
    val steelPricePerKg: String = "",

    // 8. Labour
    val labourRoles: List<LabourRoleEntry> = listOf(
        LabourRoleEntry(id = "mason", roleName = "Mason", workers = 2, dailyRate = 35.0, days = 15),
        LabourRoleEntry(id = "helper", roleName = "Helper", workers = 4, dailyRate = 20.0, days = 15)
    ),
    val labourContingencyPct: String = "5"
) {
    val cementWetVolumeM3: Double
        get() = if (cementUseDimensions) {
            unit.lengthToMeters(cementLength.toDoubleOrNull() ?: 0.0) *
                unit.lengthToMeters(cementWidth.toDoubleOrNull() ?: 0.0) *
                unit.lengthToMeters(cementDepth.toDoubleOrNull() ?: 0.0)
        } else {
            unit.volumeToCubicMeters(cementVolume.toDoubleOrNull() ?: 0.0)
        }

    val cementEstimate
        get() = ConstructionCalculators.calculateCement(
            wetVolumeM3 = cementWetVolumeM3,
            cementPart = cementPart.toDoubleOrNull() ?: 1.0,
            sandPart = cementSandPart.toDoubleOrNull() ?: 1.5,
            aggregatePart = cementAggPart.toDoubleOrNull() ?: 3.0,
            dryFactor = cementDryFactor.toDoubleOrNull() ?: 1.54,
            bagWeightKg = cementBagWeightKg.toDoubleOrNull() ?: 50.0,
            wastagePercent = cementWastagePct.toDoubleOrNull() ?: 0.0,
            pricePerBag = cementPricePerBag.toDoubleOrNull() ?: 0.0
        )

    val brickEstimate
        get() = ConstructionCalculators.calculateBricks(
            wallLengthM = unit.lengthToMeters(brickWallLength.toDoubleOrNull() ?: 0.0),
            wallHeightM = unit.lengthToMeters(brickWallHeight.toDoubleOrNull() ?: 0.0),
            wallThicknessMm = brickWallThicknessMm.toDoubleOrNull() ?: 230.0,
            openingsAreaM2 = unit.areaToSqMeters(brickOpeningsArea.toDoubleOrNull() ?: 0.0),
            brickLengthMm = brickLengthMm.toDoubleOrNull() ?: 190.0,
            brickWidthMm = brickWidthMm.toDoubleOrNull() ?: 90.0,
            brickHeightMm = brickHeightMm.toDoubleOrNull() ?: 90.0,
            mortarThicknessMm = brickMortarMm.toDoubleOrNull() ?: 10.0,
            wastagePercent = brickWastagePct.toDoubleOrNull() ?: 0.0,
            pricePerBrick = brickPricePerUnit.toDoubleOrNull() ?: 0.0
        )

    val sandWetVolumeM3: Double
        get() = if (sandUseDimensions) {
            unit.lengthToMeters(sandLength.toDoubleOrNull() ?: 0.0) *
                unit.lengthToMeters(sandWidth.toDoubleOrNull() ?: 0.0) *
                unit.lengthToMeters(sandDepth.toDoubleOrNull() ?: 0.0)
        } else {
            unit.volumeToCubicMeters(sandVolume.toDoubleOrNull() ?: 0.0)
        }

    val sandEstimate
        get() = ConstructionCalculators.calculateSand(
            wetVolumeM3 = sandWetVolumeM3,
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
            lengthM = unit.lengthToMeters(concLength.toDoubleOrNull() ?: 0.0),
            widthM = unit.lengthToMeters(concWidth.toDoubleOrNull() ?: 0.0),
            depthM = unit.lengthToMeters(concDepth.toDoubleOrNull() ?: 0.0),
            memberCount = concCount.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            cementPart = concCementPart.toDoubleOrNull() ?: 1.0,
            sandPart = concSandPart.toDoubleOrNull() ?: 1.5,
            aggregatePart = concAggPart.toDoubleOrNull() ?: 3.0,
            dryFactor = concDryFactor.toDoubleOrNull() ?: 1.54,
            waterCementRatio = concWaterRatio.toDoubleOrNull() ?: 0.5,
            pricePerM3 = concPricePerM3.toDoubleOrNull() ?: 0.0
        )

    val flooringEstimate: com.example.domain.calculator.FlooringEstimate
        get() {
            val rooms = floorRoomCount.toIntOrNull()?.coerceAtLeast(1) ?: 1
            return ConstructionCalculators.calculateFlooring(
                roomLengthFt = unit.lengthToFeet(floorLength.toDoubleOrNull() ?: 0.0) * rooms,
                roomWidthFt = unit.lengthToFeet(floorWidth.toDoubleOrNull() ?: 0.0),
                tileLengthInches = tileLengthIn.toDoubleOrNull() ?: 24.0,
                tileWidthInches = tileWidthIn.toDoubleOrNull() ?: 24.0,
                wastagePercent = floorWastagePct.toDoubleOrNull() ?: 10.0,
                tilesPerBox = tilesPerBox.toIntOrNull() ?: 4,
                pricePerSqFt = floorPricePerSqFt.toDoubleOrNull() ?: 0.0
            )
        }

    val paintGrossWallAreaSqFt: Double
        get() = if (paintByRoom) {
            val l = unit.lengthToFeet(paintRoomLength.toDoubleOrNull() ?: 0.0)
            val w = unit.lengthToFeet(paintRoomWidth.toDoubleOrNull() ?: 0.0)
            val h = unit.lengthToFeet(paintWallHeight.toDoubleOrNull() ?: 0.0)
            2.0 * (l + w) * h
        } else {
            unit.areaToSqFeet(paintDirectArea.toDoubleOrNull() ?: 0.0)
        }

    val paintEstimate
        get() = ConstructionCalculators.calculatePaint(
            grossWallAreaSqFt = paintGrossWallAreaSqFt,
            openingsDeductionSqFt = unit.areaToSqFeet(paintOpeningsArea.toDoubleOrNull() ?: 0.0),
            coats = paintCoats.toIntOrNull()?.coerceAtLeast(1) ?: 2,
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
                singleBarLengthM = unit.lengthToMeters(steelBarLength.toDoubleOrNull() ?: 0.0),
                barCount = steelBarCount.toIntOrNull() ?: 0,
                wastagePercent = steelWastagePct.toDoubleOrNull() ?: 5.0,
                pricePerKg = steelPricePerKg.toDoubleOrNull() ?: 0.0
            )
        } else {
            ConstructionCalculators.calculateSteelByBuiltUpArea(
                builtUpAreaSqFt = unit.areaToSqFeet(steelArea.toDoubleOrNull() ?: 0.0),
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

    companion object {
        fun defaultsForUnit(unit: MeasurementUnit, selectedType: CalculatorType = CalculatorType.CEMENT): CalculatorsUiState {
            return when (unit) {
                MeasurementUnit.FEET -> CalculatorsUiState(selectedType = selectedType, unit = unit)
                MeasurementUnit.METERS -> CalculatorsUiState(
                    selectedType = selectedType,
                    unit = unit,
                    cementLength = "6",
                    cementWidth = "4.5",
                    cementDepth = "0.15",
                    cementVolume = "4",
                    brickWallLength = "10",
                    brickWallHeight = "3",
                    brickOpeningsArea = "2",
                    sandLength = "6",
                    sandWidth = "4.5",
                    sandDepth = "0.15",
                    sandVolume = "4",
                    concLength = "6",
                    concWidth = "4.5",
                    concDepth = "0.15",
                    floorLength = "6",
                    floorWidth = "4.5",
                    paintRoomLength = "5",
                    paintRoomWidth = "4",
                    paintWallHeight = "3",
                    paintDirectArea = "54",
                    paintOpeningsArea = "4",
                    steelArea = "140",
                    steelBarLength = "12"
                )
                MeasurementUnit.CENTIMETERS -> CalculatorsUiState(
                    selectedType = selectedType,
                    unit = unit,
                    cementLength = "600",
                    cementWidth = "450",
                    cementDepth = "15",
                    cementVolume = "4000000",
                    brickWallLength = "1000",
                    brickWallHeight = "300",
                    brickOpeningsArea = "20000",
                    sandLength = "600",
                    sandWidth = "450",
                    sandDepth = "15",
                    sandVolume = "4000000",
                    concLength = "600",
                    concWidth = "450",
                    concDepth = "15",
                    floorLength = "600",
                    floorWidth = "450",
                    paintRoomLength = "500",
                    paintRoomWidth = "400",
                    paintWallHeight = "300",
                    paintDirectArea = "540000",
                    paintOpeningsArea = "40000",
                    steelArea = "1400000",
                    steelBarLength = "1200"
                )
                MeasurementUnit.INCHES -> CalculatorsUiState(
                    selectedType = selectedType,
                    unit = unit,
                    cementLength = "240",
                    cementWidth = "180",
                    cementDepth = "6",
                    cementVolume = "259200",
                    brickWallLength = "360",
                    brickWallHeight = "120",
                    brickOpeningsArea = "2880",
                    sandLength = "240",
                    sandWidth = "180",
                    sandDepth = "6",
                    sandVolume = "259200",
                    concLength = "240",
                    concWidth = "180",
                    concDepth = "6",
                    floorLength = "240",
                    floorWidth = "180",
                    paintRoomLength = "192",
                    paintRoomWidth = "144",
                    paintWallHeight = "120",
                    paintDirectArea = "80640",
                    paintOpeningsArea = "5760",
                    steelArea = "216000",
                    steelBarLength = "480"
                )
            }
        }
    }
}

class CalculatorsViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(CalculatorsUiState())
    val uiState: StateFlow<CalculatorsUiState> = _uiState.asStateFlow()

    private var lastSyncedDefaultUnit: MeasurementUnit? = null

    fun syncDefaultUnit(defaultUnit: MeasurementUnit) {
        if (lastSyncedDefaultUnit == defaultUnit) return
        val firstInit = lastSyncedDefaultUnit == null
        lastSyncedDefaultUnit = defaultUnit
        if (firstInit) {
            _uiState.update { current ->
                CalculatorsUiState.defaultsForUnit(defaultUnit, selectedType = current.selectedType)
            }
        } else {
            selectUnit(defaultUnit)
        }
    }

    fun selectUnit(newUnit: MeasurementUnit) {
        _uiState.update { state ->
            if (state.unit == newUnit) return@update state
            val old = state.unit
            fun convLen(raw: String): String {
                val v = raw.toDoubleOrNull() ?: return raw
                return MeasurementUnit.formatCleanNumber(old.convertLengthTo(v, newUnit), 2)
            }
            fun convArea(raw: String): String {
                val v = raw.toDoubleOrNull() ?: return raw
                return MeasurementUnit.formatCleanNumber(old.convertAreaTo(v, newUnit), 2)
            }
            fun convVol(raw: String): String {
                val v = raw.toDoubleOrNull() ?: return raw
                return MeasurementUnit.formatCleanNumber(old.convertVolumeTo(v, newUnit), 2)
            }

            state.copy(
                unit = newUnit,
                cementLength = convLen(state.cementLength),
                cementWidth = convLen(state.cementWidth),
                cementDepth = convLen(state.cementDepth),
                cementVolume = convVol(state.cementVolume),
                brickWallLength = convLen(state.brickWallLength),
                brickWallHeight = convLen(state.brickWallHeight),
                brickOpeningsArea = convArea(state.brickOpeningsArea),
                sandLength = convLen(state.sandLength),
                sandWidth = convLen(state.sandWidth),
                sandDepth = convLen(state.sandDepth),
                sandVolume = convVol(state.sandVolume),
                concLength = convLen(state.concLength),
                concWidth = convLen(state.concWidth),
                concDepth = convLen(state.concDepth),
                floorLength = convLen(state.floorLength),
                floorWidth = convLen(state.floorWidth),
                paintRoomLength = convLen(state.paintRoomLength),
                paintRoomWidth = convLen(state.paintRoomWidth),
                paintWallHeight = convLen(state.paintWallHeight),
                paintDirectArea = convArea(state.paintDirectArea),
                paintOpeningsArea = convArea(state.paintOpeningsArea),
                steelArea = convArea(state.steelArea),
                steelBarLength = convLen(state.steelBarLength)
            )
        }
    }

    fun resetToDefaults() {
        _uiState.update { current ->
            CalculatorsUiState.defaultsForUnit(current.unit, selectedType = current.selectedType)
        }
    }

    fun update(transform: (CalculatorsUiState) -> CalculatorsUiState) {
        _uiState.update(transform)
    }

    fun selectType(type: CalculatorType) {
        _uiState.update { it.copy(selectedType = type) }
    }

    fun addLabourRole(roleName: String = "Skilled Worker", defaultRate: Double = 25.0) {
        _uiState.update { state ->
            state.copy(
                labourRoles = state.labourRoles + LabourRoleEntry(
                    id = UUID.randomUUID().toString(),
                    roleName = roleName,
                    workers = 1,
                    dailyRate = defaultRate,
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
