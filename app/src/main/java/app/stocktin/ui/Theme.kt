package app.stocktin.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext

val Up = Color(0xFF16A34A)
val Down = Color(0xFFE5484D)

private val Light = lightColorScheme(
    primary = Color(0xFF087851),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEFE4),
    onPrimaryContainer = Color(0xFF06472E),
    secondary = Color(0xFF4B6658),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2EFE7),
    onSecondaryContainer = Color(0xFF183A2A),
    tertiary = Color(0xFF456D78),
    background = Color(0xFFF7F9F6),
    onBackground = Color(0xFF15291F),
    surface = Color(0xFFF7F9F6),
    onSurface = Color(0xFF15291F),
    surfaceVariant = Color(0xFFE4EBE5),
    onSurfaceVariant = Color(0xFF53685B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF0F4EF),
    surfaceContainerHigh = Color(0xFFE8EEE9),
    surfaceContainerHighest = Color(0xFFDFE8E0),
    outline = Color(0xFF718478),
    outlineVariant = Color(0xFFDDE6DE),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF71E0B2),
    onPrimary = Color(0xFF073A28),
    primaryContainer = Color(0xFF214936),
    onPrimaryContainer = Color(0xFFD9F8E9),
    secondary = Color(0xFFA8C8B6),
    onSecondary = Color(0xFF153A2B),
    secondaryContainer = Color(0xFF284B3C),
    onSecondaryContainer = Color(0xFFD7F2E4),
    tertiary = Color(0xFF9BCBD6),
    background = Color(0xFF101815),
    onBackground = Color(0xFFEDF5EF),
    surface = Color(0xFF101815),
    onSurface = Color(0xFFEDF5EF),
    surfaceVariant = Color(0xFF25372E),
    onSurfaceVariant = Color(0xFFA7B9AE),
    surfaceContainerLowest = Color(0xFF0D1511),
    surfaceContainerLow = Color(0xFF17231E),
    surfaceContainer = Color(0xFF1C2B24),
    surfaceContainerHigh = Color(0xFF23382D),
    surfaceContainerHighest = Color(0xFF2B4236),
    outline = Color(0xFF8CA093),
    outlineVariant = Color(0xFF304339),
)

/** Colores del fondo de pantalla (Material You) si el teléfono los tiene y están elegidos; si no, el verde de Stocktin. */
@Composable
fun StocktinTheme(themeMode: String = "SYSTEM", dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

fun changeColor(value: Double): Color = if (value >= 0) Up else Down

/** Tono de variación legible en ambas paletas, también cuando se activa Material You. */
@Composable
fun marketTone(value: Double): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return if (value >= 0) {
        if (dark) Color(0xFF71E0B2) else Color(0xFF087851)
    } else {
        if (dark) Color(0xFFF69DA3) else Color(0xFFB82B3A)
    }
}
