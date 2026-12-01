package com.example.domain.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.R
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

data class CurrencyOption(
    val code: String,
    val symbol: String,
    val label: String,
    val isCustom: Boolean = false
)

object Formatters {
    val builtInCurrencies: List<CurrencyOption> = listOf(
        CurrencyOption("USD", "$", "USD ($) - US Dollar"),
        CurrencyOption("INR", "₹", "INR (₹) - Indian Rupee"),
        CurrencyOption("EUR", "€", "EUR (€) - Euro"),
        CurrencyOption("GBP", "£", "GBP (£) - British Pound"),
        CurrencyOption("AED", "AED ", "AED - UAE Dirham"),
        CurrencyOption("SAR", "SAR ", "SAR - Saudi Riyal"),
        CurrencyOption("CAD", "C$", "CAD (C$) - Canadian Dollar"),
        CurrencyOption("AUD", "A$", "AUD (A$) - Australian Dollar"),
        CurrencyOption("SGD", "S$", "SGD (S$) - Singapore Dollar"),
        CurrencyOption("MYR", "RM ", "MYR (RM) - Malaysian Ringgit"),
        CurrencyOption("PKR", "Rs ", "PKR (Rs) - Pakistani Rupee"),
        CurrencyOption("BDT", "৳", "BDT (৳) - Bangladeshi Taka"),
        CurrencyOption("PHP", "₱", "PHP (₱) - Philippine Peso"),
        CurrencyOption("ZAR", "R ", "ZAR (R) - South African Rand"),
        CurrencyOption("NGN", "₦", "NGN (₦) - Nigerian Naira"),
        CurrencyOption("KES", "KSh ", "KES (KSh) - Kenyan Shilling"),
        CurrencyOption("JPY", "¥", "JPY (¥) - Japanese Yen"),
        CurrencyOption("CNY", "¥", "CNY (¥) - Chinese Yuan"),
        CurrencyOption("CHF", "CHF ", "CHF - Swiss Franc"),
        CurrencyOption("BRL", "R$", "BRL (R$) - Brazilian Real"),
        CurrencyOption("MXN", "MX$", "MXN (MX$) - Mexican Peso"),
        CurrencyOption("IDR", "Rp ", "IDR (Rp) - Indonesian Rupiah")
    )

    private val customCurrencyRegistry = CopyOnWriteArrayList<CurrencyOption>()

    val supportedCurrencies: List<CurrencyOption>
        get() = allCurrencies()

    fun updateCustomCurrencies(customCurrencies: List<CurrencyOption>) {
        customCurrencyRegistry.clear()
        customCurrencyRegistry.addAll(customCurrencies)
    }

    fun allCurrencies(): List<CurrencyOption> {
        val merged = LinkedHashMap<String, CurrencyOption>()
        builtInCurrencies.forEach { merged[it.code.uppercase(Locale.US)] = it }
        customCurrencyRegistry.forEach { merged[it.code.uppercase(Locale.US)] = it }
        return merged.values.toList()
    }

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

    enum class CurrencyNumberSystem(val shortScaleBadge: String) {
        SOUTH_ASIAN("L / Cr"),
        WESTERN_SHORT_SCALE("K / M / B"),
        EAST_ASIAN_JP("万 / 億"),
        EAST_ASIAN_CN("万 / 亿"),
        EAST_ASIAN_KR("만 / 억"),
        INDONESIAN("rb / jt / M")
    }

    data class CurrencyFormattingProfile(
        val numberSystem: CurrencyNumberSystem,
        val fractionDigits: Int
    )

    fun formattingProfileFor(currencyCode: String): CurrencyFormattingProfile {
        return when (currencyCode.trim().uppercase(Locale.US)) {
            "INR", "PKR", "BDT", "NPR", "LKR" -> CurrencyFormattingProfile(
                numberSystem = CurrencyNumberSystem.SOUTH_ASIAN,
                fractionDigits = 2
            )
            "JPY" -> CurrencyFormattingProfile(
                numberSystem = CurrencyNumberSystem.EAST_ASIAN_JP,
                fractionDigits = 0
            )
            "CNY" -> CurrencyFormattingProfile(
                numberSystem = CurrencyNumberSystem.EAST_ASIAN_CN,
                fractionDigits = 2
            )
            "KRW" -> CurrencyFormattingProfile(
                numberSystem = CurrencyNumberSystem.EAST_ASIAN_KR,
                fractionDigits = 0
            )
            "IDR" -> CurrencyFormattingProfile(
                numberSystem = CurrencyNumberSystem.INDONESIAN,
                fractionDigits = 0
            )
            "VND", "CLP", "HUF", "ISK", "UGX", "RWF" -> CurrencyFormattingProfile(
                numberSystem = CurrencyNumberSystem.WESTERN_SHORT_SCALE,
                fractionDigits = 0
            )
            else -> CurrencyFormattingProfile(
                numberSystem = CurrencyNumberSystem.WESTERN_SHORT_SCALE,
                fractionDigits = 2
            )
        }
    }

    fun formatStyleBadge(currencyCode: String): String =
        formattingProfileFor(currencyCode).numberSystem.shortScaleBadge

    fun symbolFor(currencyCode: String): String {
        val normalized = currencyCode.trim().uppercase(Locale.US)
        return customCurrencyRegistry.firstOrNull {
            it.code.equals(normalized, ignoreCase = true)
        }?.symbol ?: builtInCurrencies.firstOrNull {
            it.code.equals(normalized, ignoreCase = true)
        }?.symbol ?: "$normalized "
    }

    fun formatCurrency(amount: Double, currencyCode: String = "USD"): String {
        val symbol = symbolFor(currencyCode)
        val profile = formattingProfileFor(currencyCode)
        val threshold = if (profile.fractionDigits == 0) 0.5 else 0.004
        val sign = if (amount < -threshold) "-" else ""
        val absVal = abs(amount)
        val formattedNumber = when (profile.numberSystem) {
            CurrencyNumberSystem.SOUTH_ASIAN -> formatIndianGrouped(absVal, profile.fractionDigits)
            else -> formatWesternGrouped(absVal, profile.fractionDigits)
        }
        return "$sign$symbol$formattedNumber"
    }

    fun formatCompactCurrency(amount: Double, currencyCode: String = "USD"): String {
        val symbol = symbolFor(currencyCode)
        val profile = formattingProfileFor(currencyCode)
        val threshold = if (profile.fractionDigits == 0) 0.5 else 0.004
        val absVal = abs(amount)
        val sign = if (amount < -threshold) "-" else ""

        return when (profile.numberSystem) {
            CurrencyNumberSystem.SOUTH_ASIAN -> when {
                absVal >= 1_00_00_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_00_00_000.0, 2)}Cr"
                absVal >= 1_00_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_00_000.0, 2)}L"
                absVal >= 10_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000.0, 1)}K"
                else -> formatCompactSmallCurrency(amount, currencyCode, profile)
            }
            CurrencyNumberSystem.EAST_ASIAN_JP -> when {
                absVal >= 1_000_000_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000_000_000_000.0, 2)}兆"
                absVal >= 100_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 100_000_000.0, 2)}億"
                absVal >= 10_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 10_000.0, 1)}万"
                else -> formatCompactSmallCurrency(amount, currencyCode, profile)
            }
            CurrencyNumberSystem.EAST_ASIAN_CN -> when {
                absVal >= 1_000_000_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000_000_000_000.0, 2)}万亿"
                absVal >= 100_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 100_000_000.0, 2)}亿"
                absVal >= 10_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 10_000.0, 1)}万"
                else -> formatCompactSmallCurrency(amount, currencyCode, profile)
            }
            CurrencyNumberSystem.EAST_ASIAN_KR -> when {
                absVal >= 1_000_000_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000_000_000_000.0, 2)}조"
                absVal >= 100_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 100_000_000.0, 2)}억"
                absVal >= 10_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 10_000.0, 1)}만"
                else -> formatCompactSmallCurrency(amount, currencyCode, profile)
            }
            CurrencyNumberSystem.INDONESIAN -> when {
                absVal >= 1_000_000_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000_000_000_000.0, 2)}T"
                absVal >= 1_000_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000_000_000.0, 2)}M"
                absVal >= 1_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000_000.0, 2)}jt"
                absVal >= 10_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000.0, 1)}rb"
                else -> formatCompactSmallCurrency(amount, currencyCode, profile)
            }
            CurrencyNumberSystem.WESTERN_SHORT_SCALE -> when {
                absVal >= 1_000_000_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000_000_000_000.0, 2)}T"
                absVal >= 1_000_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000_000_000.0, 2)}B"
                absVal >= 1_000_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000_000.0, 2)}M"
                absVal >= 10_000.0 -> "$sign$symbol${formatCompactTrimmed(absVal / 1_000.0, 1)}K"
                else -> formatCompactSmallCurrency(amount, currencyCode, profile)
            }
        }
    }

    private fun formatCompactSmallCurrency(
        amount: Double,
        currencyCode: String,
        profile: CurrencyFormattingProfile
    ): String {
        val full = formatCurrency(amount, currencyCode)
        return if (profile.fractionDigits > 0 && full.endsWith(".00")) {
            full.removeSuffix(".00")
        } else {
            full
        }
    }

    private fun formatCompactTrimmed(value: Double, maxDecimals: Int): String {
        val raw = String.format(Locale.US, "%.${maxDecimals}f", value)
        return if (raw.contains('.')) {
            raw.trimEnd('0').trimEnd('.')
        } else {
            raw
        }
    }

    private fun formatWesternGrouped(absAmount: Double, fractionDigits: Int): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = fractionDigits
            maximumFractionDigits = fractionDigits
        }
        return formatter.format(absAmount)
    }

    private fun formatIndianGrouped(absAmount: Double, fractionDigits: Int): String {
        val fixed = String.format(Locale.US, "%.${fractionDigits}f", absAmount)
        val dotIndex = fixed.indexOf('.')
        val intPart = if (dotIndex >= 0) fixed.substring(0, dotIndex) else fixed
        val fracPart = if (dotIndex >= 0) fixed.substring(dotIndex) else ""
        val groupedInt = if (intPart.length <= 3) {
            intPart
        } else {
            val lastThree = intPart.takeLast(3)
            val leading = intPart.dropLast(3)
            val groupedLeading = leading.reversed().chunked(2).joinToString(",").reversed()
            "$groupedLeading,$lastThree"
        }
        return "$groupedInt$fracPart"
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

    fun formatDateTime(millis: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    fun formatTimeOfDay(hour24: Int, minute: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour24.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
        }
        val sdf = SimpleDateFormat("hh:mm a", Locale.getDefault())
        return sdf.format(cal.time)
    }

    fun formatRelativeTime(millis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diff = nowMillis - millis
        return when {
            diff < 0L -> formatDateTime(millis)
            diff < 60_000L -> "Just now"
            diff < 3_600_000L -> "${(diff / 60_000L)}m ago"
            diff < 86_400_000L -> "${(diff / 3_600_000L)}h ago"
            diff < 7 * 86_400_000L -> "${(diff / 86_400_000L)}d ago"
            else -> formatShortDate(millis)
        }
    }

    fun formatRelativeTime(
        context: Context,
        millis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val diff = nowMillis - millis
        return when {
            diff < 0L -> formatDateTime(millis)
            diff < 60_000L -> context.getString(R.string.time_just_now)
            diff < 3_600_000L -> context.getString(R.string.time_minutes_ago, (diff / 60_000L).toInt())
            diff < 86_400_000L -> context.getString(R.string.time_hours_ago, (diff / 3_600_000L).toInt())
            diff < 7 * 86_400_000L -> context.getString(R.string.time_days_ago, (diff / 86_400_000L).toInt())
            else -> formatShortDate(millis)
        }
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

    fun createCameraCaptureTarget(context: Context): Pair<File, Uri>? {
        return runCatching {
            val receiptsDir = File(context.filesDir, "receipts").apply {
                if (!exists()) mkdirs()
            }
            val photoFile = File(receiptsDir, "bill_scan_${UUID.randomUUID()}.jpg")
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            photoFile to contentUri
        }.getOrNull()
    }

    fun decodeBitmapForAi(imagePath: String, maxDimension: Int = 1600): Bitmap? {
        return runCatching {
            val file = File(imagePath)
            if (!file.exists() || file.length() == 0L) return null

            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(imagePath, boundsOptions)
            val rawWidth = boundsOptions.outWidth
            val rawHeight = boundsOptions.outHeight
            if (rawWidth <= 0 || rawHeight <= 0) return null

            var sampleSize = 1
            while (rawWidth / sampleSize > maxDimension * 2 || rawHeight / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(imagePath, decodeOptions) ?: return null

            val rotationDegrees = runCatching {
                when (ExifInterface(imagePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)

            val longestSide = maxOf(decoded.width, decoded.height)
            val scale = if (longestSide > maxDimension) {
                maxDimension.toFloat() / longestSide.toFloat()
            } else {
                1f
            }

            if (rotationDegrees == 0f && scale == 1f) {
                decoded
            } else {
                val matrix = Matrix().apply {
                    if (scale < 1f) postScale(scale, scale)
                    if (rotationDegrees != 0f) postRotate(rotationDegrees)
                }
                val transformed = Bitmap.createBitmap(
                    decoded,
                    0,
                    0,
                    decoded.width,
                    decoded.height,
                    matrix,
                    true
                )
                if (transformed != decoded) decoded.recycle()
                transformed
            }
        }.getOrNull()
    }
}
