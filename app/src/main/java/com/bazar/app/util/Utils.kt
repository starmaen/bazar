package com.bazar.app.util

import com.bazar.app.data.InvMode
import com.bazar.app.data.InvType
import com.bazar.app.data.PayMethod
import com.bazar.app.data.PartyCat
import com.bazar.app.data.RefType
import com.bazar.app.data.VoucherKind
import com.bazar.app.data.VoucherMethod
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

class AccException(message: String) : Exception(message)

fun round2(v: Double): Double = Math.round(v * 100.0) / 100.0

fun fmtMoney(v: Double): String = String.format(Locale.US, "%,.2f", round2(v))

fun fmtQty(v: Double): String {
    val r = round2(v)
    return if (r == r.toLong().toDouble()) r.toLong().toString() else String.format(Locale.US, "%.2f", r).trimEnd('0').trimEnd('.')
}

fun parseNum(s: String): Double = s.trim().replace(",", "").replace("٬", "").toDoubleOrNull() ?: 0.0

fun fmtDate(millis: Long): String = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(millis))

fun fmtDateTime(millis: Long): String = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(millis))

fun yearOf(millis: Long): Int {
    val cal = java.util.Calendar.getInstance()
    cal.timeInMillis = millis
    return cal.get(java.util.Calendar.YEAR)
}

fun startOfYear(year: Int): Long =
    LocalDate.of(year, 1, 1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

fun endOfYear(year: Int): Long =
    LocalDate.of(year, 12, 31).atTime(23, 59, 59, 999_000_000).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

fun startOfMonth(year: Int, month: Int): Long =
    LocalDate.of(year, month, 1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

fun endOfMonth(year: Int, month: Int): Long =
    LocalDate.of(year, month, 1).plusMonths(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1

fun startOfNextYear(year: Int): Long = startOfYear(year + 1)

fun modeLabel(mode: String): String = when (mode) {
    InvMode.WHOLESALE -> "جملة"
    InvMode.RETAIL -> "مفرق"
    InvMode.COMMISSION -> "عمولة"
    InvMode.CONSIGNMENT -> "أمانة"
    else -> mode
}

fun typeLabel(type: String): String = when (type) {
    InvType.SALE -> "بيع"
    InvType.WASTE -> "تالف"
    InvType.SALE_RETURN -> "مرتجع مبيعات"
    InvType.PURCHASE_RETURN -> "مرتجع مشتريات"
    else -> "شراء"
}

fun invoiceTitle(type: String, mode: String): String =
    if (type == InvType.WASTE || type == InvType.SALE_RETURN || type == InvType.PURCHASE_RETURN) typeLabel(type)
    else "فاتورة ${typeLabel(type)} - ${modeLabel(mode)}"

fun payLabel(m: String): String = when (m) {
    PayMethod.CASH -> "نقدي"
    PayMethod.CREDIT -> "دين (آجل)"
    PayMethod.INSTALLMENT -> "تقسيط دفعات"
    else -> m
}

fun customerCatLabel(c: String): String = when (c) {
    PartyCat.CONSUMER -> "مستهلك"
    PartyCat.WHOLESALE_BUYER -> "تاجر جملة"
    PartyCat.RETAIL_BUYER -> "تاجر مفرق"
    else -> c
}

fun supplierCatLabel(c: String): String = when (c) {
    PartyCat.SUPPLIER_WHOLESALE -> "مورد جملة"
    PartyCat.SUPPLIER_COMM_FARMER -> "مورد بالعمولة - مزارع"
    PartyCat.SUPPLIER_COMM_MERCHANT -> "مورد بالعمولة - تاجر"
    else -> c
}

fun refLabel(r: String): String = when (r) {
    RefType.INVOICE -> "فاتورة"
    RefType.PAYMENT -> "دفعة"
    RefType.MANUAL -> "قيد يدوي"
    RefType.OPENING -> "أول المدة"
    RefType.CLOSING -> "إقفال"
    RefType.ROLLOVER -> "ترحيل"
    RefType.VOUCHER -> "إيصال"
    else -> r
}

val CUSTOMER_CATS = listOf(PartyCat.CONSUMER, PartyCat.WHOLESALE_BUYER, PartyCat.RETAIL_BUYER)
val SUPPLIER_CATS = listOf(PartyCat.SUPPLIER_WHOLESALE, PartyCat.SUPPLIER_COMM_FARMER, PartyCat.SUPPLIER_COMM_MERCHANT)

fun voucherKindLabel(k: String): String = if (k == VoucherKind.RECEIPT) "إيصال قبض" else "إيصال دفع"

fun voucherMethodLabel(m: String): String = when (m) {
    VoucherMethod.CASH -> "نقداً (بالصندوق)"
    VoucherMethod.TRANSFER -> "حوالة مالية"
    VoucherMethod.CHEQUE -> "شيك مصرفي"
    else -> m
}
