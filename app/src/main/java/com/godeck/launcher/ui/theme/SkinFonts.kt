package com.godeck.launcher.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.godeck.launcher.R

/*
 * Each System UI's lettering. The consoles' own typefaces aren't free to ship, so these are
 * open-licence (SIL OFL) look-alikes, cut down to Latin characters; anything else falls back to
 * the system font. GoDeck's own look (Steam Deck) keeps the default.
 */

private val Weights = listOf(300, 400, 500, 600, 700)

/** One variable font file, offered at the usual weights. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variable(res: Int) = FontFamily(
    Weights.map { w -> Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) },
)

/** Close to PlayStation's SST. */
private val SourceSans by lazy { variable(R.font.sourcesans3) }

/** Microsoft's open stand-in for Segoe UI, as on Xbox. */
private val Selawik by lazy {
    FontFamily(
        Font(R.font.selawik_light, FontWeight.Light),
        Font(R.font.selawik_regular, FontWeight.Normal),
        Font(R.font.selawik_semibold, FontWeight.Medium),
        Font(R.font.selawik_semibold, FontWeight.SemiBold),
        Font(R.font.selawik_bold, FontWeight.Bold),
    )
}

/** Plain, even sans for the XMB. */
private val NotoSans by lazy { variable(R.font.notosans) }

/** Soft and friendly, for the Vita. */
private val Mulish by lazy { variable(R.font.mulish) }

/** Clean and round-shouldered, like the Switch's system font. */
private val NunitoSans by lazy { variable(R.font.nunitosans) }

/** Rounded ends, like the Wii U's lettering. */
private val Nunito by lazy { variable(R.font.nunito) }

/** The current System UI's font, or null for the default. */
val Skin.font: FontFamily?
    get() = when (this) {
        Skin.SteamDeck -> null
        Skin.Ps5 -> SourceSans
        Skin.XboxSeries, Skin.Blades -> Selawik
        Skin.Psp -> NotoSans
        Skin.Vita -> Mulish
        Skin.Switch -> NunitoSans
        Skin.WiiU -> Nunito
    }
