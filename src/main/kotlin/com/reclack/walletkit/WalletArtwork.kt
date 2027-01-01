package com.reclack.walletkit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.IOException

/**
 * Brand logos for the wallets Reclack can name.
 *
 * Bundled rather than fetched. A picker that reaches out for sixty-eight
 * images shows sixty-eight grey squares on a slow connection, and a wallet
 * list is the first screen somebody judges this by. They are the same files
 * the browser, Flutter and Swift packages ship, so every picker shows one set
 * of artwork.
 *
 * In assets rather than res/drawable, so the filenames stay byte-identical to
 * the other three packages: `trust-wallet.webp` is not a legal resource name,
 * and renaming it here would be the first step of the four drifting apart.
 *
 * Mapped explicitly rather than derived from the wallet id: the files do not
 * follow one naming convention (crypto_com against trust-wallet), and a
 * derived path would break silently the next time one is added.
 */
internal val walletLogos: Map<String, String> = mapOf(
    "backpack" to "backpack.webp",
    "berasig" to "berasig.webp",
    "bestwallet" to "bestwallet.webp",
    "bifrostwallet" to "bifrostwallet.webp",
    "binance" to "binance.webp",
    "bitcoincom" to "bitcoincom.webp",
    "bitget" to "bitget.webp",
    "bitpay" to "bitpay.webp",
    "bitski" to "bitski.webp",
    "bitverse" to "bitverse.webp",
    "blockchaincom" to "blockchaincom.webp",
    "brave" to "brave.webp",
    "bybit" to "bybit.webp",
    "clv" to "clv.webp",
    "coin98" to "coin98.webp",
    "coinbase" to "coinbase.webp",
    "compass" to "compass.webp",
    "core" to "core.webp",
    "cryptocom" to "crypto_com.webp",
    "ctrl" to "ctrl.webp",
    "dawn" to "dawn.webp",
    "desig" to "desig.webp",
    "enkrypt" to "enkrypt.webp",
    "exodus" to "exodus.webp",
    "foxwallet" to "foxwallet.webp",
    "frame" to "frame.webp",
    "frontier" to "frontier.webp",
    "gate" to "gate.webp",
    "gemini" to "gemini.webp",
    "imtoken" to "imtoken.webp",
    "iopay" to "iopay.webp",
    "kaia" to "kaia.webp",
    "kaikas" to "kaikas.webp",
    "kraken" to "kraken.webp",
    "kresuswallet" to "kresuswallet.webp",
    "ledger" to "ledger.webp",
    "magiceden" to "magiceden.webp",
    "meco" to "meco.webp",
    "metamask" to "metamask.webp",
    "mew" to "mew.webp",
    "nest" to "nest.webp",
    "nova" to "nova.webp",
    "okto" to "okto.webp",
    "okx" to "okx.webp",
    "oneinch" to "oneinch.webp",
    "onekey" to "onekey.webp",
    "phantom" to "phantom.webp",
    "rabby" to "rabby.webp",
    "rainbow" to "rainbow.webp",
    "ramper" to "ramper.webp",
    "ready" to "ready.webp",
    "ronin" to "ronin.webp",
    "safe" to "safe.webp",
    "safepal" to "safepal.webp",
    "solflare" to "solflare.webp",
    "subwallet" to "subwallet.webp",
    "taho" to "taho.webp",
    "talisman" to "talisman.webp",
    "tokenary" to "tokenary.webp",
    "tokenpocket" to "tokenpocket.webp",
    "trust" to "trust-wallet.webp",
    "uniswap" to "uniswap.webp",
    "universalprofiles" to "universalprofiles.webp",
    "valora" to "valora.webp",
    "wigwam" to "wigwam.webp",
    "xportal" to "xportal.webp",
    "zeal" to "zeal.webp",
    "zerion" to "zerion.webp",
)

/** The asset path for a wallet's logo, or null where none ships. */
internal fun walletLogoPath(id: String): String? =
    walletLogos[id]?.let { "wallets/$it" }

/**
 * Decoded logos, kept for the life of the process.
 *
 * A picker that decodes a webp on every recomposition drops frames, and the
 * whole set is 320K: cheaper to hold than to decode twice.
 */
private val decoded = mutableMapOf<String, Bitmap?>()

/** The wallet's logo, or null where there is none or it would not decode. */
internal fun walletLogo(context: Context, id: String): Bitmap? =
    synchronized(decoded) {
        // containsKey rather than getOrPut: the map holds nulls on purpose,
        // and getOrPut treats a cached null as a miss, so a wallet whose file
        // will not decode would be retried on every frame.
        if (decoded.containsKey(id)) return@synchronized decoded[id]

        val path = walletLogoPath(id)
        val bitmap = if (path == null) {
            null
        } else {
            try {
                context.assets.open(path).use { BitmapFactory.decodeStream(it) }
            } catch (_: IOException) {
                // A missing or unreadable file is a monogram, never a crash:
                // artwork is decoration and the name is the information.
                null
            }
        }
        decoded[id] = bitmap
        bitmap
    }
