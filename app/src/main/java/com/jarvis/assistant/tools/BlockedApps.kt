package com.jarvis.assistant.tools

/**
 * Code-enforced safety rules for blocked apps, sensitive inputs, Luhn cards, and risky taps.
 */
object BlockedApps {

    private val BLOCKED_KEYWORDS = listOf(
        "bank", "banking", "pay", "payment", "upi", "wallet", "gpay", "phonepe",
        "paytm", "bhim", "paypal", "venmo", "cashapp", "zelle", "revolut", "wise",
        "stripe", "razorpay", "cred", "chase", "wellsfargo", "citibank", "hdfc",
        "icici", "sbi", "axis", "kotak", "amex", "discover", "capitalone",
        "authenticator", "authy", "totp", "2fa", "bitwarden", "1password", "lastpass",
        "keepass", "dashlane", "keychain", "password", "passkey", "binance",
        "coinbase", "metamask", "trustwallet", "robinhood", "zerodha", "groww"
    )

    private val BLOCKED_EXACT_PACKAGES = setOf(
        "com.google.android.apps.walletnfcrel",
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "com.google.android.apps.authenticator2",
        "com.azure.authenticator",
        "com.authy.authy",
        "com.x8bit.bitwarden",
        "com.agilebits.onepassword",
        "com.lastpass.lpandroid",
        "com.samsung.android.spay",
        "com.paypal.android.p2pmobile",
        "com.venmo",
        "com.squareup.cash"
    )

    private val SENSITIVE_LABEL_KEYWORDS = listOf(
        "password", "passcode", "pin", "cvv", "cvc", "card number",
        "security code", "ssn", "social security", "routing number", "iban"
    )

    private val RISKY_TAP_LABELS = listOf(
        "send", "post", "publish", "pay", "buy", "purchase", "order",
        "place order", "book", "checkout", "confirm payment", "transfer",
        "delete", "remove", "unsend"
    )

    fun isBlockedPackageOrName(packageOrName: String?): Boolean {
        if (packageOrName.isNullOrBlank()) return false
        val lower = packageOrName.lowercase()
        if (lower in BLOCKED_EXACT_PACKAGES) return true
        // Split package segments and words to match keywords accurately without false positives
        val tokens = lower.split('.', '_', '-', ' ')
        return BLOCKED_KEYWORDS.any { keyword ->
            if (keyword.length <= 4) {
                tokens.any { it == keyword || it.startsWith(keyword) }
            } else {
                lower.contains(keyword)
            }
        }
    }

    fun isSensitiveInputLabel(label: String?): Boolean {
        if (label.isNullOrBlank()) return false
        val lower = label.lowercase()
        return SENSITIVE_LABEL_KEYWORDS.any { lower.contains(it) }
    }

    fun containsCardNumber(text: String): Boolean {
        val runs = Regex("""[\d][\d\s-]{11,24}[\d]""").findAll(text)
        for (match in runs) {
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 13..19 && passesLuhn(digits)) {
                return true
            }
        }
        return false
    }

    fun isRiskyTapLabel(label: String?): Boolean {
        if (label.isNullOrBlank()) return false
        val normalized = label.trim().lowercase().replace(Regex("\\s+"), " ")
        return RISKY_TAP_LABELS.any { risky ->
            normalized == risky ||
                normalized.startsWith("$risky ") ||
                normalized.endsWith(" $risky") ||
                normalized.contains(" $risky ")
        }
    }

    internal fun passesLuhn(digits: String): Boolean {
        var sum = 0
        var doubleNext = false
        for (i in digits.length - 1 downTo 0) {
            var n = digits[i] - '0'
            if (doubleNext) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            doubleNext = !doubleNext
        }
        return sum % 10 == 0
    }
}
