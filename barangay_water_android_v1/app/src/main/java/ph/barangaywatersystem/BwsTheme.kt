package ph.barangaywatersystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ForestGreen = Color(0xFF0B2119)
private val DeepForest = Color(0xFF123127)
private val Mint = Color(0xFF83F5B8)
private val SoftMint = Color(0xFFB5F8D2)
private val TextPrimary = Color(0xFFEAF5EF)
private val TextSecondary = Color(0xFFB7C9BF)
private val ErrorRed = Color(0xFFFFB4AB)

private val BwsColorScheme = darkColorScheme(
    primary = Mint,
    onPrimary = ForestGreen,
    primaryContainer = Color(0xFF24513D),
    onPrimaryContainer = SoftMint,
    secondary = SoftMint,
    onSecondary = ForestGreen,
    secondaryContainer = Color(0xFF284B3B),
    onSecondaryContainer = TextPrimary,
    background = ForestGreen,
    onBackground = TextPrimary,
    surface = DeepForest,
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFF203D31),
    onSurfaceVariant = TextSecondary,
    outline = Color(0xFF668477),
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
