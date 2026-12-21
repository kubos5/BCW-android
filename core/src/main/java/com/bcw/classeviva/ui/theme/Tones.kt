package com.bcw.classeviva.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Toni fissi di voti, assenze e materie (non cambiano con l'accento, come sul web). */
@Immutable
data class ToneColors(val color: Color, val onColor: Color, val container: Color, val onContainer: Color)

@Immutable
data class SubjectColors(val color: Color, val container: Color, val onContainer: Color)

private fun c(hex: Long) = Color(0xFF000000 or hex)

private val lightTones = listOf(
    ToneColors(c(0x2b6a45), c(0xffffff), c(0xaff2c2), c(0x00210f)),
    ToneColors(c(0x855300), c(0xffffff), c(0xffddb8), c(0x2a1700)),
    ToneColors(c(0xab3429), c(0xffffff), c(0xffdad5), c(0x410001)),
    ToneColors(c(0x426182), c(0xffffff), c(0xd1e4ff), c(0x001d35)),
)
private val darkTones = listOf(
    ToneColors(c(0x94d5a7), c(0x00391d), c(0x0d512f), c(0xaff2c2)),
    ToneColors(c(0xffb95f), c(0x472a00), c(0x653e00), c(0xffddb8)),
    ToneColors(c(0xffb4a9), c(0x690002), c(0x8a1c14), c(0xffdad5)),
    ToneColors(c(0xaac9ef), c(0x0f3251), c(0x2a4969), c(0xd1e4ff)),
)
private val lightSubjects = listOf(
    0x9e412b to (0xffdad2 to 0x3d0600), 0x29685f to (0xafefe2 to 0x00201c), 0x5357a0 to (0xe1e0ff to 0x0c0e5a),
    0x7c5808 to (0xffdea9 to 0x271900), 0x854a78 to (0xffd7f1 to 0x370531), 0x306388 to (0xcce5ff to 0x001e31),
    0x4c671d to (0xcdee94 to 0x131f00), 0x99452f to (0xffdad2 to 0x3c0800), 0x6b5c4a to (0xf4dfc9 to 0x241a0c),
    0x136779 to (0xadecff to 0x001f26), 0x944555 to (0xffd9de to 0x3e0215), 0x47663c to (0xc8edb7 to 0x042101),
).map { (a, b) -> SubjectColors(c(a.toLong()), c(b.first.toLong()), c(b.second.toLong())) }
private val darkSubjects = listOf(
    0xffb4a3 to (0x7f2a17 to 0xffdad2), 0x94d2c7 to (0x055047 to 0xafefe2), 0xbfc1ff to (0x3b3f86 to 0xe1e0ff),
    0xefbf6a to (0x5e4100 to 0xffdea9), 0xf8b0e4 to (0x6a335f to 0xffd7f1), 0x9cccf6 to (0x114b6f to 0xcce5ff),
    0xb1d27b to (0x354e04 to 0xcdee94), 0xffb4a2 to (0x7b2e1a to 0xffdad2), 0xd7c3ae to (0x524434 to 0xf4dfc9),
    0x8bd1e5 to (0x004e5d to 0xadecff), 0xffb2be to (0x772e3e to 0xffd9de), 0xacd19d to (0x304e26 to 0xc8edb7),
).map { (a, b) -> SubjectColors(c(a.toLong()), c(b.first.toLong()), c(b.second.toLong())) }

/**
 * I colori che non cambiano con l'accento, uguali nell'app per il telefono e in BCW Companion: toni di voti
 * e assenze (buono, sufficiente, insufficiente, neutro), i 12 delle materie e quello degli intervalli.
 */
@Immutable
class Tones private constructor(val good: ToneColors, val fair: ToneColors, val poor: ToneColors, val neutral: ToneColors, val subjects: List<SubjectColors>, val breakTint: Color) {
    fun subject(index: Int) = subjects[((index % 12) + 12) % 12]

    companion object {
        private fun tones(list: List<ToneColors>, subjects: List<SubjectColors>, breakTint: Color) = Tones(list[0], list[1], list[2], list[3], subjects, breakTint)
        val light = tones(lightTones, lightSubjects, c(0x9a8c78))
        val dark = tones(darkTones, darkSubjects, c(0xb8ac98))

        fun of(dark: Boolean): Tones = if (dark) this.dark else light
    }
}
