package com.example.geonote.util

import java.util.Calendar
import java.util.TimeZone

private val MONTHS_TR = arrayOf(
    "Oca", "Şub", "Mar", "Nis", "May", "Haz", "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara"
)

/** Cihaz dilinden bağımsız, Türkçe göreli zaman: "az önce", "5 dakika önce", "dün", "12 Ara 2026". */
fun relativeTimeTr(timestamp: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): String {
    val diff = now - timestamp
    if (diff < 60_000L) return "az önce"
    if (diff < 3_600_000L) return "${diff / 60_000L} dakika önce"
    if (diff < 86_400_000L) return "${diff / 3_600_000L} saat önce"
    val then = Calendar.getInstance(zone).apply { timeInMillis = timestamp }
    val today = Calendar.getInstance(zone).apply { timeInMillis = now }
    fun dayStart(c: Calendar) = (c.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val days = Math.round((dayStart(today) - dayStart(then)) / 86_400_000.0).toInt()
    return when {
        days <= 1 -> "dün"
        days < 5 -> "$days gün önce"
        else -> "${then.get(Calendar.DAY_OF_MONTH)} ${MONTHS_TR[then.get(Calendar.MONTH)]} ${then.get(Calendar.YEAR)}"
    }
}
