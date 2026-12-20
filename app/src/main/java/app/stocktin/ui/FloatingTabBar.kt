package app.stocktin.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

// Altura de la cápsula (58dp) + margen inferior (8dp) + espacio para desplazar
// el último elemento por encima de la barra. El inset del sistema se aplica aparte.
internal val FloatingNavClearance = 74.dp

/** Cápsula flotante de vidrio esmerilado. El contenido se dibuja detrás; los iconos,
 * la selección y el borde quedan nítidos. Haze usa un tinte translúcido si el blur
 * no es fiable en la versión de Android o si no hay canvas acelerado por hardware. */
@Composable
internal fun FloatingTabBar(
    current: Tab,
    onSelect: (Tab) -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    badge: Tab? = null,
) {
    val colors = MaterialTheme.colorScheme
    val capsule = RoundedCornerShape(32.dp)
    val tabShape = RoundedCornerShape(26.dp)
    val glass = HazeStyle(
        backgroundColor = colors.surface,
        tint = HazeTint(colors.surfaceContainerHigh.copy(alpha = 0.68f)),
        blurRadius = 18.dp,
        noiseFactor = 0.035f,
        fallbackTint = HazeTint(colors.surfaceContainerHigh.copy(alpha = 0.94f)),
    )
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .shadow(6.dp, capsule, clip = false)
                .clip(capsule)
                .hazeChild(state = hazeState, style = glass)
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(colors.outline.copy(alpha = 0.52f), colors.outlineVariant.copy(alpha = 0.44f)),
                    ),
                    capsule,
                )
                .padding(5.dp)
                .testTag("floating-tab-bar")
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { item ->
                val selected = current == item
                val fill by animateColorAsState(if (selected) colors.primary else Color.Transparent, label = "tabFill")
                val iconColor by animateColorAsState(if (selected) colors.onPrimary else colors.onSurface, label = "tabIcon")
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(tabShape)
                        .background(fill)
                        .testTag("tab-" + item.name)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(item) })
                        .semantics { contentDescription = item.label },
                    contentAlignment = Alignment.Center,
                ) {
                    CompositionLocalProvider(LocalContentColor provides iconColor) {
                        TabIcon(
                            item, null,
                            badge = item == badge,
                            modifier = Modifier.size(27.dp).testTag("nav-icon-" + item.name),
                        )
                    }
                }
            }
        }
    }
}
