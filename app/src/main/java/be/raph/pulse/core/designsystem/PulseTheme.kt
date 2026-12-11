package be.raph.pulse.core.designsystem

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PulseColors = darkColorScheme(
    primary = Color(0xFFB69BFF), onPrimary = Color(0xFF21113F),
    primaryContainer = Color(0xFF8B5CF6), onPrimaryContainer = Color(0xFF090211),
    secondary = Color(0xFFF58FC2), onSecondary = Color(0xFF3B0B27),
    secondaryContainer = Color(0xFFEC4899), onSecondaryContainer = Color(0xFF220513),
    background = Color(0xFF111A32), onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF241E3B), onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF42355E), onSurfaceVariant = Color(0xFFE0D8EC),
    surfaceContainer = Color(0xFF211D36), surfaceContainerHigh = Color(0xFF352D50),
)

@Composable fun PulseTheme(content: @Composable () -> Unit) { MaterialTheme(colorScheme = PulseColors, content = content) }
