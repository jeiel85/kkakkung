package com.jeiel85.kkakkung.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.kkakkung.core.DRAWN
import com.jeiel85.kkakkung.core.Deck
import com.jeiel85.kkakkung.core.Drawn
import kotlin.math.abs
import kotlin.math.floor

/** The table the cards lie on: what is around them, its ink, and the colour of the backs of the cards. */
class Table(val name: String, ground: Long, ink: Long, back: Long) { val ground = Color(ground); val ink = Color(ink); val back = Color(back); val face = Color(0xFFFFFDFA) }
val TABLES = listOf(Table("살구", 0xFFF8EADB, 0xFF4A3A2E, 0xFFE9A27A), Table("하늘", 0xFFE3EEF6, 0xFF2B3A4B, 0xFF7DB0DC), Table("풀빛", 0xFFE6F0DF, 0xFF2F4132, 0xFF86BE86), Table("연보라", 0xFFECE6F5, 0xFF3A3150, 0xFFAB98DE))
val Deck.table get() = TABLES[(number - 1) % TABLES.size]
val GOLD = Color(0xFFE2A93B)

/** Where the cards of [deck] lie: a card to every square of [pitch], the top left corner of the first at [origin]. */
class Lay private constructor(val deck: Deck, val pitch: Float, private val origin: Offset) {
    /** The cards in the middle of [area], no square of them wider than [most]. A split screen can leave no room at all; the cards are then small, never of no size. */
    constructor(deck: Deck, area: Rect, most: Float) : this(deck, minOf(area.width / deck.wide, area.height / deck.tall, most).coerceAtLeast(6f), area)
    private constructor(deck: Deck, pitch: Float, area: Rect) : this(deck, pitch, Offset(area.center.x - pitch * deck.wide / 2, area.center.y - pitch * deck.tall / 2))
    /** This lay on its way to [other], [t] of the way there. */
    fun towards(other: Lay, t: Float) = Lay(deck, pitch + (other.pitch - pitch) * t, origin + (other.origin - origin) * t)

    val all get() = Rect(origin, Size(pitch * deck.wide, pitch * deck.tall))
    /** How wide a card is: a square of the lay less the gap to its neighbours. */
    val card get() = pitch * .9f
    fun middle(c: Int) = origin + Offset((c % deck.wide + .5f) * pitch, (c / deck.wide + .5f) * pitch)
    /** The card under [at], if any: the gaps between cards belong to the nearest. */
    fun cardAt(at: Offset): Int? {
        val x = floor((at.x - origin.x) / pitch).toInt(); val y = floor((at.y - origin.y) / pitch).toInt()
        return if (x in 0 until deck.wide && y in 0 until deck.tall) y * deck.wide + x else null
    }
}

/** A picture as a small image, a square of [cell] pixels to each of its cells, in the middle of a square that holds the largest pictures. Drawn once and then only copied. */
fun face(drawn: Drawn, cell: Int = 8): ImageBitmap {
    val side = 13 * cell; val n = drawn.rows.size; val from = (side - n * cell) / 2f
    return ImageBitmap(side, side).also {
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
            for (y in 0 until n) for (x in 0 until n) drawn.rows[y][x].let { ch -> if (ch != '.') drawRect(Color(drawn.colours[ch - 'a']), Offset(from + x * cell, from + y * cell), Size(cell.toFloat(), cell.toFloat())) }
        }
    }
}

/**
 * One card. [turned] says how far it is turned up: 0 shows its back, 1 its face, and between the two it turns about its middle.
 * [glow] of 1 fading to 0 lights a card just found, and [found] keeps a gold rim on it.
 */
fun DrawScope.card(lay: Lay, c: Int, table: Table, picture: ImageBitmap, turned: Float, found: Boolean, glow: Float) {
    val m = lay.middle(c); val w = lay.card * (1f + .06f * glow); val round = CornerRadius(w * .14f)
    // Halfway through the turn the card is seen edge on.
    val across = abs(1f - 2f * turned).coerceAtLeast(.02f); val up = turned >= .5f
    scale(across, 1f, m) {
        val corner = m - Offset(w / 2, w / 2); val size = Size(w, w)
        drawRoundRect(table.ink.copy(alpha = .1f), corner + Offset(0f, w * .04f), size, round)
        if (up) {
            drawRoundRect(if (found) lerp(table.face, GOLD, .1f + .25f * glow) else table.face, corner, size, round)
            val p = (w * .74f).toInt().coerceAtLeast(1)
            drawImage(picture, dstOffset = IntOffset((m.x - p / 2f).toInt(), (m.y - p / 2f).toInt()), dstSize = IntSize(p, p), filterQuality = FilterQuality.None)
            if (found) drawRoundRect(GOLD.copy(alpha = .8f), corner + Offset(w * .02f, w * .02f), Size(w * .96f, w * .96f), CornerRadius(w * .13f), style = Stroke(w * .04f))
        } else {
            drawRoundRect(table.back, corner, size, round)
            drawRoundRect(Color.White.copy(alpha = .45f), corner + Offset(w * .09f, w * .09f), Size(w * .82f, w * .82f), CornerRadius(w * .09f), style = Stroke(w * .03f))
            // A small flower of four petals in the middle of the back.
            for ((dx, dy) in listOf(0f to -1f, 1f to 0f, 0f to 1f, -1f to 0f)) drawCircle(Color.White.copy(alpha = .6f), w * .075f, m + Offset(dx * w * .1f, dy * w * .1f))
            drawCircle(table.back, w * .045f, m)
        }
    }
}

/** A deck with every card face up, for the album. */
fun portrait(deck: Deck, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val lay = Lay(deck, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .07f), side.toFloat()); val table = deck.table
        drawRect(table.ground)
        val pictures = HashMap<Int, ImageBitmap>()
        for (c in deck.faces.indices) card(lay, c, table, pictures.getOrPut(deck.faces[c]) { face(DRAWN[deck.faces[c]], 6) }, 1f, false, 0f)
    }
}
