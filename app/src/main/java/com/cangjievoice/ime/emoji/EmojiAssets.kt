package com.cangjievoice.ime.emoji

import android.content.res.AssetManager
import android.graphics.Typeface

/** Loaded once on the IME's I/O dispatcher when the picker is first opened. */
internal class EmojiAssets private constructor(assets: AssetManager) {
    val catalog = assets.open("emoji/catalog.tsv").bufferedReader().use { EmojiData.read(it) }
    val previews = assets.open("emoji/fallback.tsv").bufferedReader().use { EmojiPreviews.read(it) }
    val previewFont: Typeface = Typeface.createFromAsset(assets, "emoji/NotoColorEmoji-emojicompat.ttf")

    companion object {
        // The settings test box and keyboard share static data, never editor state.
        private var cached: EmojiAssets? = null

        @Synchronized
        fun load(assets: AssetManager): EmojiAssets =
            cached ?: EmojiAssets(assets).also { cached = it }
    }
}
