package app.stocktin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stocktin.R
import java.util.Locale

private data class AssetBrand(val drawable: Int, val color: Color)

/** Catálogo local y explícito. Jamás adivinar una marca a partir del nombre de una empresa. */
private val brands = mapOf(
    "MSFT" to AssetBrand(R.drawable.ic_asset_microsoft, Color.Unspecified),
    "V" to AssetBrand(R.drawable.ic_asset_visa, Color(0xFF1A1F71)),
    "MA" to AssetBrand(R.drawable.ic_asset_mastercard, Color(0xFFEB001B)),
    "KO" to AssetBrand(R.drawable.ic_asset_cocacola, Color(0xFFD00013)),
    "AAPL" to AssetBrand(R.drawable.ic_asset_apple, Color(0xFF000000)),
    "NVDA" to AssetBrand(R.drawable.ic_asset_nvidia, Color(0xFF76B900)),
    "BTC-USD" to AssetBrand(R.drawable.ic_asset_bitcoin, Color(0xFFF7931A)),
    "GOOG" to AssetBrand(R.drawable.ic_asset_google, Color(0xFF4285F4)),
    "GOOGL" to AssetBrand(R.drawable.ic_asset_google, Color(0xFF4285F4)),
    "META" to AssetBrand(R.drawable.ic_asset_meta, Color(0xFF0467DF)),
    "TSLA" to AssetBrand(R.drawable.ic_asset_tesla, Color(0xFFCC0000)),
    "NFLX" to AssetBrand(R.drawable.ic_asset_netflix, Color(0xFFE50914)),
    "AMD" to AssetBrand(R.drawable.ic_asset_amd, Color(0xFFED1C24)),
    "INTC" to AssetBrand(R.drawable.ic_asset_intel, Color(0xFF0071C5)),
    "PYPL" to AssetBrand(R.drawable.ic_asset_paypal, Color(0xFF002991)),
    "SPOT" to AssetBrand(R.drawable.ic_asset_spotify, Color(0xFF1ED760)),
    "ETH-USD" to AssetBrand(R.drawable.ic_asset_ethereum, Color(0xFF3C3C3D)),
    "SOL-USD" to AssetBrand(R.drawable.ic_asset_solana, Color(0xFF9945FF)),
    "COIN" to AssetBrand(R.drawable.ic_asset_coinbase, Color(0xFF0052FF)),
    "UBER" to AssetBrand(R.drawable.ic_asset_uber, Color(0xFF000000)),
    "ABNB" to AssetBrand(R.drawable.ic_asset_airbnb, Color(0xFFFF5A5F)),
    "TGT" to AssetBrand(R.drawable.ic_asset_target, Color(0xFFCC0000)),
    "F" to AssetBrand(R.drawable.ic_asset_ford, Color(0xFF00274E)),
    "BA" to AssetBrand(R.drawable.ic_asset_boeing, Color(0xFF1D439C)),
    "MCD" to AssetBrand(R.drawable.ic_asset_mcdonalds, Color(0xFFFBC817)),
    "SBUX" to AssetBrand(R.drawable.ic_asset_starbucks, Color(0xFF006241)),
    "SNOW" to AssetBrand(R.drawable.ic_asset_snowflake, Color(0xFF29B5E8)),
    "PLTR" to AssetBrand(R.drawable.ic_asset_palantir, Color(0xFF101113)),
    "SHOP" to AssetBrand(R.drawable.ic_asset_shopify, Color(0xFF7AB55C)),
    "QCOM" to AssetBrand(R.drawable.ic_asset_qualcomm, Color(0xFF3253DC)),
    "ARM" to AssetBrand(R.drawable.ic_asset_arm, Color(0xFF0091BD)),
)

/** Símbolos CEDEAR con la misma raíz cuando hay una marca explícita; cripto por moneda. */
internal fun assetIdentity(symbol: String): String {
    val normalized = symbol.uppercase(Locale.ROOT)
    val root = normalized.removeSuffix(".BA")
    return when {
        normalized == "YPFD.BA" -> "YPF"
        normalized == "BRKB.BA" || normalized == "BRK-B" -> "BRK"
        normalized in setOf("BTC-EUR", "BTC-ARS") -> "BTC-USD"
        normalized in setOf("ETH-EUR", "ETH-ARS") -> "ETH-USD"
        normalized in setOf("SOL-EUR", "SOL-ARS") -> "SOL-USD"
        else -> root
    }
}

/** Disponible offline desde el primer momento, con alternativa explícita para el resto.
 * El símbolo se sigue mostrando junto al icono, sin confiar en el color o la marca para identificarlo. */
@Composable
fun AssetIcon(symbol: String, modifier: Modifier = Modifier, size: Dp = 30.dp) {
    val colors = MaterialTheme.colorScheme
    val key = assetIdentity(symbol)
    val brand = brands[key]
    val fallback = when (key) {
        "^GSPC" -> "S&P"
        "^NDX" -> "NDX"
        "^MERV" -> "MER"
        "^VIX" -> "VIX"
        else -> key.filter { it.isLetterOrDigit() }.take(3).ifEmpty { "?" }
    }
    // Una placa neutra conserva legibilidad de las marcas claras u oscuras en ambos temas.
    val fill = when {
        brand == null -> colors.secondaryContainer
        brand.color == Color.Unspecified -> Color(0xFFF5F7F6)
        brand.color.luminance() > 0.4f -> Color(0xFF14231C)
        else -> Color(0xFFF5F7F6)
    }
    Box(
        modifier = modifier.size(size).clip(RoundedCornerShape(9.dp)).background(fill)
            .testTag("asset-icon-" + symbol),
        contentAlignment = Alignment.Center,
    ) {
        if (brand != null) {
            Icon(
                painterResource(brand.drawable),
                contentDescription = null,
                tint = brand.color,
                modifier = Modifier.size(size * 0.72f).testTag("asset-logo-" + symbol),
            )
        } else {
            Text(
                fallback,
                style = MaterialTheme.typography.labelSmall,
                fontSize = if (size < 32.dp) 9.sp else 11.sp,
                color = colors.onSecondaryContainer,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.testTag("asset-fallback-" + symbol),
            )
        }
    }
}
