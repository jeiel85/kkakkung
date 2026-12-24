package com.jeiel85.kkakkung

import com.jeiel85.kkakkung.core.DRAWN
import com.jeiel85.kkakkung.core.Deck
import com.jeiel85.kkakkung.core.Peeking
import com.jeiel85.kkakkung.core.Peeking.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    @Test fun thePicturesOnTheCardsAreDrawnInSquares() {
        assertEquals(30, DRAWN.size); assertEquals(DRAWN.size, DRAWN.map { it.name }.distinct().size)
        for (drawn in DRAWN) {
            val side = drawn.rows.size
            assertTrue(drawn.name, side in listOf(9, 11, 13) && drawn.rows.all { it.length == side })
            assertEquals(drawn.name, (0 until drawn.colours.size).map { 'a' + it }.toSet(), drawn.rows.joinToString("").toSet() - '.')
            assertTrue(drawn.name, drawn.colours.all { it ushr 24 == 0xFFL })
        }
        // No two pictures are the same drawing under two names.
        assertEquals(DRAWN.size, DRAWN.map { it.rows.joinToString("|") }.distinct().size)
    }

    @Test fun decksGrowFromThreePairsToFifteen() {
        for (n in 1..120) {
            val deck = Deck(n)
            val size = when { n <= 1 -> 3 to 2; n <= 3 -> 4 to 2; n <= 6 -> 4 to 3; n <= 10 -> 4 to 4; n <= 16 -> 4 to 5; n <= 24 -> 4 to 6; else -> 5 to 6 }
            assertEquals("deck $n", size, deck.wide to deck.tall); assertEquals(deck.wide * deck.tall, deck.faces.size); assertEquals(deck.faces.size / 2, deck.pairs)
            // Every picture of the deck is on two cards, no more and no fewer.
            assertTrue("deck $n", deck.faces.all { it in DRAWN.indices }); assertTrue("deck $n", deck.faces.groupBy { it }.values.all { it.size == 2 })
            for (c in deck.faces.indices) { val p = deck.partner(c); assertTrue(p != c && deck.faces[p] == deck.faces[c] && deck.partner(p) == c) }
            assertTrue(Deck(n).faces.contentEquals(deck.faces))
        }
        // The cards do not lie the same way deck after deck, and not pair beside pair.
        assertTrue((25..60).map { Deck(it).faces.joinToString() }.distinct().size == 36)
        assertTrue((1..60).count { n -> Deck(n).faces.let { f -> f.indices.all { it % 2 == 1 || f[it] == f[it + 1] } } } == 0)
        // Over many decks every picture comes up.
        assertEquals(DRAWN.indices.toSet(), (1..40).flatMap { Deck(it).faces.toList() }.toSet())
    }

    @Test fun twoCardsAlikeStayUpAndTwoThatDifferGoDown() {
        val deck = Deck(5); val peeking = Peeking(deck)
        val a = 0; val b = deck.partner(a); val c = (0 until deck.faces.size).first { it != a && it != b }
        assertNull(peeking.open); assertEquals(0, peeking.turns); assertEquals(deck.pairs, peeking.left)
        assertEquals(Turn.FIRST, peeking.flip(a)); assertEquals(a, peeking.open); assertFalse(peeking.matched(a)); assertEquals(0, peeking.turns)
        assertEquals(Turn.MISS, peeking.flip(c)); assertNull(peeking.open); assertFalse(peeking.matched(a) || peeking.matched(c)); assertEquals(1, peeking.turns); assertEquals(a to c, peeking.missed)
        assertEquals(Turn.FIRST, peeking.flip(b)); assertNull(peeking.missed); assertEquals(Turn.MATCH, peeking.flip(a))
        assertTrue(peeking.matched(a) && peeking.matched(b)); assertFalse(peeking.matched(c)); assertNull(peeking.open); assertNull(peeking.missed); assertEquals(2, peeking.turns); assertEquals(deck.pairs - 1, peeking.left)
        assertEquals("$a,$c,$b,$a", peeking.log)
    }

    @Test fun someCardsCannotBeTurned() {
        val deck = Deck(5); val peeking = Peeking(deck); val a = 3; val b = deck.partner(a)
        assertNull(peeking.flip(-1)); assertNull(peeking.flip(deck.faces.size)); assertEquals("", peeking.log)
        // The card that is up alone is not turned again.
        peeking.flip(a); assertNull(peeking.flip(a)); assertEquals(a, peeking.open); assertEquals("$a", peeking.log)
        // Cards found are left alone, as the first card of a turn and as the second.
        peeking.flip(b); assertNull(peeking.flip(a)); assertNull(peeking.flip(b))
        val c = (0 until deck.faces.size).first { !peeking.matched(it) }
        assertEquals(Turn.FIRST, peeking.flip(c)); assertNull(peeking.flip(a)); assertEquals(c, peeking.open); assertEquals("$a,$b,$c", peeking.log)
    }

    @Test fun theDeckIsDoneWhenEveryPairIsFound() {
        for (n in listOf(1, 4, 12, 30)) {
            val deck = Deck(n); val peeking = Peeking(deck); var turns = 0
            for (c in deck.faces.indices) if (!peeking.matched(c)) {
                assertFalse("deck $n", peeking.done); assertEquals(Turn.FIRST, peeking.flip(c)); assertEquals(Turn.MATCH, peeking.flip(deck.partner(c))); turns++
                assertEquals(deck.pairs - turns, peeking.left)
            }
            assertTrue(peeking.done); assertEquals(deck.pairs, peeking.turns); assertTrue(deck.faces.indices.all { peeking.matched(it) })
            // A deck that is done stays as it is.
            val log = peeking.log; assertNull(peeking.flip(0)); assertNull(peeking.hint()); assertNull(peeking.help()); assertEquals(log, peeking.log)
            peeking.reset(); assertEquals(deck.pairs, peeking.left); assertEquals("", peeking.log); assertNull(peeking.open)
        }
    }

    @Test fun helpTurnsUpASurePair() {
        val deck = Deck(8); val peeking = Peeking(deck)
        // With no card up alone help turns the first card not found, and then its partner.
        assertEquals(0, peeking.hint()); assertEquals(0, peeking.help()); assertEquals(0, peeking.open)
        assertEquals(deck.partner(0), peeking.hint()); assertEquals(deck.partner(0), peeking.help()); assertTrue(peeking.matched(0)); assertEquals(1, peeking.turns)
        // With a card up alone, whichever, help turns its partner.
        val c = (0 until deck.faces.size).last { !peeking.matched(it) }
        peeking.flip(c); assertEquals(deck.partner(c), peeking.help()); assertTrue(peeking.matched(c))
        // After a miss it starts again from the first card not found.
        val d = (0 until deck.faces.size).first { !peeking.matched(it) }; val e = (0 until deck.faces.size).last { !peeking.matched(it) && it != deck.partner(d) }
        peeking.flip(e); assertEquals(Turn.MISS, peeking.flip(d)); assertEquals(d, peeking.hint())
        // Help alone finishes a deck, two presses a pair.
        val alone = Peeking(deck); var presses = 0
        while (!alone.done) { assertNotNull(alone.help()); presses++ }
        assertEquals(deck.faces.size, presses); assertEquals(deck.pairs, alone.turns)
    }

    @Test fun whatWasTurnedIsWrittenDownAndReadBack() {
        val deck = Deck(9); val peeking = Peeking(deck); val a = 2; val b = deck.partner(a); val c = (0 until deck.faces.size).first { it != a && it != b }; val d = (0 until deck.faces.size).last { it != a && it != b && it != deck.partner(c) }
        peeking.flip(c); peeking.flip(d); peeking.flip(a); peeking.flip(b); peeking.flip(d)
        val again = Peeking(deck, peeking.log)
        assertEquals("$c,$d,$a,$b,$d", again.log); assertEquals(d, again.open); assertTrue(again.matched(a) && again.matched(b)); assertFalse(again.matched(c)); assertEquals(2, again.turns); assertEquals(peeking.left, again.left)
        // A log with a card that could not have been turned, or that is no log at all, is not used.
        for (bad in listOf("$a,$a", "$a,$b,$a", "$a,$b,$c,$b", "${deck.faces.size}", "-1", "x", "$a;$b", "$a,,x", "1.5")) {
            val fresh = Peeking(deck, bad); assertEquals(bad, "", fresh.log); assertNull(bad, fresh.open); assertEquals(bad, deck.pairs, fresh.left)
        }
        assertEquals("", Peeking(deck, "").log); assertEquals("$a", Peeking(deck, ",$a,,").log)
        // The log of a deck that is done reads back as done, and one that goes on after that is not used.
        while (!peeking.done) peeking.help()
        assertTrue(Peeking(deck, peeking.log).done); assertEquals("", Peeking(deck, peeking.log + ",0").log)
    }
}
