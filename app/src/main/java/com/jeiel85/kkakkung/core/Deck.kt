package com.jeiel85.kkakkung.core

import kotlin.random.Random

/**
 * Deck [number]: cards laid face down in rows, every picture on two of them. The number seeds which pictures there are and where they lie, so a deck is the same for everyone.
 * The first deck has three pairs; later ones grow to fifteen.
 */
class Deck(val number: Int) {
    val wide: Int
    val tall: Int
    /** For every card, row by row, which of the [DRAWN] pictures is on its face. */
    val faces: IntArray

    init {
        val (w, t) = when { number <= 1 -> 3 to 2; number <= 3 -> 4 to 2; number <= 6 -> 4 to 3; number <= 10 -> 4 to 4; number <= 16 -> 4 to 5; number <= 24 -> 4 to 6; else -> 5 to 6 }
        wide = w; tall = t
        val random = Random(number * 7919L + 157)
        val chosen = DRAWN.indices.shuffled(random).take(w * t / 2)
        faces = (chosen + chosen).shuffled(random).toIntArray()
    }

    val pairs get() = faces.size / 2
    /** The other card with the picture of [card]. */
    fun partner(card: Int) = faces.indices.first { it != card && faces[it] == faces[card] }
}
