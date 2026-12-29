package com.reclack.walletkit

/** Which palette to open in. */
enum class ThemeMode(val value: String) {
    LIGHT("light"),
    DARK("dark"),
    SYSTEM("system"),
}

/** How Reclack's surfaces should look in your app.
 *
 * The same four values the browser package takes. Colours must be
 * `#rrggbb`: anything else is ignored and the default stands, so a value
 * from an API response can never end up inside a style. */
data class WalletKitTheme(
    /** Light, dark, or whatever the phone is set to. */
    val mode: ThemeMode = ThemeMode.SYSTEM,
    /** Worn by the primary action, as `#rrggbb`. */
    val brand: String? = null,
    /** The corner radius surfaces use. */
    val radius: Float? = null,
    /** The type family. Inherited from your app when absent. */
    val fontFamily: String? = null,
) {
    /** The brand colour, or null where it is not a colour.
     *
     * Validated rather than trusted: a merchant's theme often comes from
     * their own API, and a string that reaches a style unchecked is a
     * string that can carry more than a colour. */
    val validBrand: String?
        get() = brand?.takeIf { Regex("^#[0-9a-fA-F]{6}$").matches(it) }

    /** What the hosted checkout understands in a url. System resolves on
     * the page itself, so it is left off rather than guessed here. */
    val hostedMode: String?
        get() = if (mode == ThemeMode.SYSTEM) null else mode.value
}
