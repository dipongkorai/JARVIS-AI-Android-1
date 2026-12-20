package com.jarvisai.assistant.automation

/**
 * Protects sensitive screens from observation/automation (S16.6).
 *
 * Conservative, fail-closed policy:
 * - Known banking / payment / password-manager / system-lock packages are protected.
 * - Screens containing password fields, OTP/CVV/PIN wording are protected.
 */
object SensitiveScreenPolicy {

    val protectedPackagePrefixes: List<String> = listOf(
        "com.android.systemui",
        "com.google.android.apps.wallet",
        "com.google.android.gms",
        "com.bank",
        "com.dutchbanglabank",
        "com.bb"
    )

    private val protectedPackageMarkers = listOf(
        "bank", "pay", "wallet", "password", "keyguard", "credential", "authenticator"
    )

    private val sensitiveKeywords = listOf(
        "password", "passcode", "otp", "one-time", "verification code",
        "cvv", "card number", "pin", "upi", "transaction", "amount", "balance"
    )

    fun isProtectedPackage(packageName: String): Boolean {
        val pkg = packageName.trim().lowercase()
        if (pkg.isBlank()) return true
        if (protectedPackagePrefixes.any { pkg == it || pkg.startsWith("$it.") }) return true
        return protectedPackageMarkers.any { pkg.contains(it) }
    }

    fun containsSensitiveWording(text: String): Boolean {
        val l = text.lowercase()
        return sensitiveKeywords.any { it in l }
    }

    /** True when observation should stop and no action may be automated. */
    fun isProtected(snapshot: ScreenSnapshot): Boolean {
        if (isProtectedPackage(snapshot.packageName)) return true
        if (snapshot.sensitiveFields.isNotEmpty()) return true
        val joined = snapshot.elements.joinToString(" ") { "${it.text} ${it.contentDescription} ${it.viewId}" }
        return containsSensitiveWording(joined)
    }

    /** Reason for the UI/ledger; never includes captured text. */
    fun protectionReason(snapshot: ScreenSnapshot): String? = when {
        isProtectedPackage(snapshot.packageName) -> "Protected application (banking, payment, system or credentials)."
        snapshot.sensitiveFields.isNotEmpty() -> "Password or secure field is visible."
        containsSensitiveWording(snapshot.elements.joinToString(" ") { "${it.text} ${it.contentDescription}" }) ->
            "Screen contains payment/verification wording."
        else -> null
    }
}
