package com.example.domain.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.PaymentStatus
import com.example.data.local.ProjectEntity
import com.example.domain.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class GeneratedPdfResult(
    val file: File,
    val documentTitle: String,
    val pageCount: Int
)

class ConstructionPdfGenerator(private val context: Context) {

    companion object {
        // Standard A4 in points (72 dpi)
        private const val PAGE_WIDTH = 595
        private const val PAGE_HEIGHT = 842
        private const val MARGIN_H = 36f
        private const val HEADER_HEIGHT = 64f
        private const val FOOTER_HEIGHT = 42f
        private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_H * 2)
        private const val MAX_Y = PAGE_HEIGHT - FOOTER_HEIGHT - 12f

        private val COLOR_NAVY = Color.parseColor("#1B2631")
        private val COLOR_TERRACOTTA = Color.parseColor("#C8521D")
        private val COLOR_SLATE = Color.parseColor("#49535B")
        private val COLOR_INK = Color.parseColor("#1A1F24")
        private val COLOR_LIGHT_BG = Color.parseColor("#F4F2EC")
        private val COLOR_ROW_ALT = Color.parseColor("#FAF9F5")
        private val COLOR_BORDER = Color.parseColor("#D5D2C9")
        private val COLOR_GREEN = Color.parseColor("#1E7B54")
        private val COLOR_RED = Color.parseColor("#BA2D2D")
        private val COLOR_AMBER = Color.parseColor("#B5690A")
    }

    private fun outputFile(prefix: String): File {
        val dir = File(context.cacheDir, "pdfs").apply {
            if (!exists()) mkdirs()
        }
        val cleanPrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "_").take(36)
        return File(dir, "${cleanPrefix}_${System.currentTimeMillis()}.pdf")
    }

    /**
     * Template A: Construction Expense Report (multi-page with headers, footers, page X of Y).
     * Explicitly labeled as an expense report — NOT a legally valid tax invoice.
     */
    suspend fun generateExpenseReportPdf(
        project: ProjectEntity?,
        reportPeriodLabel: String,
        expenses: List<ExpenseWithDetails>,
        currencyCode: String
    ): GeneratedPdfResult = withContext(Dispatchers.IO) {
        val totalExpenditure = expenses.sumOf { it.expense.totalAmount }
        val totalPaid = expenses.sumOf { it.expense.paidAmount }
        val totalUnpaid = expenses.sumOf { it.expense.unpaidAmount }
        val estimatedBudget = project?.estimatedBudget ?: 0.0
        val remainingBudget = estimatedBudget - totalExpenditure

        val categoryTotals = expenses
            .groupBy { it.displayCategoryName }
            .map { (name, list) -> Triple(name, list.size, list.sumOf { it.expense.totalAmount }) }
            .sortedByDescending { it.third }

        val reportTitle = "CONSTRUCTION EXPENSE REPORT"
        val subtitle = project?.name ?: "All Construction Projects"
        val generatedOn = Formatters.formatDate(System.currentTimeMillis())

        // Two-pass rendering so "Page X of Y" displays exact total pages
        val totalPages = renderExpenseReportPass(
            pdfDocument = null,
            totalPagesKnown = 1,
            reportTitle = reportTitle,
            subtitle = subtitle,
            generatedOn = generatedOn,
            project = project,
            reportPeriodLabel = reportPeriodLabel,
            expenses = expenses,
            categoryTotals = categoryTotals,
            currencyCode = currencyCode,
            totalExpenditure = totalExpenditure,
            totalPaid = totalPaid,
            totalUnpaid = totalUnpaid,
            estimatedBudget = estimatedBudget,
            remainingBudget = remainingBudget
        )

        val document = PdfDocument()
        try {
            renderExpenseReportPass(
                pdfDocument = document,
                totalPagesKnown = totalPages,
                reportTitle = reportTitle,
                subtitle = subtitle,
                generatedOn = generatedOn,
                project = project,
                reportPeriodLabel = reportPeriodLabel,
                expenses = expenses,
                categoryTotals = categoryTotals,
                currencyCode = currencyCode,
                totalExpenditure = totalExpenditure,
                totalPaid = totalPaid,
                totalUnpaid = totalUnpaid,
                estimatedBudget = estimatedBudget,
                remainingBudget = remainingBudget
            )

            val file = outputFile("ExpenseReport_${project?.name ?: "AllProjects"}")
            FileOutputStream(file).use { out -> document.writeTo(out) }
            GeneratedPdfResult(
                file = file,
                documentTitle = "Construction Expense Report - $subtitle",
                pageCount = totalPages
            )
        } finally {
            document.close()
        }
    }

    /**
     * Template B: Expense Bill / Invoice Record (multi-page with line-item breakdown,
     * tax & discount summary, supplier/buyer info, and non-tax-invoice disclaimer).
     */
    suspend fun generateExpenseBillPdf(
        detail: ExpenseWithDetails,
        currencyCodeOverride: String? = null
    ): GeneratedPdfResult = withContext(Dispatchers.IO) {
        val generatedOn = Formatters.formatDate(System.currentTimeMillis())
        val billTitle = "EXPENSE BILL / PAYMENT RECORD"
        val refLabel = detail.expense.referenceNumber.ifBlank { "REF-${detail.expense.id}" }

        val totalPages = renderExpenseBillPass(
            pdfDocument = null,
            totalPagesKnown = 1,
            billTitle = billTitle,
            refLabel = refLabel,
            generatedOn = generatedOn,
            detail = detail,
            currencyCodeOverride = currencyCodeOverride
        )

        val document = PdfDocument()
        try {
            renderExpenseBillPass(
                pdfDocument = document,
                totalPagesKnown = totalPages,
                billTitle = billTitle,
                refLabel = refLabel,
                generatedOn = generatedOn,
                detail = detail,
                currencyCodeOverride = currencyCodeOverride
            )

            val file = outputFile("ExpenseRecord_$refLabel")
            FileOutputStream(file).use { out -> document.writeTo(out) }
            GeneratedPdfResult(
                file = file,
                documentTitle = "Expense Record - $refLabel",
                pageCount = totalPages
            )
        } finally {
            document.close()
        }
    }

    internal fun estimateExpenseReportPageCount(
        project: ProjectEntity?,
        reportPeriodLabel: String,
        expenses: List<ExpenseWithDetails>,
        currencyCode: String
    ): Int {
        val totalExpenditure = expenses.sumOf { it.expense.totalAmount }
        val totalPaid = expenses.sumOf { it.expense.paidAmount }
        val totalUnpaid = expenses.sumOf { it.expense.unpaidAmount }
        val estimatedBudget = project?.estimatedBudget ?: 0.0
        val remainingBudget = estimatedBudget - totalExpenditure
        val categoryTotals = expenses
            .groupBy { it.displayCategoryName }
            .map { (name, list) -> Triple(name, list.size, list.sumOf { it.expense.totalAmount }) }
            .sortedByDescending { it.third }
        return renderExpenseReportPass(
            pdfDocument = null,
            totalPagesKnown = 1,
            reportTitle = "CONSTRUCTION EXPENSE REPORT",
            subtitle = project?.name ?: "All Construction Projects",
            generatedOn = Formatters.formatDate(System.currentTimeMillis()),
            project = project,
            reportPeriodLabel = reportPeriodLabel,
            expenses = expenses,
            categoryTotals = categoryTotals,
            currencyCode = currencyCode,
            totalExpenditure = totalExpenditure,
            totalPaid = totalPaid,
            totalUnpaid = totalUnpaid,
            estimatedBudget = estimatedBudget,
            remainingBudget = remainingBudget
        )
    }

    internal fun estimateExpenseBillPageCount(
        detail: ExpenseWithDetails,
        currencyCodeOverride: String? = null
    ): Int {
        val refLabel = detail.expense.referenceNumber.ifBlank { "REF-${detail.expense.id}" }
        return renderExpenseBillPass(
            pdfDocument = null,
            totalPagesKnown = 1,
            billTitle = "EXPENSE BILL / PAYMENT RECORD",
            refLabel = refLabel,
            generatedOn = Formatters.formatDate(System.currentTimeMillis()),
            detail = detail,
            currencyCodeOverride = currencyCodeOverride
        )
    }

    private fun renderExpenseReportPass(
        pdfDocument: PdfDocument?,
        totalPagesKnown: Int,
        reportTitle: String,
        subtitle: String,
        generatedOn: String,
        project: ProjectEntity?,
        reportPeriodLabel: String,
        expenses: List<ExpenseWithDetails>,
        categoryTotals: List<Triple<String, Int, Double>>,
        currencyCode: String,
        totalExpenditure: Double,
        totalPaid: Double,
        totalUnpaid: Double,
        estimatedBudget: Double,
        remainingBudget: Double
    ): Int {
        var pageNum = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = 0f

        fun startPage() {
            if (page != null && pdfDocument != null) {
                drawFooter(canvas!!, pageNum, totalPagesKnown, generatedOn)
                pdfDocument.finishPage(page)
            }
            pageNum++
            if (pdfDocument != null) {
                val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
                page = pdfDocument.startPage(info)
                canvas = page!!.canvas
                drawHeader(canvas!!, reportTitle, subtitle, reportPeriodLabel)
            }
            y = HEADER_HEIGHT + 18f
        }

        fun ensureSpace(neededHeight: Float, onNewPage: (() -> Unit)? = null) {
            if (y + neededHeight > MAX_Y) {
                startPage()
                onNewPage?.invoke()
            }
        }

        startPage()

        // 1. Project & Owner Details Card (Page 1)
        val detailsHeight = if (project != null) 92f else 52f
        canvas?.let { c ->
            val cardRect = RectF(MARGIN_H, y, MARGIN_H + CONTENT_WIDTH, y + detailsHeight)
            c.drawRoundRect(cardRect, 6f, 6f, fillPaint(COLOR_LIGHT_BG))
            c.drawRoundRect(cardRect, 6f, 6f, strokePaint(COLOR_BORDER, 0.8f))

            val labelP = textPaint(8.5f, COLOR_SLATE, bold = true)
            val valP = textPaint(10f, COLOR_INK, bold = false)
            val boldValP = textPaint(10.5f, COLOR_NAVY, bold = true)

            if (project != null) {
                val col2X = MARGIN_H + CONTENT_WIDTH * 0.52f
                c.drawText("PROJECT DETAILS", MARGIN_H + 12f, y + 16f, labelP)
                c.drawText(truncate("${project.name} (${project.projectType})", 44), MARGIN_H + 12f, y + 32f, boldValP)
                c.drawText("Address: ${truncate(project.address.ifBlank { "Not specified" }, 44)}", MARGIN_H + 12f, y + 48f, valP)
                c.drawText(
                    "Timeline: ${Formatters.formatDate(project.startDateMillis)} - ${Formatters.formatDate(project.expectedCompletionDateMillis)}",
                    MARGIN_H + 12f,
                    y + 64f,
                    valP
                )
                c.drawText("Report Period: ${truncate(reportPeriodLabel, 38)}", MARGIN_H + 12f, y + 80f, valP)

                c.drawText("CLIENT / OWNER", col2X, y + 16f, labelP)
                c.drawText(truncate(project.clientName.ifBlank { "Not specified" }, 34), col2X, y + 32f, boldValP)
                c.drawText("Contact: ${truncate(project.contactNumber.ifBlank { "Not specified" }, 34)}", col2X, y + 48f, valP)
                c.drawText("Currency: $currencyCode", col2X, y + 64f, valP)
                c.drawText("Transactions: ${expenses.size}", col2X, y + 80f, valP)
            } else {
                c.drawText("PORTFOLIO SUMMARY", MARGIN_H + 12f, y + 18f, labelP)
                c.drawText("Scope: All Projects   |   Period: $reportPeriodLabel   |   Records: ${expenses.size}", MARGIN_H + 12f, y + 36f, valP)
            }
        }
        y += detailsHeight + 14f

        // 2. Financial KPI Strip
        val kpiHeight = 56f
        ensureSpace(kpiHeight)
        canvas?.let { c ->
            val boxCount = if (project != null) 4 else 3
            val gap = 8f
            val boxW = (CONTENT_WIDTH - gap * (boxCount - 1)) / boxCount

            data class KpiBox(val label: String, val value: String, val accent: Int)
            val boxes = if (project != null) {
                listOf(
                    KpiBox("TOTAL EXPENDITURE", Formatters.formatCurrency(totalExpenditure, currencyCode), COLOR_NAVY),
                    KpiBox("TOTAL PAID", Formatters.formatCurrency(totalPaid, currencyCode), COLOR_GREEN),
                    KpiBox("TOTAL UNPAID", Formatters.formatCurrency(totalUnpaid, currencyCode), COLOR_RED),
                    KpiBox(
                        if (remainingBudget >= 0) "REMAINING BUDGET" else "OVER BUDGET",
                        Formatters.formatCurrency(remainingBudget, currencyCode),
                        if (remainingBudget >= 0) COLOR_TERRACOTTA else COLOR_RED
                    )
                )
            } else {
                listOf(
                    KpiBox("TOTAL EXPENDITURE", Formatters.formatCurrency(totalExpenditure, currencyCode), COLOR_NAVY),
                    KpiBox("TOTAL PAID", Formatters.formatCurrency(totalPaid, currencyCode), COLOR_GREEN),
                    KpiBox("TOTAL UNPAID", Formatters.formatCurrency(totalUnpaid, currencyCode), COLOR_RED)
                )
            }

            boxes.forEachIndexed { idx, box ->
                val left = MARGIN_H + idx * (boxW + gap)
                val rect = RectF(left, y, left + boxW, y + kpiHeight)
                c.drawRoundRect(rect, 5f, 5f, fillPaint(Color.WHITE))
                c.drawRoundRect(rect, 5f, 5f, strokePaint(COLOR_BORDER, 0.8f))
                c.drawRect(left, y, left + 3.5f, y + kpiHeight, fillPaint(box.accent))
                c.drawText(box.label, left + 10f, y + 18f, textPaint(7.5f, COLOR_SLATE, bold = true))
                c.drawText(truncate(box.value, 18), left + 10f, y + 40f, textPaint(11.5f, box.accent, bold = true))
            }
        }
        y += kpiHeight + 8f

        if (project != null) {
            canvas?.let { c ->
                val budgetText = "Estimated Project Budget: ${Formatters.formatCurrency(estimatedBudget, currencyCode)}   |   " +
                    "Spent: ${if (estimatedBudget > 0) String.format("%.1f%%", (totalExpenditure / estimatedBudget) * 100.0) else "N/A"}"
                c.drawText(budgetText, MARGIN_H, y + 10f, textPaint(9f, COLOR_SLATE, bold = true))
            }
            y += 20f
        } else {
            y += 8f
        }

        // 3. Expense Items Table
        fun drawExpenseTableHeader() {
            canvas?.let { c ->
                c.drawRect(MARGIN_H, y, MARGIN_H + CONTENT_WIDTH, y + 22f, fillPaint(COLOR_NAVY))
                val hp = textPaint(8.5f, Color.WHITE, bold = true)
                c.drawText("Date", MARGIN_H + 6f, y + 14f, hp)
                c.drawText("Category", MARGIN_H + 66f, y + 14f, hp)
                c.drawText("Item / Description", MARGIN_H + 148f, y + 14f, hp)
                c.drawText("Supplier", MARGIN_H + 318f, y + 14f, hp)
                c.drawText("Status", MARGIN_H + 402f, y + 14f, hp)
                c.drawText("Amount", MARGIN_H + CONTENT_WIDTH - 6f, y + 14f, textPaint(8.5f, Color.WHITE, bold = true, align = Paint.Align.RIGHT))
            }
            y += 22f
        }

        ensureSpace(44f)
        canvas?.drawText("EXPENSE LEDGER ITEMS", MARGIN_H, y + 10f, textPaint(10f, COLOR_TERRACOTTA, bold = true))
        y += 16f
        drawExpenseTableHeader()

        if (expenses.isEmpty()) {
            ensureSpace(26f)
            canvas?.drawText("No expenses recorded for this selection.", MARGIN_H + 8f, y + 16f, textPaint(9.5f, COLOR_SLATE))
            y += 28f
        } else {
            expenses.forEachIndexed { index, detail ->
                val rowH = 22f
                ensureSpace(rowH) {
                    drawExpenseTableHeader()
                }
                canvas?.let { c ->
                    if (index % 2 == 1) {
                        c.drawRect(MARGIN_H, y, MARGIN_H + CONTENT_WIDTH, y + rowH, fillPaint(COLOR_ROW_ALT))
                    }
                    c.drawLine(MARGIN_H, y + rowH, MARGIN_H + CONTENT_WIDTH, y + rowH, strokePaint(COLOR_BORDER, 0.5f))

                    val rowP = textPaint(8.5f, COLOR_INK)
                    val amtP = textPaint(8.5f, COLOR_INK, bold = true, align = Paint.Align.RIGHT)
                    val statusColor = when (detail.expense.paymentStatus) {
                        PaymentStatus.PAID -> COLOR_GREEN
                        PaymentStatus.PARTIALLY_PAID -> COLOR_AMBER
                        else -> COLOR_RED
                    }

                    val itemSummary = if (detail.items.size > 1) {
                        "${detail.expense.title} (+${detail.items.size - 1})"
                    } else {
                        detail.expense.title
                    }

                    c.drawText(Formatters.formatShortDate(detail.expense.expenseDateMillis), MARGIN_H + 6f, y + 14f, rowP)
                    c.drawText(truncate(detail.displayCategoryName, 14), MARGIN_H + 66f, y + 14f, rowP)
                    c.drawText(truncate(itemSummary, 31), MARGIN_H + 148f, y + 14f, rowP)
                    c.drawText(truncate(detail.expense.supplierName.ifBlank { "-" }, 15), MARGIN_H + 318f, y + 14f, rowP)
                    c.drawText(PaymentStatus.label(detail.expense.paymentStatus), MARGIN_H + 402f, y + 14f, textPaint(8f, statusColor, bold = true))
                    c.drawText(
                        Formatters.formatCurrency(detail.expense.totalAmount, currencyCode),
                        MARGIN_H + CONTENT_WIDTH - 6f,
                        y + 14f,
                        amtP
                    )
                }
                y += rowH
            }
        }

        y += 18f

        // 4. Category-Wise Totals Summary
        if (categoryTotals.isNotEmpty()) {
            fun drawCategoryHeader() {
                canvas?.let { c ->
                    c.drawRect(MARGIN_H, y, MARGIN_H + CONTENT_WIDTH, y + 20f, fillPaint(COLOR_SLATE))
                    val hp = textPaint(8.5f, Color.WHITE, bold = true)
                    c.drawText("Category", MARGIN_H + 8f, y + 13f, hp)
                    c.drawText("Entries", MARGIN_H + 260f, y + 13f, hp)
                    c.drawText("Share", MARGIN_H + 340f, y + 13f, hp)
                    c.drawText("Category Total", MARGIN_H + CONTENT_WIDTH - 8f, y + 13f, textPaint(8.5f, Color.WHITE, bold = true, align = Paint.Align.RIGHT))
                }
                y += 20f
            }

            ensureSpace(50f)
            canvas?.drawText("CATEGORY-WISE TOTALS", MARGIN_H, y + 10f, textPaint(10f, COLOR_TERRACOTTA, bold = true))
            y += 16f
            drawCategoryHeader()

            categoryTotals.forEachIndexed { idx, (catName, count, amount) ->
                val rowH = 20f
                ensureSpace(rowH) { drawCategoryHeader() }
                canvas?.let { c ->
                    if (idx % 2 == 1) {
                        c.drawRect(MARGIN_H, y, MARGIN_H + CONTENT_WIDTH, y + rowH, fillPaint(COLOR_ROW_ALT))
                    }
                    c.drawLine(MARGIN_H, y + rowH, MARGIN_H + CONTENT_WIDTH, y + rowH, strokePaint(COLOR_BORDER, 0.5f))
                    val pct = if (totalExpenditure > 0) (amount / totalExpenditure) * 100.0 else 0.0
                    val p = textPaint(8.5f, COLOR_INK)
                    c.drawText(truncate(catName, 36), MARGIN_H + 8f, y + 13f, p)
                    c.drawText(count.toString(), MARGIN_H + 260f, y + 13f, p)
                    c.drawText(String.format("%.1f%%", pct), MARGIN_H + 340f, y + 13f, p)
                    c.drawText(
                        Formatters.formatCurrency(amount, currencyCode),
                        MARGIN_H + CONTENT_WIDTH - 8f,
                        y + 13f,
                        textPaint(8.5f, COLOR_INK, bold = true, align = Paint.Align.RIGHT)
                    )
                }
                y += rowH
            }
        }

        if (page != null && pdfDocument != null) {
            drawFooter(canvas!!, pageNum, totalPagesKnown, generatedOn)
            pdfDocument.finishPage(page)
        }
        return pageNum
    }

    private fun renderExpenseBillPass(
        pdfDocument: PdfDocument?,
        totalPagesKnown: Int,
        billTitle: String,
        refLabel: String,
        generatedOn: String,
        detail: ExpenseWithDetails,
        currencyCodeOverride: String? = null
    ): Int {
        var pageNum = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = 0f

        val currency = currencyCodeOverride?.trim()?.uppercase()?.ifBlank { null } ?: detail.currencyCode

        fun startPage() {
            if (page != null && pdfDocument != null) {
                drawFooter(canvas!!, pageNum, totalPagesKnown, generatedOn)
                pdfDocument.finishPage(page)
            }
            pageNum++
            if (pdfDocument != null) {
                val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
                page = pdfDocument.startPage(info)
                canvas = page!!.canvas
                drawHeader(
                    canvas = canvas!!,
                    title = billTitle,
                    subtitle = "Ref: $refLabel  |  Date: ${Formatters.formatDate(detail.expense.expenseDateMillis)}",
                    rightTag = PaymentStatus.label(detail.expense.paymentStatus).uppercase()
                )
            }
            y = HEADER_HEIGHT + 18f
        }

        fun ensureSpace(neededHeight: Float, onNewPage: (() -> Unit)? = null) {
            if (y + neededHeight > MAX_Y) {
                startPage()
                onNewPage?.invoke()
            }
        }

        startPage()

        // Supplier & Buyer/Project Info Card
        val infoHeight = 96f
        canvas?.let { c ->
            val halfW = (CONTENT_WIDTH - 12f) / 2f
            val leftRect = RectF(MARGIN_H, y, MARGIN_H + halfW, y + infoHeight)
            val rightRect = RectF(MARGIN_H + halfW + 12f, y, MARGIN_H + CONTENT_WIDTH, y + infoHeight)

            c.drawRoundRect(leftRect, 6f, 6f, fillPaint(COLOR_LIGHT_BG))
            c.drawRoundRect(leftRect, 6f, 6f, strokePaint(COLOR_BORDER, 0.8f))
            c.drawRoundRect(rightRect, 6f, 6f, fillPaint(COLOR_LIGHT_BG))
            c.drawRoundRect(rightRect, 6f, 6f, strokePaint(COLOR_BORDER, 0.8f))

            val hdrP = textPaint(8f, COLOR_TERRACOTTA, bold = true)
            val titleP = textPaint(10.5f, COLOR_NAVY, bold = true)
            val bodyP = textPaint(9f, COLOR_INK)

            // Left: Supplier
            c.drawText("SUPPLIER / VENDOR", leftRect.left + 12f, y + 18f, hdrP)
            c.drawText(truncate(detail.expense.supplierName.ifBlank { "Direct Purchase / Unspecified" }, 34), leftRect.left + 12f, y + 36f, titleP)
            c.drawText("Contact: ${truncate(detail.expense.supplierContact.ifBlank { "N/A" }, 30)}", leftRect.left + 12f, y + 54f, bodyP)
            c.drawText("Category: ${truncate(detail.displayCategoryName, 30)}", leftRect.left + 12f, y + 70f, bodyP)
            c.drawText("Payment Method: ${detail.expense.paymentMethod}", leftRect.left + 12f, y + 86f, bodyP)

            // Right: Buyer / Project
            val proj = detail.project
            c.drawText("BUYER / PROJECT DETAILS", rightRect.left + 12f, y + 18f, hdrP)
            c.drawText(truncate(proj?.name ?: "Construction Project", 34), rightRect.left + 12f, y + 36f, titleP)
            c.drawText("Owner: ${truncate(proj?.clientName?.ifBlank { "N/A" } ?: "N/A", 32)}", rightRect.left + 12f, y + 54f, bodyP)
            c.drawText("Address: ${truncate(proj?.address?.ifBlank { "N/A" } ?: "N/A", 30)}", rightRect.left + 12f, y + 70f, bodyP)
            c.drawText("Contact: ${truncate(proj?.contactNumber?.ifBlank { "N/A" } ?: "N/A", 30)}", rightRect.left + 12f, y + 86f, bodyP)
        }
        y += infoHeight + 16f

        // Line Items Table
        fun drawLineItemsHeader() {
            canvas?.let { c ->
                c.drawRect(MARGIN_H, y, MARGIN_H + CONTENT_WIDTH, y + 22f, fillPaint(COLOR_NAVY))
                val hp = textPaint(8.5f, Color.WHITE, bold = true)
                val rightHp = textPaint(8.5f, Color.WHITE, bold = true, align = Paint.Align.RIGHT)
                c.drawText("#", MARGIN_H + 6f, y + 14f, hp)
                c.drawText("Item & Description", MARGIN_H + 26f, y + 14f, hp)
                c.drawText("Qty", MARGIN_H + 295f, y + 14f, rightHp)
                c.drawText("Unit", MARGIN_H + 310f, y + 14f, hp)
                c.drawText("Unit Price", MARGIN_H + 420f, y + 14f, rightHp)
                c.drawText("Line Total", MARGIN_H + CONTENT_WIDTH - 6f, y + 14f, rightHp)
            }
            y += 22f
        }

        drawLineItemsHeader()

        val items = detail.items
        if (items.isEmpty()) {
            ensureSpace(26f)
            canvas?.drawText(detail.expense.title, MARGIN_H + 26f, y + 15f, textPaint(9f, COLOR_INK))
            canvas?.drawText(
                Formatters.formatCurrency(detail.expense.subtotal, currency),
                MARGIN_H + CONTENT_WIDTH - 6f,
                y + 15f,
                textPaint(9f, COLOR_INK, bold = true, align = Paint.Align.RIGHT)
            )
            y += 26f
        } else {
            items.forEachIndexed { idx, item ->
                val hasDesc = item.description.isNotBlank()
                val rowH = if (hasDesc) 32f else 22f
                ensureSpace(rowH) { drawLineItemsHeader() }
                canvas?.let { c ->
                    if (idx % 2 == 1) {
                        c.drawRect(MARGIN_H, y, MARGIN_H + CONTENT_WIDTH, y + rowH, fillPaint(COLOR_ROW_ALT))
                    }
                    c.drawLine(MARGIN_H, y + rowH, MARGIN_H + CONTENT_WIDTH, y + rowH, strokePaint(COLOR_BORDER, 0.5f))
                    val p = textPaint(9f, COLOR_INK)
                    val pRight = textPaint(9f, COLOR_INK, align = Paint.Align.RIGHT)
                    val pBoldRight = textPaint(9f, COLOR_INK, bold = true, align = Paint.Align.RIGHT)

                    c.drawText("${idx + 1}", MARGIN_H + 6f, y + 14f, p)
                    c.drawText(truncate(item.itemName, 40), MARGIN_H + 26f, y + 14f, textPaint(9f, COLOR_INK, bold = true))
                    if (hasDesc) {
                        c.drawText(truncate(item.description, 48), MARGIN_H + 26f, y + 26f, textPaint(7.8f, COLOR_SLATE))
                    }
                    c.drawText(Formatters.formatNumber(item.quantity), MARGIN_H + 295f, y + 14f, pRight)
                    c.drawText(truncate(item.unit, 10), MARGIN_H + 310f, y + 14f, p)
                    c.drawText(Formatters.formatCurrency(item.ratePerUnit, currency), MARGIN_H + 420f, y + 14f, pRight)
                    c.drawText(Formatters.formatCurrency(item.lineTotal, currency), MARGIN_H + CONTENT_WIDTH - 6f, y + 14f, pBoldRight)
                }
                y += rowH
            }
        }

        y += 16f

        // Totals Summary Box (right aligned) + Notes (left aligned)
        val totalsBoxHeight = 148f
        ensureSpace(totalsBoxHeight)
        canvas?.let { c ->
            val leftW = CONTENT_WIDTH * 0.48f
            val rightLeft = MARGIN_H + leftW + 14f
            val rightW = CONTENT_WIDTH - leftW - 14f

            // Notes box on left
            if (detail.expense.notes.isNotBlank() || detail.expense.description.isNotBlank()) {
                val noteRect = RectF(MARGIN_H, y, MARGIN_H + leftW, y + 100f)
                c.drawRoundRect(noteRect, 5f, 5f, fillPaint(COLOR_LIGHT_BG))
                c.drawRoundRect(noteRect, 5f, 5f, strokePaint(COLOR_BORDER, 0.7f))
                c.drawText("NOTES & REMARKS", noteRect.left + 10f, y + 16f, textPaint(8f, COLOR_SLATE, bold = true))
                val combinedNotes = listOf(detail.expense.description, detail.expense.notes)
                    .filter { it.isNotBlank() }
                    .joinToString(" — ")
                drawWrappedText(c, combinedNotes, noteRect.left + 10f, y + 32f, leftW - 20f, textPaint(8.5f, COLOR_INK), maxLines = 5)
            }

            // Totals box on right
            val boxRect = RectF(rightLeft, y, rightLeft + rightW, y + totalsBoxHeight)
            c.drawRoundRect(boxRect, 6f, 6f, fillPaint(Color.WHITE))
            c.drawRoundRect(boxRect, 6f, 6f, strokePaint(COLOR_BORDER, 0.9f))

            var ty = y + 18f
            fun row(label: String, value: String, bold: Boolean = false, color: Int = COLOR_INK) {
                c.drawText(label, rightLeft + 12f, ty, textPaint(9f, if (bold) color else COLOR_SLATE, bold = bold))
                c.drawText(value, rightLeft + rightW - 12f, ty, textPaint(9.5f, color, bold = bold, align = Paint.Align.RIGHT))
                ty += 18f
            }

            row("Subtotal", Formatters.formatCurrency(detail.expense.subtotal, currency))
            row("Discount", "- ${Formatters.formatCurrency(detail.expense.discount, currency)}")
            row(
                "Tax (${Formatters.formatNumber(detail.expense.taxPercentage)}%)",
                Formatters.formatCurrency(detail.expense.taxAmount, currency)
            )
            row("Transportation", Formatters.formatCurrency(detail.expense.transportationCharges, currency))

            c.drawLine(rightLeft + 10f, ty - 8f, rightLeft + rightW - 10f, ty - 8f, strokePaint(COLOR_NAVY, 1f))
            ty += 4f
            row("GRAND TOTAL", Formatters.formatCurrency(detail.expense.totalAmount, currency), bold = true, color = COLOR_NAVY)
            row("Paid Amount", Formatters.formatCurrency(detail.expense.paidAmount, currency), bold = true, color = COLOR_GREEN)
            row(
                "Balance Due",
                Formatters.formatCurrency(detail.expense.unpaidAmount, currency),
                bold = true,
                color = if (detail.expense.unpaidAmount > 0.0) COLOR_RED else COLOR_GREEN
            )
        }
        y += totalsBoxHeight + 12f

        if (page != null && pdfDocument != null) {
            drawFooter(canvas!!, pageNum, totalPagesKnown, generatedOn)
            pdfDocument.finishPage(page)
        }
        return pageNum
    }

    private fun drawHeader(canvas: Canvas, title: String, subtitle: String, rightTag: String) {
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), HEADER_HEIGHT, fillPaint(COLOR_NAVY))
        canvas.drawRect(0f, HEADER_HEIGHT - 4f, PAGE_WIDTH.toFloat(), HEADER_HEIGHT, fillPaint(COLOR_TERRACOTTA))

        canvas.drawText("BUILDLEDGER", MARGIN_H, 22f, textPaint(8.5f, COLOR_TERRACOTTA, bold = true))
        canvas.drawText(title, MARGIN_H, 39f, textPaint(14.5f, Color.WHITE, bold = true))
        canvas.drawText(truncate(subtitle, 60), MARGIN_H, 53f, textPaint(9f, Color.parseColor("#D5DCE2")))

        canvas.drawText(
            truncate(rightTag, 28),
            PAGE_WIDTH - MARGIN_H,
            39f,
            textPaint(9.5f, Color.WHITE, bold = true, align = Paint.Align.RIGHT)
        )
    }

    private fun drawFooter(canvas: Canvas, pageNum: Int, totalPages: Int, generatedOn: String) {
        val topY = PAGE_HEIGHT - FOOTER_HEIGHT
        canvas.drawLine(MARGIN_H, topY, PAGE_WIDTH - MARGIN_H, topY, strokePaint(COLOR_BORDER, 0.8f))
        canvas.drawText(
            "Internal expense tracking record — not a legally valid tax invoice.",
            MARGIN_H,
            topY + 15f,
            textPaint(7.5f, COLOR_SLATE)
        )
        canvas.drawText(
            "Generated via BuildLedger: Construction on $generatedOn",
            MARGIN_H,
            topY + 27f,
            textPaint(7.5f, COLOR_SLATE)
        )
        canvas.drawText(
            "Page $pageNum of $totalPages",
            PAGE_WIDTH - MARGIN_H,
            topY + 21f,
            textPaint(8.5f, COLOR_NAVY, bold = true, align = Paint.Align.RIGHT)
        )
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        maxLines: Int
    ) {
        val words = text.split(Regex("\\s+"))
        var line = ""
        var curY = startY
        var linesDrawn = 0
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) <= maxWidth) {
                line = candidate
            } else {
                canvas.drawText(line, x, curY, paint)
                linesDrawn++
                if (linesDrawn >= maxLines) return
                curY += 12.5f
                line = word
            }
        }
        if (line.isNotEmpty() && linesDrawn < maxLines) {
            canvas.drawText(line, x, curY, paint)
        }
    }

    private fun truncate(text: String, maxChars: Int): String {
        return if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
    }

    private fun fillPaint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }

    private fun strokePaint(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    private fun textPaint(
        size: Float,
        color: Int,
        bold: Boolean = false,
        align: Paint.Align = Paint.Align.LEFT
    ) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = size
        this.color = color
        this.textAlign = align
        typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) else Typeface.SANS_SERIF
    }
}
