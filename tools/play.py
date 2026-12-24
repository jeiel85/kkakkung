"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The moves made are read back from the app's own save, so a touch that only looks right does not pass.
Which cards are up, and what is on them, is read from what the game tells a screen reader, as a player sees it: a card's picture is known here only once it has been turned up.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.kkakkung.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="deck" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "짝이 되게 하나 뒤집어 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="deck" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.kkakkung.ui.MainActivity"); began = time.time()
    while "번째 판" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
def find(words, xml=None):
    """The middle of the thing on the screen that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
_start = start
def start(n=None):
    """Starts the game and finds its two buttons where the screen says they are."""
    global bulb, again
    _start(n); xml = screen(); bulb = find(BULB, xml) or bulb; again = find("하나 되돌리기", xml) or again
def mid(k, i): return ((int(k[i]) + int(k[i + 2])) / 2, (int(k[i + 1]) + int(k[i + 3])) / 2)
def table(xml=None):
    """The table as the screen tells it: how many cards lie in a row and how many rows, how many pairs there are and how many are found, and every card, row by row:
    down, up or found, its picture when it is not down, and its middle. None once the deck is finished, or while the screen is not all there."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 판, 짝 (\d+)쌍 가운데 (\d+)쌍을 찾았어요"', xml)
    if not m: return None
    cards = {}
    for k in re.finditer(r'content-desc="(\d+)행 (\d+)열 카드, (덮임|열림, ([^"]+)|짝 찾음, ([^"]+))"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        cards[(int(k[1]) - 1, int(k[2]) - 1)] = {"state": "down" if k[3] == "덮임" else "up" if k[4] else "found", "name": k[4] or k[5], "at": mid(k, 6)}
    if not cards: return None
    wide = max(c for r, c in cards) + 1; tall = max(r for r, c in cards) + 1
    if len(cards) != wide * tall or len(cards) != 2 * int(m[1]) or sum(1 for c in cards.values() if c["state"] == "found") != 2 * int(m[2]): return None
    return {"wide": wide, "tall": tall, "pairs": int(m[1]), "found": int(m[2]), "cards": [cards[(i // wide, i % wide)] for i in range(wide * tall)]}
def read(what, wide=None, tall=None):
    t = wait(table, 10); check(t is not None, f"{what}: the game tells a screen reader every card and whether it is down, up or found")
    if wide: check((t["wide"], t["tall"], t["pairs"]) == (wide, tall, wide * tall // 2), f"{what} has {tall} rows of {wide} cards, {wide * tall // 2} pairs")
    names = [c["name"] for c in t["cards"] if c["state"] == "found"]
    check(all(names.count(n) == 2 for n in names) and sum(1 for c in t["cards"] if c["state"] == "up") <= 2, f"{what}: the cards found are found two by two, each pair with one picture")
    return t
def finished(): return "다음 판으로" in screen()
def flips(): return [int(s) for s in steps()]
def play(what, pause=None):
    """Plays the deck on the screen to its end as a player with a good memory would: a card's picture is learnt when it is turned up first in a turn, a pair known is turned,
    and where the second card of a turn is known beforehand, how the turn comes out is checked. `pause`, when given, is called once with a card up alone. Gives (turns, matches foretold, misses foretold)."""
    known = {}; turns = foretold = missed = 0
    while True:
        t = table()
        if t is None: break
        down = [i for i, c in enumerate(t["cards"]) if c["state"] == "down"]
        pair = next(((i, j) for i in down for j in down if i < j and i in known and known.get(j) == known[i]), None)
        first = pair[0] if pair else next(i for i in down if i not in known)
        n = len(flips()); tap(t["cards"][first]["at"]); check(lambda: flips()[n:] == [first], f"{what}: card {first + 1} was turned up, and that was written down", 10)
        t = read(what); check(t["cards"][first]["state"] == "up" and sum(1 for c in t["cards"] if c["state"] == "up") == 1 and known.get(first, t["cards"][first]["name"]) == t["cards"][first]["name"], f"{what}: it is up alone and shows {t['cards'][first]['name']}" + (", as remembered" if first in known else ""))
        known[first] = t["cards"][first]["name"]
        if pause: pause(first, t); pause = None
        # The second card: the partner if it is known, else a card known to differ, else one not seen yet.
        second = next((j for j in down if j != first and known.get(j) == known[first]), None); expect = "match"
        if second is None: second = next((j for j in down if j != first and j in known), None); expect = "miss"
        if second is None: second = next(j for j in down if j != first); expect = None
        before = t["found"]; tap(t["cards"][second]["at"]); check(lambda: flips()[n:] == [first, second], f"{what}: card {second + 1} was turned up after it", 10)
        time.sleep(2.2); t = table(); over = t is None and finished()
        check(over or t is not None, f"{what}: the table can be read after the turn")
        came = "match" if over or t["cards"][second]["state"] == "found" else "miss"
        if came == "match": check(over or (t["cards"][first]["state"] == "found" and t["found"] == before + 1 and t["cards"][first]["name"] == t["cards"][second]["name"] == known[first]), f"{what}: cards {first + 1} and {second + 1} are found, a pair of {known[first]}")
        else: check(t["cards"][first]["state"] == t["cards"][second]["state"] == "down" and t["found"] == before, f"{what}: cards {first + 1} and {second + 1} differ and lie face down again")
        if expect: check(came == expect, f"{what}: that was a {expect}, as foretold from what had been seen"); foretold += expect == "match"; missed += expect == "miss"
        if came == "match": known[second] = known[first]
        turns += 1
    return turns, foretold, missed

settle(); start()
shot("1-start")
t = read("deck 1", 3, 2); check(all(c["state"] == "down" for c in t["cards"]) and t["found"] == 0, "every card lies face down")
def again_and_restart(first, t):
    # The card that is up alone is not turned again by another tap, and it is still up after a restart.
    kept = steps(); tap(t["cards"][first]["at"]); time.sleep(.8); check(steps() == kept, "a second tap on the card that is up turned nothing"); shot("2-one-up")
    start(); check(lambda: steps() == kept, "the card turned is still written down after a restart", 10)
    r = read("deck 1 after a restart"); check(r["cards"][first]["state"] == "up" and r["cards"][first]["name"] == t["cards"][first]["name"], "and it is still up, with its picture")
turns, foretold, missed = play("deck 1", again_and_restart)
xml = screen(); check("모두 찾았어요" in xml and len(steps()) == 2 * turns and len(set(flips())) == 6, f"the deck is finished after {turns} turns of two cards, all written down")
check(foretold >= 1, f"{foretold} pairs were turned from memory, and {missed} turns of two cards known to differ went down again")
time.sleep(2.5); shot("3-done")
tap(find("다음 판으로")); time.sleep(1.5); check(lambda: number() == 2 and steps() == [], "the next deck came")

for number_, wide, tall in ((2, 4, 2), (8, 4, 4), (12, 4, 5), (20, 4, 6), (26, 5, 6)):
    start(number_); t = read(f"deck {number_}", wide, tall); check(all(c["state"] == "down" for c in t["cards"]), f"deck {number_}: every card lies face down")
    # The bulb turns the first card, then its partner: a sure pair. Then the first card of those left.
    press(bulb, lambda: flips() == [0], f"deck {number_}: the bulb turned the first card", 10); one = read(f"deck {number_} with one card up")
    press(bulb, lambda: len(flips()) == 2, f"deck {number_}: the bulb turned a second card", 10); time.sleep(1.2); two = read(f"deck {number_} after two presses of the bulb"); partner = flips()[1]
    check(two["found"] == 1 and two["cards"][0]["state"] == two["cards"][partner]["state"] == "found" and two["cards"][partner]["name"] == one["cards"][0]["name"], f"deck {number_}: it was card {partner + 1}, the partner, and the two are found: {one['cards'][0]['name']}")
    left = next(i for i, c in enumerate(two["cards"]) if c["state"] == "down")
    press(bulb, lambda: flips()[2:] == [left], f"deck {number_}: a third press turned card {left + 1}, the first of those left", 10)
    # A tap on a card that is found turns nothing.
    kept = steps(); tap(two["cards"][0]["at"]); time.sleep(.8); check(steps() == kept, f"deck {number_}: a tap on a card found turned nothing")
    shot(f"deck-{number_:02d}")
# A larger deck played to its end from memory.
start(4); t = read("deck 4", 4, 3); turns, foretold, missed = play("deck 4")
check(finished() and len(steps()) == 2 * turns and foretold >= 3, f"deck 4 is finished after {turns} turns, {foretold} of them pairs turned from memory and {missed} foretold to differ"); time.sleep(2.5); shot("deck-04-done")
# The bulb alone finishes a deck, two presses a pair.
start(1); t = read("deck 1 again", 3, 2)
for i in range(6): press(bulb, lambda: len(steps()) > i or finished(), f"the bulb turned card {i + 1}", 10)
check(lambda: finished() and "모두 찾았어요" in screen(), "the bulb alone finished deck 1 in six presses", 12); check(len(steps()) == 6 and sorted(flips()) == list(range(6)), "six cards were written down, each once")
start(14); tap(find("찾은 판 보기")); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(27); shot(f"size-{size}")
    if size == "2400x1080":
        # On its side the cards lie to the left: a card still turns where it is tapped.
        t = read("deck 27 on a phone on its side", 5, 6); tap(t["cards"][7]["at"]); check(lambda: flips() == [7], "on its side a tap turned the card it was on", 10); shot("size-2400x1080-turned")
    sw, shh = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * sw, y * shh))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 60 --pct-motion 30 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Kkakkung:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.kkakkung/.ui.MainActivity")
check(lambda: "com.jeiel85.kkakkung/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
