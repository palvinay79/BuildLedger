package com.example.domain.calculator

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.ceil

enum class MeasurementUnit(
    val shortLabel: String,
    val displayName: String,
    val description: String,
    val areaLabel: String,
    val volumeLabel: String,
    val toMetersFactor: Double
) {
    FEET(
        shortLabel = "ft",
        displayName = "Feet (ft)",
        description = "Common for rooms, plots, tiles & walls",
        areaLabel = "sq.ft",
        volumeLabel = "cu.ft",
        toMetersFactor = 0.3048
    ),
    METERS(
        shortLabel = "m",
        displayName = "Meters (m)",
        description = "Standard metric engineering unit",
        areaLabel = "m²",
        volumeLabel = "m³",
        toMetersFactor = 1.0
    ),
    CENTIMETERS(
        shortLabel = "cm",
        displayName = "Centimeters (cm)",
        description = "Great for fine measurements & slabs",
        areaLabel = "cm²",
        volumeLabel = "cm³",
        toMetersFactor = 0.01
    ),
    INCHES(
        shortLabel = "in",
        displayName = "Inches (in)",
        description = "Handy for tiles, thickness & woodwork",
        areaLabel = "sq.in",
        volumeLabel = "cu.in",
        toMetersFactor = 0.0254
    );

    fun lengthToMeters(value: Double): Double = value * toMetersFactor
    fun lengthToFeet(value: Double): Double = lengthToMeters(value) / FEET.toMetersFactor
    fun lengthToMm(value: Double): Double = lengthToMeters(value) * 1000.0

    fun areaToSqMeters(value: Double): Double = value * toMetersFactor * toMetersFactor
    fun areaToSqFeet(value: Double): Double = areaToSqMeters(value) * 10.7639104167

    fun volumeToCubicMeters(value: Double): Double =
        value * toMetersFactor * toMetersFactor * toMetersFactor

    fun fromMeters(meters: Double): Double = meters / toMetersFactor
    fun fromSqMeters(sqMeters: Double): Double = sqMeters / (toMetersFactor * toMetersFactor)
    fun fromCubicMeters(cubicMeters: Double): Double =
        cubicMeters / (toMetersFactor * toMetersFactor * toMetersFactor)

    fun convertLengthTo(value: Double, target: MeasurementUnit): Double =
        target.fromMeters(lengthToMeters(value))

    fun convertAreaTo(value: Double, target: MeasurementUnit): Double =
        target.fromSqMeters(areaToSqMeters(value))

    fun convertVolumeTo(value: Double, target: MeasurementUnit): Double =
        target.fromCubicMeters(volumeToCubicMeters(value))

    companion object {
        fun fromKey(key: String?): MeasurementUnit {
            return entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: FEET
        }

        fun formatCleanNumber(value: Double, maxDecimals: Int = 2): String {
            if (!value.isFinite() || value <= 0.0) return ""
            return BigDecimal.valueOf(value)
                .setScale(maxDecimals, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()
        }
    }
}

enum class CalculatorType(val title: String, val shortLabel: String, val defaultCategoryName: String) {
    CEMENT("Cement", "Cement", "Cement"),
    BRICKS("Bricks", "Bricks", "Bricks"),
    SAND("Sand", "Sand", "Sand"),
    CONCRETE("Concrete", "Concrete", "Concrete"),
    FLOORING("Flooring", "Flooring", "Flooring"),
    PAINT("Wall Paint", "Paint", "Paint"),
    STEEL("Steel", "Steel", "Steel"),
    LABOUR("Labour", "Labour", "Labour")
}

data class CementEstimate(
    val wetVolumeM3: Double,
    val dryVolumeM3: Double,
    val cementVolumeM3: Double,
    val cementWeightKg: Double,
    val bagsRequired: Int,
    val estimatedCost: Double
)

data class BrickEstimate(
    val grossWallVolumeM3: Double,
    val netWallVolumeM3: Double,
    val bricksWithoutWastage: Int,
    val totalBricksWithWastage: Int,
    val mortarVolumeM3: Double,
    val estimatedCost: Double
)

data class SandEstimate(
    val wetVolumeM3: Double,
    val dryVolumeM3: Double,
    val sandVolumeM3: Double,
    val sandVolumeCft: Double,
    val sandWeightTons: Double,
    val estimatedCost: Double
)

data class ConcreteEstimate(
    val wetVolumeM3: Double,
    val dryVolumeM3: Double,
    val cementBags: Int,
    val sandM3: Double,
    val sandCft: Double,
    val aggregateM3: Double,
    val aggregateCft: Double,
    val waterLiters: Double,
    val estimatedCost: Double
)

data class FlooringEstimate(
    val netAreaSqFt: Double,
    val totalAreaWithWastageSqFt: Double,
    val totalAreaSqM: Double,
    val singleTileAreaSqFt: Double,
    val tilesRequired: Int,
    val boxesRequired: Int,
    val estimatedCost: Double
)

data class PaintEstimate(
    val netWallAreaSqFt: Double,
    val totalCoatedAreaSqFt: Double,
    val paintLiters: Double,
    val primerLiters: Double,
    val estimatedCost: Double
)

data class SteelEstimate(
    val totalWeightKg: Double,
    val totalWeightTons: Double,
    val weightWithWastageKg: Double,
    val weightWithWastageTons: Double,
    val estimatedCost: Double
)

data class LabourRoleEntry(
    val id: String,
    val roleName: String,
    val workers: Int,
    val dailyRate: Double,
    val days: Int
) {
    val subtotal: Double get() = workers.coerceAtLeast(0) * dailyRate.coerceAtLeast(0.0) * days.coerceAtLeast(0)
}

data class LabourEstimate(
    val totalWorkerDays: Int,
    val baseLabourCost: Double,
    val contingencyAmount: Double,
    val totalEstimatedCost: Double,
    val averageDailyBurn: Double
)

object ConstructionCalculators {
    private const val CEMENT_DENSITY_KG_PER_M3 = 1440.0
    private const val CFT_PER_M3 = 35.3147
    private const val SQFT_PER_SQM = 10.7639

    fun calculateCement(
        wetVolumeM3: Double,
        cementPart: Double,
        sandPart: Double,
        aggregatePart: Double,
        dryFactor: Double = 1.54,
        bagWeightKg: Double = 50.0,
        wastagePercent: Double = 5.0,
        pricePerBag: Double = 0.0
    ): CementEstimate {
        val safeVol = wetVolumeM3.coerceAtLeast(0.0)
        val totalParts = (cementPart + sandPart + aggregatePart).coerceAtLeast(0.01)
        val dryVol = safeVol * dryFactor.coerceAtLeast(1.0)
        val cementVol = dryVol * (cementPart.coerceAtLeast(0.0) / totalParts)
        val weightWithWastage = cementVol * CEMENT_DENSITY_KG_PER_M3 * (1.0 + wastagePercent.coerceAtLeast(0.0) / 100.0)
        val bags = if (weightWithWastage > 0.0 && bagWeightKg > 0.0) {
            ceil(weightWithWastage / bagWeightKg).toInt()
        } else 0
        return CementEstimate(
            wetVolumeM3 = safeVol,
            dryVolumeM3 = dryVol,
            cementVolumeM3 = cementVol,
            cementWeightKg = weightWithWastage,
            bagsRequired = bags,
            estimatedCost = ExpenseCalculator.roundMoney(bags * pricePerBag.coerceAtLeast(0.0))
        )
    }

    fun calculateBricks(
        wallLengthM: Double,
        wallHeightM: Double,
        wallThicknessMm: Double,
        openingsAreaM2: Double = 0.0,
        brickLengthMm: Double = 190.0,
        brickWidthMm: Double = 90.0,
        brickHeightMm: Double = 90.0,
        mortarThicknessMm: Double = 10.0,
        wastagePercent: Double = 5.0,
        pricePerBrick: Double = 0.0
    ): BrickEstimate {
        val grossArea = (wallLengthM.coerceAtLeast(0.0) * wallHeightM.coerceAtLeast(0.0))
        val netArea = (grossArea - openingsAreaM2.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        val thicknessM = wallThicknessMm.coerceAtLeast(0.0) / 1000.0
        val grossVol = grossArea * thicknessM
        val netVol = netArea * thicknessM

        val nominalBrickVol = ((brickLengthMm + mortarThicknessMm) / 1000.0) *
            ((brickWidthMm + mortarThicknessMm) / 1000.0) *
            ((brickHeightMm + mortarThicknessMm) / 1000.0)
        val actualBrickVol = (brickLengthMm / 1000.0) * (brickWidthMm / 1000.0) * (brickHeightMm / 1000.0)

        val baseBricks = if (netVol > 0.0 && nominalBrickVol > 0.0) {
            ceil(netVol / nominalBrickVol).toInt()
        } else 0
        val totalBricks = if (baseBricks > 0) {
            ceil(baseBricks * (1.0 + wastagePercent.coerceAtLeast(0.0) / 100.0)).toInt()
        } else 0
        val mortarVol = (netVol - (baseBricks * actualBrickVol)).coerceAtLeast(0.0)

        return BrickEstimate(
            grossWallVolumeM3 = grossVol,
            netWallVolumeM3 = netVol,
            bricksWithoutWastage = baseBricks,
            totalBricksWithWastage = totalBricks,
            mortarVolumeM3 = mortarVol,
            estimatedCost = ExpenseCalculator.roundMoney(totalBricks * pricePerBrick.coerceAtLeast(0.0))
        )
    }

    fun calculateSand(
        wetVolumeM3: Double,
        cementPart: Double,
        sandPart: Double,
        aggregatePart: Double,
        dryFactor: Double = 1.54,
        densityKgPerM3: Double = 1600.0,
        wastagePercent: Double = 5.0,
        pricePerCft: Double = 0.0
    ): SandEstimate {
        val safeVol = wetVolumeM3.coerceAtLeast(0.0)
        val totalParts = (cementPart + sandPart + aggregatePart).coerceAtLeast(0.01)
        val dryVol = safeVol * dryFactor.coerceAtLeast(1.0)
        val sandM3 = dryVol * (sandPart.coerceAtLeast(0.0) / totalParts) * (1.0 + wastagePercent.coerceAtLeast(0.0) / 100.0)
        val sandCft = sandM3 * CFT_PER_M3
        val tons = (sandM3 * densityKgPerM3.coerceAtLeast(0.0)) / 1000.0
        return SandEstimate(
            wetVolumeM3 = safeVol,
            dryVolumeM3 = dryVol,
            sandVolumeM3 = sandM3,
            sandVolumeCft = sandCft,
            sandWeightTons = tons,
            estimatedCost = ExpenseCalculator.roundMoney(sandCft * pricePerCft.coerceAtLeast(0.0))
        )
    }

    fun calculateConcrete(
        lengthM: Double,
        widthM: Double,
        depthM: Double,
        memberCount: Int = 1,
        cementPart: Double = 1.0,
        sandPart: Double = 1.5,
        aggregatePart: Double = 3.0,
        dryFactor: Double = 1.54,
        waterCementRatio: Double = 0.5,
        bagWeightKg: Double = 50.0,
        pricePerM3: Double = 0.0
    ): ConcreteEstimate {
        val wetVol = lengthM.coerceAtLeast(0.0) * widthM.coerceAtLeast(0.0) *
            depthM.coerceAtLeast(0.0) * memberCount.coerceAtLeast(1)
        val dryVol = wetVol * dryFactor.coerceAtLeast(1.0)
        val totalParts = (cementPart + sandPart + aggregatePart).coerceAtLeast(0.01)
        val cementVol = dryVol * (cementPart / totalParts)
        val cementKg = cementVol * CEMENT_DENSITY_KG_PER_M3
        val bags = if (cementKg > 0.0 && bagWeightKg > 0.0) ceil(cementKg / bagWeightKg).toInt() else 0
        val sandM3 = dryVol * (sandPart / totalParts)
        val aggM3 = dryVol * (aggregatePart / totalParts)
        val waterLiters = cementKg * waterCementRatio.coerceAtLeast(0.0)
        return ConcreteEstimate(
            wetVolumeM3 = wetVol,
            dryVolumeM3 = dryVol,
            cementBags = bags,
            sandM3 = sandM3,
            sandCft = sandM3 * CFT_PER_M3,
            aggregateM3 = aggM3,
            aggregateCft = aggM3 * CFT_PER_M3,
            waterLiters = waterLiters,
            estimatedCost = ExpenseCalculator.roundMoney(wetVol * pricePerM3.coerceAtLeast(0.0))
        )
    }

    fun calculateFlooring(
        roomLengthFt: Double,
        roomWidthFt: Double,
        tileLengthInches: Double = 24.0,
        tileWidthInches: Double = 24.0,
        wastagePercent: Double = 10.0,
        tilesPerBox: Int = 4,
        pricePerSqFt: Double = 0.0
    ): FlooringEstimate {
        val netAreaSqFt = roomLengthFt.coerceAtLeast(0.0) * roomWidthFt.coerceAtLeast(0.0)
        val totalAreaSqFt = netAreaSqFt * (1.0 + wastagePercent.coerceAtLeast(0.0) / 100.0)
        val tileAreaSqFt = (tileLengthInches.coerceAtLeast(0.1) / 12.0) * (tileWidthInches.coerceAtLeast(0.1) / 12.0)
        val tiles = if (totalAreaSqFt > 0.0 && tileAreaSqFt > 0.0) ceil(totalAreaSqFt / tileAreaSqFt).toInt() else 0
        val boxes = if (tiles > 0 && tilesPerBox > 0) ceil(tiles.toDouble() / tilesPerBox).toInt() else 0
        return FlooringEstimate(
            netAreaSqFt = netAreaSqFt,
            totalAreaWithWastageSqFt = totalAreaSqFt,
            totalAreaSqM = totalAreaSqFt / SQFT_PER_SQM,
            singleTileAreaSqFt = tileAreaSqFt,
            tilesRequired = tiles,
            boxesRequired = boxes,
            estimatedCost = ExpenseCalculator.roundMoney(totalAreaSqFt * pricePerSqFt.coerceAtLeast(0.0))
        )
    }

    fun calculatePaint(
        grossWallAreaSqFt: Double,
        openingsDeductionSqFt: Double = 0.0,
        coats: Int = 2,
        paintCoverageSqFtPerLiter: Double = 120.0,
        primerCoverageSqFtPerLiter: Double = 140.0,
        includePrimer: Boolean = true,
        wastagePercent: Double = 5.0,
        pricePerLiter: Double = 0.0
    ): PaintEstimate {
        val netArea = (grossWallAreaSqFt.coerceAtLeast(0.0) - openingsDeductionSqFt.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        val coatedArea = netArea * coats.coerceAtLeast(1)
        val multiplier = 1.0 + wastagePercent.coerceAtLeast(0.0) / 100.0
        val paintLiters = if (paintCoverageSqFtPerLiter > 0.0) (coatedArea / paintCoverageSqFtPerLiter) * multiplier else 0.0
        val primerLiters = if (includePrimer && primerCoverageSqFtPerLiter > 0.0) (netArea / primerCoverageSqFtPerLiter) * multiplier else 0.0
        val totalCost = (paintLiters + primerLiters) * pricePerLiter.coerceAtLeast(0.0)
        return PaintEstimate(
            netWallAreaSqFt = netArea,
            totalCoatedAreaSqFt = coatedArea,
            paintLiters = paintLiters,
            primerLiters = primerLiters,
            estimatedCost = ExpenseCalculator.roundMoney(totalCost)
        )
    }

    fun calculateSteelByBuiltUpArea(
        builtUpAreaSqFt: Double,
        kgPerSqFtAssumption: Double = 4.0,
        wastagePercent: Double = 5.0,
        pricePerKg: Double = 0.0
    ): SteelEstimate {
        val baseKg = builtUpAreaSqFt.coerceAtLeast(0.0) * kgPerSqFtAssumption.coerceAtLeast(0.0)
        val withWastageKg = baseKg * (1.0 + wastagePercent.coerceAtLeast(0.0) / 100.0)
        return SteelEstimate(
            totalWeightKg = baseKg,
            totalWeightTons = baseKg / 1000.0,
            weightWithWastageKg = withWastageKg,
            weightWithWastageTons = withWastageKg / 1000.0,
            estimatedCost = ExpenseCalculator.roundMoney(withWastageKg * pricePerKg.coerceAtLeast(0.0))
        )
    }

    fun calculateSteelByRebar(
        barDiameterMm: Double,
        singleBarLengthM: Double,
        barCount: Int,
        wastagePercent: Double = 5.0,
        pricePerKg: Double = 0.0
    ): SteelEstimate {
        val unitWeightPerMeter = (barDiameterMm.coerceAtLeast(0.0) * barDiameterMm.coerceAtLeast(0.0)) / 162.2
        val baseKg = unitWeightPerMeter * singleBarLengthM.coerceAtLeast(0.0) * barCount.coerceAtLeast(0)
        val withWastageKg = baseKg * (1.0 + wastagePercent.coerceAtLeast(0.0) / 100.0)
        return SteelEstimate(
            totalWeightKg = baseKg,
            totalWeightTons = baseKg / 1000.0,
            weightWithWastageKg = withWastageKg,
            weightWithWastageTons = withWastageKg / 1000.0,
            estimatedCost = ExpenseCalculator.roundMoney(withWastageKg * pricePerKg.coerceAtLeast(0.0))
        )
    }

    fun calculateLabour(
        entries: List<LabourRoleEntry>,
        contingencyPercent: Double = 5.0
    ): LabourEstimate {
        val baseCost = entries.sumOf { it.subtotal }
        val totalWorkerDays = entries.sumOf { it.workers.coerceAtLeast(0) * it.days.coerceAtLeast(0) }
        val maxDays = entries.maxOfOrNull { it.days }?.coerceAtLeast(1) ?: 1
        val contingency = ExpenseCalculator.roundMoney(baseCost * (contingencyPercent.coerceAtLeast(0.0) / 100.0))
        val total = ExpenseCalculator.roundMoney(baseCost + contingency)
        val dailyBurn = ExpenseCalculator.roundMoney(total / maxDays)
        return LabourEstimate(
            totalWorkerDays = totalWorkerDays,
            baseLabourCost = ExpenseCalculator.roundMoney(baseCost),
            contingencyAmount = contingency,
            totalEstimatedCost = total,
            averageDailyBurn = dailyBurn
        )
    }
}
