package com.cangjievoice.ime.clipboard

internal object ClipboardPolicy {
    private val sensitiveLabel = Regex(
        """驗證碼|验证码|認證碼|认证码|一次性密碼|动态口令|動態密碼|安全碼|安全码|\b(?:otp|passcode|verification code|security code|one.time password)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun looksLikeCode(text: String): Boolean {
        if (sensitiveLabel.containsMatchIn(text) && text.any { it.isDigit() }) return true
        val digits = text.filterNot { it.isWhitespace() || it == '-' }
        return digits.length in 4..8 && digits.all { it.isDigit() }
    }

    fun ttl(sensitive: Boolean) = if (sensitive) 60_000L else 180_000L

    fun fresh(timestamp: Long, now: Long, sensitive: Boolean) =
        timestamp > 0 && timestamp <= now && now - timestamp < ttl(sensitive)
}
