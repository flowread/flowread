package com.flowread.app.util

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)
private val shortDateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)

fun Long.toLocalDate(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

fun Long.toDateTimeLabel(): String =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).format(dateTimeFormatter)

fun Long.toShortDateTimeLabel(): String =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).format(shortDateTimeFormatter)

fun Long.toTimeLabel(): String =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).format(timeFormatter)

fun LocalDate.toMonthDayLabel(): String = "${monthValue}月${dayOfMonth}日"

fun LocalDate.weekdayLabel(): String = when (dayOfWeek.value) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    else -> "周日"
}

fun YearMonth.toChineseLabel(): String = "${year}年${monthValue}月"

fun YearMonth.toShortChineseLabel(): String = "${monthValue}月"

fun LocalDate.monthKey(): String = "%04d-%02d".format(year, monthValue)
