package com.example.domain.util

import android.content.Context
import android.net.Uri
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

data class CurrencyOption(
    val code: String,
    val symbol: String,
    val label: String
)

object Formatters {
    val supportedCurrencies: List<CurrencyOption> = listOf(
        CurrencyOption("USD", "$", "USD ($) - US Dollar"),
        CurrencyOption("INR", "₹", "INR (₹) - Indian Rupee"),
        CurrencyOption("EUR", "€", "EUR (€) - Euro"),
        CurrencyOption("GBP", "£", "GBP (£) - British Pound"),
        CurrencyOption("AED", "AED ", "AED - UAE Dirham"),
        CurrencyOption("CAD", "C$", "CAD (C$) - Canadian Dollar"),
        CurrencyOption("AUD", "A$", "AUD (A$) - Australian Dollar"),
        CurrencyOption("SAR", "SAR ", "SAR - Saudi Riyal"),
        CurrencyOption("PKR", "Rs ", "PKR (Rs) - Pakistani Rupee"),
        CurrencyOption("BDT", "৳", "BDT (৳) - Bangladeshi Taka"),
        CurrencyOption("PHP", "₱", "PHP (₱) - Philippine Peso"),
        CurrencyOption("ZAR", "R ", "ZAR (R) - South African Rand"),
        CurrencyOption("NGN", "₦", "NGN (₦) - Nigerian Naira"),
        CurrencyOption("KES", "KSh ", "KES (KSh) - Kenyan Shilling")
    )

    val projectTypes: List<String> = listOf(
        "House",
        "Shop",
        "Office",
        "Commercial Building",
        "Renovation",
        "Apartment / Villa",
        "Industrial / Warehouse",
        "Other"
    )

    val paymentMethods: List<String> = listOf(
        "Cash",
        "Bank Transfer",
        "UPI / Mobile Pay",
        "Check",
        "Debit / Credit Card",
        "Other"
    )

    val measurementUnits: List<String> = listOf(
        "Bags",
        "Tons",
        "Kg",
        "CFT",
        "Cu.M",
        "Sq.Ft",
        "Sq.M",
        "Pieces",
        "Bricks",
        "Liters",
        "Trips",
        "Days",
        "Hours",
        "Boxes",
        "Bundle",
        "Lump Sum"
    )

    fun symbolFor(currencyCode: String): String {
        return supportedCurrencies.firstOrNull {
            it.code.equals(currencyCode, ignoreCase = true)
        }?.symbol ?: "$currencyCode "
    }

    fun formatCurrency(amount: Double, currencyCode: String = "USD"): String {
        val symbol = symbolFor(currencyCode)
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        val sign = if (amount < -0.004) "-" else ""
        return "$sign$symbol${formatter.format(abs(amount))}"
    }

    fun formatCompactCurrency(amount: Double, currencyCode: String = "USD"): String {
        val symbol = symbolFor(currencyCode)
        val absVal = abs(amount)
        val sign = if (amount < -0.004) "-" else ""
        return when {
            absVal >= 1_000_000_000 -> String.format(Locale.US, "%s%s%.2fB", sign, symbol, absVal / 1_000_000_000.0)
            absVal >= 1_000_000 -> String.format(Locale.US, "%s%s%.2fM", sign, symbol, absVal / 1_000_000.0)
            absVal >= 10_000 -> String.format(Locale.US, "%s%s%.1fK", sign, symbol, absVal / 1_000.0)
            else -> formatCurrency(amount, currencyCode)
        }
    }

    fun formatNumber(value: Double, decimals: Int = 2): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = decimals
        }
        return formatter.format(value)
    }

    fun formatDate(millis: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    fun formatShortDate(millis: Long): String {
        val sdf = SimpleDateFormat("dd MMM", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    fun formatMonthLabel(millis: Long): String {
        val sdf = SimpleDateFormat("MMM yyyy", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    fun formatShortMonth(millis: Long): String {
        val sdf = SimpleDateFormat("MMM", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    fun monthSortKey(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM", Locale.US)
        return sdf.format(Date(millis))
    }

    fun daySortKey(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date(millis))
    }

    fun weekBucketLabel(millis: Long): Pair<String, String> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 6)
        val end = cal.timeInMillis
        val key = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(start))
        val label = "${formatShortDate(start)} - ${formatShortDate(end)}"
        return key to label
    }

    fun startOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun defaultCompletionDate(startMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = startMillis
            add(Calendar.MONTH, 6)
        }.timeInMillis
    }
}

object ReceiptFileHelper {
    fun copyUriToInternalStorage(context: Context, sourceUri: Uri): String? {
        return runCatching {
            val receiptsDir = File(context.filesDir, "receipts").apply {
                if (!exists()) mkdirs()
            }
            val destFile = File(receiptsDir, "receipt_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            destFile.absolutePath
        }.getOrNull()
    }
}
