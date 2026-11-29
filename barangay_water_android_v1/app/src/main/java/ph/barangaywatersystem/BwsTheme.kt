package ph.barangaywatersystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val WaterBlue = Color(0xFF075AC8)
private val DeepBlue = Color(0xFF06449A)
private val LeafGreen = Color(0xFF27B84A)
private val PaleBlue = Color(0xFFEAF4FF)
private val PaleGreen = Color(0xFFEAF8EF)
private val Ink = Color(0xFF10253D)
private val MutedInk = Color(0xFF52677D)
private val ErrorRed = Color(0xFFB3261E)

private val BwsColorScheme = lightColorScheme(
    primary = WaterBlue,
    onPrimary = Color.White,
    primaryContainer = PaleBlue,
    onPrimaryContainer = DeepBlue,
    secondary = LeafGreen,
    onSecondary = Color.White,
    secondaryContainer = PaleGreen,
    onSecondaryContainer = Color(0xFF14532D),
    background = Color(0xFFF7FAFD),
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = PaleBlue,
    onSurfaceVariant = MutedInk,
    outline = Color(0xFF9CB2C8),
    error = ErrorRed,
    onError = Color.White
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
