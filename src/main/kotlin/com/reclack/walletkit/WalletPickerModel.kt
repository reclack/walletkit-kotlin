package com.reclack.walletkit

/**
 * What the picker shows, worked out away from the view.
 *
 * The ordering and the split are the part worth being sure about, and they are
 * testable only if nothing here needs a screen to run. No Compose import in
 * this file, deliberately.
 */
data class WalletPickerModel(
    private val source: List<CatalogWallet>,
    val installed: Set<String> = emptySet(),
    val family: ChainFamily? = null,
) {
    /** Every wallet that matches the family, installed ones first. */
    val wallets: List<CatalogWallet> = source
        .filter { family == null || it.signs(family) }
        // Installed first, then the rest alphabetically: somebody holding a
        // wallet should not scroll past five they do not.
        .sortedWith(
            compareBy<CatalogWallet> { if (it.id in installed) 0 else 1 }
                .thenBy { it.name }
        )

    /** Five, then a way to the rest. A sheet that opens onto sixty-eight rows
     * asks somebody to read a directory; almost everybody holds one of the
     * first few, and the long tail is a search away rather than in the way. */
    val top: List<CatalogWallet>
        get() = wallets.take(COMPACT_COUNT)

    /** How many the search row opens onto. Counted, so nobody has to guess. */
    val rest: Int
        get() = (wallets.size - top.size).coerceAtLeast(0)

    fun isInstalled(wallet: CatalogWallet): Boolean = wallet.id in installed

    /** The grid, filtered as somebody types. Case and spacing ignored, on the
     * name alone: nobody searches for a wallet by its id. */
    fun matching(query: String): List<CatalogWallet> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return wallets
        return wallets.filter { it.name.lowercase().contains(needle) }
    }

    /** What tapping a row does. */
    sealed interface Choice {
        /** Hand it back: it is installed, or there is nowhere to send anybody. */
        data class Connect(val wallet: CatalogWallet) : Choice

        /** Send them to the store first. */
        data class Install(val url: String) : Choice

        /** A transport this build does not have. The row is drawn and dead. */
        data object None : Choice
    }

    fun choice(wallet: CatalogWallet): Choice = when {
        !wallet.reachable -> Choice.None
        wallet.id in installed || wallet.installUrl.isEmpty() ->
            Choice.Connect(wallet)
        else -> Choice.Install(wallet.installUrl)
    }

    companion object {
        const val COMPACT_COUNT = 5
    }
}
