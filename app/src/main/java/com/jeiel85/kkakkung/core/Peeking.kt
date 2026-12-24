package com.jeiel85.kkakkung.core

/**
 * One deck being played: cards are turned up two at a time. Two alike stay up; two that differ go down again.
 * (The screen shows a pair that differs a moment longer; by the rules it is down at once.) [log] is an earlier [Peeking.log].
 */
class Peeking(val deck: Deck, log: String = "") {
    /** What turning a card up came to: the first card of a turn, or the second, alike or not. */
    enum class Turn { FIRST, MATCH, MISS }

    private val found = BooleanArray(deck.faces.size)
    private val flips = ArrayList<Int>()

    init {
        // A log is used only when every card in it could have been turned.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { it.toIntOrNull()?.let { card -> flip(card) } != null }) reset()
    }

    fun reset() { found.fill(false); flips.clear() }

    /** Whether [card] has been found with its partner. */
    fun matched(card: Int) = found[card]
    /** The card turned up alone, waiting for a second; null between turns. */
    val open: Int? get() = if (flips.size % 2 == 1) flips.last() else null
    /** How many turns of two cards have been made, and how many pairs are still to be found. */
    val turns get() = flips.size / 2
    val left get() = found.count { !it } / 2
    val done get() = left == 0
    val log get() = flips.joinToString(",")
    /** The two cards of the last turn, when they differed. */
    val missed: Pair<Int, Int>? get() = if (flips.size >= 2 && flips.size % 2 == 0 && !found[flips.last()]) flips[flips.size - 2] to flips.last() else null

    /** Turns [card] up. Null for a card that is none, one found already, or the one that is up alone. */
    fun flip(card: Int): Turn? {
        if (card !in found.indices || found[card] || card == open) return null
        flips += card
        if (flips.size % 2 == 1) return Turn.FIRST
        val first = flips[flips.size - 2]
        if (deck.faces[first] != deck.faces[card]) return Turn.MISS
        found[first] = true; found[card] = true
        return Turn.MATCH
    }

    /** A card to turn up for a sure pair: the partner of the one that is up alone, or else the first card not found yet. Null when the deck is done. */
    fun hint(): Int? = if (done) null else open?.let { deck.partner(it) } ?: found.indexOf(false)

    /** Turns the card [hint] names up, and gives it. */
    fun help(): Int? = hint()?.also { flip(it) }
}
