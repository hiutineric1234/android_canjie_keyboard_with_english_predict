package com.cangjievoice.ime.engine

/** Prefer conversational continuations, then complete common dictionary phrases. */
internal class ChinesePredictor(phrases: List<String>, private val simplify: (String) -> String) {
    private val byPrefix = mutableMapOf<String, MutableList<String>>()

    init {
        for (line in COMMON.trim().lines()) {
            val parts = line.trim().split(" ")
            for (word in parts.drop(1)) add(parts.first(), word)
        }
        for (phrase in phrases) {
            if (phrase.all { it in '一'..'鿿' }) {
                for (i in 1 until phrase.length) add(phrase.take(i), phrase.drop(i))
            }
        }
    }

    private fun add(prefix: String, word: String) {
        val words = byPrefix.getOrPut(simplify(prefix)) { mutableListOf() }
        if (words.size < 8 && word !in words) words.add(word)
    }

    fun predict(context: String, simplified: Boolean): List<Candidate> {
        val key = simplify(context.takeLast(3))
        return (key.length downTo 1).asSequence()
            .flatMap { byPrefix[key.takeLast(it)].orEmpty() }
            .map { if (simplified) simplify(it) else it }
            .distinct()
            .take(6)
            .map { Candidate(it, CandidateType.NEXT_WORD) }
            .toList()
    }

    private companion object {
        // Prefix followed by ordered choices. Only the selected continuation is inserted.
        const val COMMON = """
            你 好 哋 們 係 想 有
            你好 嗎 呀 啊 朋友
            你哋 好 有 冇 係
            你們 好 的 是 有
            我 哋 們 係 想 愛 會
            我哋 一齊 去 可以 係
            我們 的 一起 可以 是
            我愛 你
            他 們 是 的 也
            她 們 是 的 也
            佢 哋 係 有 話
            大 家 學 小
            大家 好 早安 一齊
            好 嗎 呀 的 啊 多 好
            好多 謝 人 嘢
            多 謝 少 啲
            多謝 你 晒 大家
            謝 謝 你
            謝謝 你 大家
            唔 該 係 好 知 得 使
            唔該 晒 你
            唔好 意思 啦
            冇 問題 嘢 所謂
            係 咪 呀 嘅
            點 解 樣 算
            幾 時 多 點
            咩 事 嘢
            有 冇 啲 時間 沒有
            沒 有 關係 問題
            不 要 是 用 好 知道
            可 以 能
            可以 嗎 啊 幫我
            想 要 問 去 食
            請 問 你 稍等
            對 不起 方
            早 晨 安 上
            晚 安 上 餐
            今 日 天 晚 年
            明 天 日 白 年
            今晚 食飯 見 有空
            聽 日 到 講
            聽日 見 早上 返工
            再 見 次
            等 陣 一下 我
            返 工 屋企 學
            食 飯 咗 嘢
            食咗 飯 未
            飲 茶 水
            香 港 水
            香港 人 島 大學
            中 國 文 心
            新 年 聞
            新年 快樂
            生 日 活
            生日 快樂
            恭 喜
            恭喜 發財
            快 樂 啲
            電 話 腦 影
            手 機 寫
            工 作 具 程
            時 間 候
            現 在 場
            而 家 且
            什 麼
            怎 麼 樣
            一 起 個 下 定
            上 班 午 車
            下 班 午 次
        """
    }
}
