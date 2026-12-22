package ke.co.converters.heycca.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Good = Color(0xFF6EE7A8)
val Warning = Color(0xFFFFC46B)

private val colors = darkColorScheme(
    primary = Color(0xFF3D8BFF),
    onPrimary = Color(0xFF00132E),
    background = Color(0xFF07101F),
    onBackground = Color(0xFFEAF1FF),
    surface = Color(0xFF07101F),
    onSurface = Color(0xFFEAF1FF),
    surfaceVariant = Color(0xFF111E35),
    onSurfaceVariant = Color(0xFFA6B7D3),
    surfaceContainerHighest = Color(0xFF1B2B48),
    outline = Color(0xFF40557A),
    outlineVariant = Color(0xFF22344F),
    error = Color(0xFFFF8E8E),
)

@Composable
fun HeyPTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)
