package com.reclack.walletkit

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * How a wallet is reached from inside an app.
 *
 * Not every wallet speaks the same protocol, and the ones that do not are the
 * ones people actually hold: Coinbase ended WalletConnect support, and Phantom
 * never offered it. A picker that assumes one transport opens those wallets to
 * a screen that does nothing.
 */
@Serializable(with = WalletTransportSerializer::class)
enum class WalletTransport(val wire: String) {
    /** A relay session, which most wallets still speak. */
    WALLET_CONNECT("walletconnect"),

    /** Coinbase's own handshake. */
    COINBASE("coinbase"),

    /** Phantom's deep links, with their own encrypted envelope. */
    PHANTOM("phantom"),

    /** Named by the catalogue but not implemented here. */
    UNKNOWN(""),
}

/** A transport this build has never heard of is a row to list and not to
 * offer, which is far better than a decode that drops the wallet. */
object WalletTransportSerializer : KSerializer<WalletTransport> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("WalletTransport", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): WalletTransport {
        val wire = decoder.decodeString()
        return WalletTransport.entries.firstOrNull { it.wire == wire }
            ?: WalletTransport.UNKNOWN
    }

    override fun serialize(encoder: Encoder, value: WalletTransport) {
        encoder.encodeString(value.wire)
    }
}

/** Lenient for the same reason: an unknown family reads as EVM rather than
 * failing the row. */
object ChainFamilySerializer : KSerializer<ChainFamily> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("ChainFamily", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): ChainFamily =
        ChainFamily.from(decoder.decodeString())

    override fun serialize(encoder: Encoder, value: ChainFamily) {
        encoder.encodeString(value.wire)
    }
}

/** Where a wallet app is reached, per platform. Both sides default to empty
 * for a wallet that publishes none. */
@Serializable
data class WalletSchemes(
    val ios: String = "",
    val android: String = "",
)

/**
 * One wallet the app can offer, as the catalogue describes it.
 *
 * Every field carries a default, deliberately: a wallet that publishes no
 * scheme, no icon or no install link is a row to read, not a row to drop.
 */
@Serializable
data class CatalogWallet(
    val id: String = "",
    val name: String = "",
    val transport: WalletTransport = WalletTransport.UNKNOWN,
    val families: List<@Serializable(with = ChainFamilySerializer::class) ChainFamily> =
        emptyList(),
    val schemes: WalletSchemes = WalletSchemes(),
    @SerialName("install_url")
    val installUrl: String = "",
    @SerialName("icon_url")
    val iconUrl: String = "",
) {
    /** The scheme this platform would open, or empty where none is published. */
    val scheme: String
        get() = schemes.android

    fun signs(family: ChainFamily): Boolean = family in families

    /** Whether this build can actually reach it. A transport the catalogue
     * names and this build does not have is listed and not offered: a row that
     * says so is far better than one that silently does nothing. */
    val reachable: Boolean
        get() = transport != WalletTransport.UNKNOWN
}

/** The rows the configuration endpoint answers with. */
@Serializable
internal data class CatalogRows(val data: List<Row> = emptyList()) {
    @Serializable
    internal data class Row(val value: List<CatalogWallet> = emptyList())
}

/**
 * The wallets this app can offer, read from public configuration.
 *
 * Configuration rather than a list in the bundle, for the reason the browser
 * kit's catalogue exists: copies drift, and a wallet that changes its scheme
 * should not need an app release.
 */
class WalletCatalog(private val client: ReclackClient) {
    /** Never throws. An empty catalogue is a working picker with nothing in it
     * rather than a screen that fails to open. */
    suspend fun fetch(): List<CatalogWallet> =
        runCatching { client.walletCatalog() }
            .getOrDefault(emptyList())
            .filter { it.id.isNotEmpty() && it.name.isNotEmpty() }
}

/**
 * Which of these wallets are on this phone.
 *
 * Best effort, and deliberately so. Android 11 and later answer only for
 * packages or schemes declared in the manifest's `<queries>`, so an undeclared
 * wallet reads as not installed. It is then offered rather than hidden: a
 * wallet somebody holds that we failed to detect must still be reachable.
 */
fun installedWallets(
    context: Context,
    wallets: List<CatalogWallet>,
): Set<String> {
    val manager = context.packageManager
    val out = mutableSetOf<String>()

    for (wallet in wallets) {
        if (wallet.scheme.isEmpty()) continue
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(wallet.scheme))
        // queryIntentActivities rather than getPackageInfo: the catalogue
        // publishes schemes, not package names, and a wallet can change its
        // package without changing the link it answers.
        if (manager.queryIntentActivities(intent, 0).isNotEmpty()) {
            out.add(wallet.id)
        }
    }
    return out
}
