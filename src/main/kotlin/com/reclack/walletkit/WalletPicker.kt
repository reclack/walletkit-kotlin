package com.reclack.walletkit

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The colours a row is drawn in, resolved once.
 *
 * From the merchant's theme where they set one, from the app's own otherwise:
 * a picker that ignores the surrounding app is the thing that makes an
 * embedded sheet look embedded.
 */
data class WalletPalette(
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val brand: Color,
    val radius: Float,
)

@Composable
fun rememberWalletPalette(theme: WalletKitTheme = WalletKitTheme()): WalletPalette {
    val systemDark = isSystemInDarkTheme()
    val fallbackBrand = MaterialTheme.colorScheme.primary

    return remember(theme, systemDark, fallbackBrand) {
        val dark = when (theme.mode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            // The app's own, which already followed the phone if it was set to.
            ThemeMode.SYSTEM -> systemDark
        }
        WalletPalette(
            surface = if (dark) colorOfHex("#15151A") else Color.White,
            ink = if (dark) Color.White else colorOfHex("#0B0B10"),
            muted = if (dark) colorOfHex("#9A9AA6") else colorOfHex("#6B6B78"),
            brand = theme.validBrand?.let(::colorOfHex) ?: fallbackBrand,
            radius = theme.radius ?: 18f,
        )
    }
}

/** `#rrggbb` only. Every caller has already validated the string, and an
 * unparsed one lands on black rather than throwing inside a composition. */
internal fun colorOfHex(hex: String): Color {
    val digits = hex.removePrefix("#")
    val value = digits.toLongOrNull(16) ?: 0L
    return Color(
        red = ((value shr 16) and 0xFF).toInt(),
        green = ((value shr 8) and 0xFF).toInt(),
        blue = (value and 0xFF).toInt(),
    )
}

/**
 * Asks which wallet, in a sheet, in your app's own colours.
 *
 * The whole picker: the short list, the door to the rest, and the grid behind
 * it. Ours rather than a connector SDK's sheet, for the reason the browser
 * package draws its own: a picker that lists a wallet it cannot reach is worse
 * than one that lists fewer. Every row here has a transport behind it or says
 * plainly that it has not.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletPickerSheet(
    model: WalletPickerModel,
    onChoose: (CatalogWallet) -> Unit,
    onDismiss: () -> Unit,
    theme: WalletKitTheme = WalletKitTheme(),
    title: String = "Choose a wallet",
) {
    val palette = rememberWalletPalette(theme)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showingAll by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = palette.surface,
        // Ours, drawn in the palette, so it matches the sheet rather than the
        // host app's Material theme.
        dragHandle = { Grabber(palette) },
    ) {
        if (showingAll) {
            AllWallets(
                model = model,
                palette = palette,
                onBack = { showingAll = false },
                onClose = onDismiss,
                onChoose = onChoose,
            )
        } else {
            WalletPicker(
                model = model,
                palette = palette,
                title = title,
                onSeeAll = { showingAll = true },
                onChoose = onChoose,
            )
        }
    }
}

/**
 * The picker's content, without a sheet around it.
 *
 * Separate so an app that already owns its bottom sheet, or wants the picker
 * inline on a screen, is not forced into a second one.
 */
@Composable
fun WalletPicker(
    model: WalletPickerModel,
    palette: WalletPalette,
    onChoose: (CatalogWallet) -> Unit,
    title: String = "Choose a wallet",
    onSeeAll: (() -> Unit)? = null,
) {
    val links = LocalUriHandler.current

    fun tap(wallet: CatalogWallet) {
        when (val choice = model.choice(wallet)) {
            is WalletPickerModel.Choice.Connect -> onChoose(choice.wallet)
            is WalletPickerModel.Choice.Install -> links.openUri(choice.url)
            WalletPickerModel.Choice.None -> Unit
        }
    }

    Column(Modifier.fillMaxWidth().background(palette.surface)) {
        Text(
            text = title,
            color = palette.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
        )

        for (wallet in model.top) {
            WalletRow(
                wallet = wallet,
                isInstalled = model.isInstalled(wallet),
                palette = palette,
                onTap = { tap(wallet) },
            )
        }

        if (model.rest > 0 && onSeeAll != null) {
            SearchDoor(count = model.rest, palette = palette, onTap = onSeeAll)
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Grabber(palette: WalletPalette) {
    Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp), Alignment.Center) {
        Box(
            Modifier
                .width(40.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(palette.muted.copy(alpha = 0.35f))
        )
    }
}

/** One wallet in the short list. */
@Composable
private fun WalletRow(
    wallet: CatalogWallet,
    isInstalled: Boolean,
    palette: WalletPalette,
    onTap: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // A wallet this build cannot reach is shown and disabled rather
            // than hidden: somebody looking for it should learn it is coming,
            // not think we never heard of it.
            .alpha(if (wallet.reachable) 1f else 0.45f)
            .clickable(enabled = wallet.reachable, onClick = onTap)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        WalletMark(
            wallet = wallet,
            palette = palette,
            isInstalled = isInstalled && wallet.reachable,
        )
        Column {
            Text(
                text = wallet.name,
                color = palette.ink,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            // Nothing under the name: the check on the mark says installed in
            // no room at all, and a column of "Get it" under every other name
            // is noise that says nothing.
            if (!wallet.reachable) {
                Text(
                    text = "Not supported here yet",
                    color = palette.muted,
                    fontSize = 12.5.sp,
                )
            }
        }
        // No trailing glyph: the row is the tap target, the check says
        // installed, and a chevron on every line is furniture.
    }
}

/** The row that opens the rest, counted so nobody has to guess how many. */
@Composable
private fun SearchDoor(count: Int, palette: WalletPalette, onTap: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .padding(top = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(palette.radius.dp))
            .background(palette.muted.copy(alpha = 0.10f))
            .clickable(onClick = onTap)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SearchGlyph(palette.muted, Modifier.size(16.dp))
        Text(
            text = "Search wallet",
            color = palette.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Text(text = "$count", color = palette.muted, fontSize = 13.sp)
        ChevronGlyph(palette.muted, Modifier.size(13.dp))
    }
}

/**
 * Every wallet, as a grid, filtered as you type.
 *
 * A grid rather than a list because sixty-eight rows is a directory and a grid
 * of marks is a page somebody can scan: the logo is what people recognise, and
 * four to a row puts twenty on screen instead of six.
 */
@Composable
private fun AllWallets(
    model: WalletPickerModel,
    palette: WalletPalette,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onChoose: (CatalogWallet) -> Unit,
) {
    val links = LocalUriHandler.current
    var query by remember { mutableStateOf("") }
    val shown = remember(query, model) { model.matching(query) }

    fun tap(wallet: CatalogWallet) {
        when (val choice = model.choice(wallet)) {
            is WalletPickerModel.Choice.Connect -> onChoose(choice.wallet)
            is WalletPickerModel.Choice.Install -> links.openUri(choice.url)
            WalletPickerModel.Choice.None -> Unit
        }
    }

    Column(Modifier.fillMaxWidth().background(palette.surface)) {
        // Back to the five, and out altogether: a sheet two deep needs both,
        // or the way out of the second is to guess.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarButton("Back", palette, onBack) {
                ChevronGlyph(palette.ink, Modifier.size(16.dp), pointsLeft = true)
            }
            Text(
                text = "All wallets",
                color = palette.ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            BarButton("Close", palette, onClose) {
                CloseGlyph(palette.ink, Modifier.size(15.dp))
            }
        }

        HorizontalDivider(color = palette.muted.copy(alpha = 0.16f))

        SearchField(
            query = query,
            onQuery = { query = it },
            palette = palette,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(top = 14.dp, bottom = 8.dp),
        )

        if (shown.isEmpty()) {
            Text(
                text = "No wallet matches \"$query\".",
                color = palette.muted,
                fontSize = 13.5.sp,
                modifier = Modifier.padding(
                    start = 20.dp, end = 20.dp, top = 20.dp, bottom = 32.dp
                ),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.heightIn(max = 420.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                items(shown, key = { it.id }) { wallet ->
                    WalletTile(
                        wallet = wallet,
                        isInstalled = model.isInstalled(wallet),
                        palette = palette,
                        onTap = { tap(wallet) },
                    )
                }
            }
        }
    }
}

/** One wallet in the grid: its mark, and its name under it. */
@Composable
private fun WalletTile(
    wallet: CatalogWallet,
    isInstalled: Boolean,
    palette: WalletPalette,
    onTap: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (wallet.reachable) 1f else 0.45f)
            .clickable(enabled = wallet.reachable, onClick = onTap),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WalletMark(
            wallet = wallet,
            palette = palette,
            isInstalled = isInstalled && wallet.reachable,
            size = 56,
            radius = 16,
        )
        Text(
            text = wallet.name,
            color = palette.ink,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A round button in the sheet's own bar. */
@Composable
private fun BarButton(
    label: String,
    palette: WalletPalette,
    onTap: () -> Unit,
    glyph: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(palette.muted.copy(alpha = 0.12f))
            .clickable(onClick = onTap)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { glyph() }
}

/** The filter, in the picker's own colours rather than the form field the
 * host app happens to have themed. */
@Composable
private fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    palette: WalletPalette,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(palette.radius.dp))
            .background(palette.muted.copy(alpha = 0.10f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SearchGlyph(palette.muted, Modifier.size(16.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text("Search wallets", color = palette.muted, fontSize = 15.sp)
            }
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(color = palette.ink, fontSize = 15.sp),
                cursorBrush = SolidColor(palette.brand),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The wallet's artwork, with a check on the corner where it is installed. */
@Composable
private fun WalletMark(
    wallet: CatalogWallet,
    palette: WalletPalette,
    isInstalled: Boolean = false,
    size: Int = 40,
    radius: Int = 12,
) {
    val context = LocalContext.current
    val logo = remember(wallet.id) { walletLogo(context, wallet.id) }

    Box(Modifier.size((size + 4).dp), contentAlignment = Alignment.TopStart) {
        Box(
            modifier = Modifier
                .size(size.dp)
                .clip(RoundedCornerShape(radius.dp))
                .background(palette.muted.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            if (logo != null) {
                Image(
                    bitmap = logo.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(size.dp),
                )
            } else {
                // A wallet with no artwork, or a file that would not decode,
                // keeps its place in the grid as a monogram.
                Text(
                    text = wallet.name.take(1).uppercase(),
                    color = palette.ink,
                    fontSize = (size * 0.4f).sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        if (isInstalled) {
            Box(Modifier.align(Alignment.BottomEnd)) { InstalledBadge(palette) }
        }
    }
}

/**
 * A check on the corner of the mark: this wallet is already on the phone.
 *
 * A badge rather than a word, because the row has a name to show and the fact
 * fits in seventeen density points.
 */
@Composable
private fun InstalledBadge(palette: WalletPalette) {
    Box(
        modifier = Modifier
            .size(17.dp)
            .clip(CircleShape)
            // A ring in the sheet's own colour, so the badge reads as separate
            // from whatever artwork it lands on.
            .background(palette.surface)
            .padding(2.dp)
            .clip(CircleShape)
            .background(colorOfHex("#2ECC71"))
            .semantics { contentDescription = "Installed" },
        contentAlignment = Alignment.Center,
    ) {
        CheckGlyph(Color.White, Modifier.size(9.dp))
    }
}
