package ph.barangaywatersystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Approved BWS visual direction: deep forest-green surfaces with bright mint accents.
private val ForestGreen = Color(0xFF0A3027)
private val DeepForest = Color(0xFF061F1A)
private val PanelGreen = Color(0xFF123D32)
private val Mint = Color(0xFF79F2B5)
private val SoftMint = Color(0xFFB8F8D6)
private val OnForest = Color(0xFFEAF8F1)
private val MutedMint = Color(0xFFB2CFC2)
private val ErrorRed = Color(0xFFFFB4AB)

private val BwsColorScheme = darkColorScheme(
    primary = Mint,
    onPrimary = DeepForest,
    primaryContainer = ForestGreen,
    onPrimaryContainer = SoftMint,
    secondary = SoftMint,
    onSecondary = DeepForest,
    secondaryContainer = PanelGreen,
    onSecondaryContainer = OnForest,
    background = DeepForest,
    onBackground = OnForest,
    surface = ForestGreen,
    onSurface = OnForest,
    surfaceVariant = PanelGreen,
    onSurfaceVariant = MutedMint,
    outline = Color(0xFF527A6B),
    error = ErrorRed,
    onError = Color(0xFF690005)
)

private val BwsShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BwsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BwsColorScheme,
        shapes = BwsShapes,
        content = content
    )
}
