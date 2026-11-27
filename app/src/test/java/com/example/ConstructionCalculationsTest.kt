package com.example

import com.example.data.local.PaymentStatus
import com.example.domain.calculator.ConstructionCalculators
import com.example.domain.calculator.ExpenseCalculator
import com.example.domain.calculator.LabourRoleEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConstructionCalculationsTest {

    @Test
    fun expenseCalculator_multiItemDiscountTaxTransport_andPartialPayment() {
        val result = ExpenseCalculator.calculate(
            lineTotals = listOf(1000.0, 500.0),
            discount = 100.0,
            taxPercentage = 10.0,
            transportationCharges = 50.0,
            paymentStatus = PaymentStatus.PARTIALLY_PAID,
            partialPaidInput = 600.0
        )
        assertEquals(1500.0, result.subtotal, 0.01)
        assertEquals(1400.0, result.taxableAmount, 0.01)
        assertEquals(140.0, result.taxAmount, 0.01)
        assertEquals(1590.0, result.grandTotal, 0.01)
        assertEquals(600.0, result.paidAmount, 0.01)
        assertEquals(990.0, result.unpaidAmount, 0.01)
    }

    @Test
    fun expenseCalculator_paidAndUnpaidStatusResolution() {
        val paid = ExpenseCalculator.calculate(
            lineTotals = listOf(250.5),
            discount = 0.0,
            taxPercentage = 0.0,
            transportationCharges = 0.0,
            paymentStatus = PaymentStatus.PAID,
            partialPaidInput = 0.0
        )
        assertEquals(250.5, paid.paidAmount, 0.01)
        assertEquals(0.0, paid.unpaidAmount, 0.01)

        val unpaid = ExpenseCalculator.calculate(
            lineTotals = listOf(250.5),
            discount = 0.0,
            taxPercentage = 0.0,
            transportationCharges = 0.0,
            paymentStatus = PaymentStatus.UNPAID,
            partialPaidInput = 100.0
        )
        assertEquals(0.0, unpaid.paidAmount, 0.01)
        assertEquals(250.5, unpaid.unpaidAmount, 0.01)
    }

    @Test
    fun constructionCalculators_allEightReturnPositiveValidEstimates() {
        val cement = ConstructionCalculators.calculateCement(10.0, 1.0, 2.0, 4.0)
        assertTrue(cement.bagsRequired > 0)

        val bricks = ConstructionCalculators.calculateBricks(10.0, 3.0, 230.0, 2.0)
        assertTrue(bricks.totalBricksWithWastage > bricks.bricksWithoutWastage)

        val sand = ConstructionCalculators.calculateSand(10.0, 1.0, 4.0, 0.0)
        assertTrue(sand.sandVolumeCft > 0.0)

        val concrete = ConstructionCalculators.calculateConcrete(6.0, 4.0, 0.15)
        assertEquals(3.6, concrete.wetVolumeM3, 0.01)
        assertTrue(concrete.cementBags > 0)

        val flooring = ConstructionCalculators.calculateFlooring(20.0, 15.0)
        assertEquals(300.0, flooring.netAreaSqFt, 0.01)
        assertTrue(flooring.tilesRequired > 0)

        val paint = ConstructionCalculators.calculatePaint(1200.0, 120.0, 2)
        assertEquals(1080.0, paint.netWallAreaSqFt, 0.01)
        assertTrue(paint.paintLiters > 0.0)

        val steelArea = ConstructionCalculators.calculateSteelByBuiltUpArea(1500.0, 4.0)
        assertEquals(6000.0, steelArea.totalWeightKg, 0.01)

        val steelBar = ConstructionCalculators.calculateSteelByRebar(12.0, 12.0, 50)
        assertTrue(steelBar.totalWeightKg > 500.0)

        val labour = ConstructionCalculators.calculateLabour(
            entries = listOf(LabourRoleEntry("1", "Mason", 2, 30.0, 10)),
            contingencyPercent = 10.0
        )
        assertEquals(600.0, labour.baseLabourCost, 0.01)
        assertEquals(660.0, labour.totalEstimatedCost, 0.01)
    }

    @Test
    fun measurementUnit_conversionsAcrossFeetMetersCmInches() {
        val tenFeetInMeters = com.example.domain.calculator.MeasurementUnit.FEET.lengthToMeters(10.0)
        assertEquals(3.048, tenFeetInMeters, 0.001)

        val oneMeterInCm = com.example.domain.calculator.MeasurementUnit.METERS
            .convertLengthTo(1.0, com.example.domain.calculator.MeasurementUnit.CENTIMETERS)
        assertEquals(100.0, oneMeterInCm, 0.001)

        val twelveInchesInFeet = com.example.domain.calculator.MeasurementUnit.INCHES
            .convertLengthTo(12.0, com.example.domain.calculator.MeasurementUnit.FEET)
        assertEquals(1.0, twelveInchesInFeet, 0.001)

        val tenSqMetersInSqFt = com.example.domain.calculator.MeasurementUnit.METERS.areaToSqFeet(10.0)
        assertEquals(107.639, tenSqMetersInSqFt, 0.01)
    }

    @Test
    fun siteInventory_calculatesPurchasedConsumedCurrentStockAndLowStock() {
        val cement = com.example.data.local.MaterialItemEntity(
            id = 1L,
            projectId = 10L,
            name = "Cement",
            unit = "Bags",
            lowStockThreshold = 25.0
        )
        val txs = listOf(
            com.example.data.local.MaterialTransactionEntity(
                id = 1L,
                materialId = 1L,
                projectId = 10L,
                type = com.example.data.local.MaterialTxType.PURCHASE,
                quantity = 100.0,
                unitPrice = 400.0,
                totalCost = 40000.0,
                supplierName = "Apex Supplies"
            ),
            com.example.data.local.MaterialTransactionEntity(
                id = 2L,
                materialId = 1L,
                projectId = 10L,
                type = com.example.data.local.MaterialTxType.CONSUME,
                quantity = 80.0
            )
        )
        val overview = com.example.domain.calculator.SiteManagementCalculator.summarizeMaterials(
            materials = listOf(cement),
            transactions = txs
        )
        assertEquals(1, overview.totalMaterialsCount)
        assertEquals(1, overview.lowStockCount)
        val summary = overview.items.first()
        assertEquals(100.0, summary.totalPurchased, 0.01)
        assertEquals(80.0, summary.totalConsumed, 0.01)
        assertEquals(20.0, summary.currentStock, 0.01)
        assertEquals(400.0, summary.averageUnitPrice, 0.01)
        assertEquals(8000.0, summary.remainingStockValue, 0.01)
        assertTrue(summary.isLowStock)
    }

    @Test
    fun sitePayroll_calculatesDailyWageOvertimeAdvancesAndContractPending() {
        val now = System.currentTimeMillis()
        val mason = com.example.data.local.WorkerEntity(
            id = 1L,
            projectId = 10L,
            name = "Rajesh",
            roleType = com.example.data.local.WorkerRoleType.WORKER,
            payType = com.example.data.local.PayType.DAILY_WAGE,
            rate = 800.0
        )
        val contractor = com.example.data.local.WorkerEntity(
            id = 2L,
            projectId = 10L,
            name = "Tile Pro",
            roleType = com.example.data.local.WorkerRoleType.CONTRACTOR,
            payType = com.example.data.local.PayType.CONTRACT_RATE,
            rate = 15000.0
        )
        val attendance = listOf(
            com.example.data.local.WorkerAttendanceEntity(
                id = 1L,
                workerId = 1L,
                projectId = 10L,
                dateKey = "2026-11-26",
                dateMillis = now,
                status = com.example.data.local.AttendanceStatus.PRESENT,
                dayWeight = 1.0,
                overtimeBonus = 200.0
            ),
            com.example.data.local.WorkerAttendanceEntity(
                id = 2L,
                workerId = 1L,
                projectId = 10L,
                dateKey = "2026-11-25",
                dateMillis = now,
                status = com.example.data.local.AttendanceStatus.HALF_DAY,
                dayWeight = 0.5,
                overtimeBonus = 0.0
            )
        )
        val payments = listOf(
            com.example.data.local.WorkerPaymentEntity(
                id = 1L,
                workerId = 1L,
                projectId = 10L,
                paymentType = com.example.data.local.WorkerPaymentType.ADVANCE,
                amount = 500.0,
                paymentDateMillis = now
            ),
            com.example.data.local.WorkerPaymentEntity(
                id = 2L,
                workerId = 2L,
                projectId = 10L,
                paymentType = com.example.data.local.WorkerPaymentType.ADVANCE,
                amount = 5000.0,
                paymentDateMillis = now
            )
        )

        val overview = com.example.domain.calculator.SiteManagementCalculator.summarizePayroll(
            workers = listOf(mason, contractor),
            attendance = attendance,
            payments = payments,
            period = com.example.domain.calculator.PayrollPeriod.WEEKLY,
            selectedDateKey = "2026-11-26",
            anchorMillis = now
        )

        val masonSummary = overview.workers.first { it.worker.id == 1L }
        assertEquals(1.5, masonSummary.daysWorkedInPeriod, 0.01)
        // 1.5 * 800 + 200 OT = 1400 earned; 500 advance -> 900 pending
        assertEquals(1400.0, masonSummary.earnedInPeriod, 0.01)
        assertEquals(500.0, masonSummary.totalAdvancesAllTime, 0.01)
        assertEquals(900.0, masonSummary.overallPendingBalance, 0.01)

        val contractorSummary = overview.workers.first { it.worker.id == 2L }
        assertEquals(15000.0, contractorSummary.totalEarnedAllTime, 0.01)
        assertEquals(10000.0, contractorSummary.overallPendingBalance, 0.01)

        assertEquals(10900.0, overview.totalPendingWagesAllTime, 0.01)
        assertEquals(1, overview.presentCountOnSelectedDate)
    }

    @Test
    fun formatters_countryWiseCurrencyAndCompactNotation() {
        // India (INR) - Indian 3-2-2 grouping + K / L / Cr (no Millions 'M')
        assertEquals("₹1,50,000.00", com.example.domain.util.Formatters.formatCurrency(150_000.0, "INR"))
        assertEquals("₹1,25,00,000.00", com.example.domain.util.Formatters.formatCurrency(12_500_000.0, "INR"))
        assertEquals("₹45K", com.example.domain.util.Formatters.formatCompactCurrency(45_000.0, "INR"))
        assertEquals("₹1.5L", com.example.domain.util.Formatters.formatCompactCurrency(150_000.0, "INR"))
        assertEquals("₹12.5L", com.example.domain.util.Formatters.formatCompactCurrency(1_250_000.0, "INR"))
        assertEquals("₹1.25Cr", com.example.domain.util.Formatters.formatCompactCurrency(12_500_000.0, "INR"))
        assertEquals("-₹2L", com.example.domain.util.Formatters.formatCompactCurrency(-200_000.0, "INR"))

        // Pakistan (PKR) & Bangladesh (BDT) - South Asian L / Cr
        assertEquals("Rs 1.5L", com.example.domain.util.Formatters.formatCompactCurrency(150_000.0, "PKR"))
        assertEquals("৳2.5Cr", com.example.domain.util.Formatters.formatCompactCurrency(25_000_000.0, "BDT"))

        // US (USD) & Western - K / M / B
        assertEquals("$1,250,000.00", com.example.domain.util.Formatters.formatCurrency(1_250_000.0, "USD"))
        assertEquals("$1.25M", com.example.domain.util.Formatters.formatCompactCurrency(1_250_000.0, "USD"))
        assertEquals("$2.5B", com.example.domain.util.Formatters.formatCompactCurrency(2_500_000_000.0, "USD"))
        assertEquals("£750K", com.example.domain.util.Formatters.formatCompactCurrency(750_000.0, "GBP"))

        // Japan (JPY) - zero decimals + 万 / 億
        assertEquals("¥150,000", com.example.domain.util.Formatters.formatCurrency(150_000.0, "JPY"))
        assertEquals("¥15万", com.example.domain.util.Formatters.formatCompactCurrency(150_000.0, "JPY"))
        assertEquals("¥1.5億", com.example.domain.util.Formatters.formatCompactCurrency(150_000_000.0, "JPY"))

        // China (CNY) - 万 / 亿
        assertEquals("¥15万", com.example.domain.util.Formatters.formatCompactCurrency(150_000.0, "CNY"))
        assertEquals("¥1.5亿", com.example.domain.util.Formatters.formatCompactCurrency(150_000_000.0, "CNY"))

        // Indonesia (IDR) - zero decimals + rb / jt / M
        assertEquals("Rp 1,500,000", com.example.domain.util.Formatters.formatCurrency(1_500_000.0, "IDR"))
        assertEquals("Rp 500rb", com.example.domain.util.Formatters.formatCompactCurrency(500_000.0, "IDR"))
        assertEquals("Rp 1.5jt", com.example.domain.util.Formatters.formatCompactCurrency(1_500_000.0, "IDR"))
        assertEquals("Rp 2.5M", com.example.domain.util.Formatters.formatCompactCurrency(2_500_000_000.0, "IDR"))
    }
}

