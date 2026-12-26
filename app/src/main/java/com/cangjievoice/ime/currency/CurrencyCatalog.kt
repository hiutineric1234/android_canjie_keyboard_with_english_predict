package com.cangjievoice.ime.currency

/** Local search only. The insertion order keeps the original currencies at the front. */
internal object CurrencyCatalog {
    private class Entry(
        val name: String,
        val unit: String,
        english: String,
        aliases: String,
        val decimals: Int = 2,
    ) {
        val terms = (listOf(name, unit.trim(), english.replace(" ", "")) +
            english.split(' ') + aliases.split(' ')).map { it.uppercase() }
    }

    // Use ISO codes for the Nordic currencies to avoid inserting an ambiguous "kr" amount.
    private val entries = linkedMapOf(
        "USD" to Entry("美元", "US$", "us dollar", "usa unitedstates america american 美金 美國"),
        "HKD" to Entry("港元", "HK$", "hong kong dollar", "hongkong 港幣 香港"),
        "CNY" to Entry("人民幣", "CN¥", "chinese yuan", "china renminbi rmb 中國 人民币 人仔"),
        "JPY" to Entry("日圓", "JP¥", "japanese yen", "japan 日本 日元 日幣", 0),
        "EUR" to Entry("歐元", "€", "euro", "europe european eu 歐洲 歐盟"),
        "GBP" to Entry("英鎊", "£", "pound sterling", "britishpound uk unitedkingdom britain greatbritain british england 英國"),
        "AUD" to Entry("澳元", "A$", "australian dollar", "australia aussie 澳幣 澳洲 澳大利亞"),
        "CAD" to Entry("加元", "CA$", "canadian dollar", "canada 加幣 加拿大"),
        "SGD" to Entry("新加坡元", "S$", "singapore dollar", "singaporean 新幣 星幣 坡幣"),
        "KRW" to Entry("韓圜", "₩", "south korean won", "koreanwon southkorea korea 韓國 南韓 韓元 韓幣", 0),
        "THB" to Entry("泰銖", "฿", "thai baht", "thailand 泰國 泰幣"),
        "NZD" to Entry("紐元", "NZ$", "new zealand dollar", "newzealand kiwi 紐西蘭 新西蘭 紐幣"),
        "TRY" to Entry("土耳其里拉", "₺", "turkish lira", "turkey turkiye türkiye tl"),
        "CHF" to Entry("瑞士法郎", "CHF ", "swiss franc", "switzerland 瑞郎"),
        "MYR" to Entry("馬來西亞令吉", "RM ", "malaysian ringgit", "malaysia 馬幣 馬元 馬來西亞林吉特"),
        "PHP" to Entry("菲律賓披索", "₱", "philippine peso", "philippines 菲幣 菲律賓比索"),
        "CZK" to Entry("捷克克朗", "Kč ", "czech koruna", "czechia czechrepublic"),
        "DKK" to Entry("丹麥克朗", "DKK ", "danish krone", "denmark"),
        "HUF" to Entry("匈牙利福林", "Ft ", "hungarian forint", "hungary"),
        "PLN" to Entry("波蘭茲羅提", "zł ", "polish zloty", "poland złoty 波蘭茲羅蒂"),
        "RON" to Entry("羅馬尼亞列伊", "RON ", "romanian leu", "romania lei"),
        "SEK" to Entry("瑞典克朗", "SEK ", "swedish krona", "sweden"),
        "ISK" to Entry("冰島克朗", "ISK ", "icelandic krona", "iceland", 0),
        "NOK" to Entry("挪威克朗", "NOK ", "norwegian krone", "norway"),
        "BRL" to Entry("巴西雷亞爾", "R$", "brazilian real", "brazil 巴西里爾"),
        "IDR" to Entry("印尼盾", "Rp ", "indonesian rupiah", "indonesia 印尼盧比 印度尼西亞"),
        "ILS" to Entry("以色列謝克爾", "₪", "israeli shekel", "israel sheqel 以色列新謝克爾"),
        "INR" to Entry("印度盧比", "₹", "indian rupee", "india 印度"),
        "MXN" to Entry("墨西哥披索", "MX$", "mexican peso", "mexico 墨西哥比索"),
        "ZAR" to Entry("南非蘭特", "R ", "south african rand", "southafrica africa 南非幣"),
    )

    val codes = entries.keys.toList()

    fun unit(code: String): String = entries.getValue(code).unit
    fun name(code: String): String = entries.getValue(code).name
    fun decimals(code: String): Int = entries.getValue(code).decimals

    fun search(query: String): List<String> {
        val term = query.filterNot { it.isWhitespace() }.uppercase()
        if (term.isEmpty()) return codes
        return entries.mapNotNull { (code, entry) ->
            val rank = when {
                code == term -> 0
                code.startsWith(term) -> 1
                term in entry.terms -> 2
                entry.terms.any { it.startsWith(term) } -> 3
                term in code || entry.terms.any { term in it } -> 4
                else -> return@mapNotNull null
            }
            code to rank
        }.sortedBy { it.second }.map { it.first }
    }
}
