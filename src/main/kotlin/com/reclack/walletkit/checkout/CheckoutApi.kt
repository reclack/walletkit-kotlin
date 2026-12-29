package com.reclack.walletkit.checkout

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.reclack.walletkit.ReclackClient
import com.reclack.walletkit.WalletKitException
import com.reclack.walletkit.WalletKitReason
import com.reclack.walletkit.WalletKitTheme
import com.reclack.walletkit.model.Checkout
import com.reclack.walletkit.model.CheckoutParams
import com.reclack.walletkit.model.CheckoutSession
import java.net.URLEncoder

/** Creating a checkout, and opening one.
 *
 * The same four things the browser package does: initialize, url, redirect
 * and launch. What differs is where a launched checkout opens and how it
 * comes back, because a phone has no iframe to talk to. */
class CheckoutApi(
    private val client: ReclackClient,
    private val origin: String,
    private val publicKey: String? = null,
) {
    /** Reads a checkout your server created. */
    suspend fun read(reference: String): Checkout = client.checkout(reference)

    /** Opens a checkout from the app, with the publishable key.
     *
     * For an app with no server of its own to call. One that has should
     * create the session with its secret key and hand the reference down:
     * it can set terms this cannot. */
    suspend fun initialize(params: CheckoutParams): CheckoutSession {
        val key = publicKey?.trim()
        if (key.isNullOrEmpty()) {
            throw WalletKitException(
                WalletKitReason.INVALID_REQUEST,
                "checkout.initialize needs a publishable key. Pass publicKey, " +
                    "or create the session on your server and launch its reference.",
            )
        }
        return client.createCheckout(params, key)
    }

    /** Where the hosted checkout for this reference is.
     *
     * Encoded with the JDK rather than `android.net.Uri`, which is a stub on
     * the JVM: a url builder that only works on a device cannot be tested. */
    fun url(reference: String, theme: WalletKitTheme? = null): String {
        val encoded = URLEncoder.encode(reference, "UTF-8").replace("+", "%20")
        val base = origin.trimEnd('/') + "/" + encoded
        // The only thing a redirect can carry: there is no frame to send an
        // init message to, so the palette travels in the address.
        val mode = theme?.hostedMode
        return if (mode == null) base else "$base?theme=$mode"
    }

    /** Sends the payer to the hosted checkout and forgets about it.
     *
     * Use [launch] where you want to know how it ended. */
    fun redirect(
        context: Context,
        reference: String,
        theme: WalletKitTheme? = null,
        mode: CheckoutLaunchMode = CheckoutLaunchMode.IN_APP,
    ): Boolean = open(context, url(reference, theme), mode)

    /** Opens the hosted checkout and hands back something that finishes.
     *
     * Completion arrives through the checkout's own `redirect_url`: point it
     * at your deep link, and give the url you receive to
     * [LaunchedCheckout.complete]. */
    fun launch(
        context: Context,
        reference: String,
        options: LaunchOptions = LaunchOptions(),
    ): LaunchedCheckout {
        val target = url(reference, options.theme)
        val launched = LaunchedCheckout(reference, target, options)

        if (!open(context, target, options.mode)) {
            launched.finish(
                CheckoutOutcome(
                    status = CheckoutStatus.FAILED,
                    reference = reference,
                    message = "The checkout could not be opened on this device.",
                )
            )
            return launched
        }

        options.onReady?.invoke(reference)
        return launched
    }

    private fun open(
        context: Context,
        target: String,
        mode: CheckoutLaunchMode,
    ): Boolean = try {
        val uri = Uri.parse(target)
        if (mode == CheckoutLaunchMode.IN_APP) {
            CustomTabsIntent.Builder().build().launchUrl(context, uri)
        } else {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
        true
    } catch (_: ActivityNotFoundException) {
        // A device with no browser at all. Rare, and not something to crash
        // a checkout over: the caller is told and can show the url itself.
        false
    }
}
