package com.example.domain.ai

import android.util.Log
import com.example.domain.calculator.ExpenseCalculator
import com.example.domain.util.Formatters
import com.example.domain.util.ReceiptFileHelper
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

private const val TAG = "ReceiptScannerService"
private const val SCAN_TIMEOUT_MS = 60_000L

data class ScannedReceiptItem(
    val id: String = UUID.randomUUID().toString(),
    val materialName: String,
    val description: String = "",
    val quantity: Double = 1.0,
    val unit: String = "Pieces",
    val rate: Double = 0.0,
    val printedLineTotal: Double = 0.0,
    val included: Boolean = true
) {
    val computedTotal: Double
        get() = ExpenseCalculator.roundMoney(quantity * rate)
}

data class ScannedReceiptResult(
    val imagePath: String,
    val supplierName: String = "",
    val supplierContact: String = "",
    val billNumber: String = "",
    val billDateMillis: Long? = null,
    val billDateDisplay: String = "",
    val suggestedCategory: String = "",
    val items: List<ScannedReceiptItem> = emptyList(),
    val discountAmount: Double = 0.0,
    val taxPercentage: Double = 0.0,
    val printedTaxAmount: Double = 0.0,
    val transportationCharges: Double = 0.0,
    val printedTotalAmount: Double = 0.0,
    val notes: String = ""
)

class ReceiptScannerService {

    private val receiptSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "supplierName" to Schema.string(
                    description = "Name of the hardware store, vendor, supplier, or contractor on the bill"
                ),
                "supplierContact" to Schema.string(
                    description = "Supplier phone number or mobile number printed on the bill, empty string if none"
                ),
                "billNumber" to Schema.string(
                    description = "Invoice number, bill number, receipt number, or challan number, empty string if none"
                ),
                "billDateIso" to Schema.string(
                    description = "Bill date normalized strictly to YYYY-MM-DD format, or empty string if unreadable"
                ),
                "suggestedCategory" to Schema.string(
                    description = "Best matching construction expense category from the provided category list"
                ),
                "discountAmount" to Schema.double(
                    description = "Flat discount amount in currency units if listed on the bill, otherwise 0"
                ),
                "taxPercentage" to Schema.double(
                    description = "Total combined tax rate percentage (e.g., CGST 9% + SGST 9% = 18, or VAT 5 = 5), or 0 if not shown"
                ),
                "taxAmount" to Schema.double(
                    description = "Total printed tax amount (GST/CGST+SGST/IGST/VAT/Sales Tax) in currency units, or 0 if none"
                ),
                "transportationCharges" to Schema.double(
                    description = "Delivery, freight, cartage, loading, or transport charges if listed, otherwise 0"
                ),
                "totalAmount" to Schema.double(
                    description = "Final grand total payable amount printed on the receipt/bill"
                ),
                "notes" to Schema.string(
                    description = "Concise useful remark such as GSTIN, vehicle number, or payment terms if visible, else empty string"
                ),
                "items" to Schema.array(
                    description = "Every individual material, product, or labour line item on the bill in order",
                    items = Schema.obj(
                        properties = mapOf(
                            "materialName" to Schema.string(
                                description = "Name of the construction material, item, or service"
                            ),
                            "description" to Schema.string(
                                description = "Grade, brand, size, thickness, or specification if printed, else empty string"
                            ),
                            "quantity" to Schema.double(
                                description = "Numeric quantity purchased (default 1 if omitted)"
                            ),
                            "unit" to Schema.string(
                                description = "Unit of measure such as Bags, Kg, Tons, CFT, Cu.M, Sq.Ft, Sq.M, Pieces, Bricks, Liters, Trips, Days, Hours, Boxes, Bundle, or Lump Sum"
                            ),
                            "rate" to Schema.double(
                                description = "Unit rate / price per single unit before tax. If only line total is shown, compute lineTotal / quantity"
                            ),
                            "lineTotal" to Schema.double(
                                description = "Printed line total amount for this row before or after tax"
                            )
                        ),
                        optionalProperties = listOf("description", "unit", "lineTotal")
                    )
                )
            ),
            optionalProperties = listOf(
                "supplierContact",
                "billNumber",
                "billDateIso",
                "suggestedCategory",
                "discountAmount",
                "taxPercentage",
                "taxAmount",
                "transportationCharges",
                "notes"
            )
        )
    }

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                temperature = 0.1f
                responseMimeType = "application/json"
                responseSchema = receiptSchema
            }
        )
    }

    suspend fun scanReceipt(
        imagePath: String,
        availableCategories: List<String>
    ): ScannedReceiptResult {
        val bitmap = withContext(Dispatchers.IO) {
            ReceiptFileHelper.decodeBitmapForAi(imagePath, maxDimension = 1600)
        } ?: throw IllegalArgumentException("Could not read the selected bill image. Please try another photo.")

        val categoryHint = availableCategories.ifEmpty {
            listOf("Cement", "Steel", "Sand", "Bricks", "Flooring", "Paint", "Plumbing", "Electrical", "Labour", "Hardware", "Miscellaneous")
        }.joinToString(", ")

        val unitHint = Formatters.measurementUnits.joinToString(", ")

        val prompt = buildString {
            appendLine("You are an expert construction accounting OCR assistant.")
            appendLine("Carefully inspect this supplier invoice, hardware receipt, or handwritten construction material bill.")
            appendLine("Extract EVERY line item separately (even if there are 15+ items) without merging distinct items.")
            appendLine("Rules:")
            appendLine("1. Extract supplierName, supplierContact, billNumber, and billDateIso (strictly YYYY-MM-DD).")
            appendLine("2. For every line item extract materialName, description (brand/size/grade), quantity, unit (prefer one of: $unitHint), rate (price per single unit), and lineTotal.")
            appendLine("3. Extract discountAmount, taxPercentage (combine split taxes like CGST + SGST into total %), taxAmount (sum of all tax rows), transportationCharges (delivery/freight/unloading), and totalAmount (final grand total).")
            appendLine("4. If item rates already include tax and no separate tax line is shown, set taxPercentage=0 and taxAmount=0.")
            appendLine("5. Pick suggestedCategory from: [$categoryHint].")
            appendLine("6. Never invent fake items. Return numeric values only without currency symbols or commas.")
        }

        return try {
            val response = withTimeout(SCAN_TIMEOUT_MS) {
                model.generateContent(
                    content {
                        image(bitmap)
                        text(prompt)
                    }
                )
            }
            val rawJson = response.text
                ?: throw IllegalStateException("AI scanner returned an empty response. Please retake a clearer photo.")
            parseResponseJson(rawJson = rawJson, imagePath = imagePath)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Receipt scanning timed out after ${SCAN_TIMEOUT_MS}ms", e)
            throw IllegalStateException("Receipt scan timed out after 60 seconds. Check your internet connection and try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Receipt scanning failed", e)
            throw e
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private fun parseResponseJson(rawJson: String, imagePath: String): ScannedReceiptResult {
        val json = JSONObject(rawJson)

        val supplierName = json.optString("supplierName", "").trim()
        val supplierContact = json.optString("supplierContact", "").trim()
        val billNumber = json.optString("billNumber", "").trim()
        val billDateIso = json.optString("billDateIso", "").trim()
        val suggestedCategory = json.optString("suggestedCategory", "").trim()
        val discountAmount = safeNonNegativeDouble(json, "discountAmount")
        val rawTaxPct = safeNonNegativeDouble(json, "taxPercentage").coerceAtMost(100.0)
        val printedTaxAmount = safeNonNegativeDouble(json, "taxAmount")
        val transportationCharges = safeNonNegativeDouble(json, "transportationCharges")
        val printedTotalAmount = safeNonNegativeDouble(json, "totalAmount")
        val notes = json.optString("notes", "").trim()

        val itemsArray: JSONArray = json.optJSONArray("items") ?: JSONArray()
        val parsedItems = mutableListOf<ScannedReceiptItem>()
        for (i in 0 until itemsArray.length()) {
            val obj = itemsArray.optJSONObject(i) ?: continue
            val name = obj.optString("materialName", "").trim()
            if (name.isEmpty()) continue
            val desc = obj.optString("description", "").trim()
            val rawQty = safeNonNegativeDouble(obj, "quantity")
            val qty = if (rawQty > 0.0) rawQty else 1.0
            val rawLineTotal = safeNonNegativeDouble(obj, "lineTotal")
            val rawRate = safeNonNegativeDouble(obj, "rate")
            val resolvedRate = when {
                rawRate > 0.0 -> ExpenseCalculator.roundMoney(rawRate)
                rawLineTotal > 0.0 && qty > 0.0 -> ExpenseCalculator.roundMoney(rawLineTotal / qty)
                else -> 0.0
            }
            val unit = normalizeUnit(obj.optString("unit", ""))

            parsedItems += ScannedReceiptItem(
                materialName = name,
                description = desc,
                quantity = qty,
                unit = unit,
                rate = resolvedRate,
                printedLineTotal = rawLineTotal
            )
        }

        // If the bill printed only a lump-sum total with no line items extracted, create a single reviewable line
        if (parsedItems.isEmpty() && printedTotalAmount > 0.0) {
            val baseAmount = (printedTotalAmount - printedTaxAmount - transportationCharges + discountAmount)
                .coerceAtLeast(0.0)
            parsedItems += ScannedReceiptItem(
                materialName = supplierName.ifBlank { "Supplier Bill Item" },
                quantity = 1.0,
                unit = "Lump Sum",
                rate = ExpenseCalculator.roundMoney(if (baseAmount > 0.0) baseAmount else printedTotalAmount),
                printedLineTotal = printedTotalAmount
            )
        }

        // Reconcile effective tax percentage when the receipt lists tax currency amount without printing %
        val itemsSubtotal = parsedItems.sumOf { it.computedTotal }
        val taxableBase = (itemsSubtotal - discountAmount).coerceAtLeast(0.0)
        val effectiveTaxPct = when {
            rawTaxPct > 0.0 -> ExpenseCalculator.roundMoney(rawTaxPct)
            printedTaxAmount > 0.0 && taxableBase > 0.0 -> {
                ExpenseCalculator.roundMoney((printedTaxAmount / taxableBase) * 100.0).coerceIn(0.0, 100.0)
            }
            else -> 0.0
        }

        val parsedDateMillis = parseIsoDateToMillis(billDateIso)

        return ScannedReceiptResult(
            imagePath = imagePath,
            supplierName = supplierName,
            supplierContact = supplierContact,
            billNumber = billNumber,
            billDateMillis = parsedDateMillis,
            billDateDisplay = billDateIso,
            suggestedCategory = suggestedCategory,
            items = parsedItems,
            discountAmount = ExpenseCalculator.roundMoney(discountAmount),
            taxPercentage = effectiveTaxPct,
            printedTaxAmount = ExpenseCalculator.roundMoney(printedTaxAmount),
            transportationCharges = ExpenseCalculator.roundMoney(transportationCharges),
            printedTotalAmount = ExpenseCalculator.roundMoney(printedTotalAmount),
            notes = notes
        )
    }

    private fun safeNonNegativeDouble(obj: JSONObject, key: String): Double {
        if (!obj.has(key) || obj.isNull(key)) return 0.0
        val value = obj.optDouble(key, 0.0)
        return if (value.isNaN() || value.isInfinite() || value < 0.0) 0.0 else value
    }

    private fun parseIsoDateToMillis(isoDate: String): Long? {
        if (isoDate.isBlank()) return null
        val formats = listOf("yyyy-MM-dd", "dd-MM-yyyy", "dd/MM/yyyy", "MM/dd/yyyy")
        for (pattern in formats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(isoDate)
            }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return null
    }

    private fun normalizeUnit(rawUnit: String): String {
        val cleaned = rawUnit.trim().lowercase(Locale.US).replace(".", "")
        if (cleaned.isEmpty()) return "Pieces"

        Formatters.measurementUnits.firstOrNull {
            it.equals(rawUnit.trim(), ignoreCase = true)
        }?.let { return it }

        return when {
            cleaned.contains("bag") -> "Bags"
            cleaned == "kg" || cleaned == "kgs" || cleaned.contains("kilo") -> "Kg"
            cleaned.contains("ton") || cleaned == "mt" || cleaned == "t" -> "Tons"
            cleaned == "cft" || cleaned.contains("cuft") || cleaned.contains("cubic f") -> "CFT"
            cleaned == "cum" || cleaned == "m3" || cleaned == "cbm" -> "Cu.M"
            cleaned == "sqft" || cleaned == "sft" || cleaned == "ft2" -> "Sq.Ft"
            cleaned == "sqm" || cleaned == "m2" -> "Sq.M"
            cleaned.contains("brick") -> "Bricks"
            cleaned == "l" || cleaned == "ltr" || cleaned == "ltrs" || cleaned.contains("liter") || cleaned.contains("litre") -> "Liters"
            cleaned.contains("trip") || cleaned.contains("load") -> "Trips"
            cleaned.contains("day") -> "Days"
            cleaned.contains("hr") || cleaned.contains("hour") -> "Hours"
            cleaned.contains("box") || cleaned == "ctn" || cleaned.contains("carton") -> "Boxes"
            cleaned.contains("bundle") || cleaned == "bdl" || cleaned.contains("roll") -> "Bundle"
            cleaned.contains("lump") || cleaned == "ls" || cleaned == "job" -> "Lump Sum"
            cleaned == "pc" || cleaned == "pcs" || cleaned == "nos" || cleaned == "no" ||
                cleaned == "ea" || cleaned == "each" || cleaned == "unit" || cleaned.contains("piece") -> "Pieces"
            else -> "Pieces"
        }
    }
}
