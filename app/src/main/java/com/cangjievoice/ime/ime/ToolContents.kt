package com.cangjievoice.ime.ime

import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

/** Fixed, offline shortcuts. The caller supplies the instant and the device's current time zone. */
internal object ToolContents {
    private const val MAX_FAVOURITES = 12
    private val hongKong = Locale.forLanguageTag("zh-HK")

    fun dateTime(now: Date, zone: TimeZone): List<String> {
        val calendar = GregorianCalendar(zone, hongKong).apply { time = now }
        val year = calendar[Calendar.YEAR].toString().padStart(4, '0')
        val month = calendar[Calendar.MONTH] + 1
        val day = calendar[Calendar.DAY_OF_MONTH]
        val weekday = "星期" + "日一二三四五六"[calendar[Calendar.DAY_OF_WEEK] - Calendar.SUNDAY]
        val hour = calendar[Calendar.HOUR_OF_DAY]
        val minute = calendar[Calendar.MINUTE].twoDigits()
        val time = "${hour.twoDigits()}:$minute"
        val period = if (hour < 12) "上午" else "下午"
        val localTime = "$period${(hour + 11) % 12 + 1}:$minute"
        val iso = "$year-${month.twoDigits()}-${day.twoDigits()}"
        val localDate = "${month}月${day}日"
        return listOf(
            iso,
            "${day.twoDigits()}/${month.twoDigits()}/$year",
            "${year}年$localDate",
            "$localDate（$weekday）",
            weekday,
            time,
            "$time:${calendar[Calendar.SECOND].twoDigits()}",
            localTime,
            "$iso $time",
            "$localDate（$weekday） $localTime",
        )
    }

    private fun Int.twoDigits() = toString().padStart(2, '0')

    val phrases = listOf(
        "唔該晒！", "收到，唔該！", "冇問題。", "辛苦晒！",
        "等我睇吓先。", "我而家開緊會。", "陣間覆你。", "有消息再通知你。",
        "你幾時得閒？", "幾點見？", "你喺邊度？", "一陣見！",
        "唔好意思，遲少少到。", "我就快到喇。", "我到咗喇。", "返到屋企話我知。",
    )

    val symbols = listOf(
        "「", "」", "『", "』", "「」", "『』", "《》", "【】",
        "《", "》", "〈", "〉", "【", "】", "（", "）",
        "、", "。", "，", "：", "；", "？", "！", "……",
        "——", "·", "•", "～", "※", "＃", "＆", "＠",
        "＋", "－", "×", "÷", "±", "％", "℃", "HK$",
        "$", "₺", "€", "£", "¥", "₩", "฿", "₱",
        "←", "→", "↑", "↓", "✓", "✗", "★", "♡",
    )

    private fun allowed(values: Sequence<String>) =
        values.filter { it in symbols }.distinct().take(MAX_FAVOURITES).toList()

    fun favourites(raw: String?): List<String> =
        allowed(raw.orEmpty().splitToSequence('|'))

    fun toggleFavourite(current: List<String>, symbol: String): List<String> =
        if (symbol in current) allowed(current.asSequence().filterNot { it == symbol })
        else allowed(sequenceOf(symbol) + current.asSequence())
}
