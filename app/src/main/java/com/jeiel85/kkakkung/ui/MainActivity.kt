package com.jeiel85.kkakkung.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.kkakkung.core.Peeking
import com.jeiel85.kkakkung.core.DRAWN
import com.jeiel85.kkakkung.core.Deck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("deck", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val peeking = remember(number) { Peeking(Deck(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) TABLES[0] else peeking.deck.table
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (peeking.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(peeking, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("deck", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("본 것은 어딘가에 남아 있어요.", "천천히 뒤집어도 짝은 기다려 줘요.", "한 번 본 그림은 다시 만나요.", "잊어도 괜찮아요. 다시 보면 돼요.", "오늘도 짝을 다 찾아 줬어요.")

private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float, val hue: Int)

@Composable
private fun Play(peeking: Peeking, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val deck = peeking.deck; val table = deck.table; val cards = deck.faces.size; val pairs = deck.pairs
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(peeking.done) }
    // The pictures of this deck, drawn once.
    val pictures = remember { deck.faces.distinct().associateWith { face(DRAWN[it]) } }
    // Two cards that differed are down by the rules at once; the screen keeps them up a moment longer, so that they can be looked at.
    var lingering by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var linger by remember { mutableFloatStateOf(0f) }
    fun up(card: Int) = peeking.matched(card) || card == peeking.open || lingering?.let { card == it.first || card == it.second } == true
    // What is drawn runs a little behind what has happened: how far every card is turned up yet, and how brightly one just found still glows.
    val turned = remember { FloatArray(cards) { if (up(it)) 1f else 0f } }
    val glow = remember { FloatArray(cards) }
    val motes = remember { ArrayList<Mote>() }
    // How tall the panel of a finished deck is, and how far the cards have moved up out of its way.
    var panel by remember { mutableIntStateOf(0) }
    var rise by remember { mutableFloatStateOf(if (peeking.done) 1f else 0f) }
    // How tall the bars at the top and at the bottom really are: large type makes them taller than reckoned.
    var head by remember { mutableIntStateOf(0) }
    var foot by remember { mutableIntStateOf(0) }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // The bars stand beside the cards only where the window is wide enough for a column of them; a window a little wider than tall keeps them above and below.
        val wide = w > h && w >= 500 * px; val bar = 60 * px; val gap = 16 * px
        val side = if (wide) maxOf(.42f, 300 * px / w).coerceAtMost(.62f) else 1f
        val top = maxOf(bar, head.toFloat())
        val area = if (wide) Rect(gap, gap, w * (1f - side), h - gap) else Rect(gap, top + 8 * px, w - gap, h - maxOf(bar, foot.toFloat()) - 16 * px)
        val lay = remember(w, h, head, foot) { Lay(deck, area, 120 * px) }
        // A touch always asks for the cards as they lie now, also after the window was turned.
        val board by androidx.compose.runtime.rememberUpdatedState(lay)
        // Where the finished deck lies: above the panel, where the panel would lie over it and leaves room enough.
        val above = remember(w, h, panel, head, foot) { if (!wide && panel > 0 && h - panel - top - 16 * px >= area.height * .45f) Lay(deck, Rect(gap, top + 8 * px, w - gap, h - panel - 12 * px), 120 * px) else null }

        /** Turns a card up, as a touch, the bulb or a screen reader asks for it. */
        fun turn(card: Int) {
            val first = peeking.open
            val came = peeking.flip(card) ?: return
            // The two cards kept up after a miss go down as soon as the next card is turned.
            lingering = null
            when (came) {
                Peeking.Turn.FIRST -> sound.tok(.16f)
                Peeking.Turn.MATCH -> { if (first != null) glow[first] = 1f; glow[card] = 1f; sound.place(pairs - peeking.left) }
                Peeking.Turn.MISS -> { if (first != null) lingering = first to card; linger = 1.4f; sound.tok(.07f) }
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); version++; save(peeking.log)
        }

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                var turning = false
                for (c in 0 until cards) {
                    val goal = if (up(c)) 1f else 0f
                    if (turned[c] != goal) { turning = true; turned[c] = if (turned[c] < goal) minOf(goal, turned[c] + dt / .26f) else maxOf(goal, turned[c] - dt / .26f) }
                    if (glow[c] > 0f) { turning = true; glow[c] = maxOf(0f, glow[c] - dt / .9f) }
                }
                if (lingering != null) { linger -= dt; if (linger <= 0f) { lingering = null; version++ } }
                // The cards are drawn anew only while something on the table moves.
                if (turning || lingering != null || finished || motes.isNotEmpty()) time += dt
                if (!finished && peeking.done && !turning) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                if (finished && rise < 1f) rise = (rise + dt / .6f).coerceAtMost(1f)
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 24 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, -8 * px + Random.nextFloat() * h * .4f), Offset((Random.nextFloat() - .5f) * 22 * px, (18 + Random.nextFloat() * 26) * px), 1f, (2.5f + Random.nextFloat() * 2.5f) * px, Random.nextFloat() * 6f, Random.nextInt(4))
            }
        }

        Canvas(Modifier.fillMaxSize().pointerInput(px) {
            awaitEachGesture {
                // A card turns as soon as it is touched.
                val down = awaitFirstDown(); if (finished || peeking.done) return@awaitEachGesture
                board.cardAt(down.position)?.let { down.consume(); turn(it) }
            }
        }) {
            time; version
            val seen = if (above != null && rise > 0f) lay.towards(above, rise * rise * (3 - 2 * rise)) else lay
            for (c in 0 until cards) card(seen, c, table, pictures.getValue(deck.faces[c]), turned[c], peeking.matched(c), glow[c])
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(listOf(GOLD, table.back, Color(0xFFF7A8C4), Color(0xFF7BCFB5))[f.hue].copy(alpha = .9f * a), f.size * (.8f + .2f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.2f + f.beat) * 6 * px, 0f)) }
        }
        // The table as a screen reader meets it: the cards together, and every card by its row and column, with its picture once it is up.
        val found = if (version >= 0) pairs - peeking.left else 0
        val saying = if (finished) "${deck.number}번째 판, 짝 ${pairs}쌍을 모두 찾았어요" else "${deck.number}번째 판, 짝 ${pairs}쌍 가운데 ${found}쌍을 찾았어요"
        // Once the deck is finished the cards have moved up above the panel, and what tells of them goes with them.
        (if (finished && above != null) above else lay).all.let { m -> Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(m.left.roundToInt(), m.top.roundToInt()) }.size((m.width / px).dp, (m.height / px).dp).semantics { contentDescription = saying }) }
        if (version >= 0 && !finished) {
            val spot = lay.card * .8f
            for (c in 0 until cards) {
                val name = DRAWN[deck.faces[c]].name; val gone = peeking.matched(c)
                val words = "${c / deck.wide + 1}행 ${c % deck.wide + 1}열 카드, " + if (gone) "짝 찾음, $name" else if (up(c)) "열림, $name" else "덮임"
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((lay.middle(c).x - spot / 2).roundToInt(), (lay.middle(c).y - spot / 2).roundToInt()) }.size((spot / px).dp).semantics {
                    contentDescription = words
                    // A card found with its partner has nothing left to do, and neither has the one that is up alone: only a card that is down, or one of two about to go down, can be turned.
                    if (!gone && c != peeking.open) onClick("뒤집기") { turn(c); true }
                })
            }
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(side).heightIn(min = 60.dp).onSizeChanged { head = it.height }.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${deck.number}번째 판", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = table.ink, maxLines = 1, softWrap = false)
                Text("${found}/${pairs}쌍 · ${table.name}", color = table.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", table.ink, setSound)
            Tool(Icons.Outlined.GridView, "찾은 판 보기", table.ink, album)
        }
        if (!finished) Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(side).heightIn(min = 60.dp).onSizeChanged { if (!wide) foot = it.height }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            // The words of the first decks stay for the whole deck: a bar that changed its height would move the cards under the finger.
            Text(if (deck.number == 1) "카드를 눌러 뒤집어요. 같은 그림 둘을 찾으면 짝이에요" else if (deck.number == 2) "다른 그림이면 다시 덮여요. 어디 있었는지 기억해 두세요" else if (version >= 0) "${peeking.turns}번 뒤집어 봤어요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = table.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.Outlined.Lightbulb, "짝이 되게 하나 뒤집어 주기", table.ink) { peeking.hint()?.let { turn(it) } }
        }
        // The panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (h / px >= 320) (top / px).dp else 0.dp).fillMaxWidth(side), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.onSizeChanged { panel = it.height }.verticalScroll(rememberScrollState()).background(table.ground.copy(alpha = .94f)).padding(24.dp)) {
                Text("짝 ${pairs}쌍을\n모두 찾았어요", color = table.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text("${peeking.turns}번 뒤집어 찾았어요. " + WORDS[deck.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = table.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(table.ink, table.ground)) { Text("다음 판으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Table, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 다 찾은 판이\n없어요" else "다 찾은 판\n${done}개", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Deck, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Deck(i).let { it to portrait(it) } } }
            val light = card?.first?.table ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 판" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Table) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
