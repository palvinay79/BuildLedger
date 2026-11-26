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
}
