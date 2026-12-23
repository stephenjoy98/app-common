package io.github.stephenjoy98.common.theme

import androidx.compose.ui.graphics.Color

/**
 * A gradient in one colour, from few to many, in five steps each for the dark and the light theme. In the dark theme few
 * is dark and many is bright; in the light theme it's the other way round, so many always stands out from the page.
 */
class Gradient internal constructor(val dark: List<Color>, val light: List<Color>) {
    fun steps(darkTheme: Boolean): List<Color> = if (darkTheme) dark else light
}

/**
 * The one-colour gradients drawn for Pulse's hourly report (`docs/design/report-colours-mockup.png` there). The user picked
 * orange for the report, teal is the keyboard's, and all six are "saved" here for later (user, 2026-12-23): don't
 * drop the ones no app uses yet.
 */
object Gradients {
    val Teal = Gradient(steps(0x15302F, 0x175A5C, 0x1B8792, 0x2DB8C6, 0x92E6EE), steps(0xC9F1F5, 0x92DCE5, 0x3FB0BD, 0x1B8792, 0x175A5C))
    val Blue = Gradient(steps(0x182B45, 0x235086, 0x3378CC, 0x60A6FE, 0xBBD8FE), steps(0xDAEAFE, 0xADD0FE, 0x53A0FF, 0x3378CC, 0x235086))
    val Green = Gradient(steps(0x193217, 0x265E21, 0x368E2F, 0x4FC045, 0x9FED96), steps(0xCEF5C9, 0x9DE395, 0x56B84D, 0x368E2F, 0x265E21))
    val Orange = Gradient(steps(0x3D2410, 0x76400B, 0xB25F00, 0xF08409, 0xFEC9A2), steps(0xFFE2CD, 0xFEBE8D, 0xE2832A, 0xB25F00, 0x76400B))
    val Red = Gradient(steps(0x441E1B, 0x83302D, 0xC64643, 0xFE716B, 0xFEC6C0), steps(0xFEE0DD, 0xFFB9B3, 0xFB6762, 0xC64643, 0x83302D))
    val Purple = Gradient(steps(0x2F2441, 0x58407F, 0x8660C0, 0xB587FE, 0xDCCCFF), steps(0xECE3FF, 0xD6C1FF, 0xAE84F3, 0x8660C0, 0x58407F))

    private fun steps(vararg rgb: Int) = rgb.map { Color(0xFF000000 or it.toLong()) }
}
