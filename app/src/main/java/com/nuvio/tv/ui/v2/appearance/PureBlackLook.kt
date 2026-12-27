package com.nuvio.tv.ui.v2.appearance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.nuvio.tv.domain.model.VisualStyle
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Solid dark, this app's own look: near-black page, dark panels with a faint line, and the item you are on as a solid pale pill with
 * dark text. The pill is the accent when it is light enough to carry dark text, otherwise near-white.
 */
object PureBlackLook {
    /** The page, floating panels, resting cards and controls of the solid dark look. */
    val Page = Color(0xFF0D0D0D)
    val Panel = Color(0xFF121316)
    val Card = Color(0xFF101114)
    val Raised = Color(0xFF2B2D34)
    /** Laid over a control at the strength focus uses, it comes out as [Raised]. */
    val FocusWash = Color(0xFFAFB2CC)

    /** The fine line between black panels, rows and the page. */
    val Line = Color.White.copy(alpha = .07f)
    /** Player side panels and pop-ups: black let through a little, as Obsidian's smoked stone is. */
    const val PLAYER_ALPHA = .92f
    val PillText = Color(0xFF0B0B0C)
    private val NearWhite = Color(0xFFE6E8EB)
    private const val LIGHT_ENOUGH = .5f

    fun pill(accent: Color): Color = if (accent.luminance() >= LIGHT_ENOUGH) accent.copy(alpha = 1f) else NearWhite
}

@Composable
@ReadOnlyComposable
fun usesPureBlackLook(): Boolean = LocalV2Appearance.current?.visualStyle == VisualStyle.PURE_BLACK

/** Nuvio Original's Pure Black Look (its Obsidian Look has its own pop-ups and ring). */
@Composable
@ReadOnlyComposable
fun usesOriginalPureBlack(): Boolean = LocalV2Appearance.current == null && NuvioTheme.colors.isPureBlack &&
    LocalResolvedAppearance.current?.appearance?.originalObsidian != true

@Composable
@ReadOnlyComposable
fun pureBlackPill(): Color = PureBlackLook.pill(NuvioTheme.colors.Secondary)
