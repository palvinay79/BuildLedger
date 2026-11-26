package com.example.domain.calculator

import com.example.data.local.PaymentStatus
import kotlin.math.roundToLong

data class ExpenseLineDraft(
    val id: String,
    val itemName: String = "",
    val description: String = "",
    val quantityText: String = "1",
    val unit: String = "Bags",
    val rateText: String = ""
) {
    val quantity: Double get() = quantityText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val rate: Double get() = rateText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val lineTotal: Double get() = ExpenseCalculator.roundMoney(quantity * rate)
}

data class ExpenseCalculationBreakdown(
    val subtotal: Double,
    val discount: Double,
    val taxableAmount: Double,
    val taxPercentage: Double,
    val taxAmount: Double,
    val transportationCharges: Double,
    val grandTotal: Double,
    val paidAmount: Double,
    val unpaidAmount: Double
)

object ExpenseCalculator {
    fun roundMoney(value: Double): Double {
        if (value.isNaN() || value.isInfinite()) return 0.0
        return (value * 100.0).roundToLong() / 100.0
    }

    fun calculate(
        lineTotals: List<Double>,
        discount: Double,
        taxPercentage: Double,
        transportationCharges: Double,
        paymentStatus: String,
        partialPaidInput: Double
    ): ExpenseCalculationBreakdown {
        val subtotal = roundMoney(lineTotals.sumOf { it.coerceAtLeast(0.0) })
        val safeDiscount = roundMoney(discount.coerceIn(0.0, subtotal))
        val taxableAmount = roundMoney((subtotal - safeDiscount).coerceAtLeast(0.0))
        val safeTaxPercent = taxPercentage.coerceIn(0.0, 100.0)
        val taxAmount = roundMoney(taxableAmount * (safeTaxPercent / 100.0))
        val safeTransport = roundMoney(transportationCharges.coerceAtLeast(0.0))
        val grandTotal = roundMoney(taxableAmount + taxAmount + safeTransport)

        val paidAmount = when (paymentStatus) {
            PaymentStatus.PAID -> grandTotal
            PaymentStatus.UNPAID -> 0.0
            PaymentStatus.PARTIALLY_PAID -> roundMoney(partialPaidInput.coerceIn(0.0, grandTotal))
            else -> grandTotal
        }
        val unpaidAmount = roundMoney((grandTotal - paidAmount).coerceAtLeast(0.0))

        return ExpenseCalculationBreakdown(
            subtotal = subtotal,
            discount = safeDiscount,
            taxableAmount = taxableAmount,
            taxPercentage = safeTaxPercent,
            taxAmount = taxAmount,
            transportationCharges = safeTransport,
            grandTotal = grandTotal,
            paidAmount = paidAmount,
            unpaidAmount = unpaidAmount
        )
    }
}
