package app.notetaking.application.study

import app.notetaking.domain.model.Deck
import app.notetaking.domain.model.NumberAnswer
import app.notetaking.domain.study.*
import kotlinx.serialization.json.*
import java.io.File
import kotlin.test.*

/** The cases in testdata/study/learning-rules.json, and what they do not cover. */
class LearningRulesTest {
    private val file = Json.parseToJsonElement(File(System.getProperty("repo.root"), "testdata/study/learning-rules.json").readText()).jsonObject
    private val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    /** 4 January 2027 is a Monday. */
    private val monday = 1_798_934_400_000 + 86_400_000
    private fun at(day: String, time: String = "18:00", zone: Int = 60) = monday + names.indexOf(day) * StudyDay.MS + time.split(':').let { (h, m) -> (h.toInt() * 60 + m.toInt() - zone) * 60_000L }
    private fun day(name: String) = StudyDay.of(at(name, "12:00"), 60)
    private fun book(answers: List<PastAnswer>, reset: Long?, now: Long) = StudyBook(
        listOf(StudyLecture("l", "s", inQueue = true, queuedMs = 1, startedMs = 1, resets = if (reset != null) mapOf(Deck.Quiz to listOf(reset)) else emptyMap())),
        listOf(StudyItem("i", "l", Deck.Quiz, 1, "t", 1)), mapOf("i" to answers), emptyList(), 30, now, 60)
    private fun outcome(s: String) = Outcome.entries.first { it.name.equals(s, true) }

    @Test fun `LEARN-1 LEARN-2 LEARN-3 LEARN-4 LEARN-7 every case of the file`() {
        val cases = file["items"]!!.jsonArray.map { it.jsonObject }; assertEquals(21, cases.size); val wrong = ArrayList<String>()
        for (c in cases) {
            val name = c["name"]!!.jsonPrimitive.content; val given = c["answers"]!!.jsonArray.map { it.jsonObject }.map { a -> Triple(at(a["day"]!!.jsonPrimitive.content, a["time"]!!.jsonPrimitive.content), a["result"]!!.jsonPrimitive.content, 0) }
            val today = c["today"]!!.jsonPrimitive.content; val reset = given.lastOrNull { it.second == "reset" }?.first
            val b = book(given.filter { it.second != "reset" }.map { PastAnswer(it.first, 60, outcome(it.second)) }, reset, at(today, "23:00")); val p = b.progress(b.items("l").single()); val e = c["expected"]!!.jsonObject
            val got = listOf(if (p.isNew) "new" else if (p.learned) "learned" else "learning", p.known.toString(), p.due?.let { names[it - day("Mon")] }, p.isWanted(b.today).toString())
            val want = listOf(e["state"]!!.jsonPrimitive.content, e["known"]!!.jsonPrimitive.content, e["due"]!!.jsonPrimitive.contentOrNull, e["inTodaysList"]!!.jsonPrimitive.content)
            if (got != want) wrong += "$name: $got instead of $want"
        }
        assertEquals(emptyList(), wrong)
    }

    @Test fun `LEARN-1 TODAY-1 PROG-1 the example with 25 items`() {
        val w = file["workedExample"]!!.jsonObject; var n = 0
        val items = w["answersPerItem"]!!.jsonArray.flatMap { g -> val a = g.jsonObject["answers"]!!.jsonObject.map { (d, r) -> d to outcome(r.jsonPrimitive.content) }; List(g.jsonObject["count"]!!.jsonPrimitive.int) { "i${n++}" to a } }.toMap(); assertEquals(25, n)
        for (d in w["days"]!!.jsonArray.map { it.jsonObject }) {
            val name = d["day"]!!.jsonPrimitive.content
            fun book(until: Long) = StudyBook(listOf(StudyLecture("l", "s", true, 1, startedMs = 1)), items.keys.map { StudyItem(it, "l", Deck.Quiz, 1, "", 1) }, items.mapValues { (_, a) -> a.map { (x, o) -> PastAnswer(at(x), 60, o) }.filter { it.atMs <= until } }, emptyList(), 30, until, 60)
            val morning = book(at(name, "08:00")); assertEquals(d["toDo"]!!.jsonPrimitive.int, morning.today("s").left.size, name)
            val evening = book(at(name, "22:00")).ofSubject("s"); assertEquals(d["knownPercent"]!!.jsonPrimitive.int, evening.known.percent, name); assertEquals(d["learnedItems"]!!.jsonPrimitive.int, evening.learned.part, name)
            assertEquals(morning.ofSubject("s").known, evening.knownBefore, "$name began with this")
        }
    }

    private fun right(ms: Long, zone: Int = 60) = PastAnswer(ms, zone, Outcome.Right); private fun wrong(ms: Long, zone: Int = 60) = PastAnswer(ms, zone, Outcome.Wrong)

    @Test fun `LEARN-1 a day ends at 4 in the morning, also when the clocks change and when travelling`() {
        // Midnight does not matter, 4:00 does.
        val mon = day("Mon"); assertEquals(mon, StudyDay.of(at("Tue", "00:00"), 60)); assertEquals(mon, StudyDay.of(at("Tue", "03:59"), 60)); assertEquals(mon + 1, StudyDay.of(at("Tue", "04:00"), 60))
        assertEquals(mon, StudyDay.monday(mon)); assertEquals(mon, StudyDay.monday(mon + 6)); assertEquals(mon + 7, StudyDay.monday(mon + 7)); assertEquals(at("Mon", "04:00"), StudyDay.startMs(mon, 60))
        // Summer time: 28 March 2027, 2:00 becomes 3:00. In the evening before it was UTC+1, in the morning after it is UTC+2.
        val evening = java.time.OffsetDateTime.parse("2027-03-27T23:00:00+01:00").toInstant().toEpochMilli(); val early = java.time.OffsetDateTime.parse("2027-03-28T03:30:00+02:00").toInstant().toEpochMilli(); val morning = java.time.OffsetDateTime.parse("2027-03-28T04:00:00+02:00").toInstant().toEpochMilli()
        assertEquals(StudyDay.of(evening, 60), StudyDay.of(early, 120)); assertEquals(StudyDay.of(evening, 60) + 1, StudyDay.of(morning, 120))
        // Flying west: the same day comes twice. The second answer is still a repeat, and nothing is learned too early.
        val p = Learning.of(listOf(right(at("Mon", "23:00", 540), 540), right(at("Mon", "23:00", 540) + 3 * 3_600_000, -480))); assertFalse(p.learned); assertEquals(1, p.right)
    }

    @Test fun `LEARN-1 a wrong answer counts at any time of the day, a right one only first`() {
        assertEquals(Progress(false, false, 0, day("Tue"), false), Learning.of(listOf(PastAnswer(at("Mon", "10:00"), 60, Outcome.Easy), wrong(at("Mon", "11:00")))))
        val p = Learning.of(listOf(right(at("Mon", "10:00")), wrong(at("Mon", "11:00")), right(at("Mon", "12:00")))); assertFalse(p.known); assertEquals(day("Tue"), p.due)
        // Learned on Wednesday, wrong the same evening.
        assertEquals(Progress(false, false, 0, day("Thu"), false), Learning.of(listOf(right(at("Mon")), right(at("Wed", "10:00")), wrong(at("Wed", "20:00")))))
        // An open answer that waits for its grade changes nothing yet (GRADE-8).
        assertEquals(1, Learning.of(listOf(PastAnswer(at("Mon", "09:00"), 60, Outcome.Open), right(at("Mon")))).right)
    }

    @Test fun `LEARN-5 numbers and texts that are typed`() {
        for (t in listOf("4902", " 4,902 ", "4 902", "4\u00A0902", "4902.0", "+4902", "4.902,0")) assertTrue(Checking.number(t, NumberAnswer(4902.0)), t)
        for (t in listOf("", "4903", "49 02", "4,90", "four", "4902 B", "4902 1", "49,02")) assertFalse(Checking.number(t, NumberAnswer(4902.0)), t)
        for (t in listOf("0.5", "0,5", ".5", "5e-1", "0.500")) assertTrue(Checking.number(t, NumberAnswer(0.5)), t)
        assertTrue(Checking.number("\u22123", NumberAnswer(-3.0))); assertTrue(Checking.number("3.15", NumberAnswer(3.14, .01))); assertFalse(Checking.number("3.16", NumberAnswer(3.14, .01))); assertTrue(Checking.number("0.3", NumberAnswer(.1 + .2)))
        assertTrue(Checking.text(" rle ", listOf("RLE"))); assertTrue(Checking.text("Run  Length", listOf("run length"))); assertFalse(Checking.text("", listOf("RLE"))); assertFalse(Checking.text("RL", listOf("RLE"))); assertTrue(Checking.text("1,000", listOf("1000")))
        assertTrue(Checking.options(setOf(1, 0), listOf(0, 1))); assertFalse(Checking.options(setOf(0), listOf(0, 1))); assertFalse(Checking.options(setOf(0, 1, 2), listOf(0, 1)))
    }

    @Test fun `PROG-6 100 percent only for everything and 0 only for nothing`() {
        assertEquals(99, Share(999, 1000).percent); assertEquals(1, Share(1, 1000).percent); assertEquals(100, Share(3, 3).percent); assertEquals(0, Share(0, 3).percent); assertEquals(0, Share(0, 0).percent); assertEquals(67, Share(2, 3).percent)
        assertTrue(Share(4, 5).reaches(80)); assertFalse(Share(79, 99).reaches(80)); assertFalse(Share(0, 0).reaches(1))
    }

    // ---- today, with several lectures

    private class World(var now: Long) {
        val lectures = LinkedHashMap<String, StudyLecture>(); val items = LinkedHashMap<String, StudyItem>(); val answers = ArrayList<Pair<String, PastAnswer>>()
        fun lecture(id: String, started: Long?, queued: Long = 1, on: Boolean = true, resets: Map<Deck, List<Long>> = emptyMap(), finished: Boolean = false) { lectures[id] = StudyLecture(id, "s", on, queued, finished, started, resets) }
        fun items(lecture: String, count: Int, made: Long = 1) = repeat(count) { val id = "$lecture-${items.size}"; items[id] = StudyItem(id, lecture, if (it % 2 == 0) Deck.Quiz else Deck.Cards, if (it % 2 == 0) 1 else 7, "topic ${it % 3}", made) }
        fun change(id: String, shown: Boolean, since: Long = 0) { items[id] = items.getValue(id).let { StudyItem(id, it.lecture, it.deck, it.type, it.topic, it.madeMs, maxOf(it.madeMs, since), shown) } }
        val book get() = StudyBook(lectures.values.toList(), items.values.toList(), answers.sortedBy { it.second.atMs }.groupBy({ it.first }, { it.second }), emptyList(), 30, now, 60)
        fun answer(id: String, o: Outcome) { now += 1000; answers += id to PastAnswer(now, 60, o) }
    }

    @Test fun `TODAY-1 QUEUE-3 without a started lecture the first one with questions counts`() {
        val w = World(at("Mon", "10:00")); w.lecture("a", null); w.lecture("b", null); w.lecture("c", null); w.lecture("d", null); w.items("b", 4); w.items("c", 4)
        val b = w.book; assertEquals(4, b.today("s").all); assertEquals(mapOf("a" to QueueState.UpNext, "b" to QueueState.Learning, "c" to QueueState.Waiting, "d" to QueueState.Waiting), b.states("s")); assertEquals("a", b.next("s")!!.id)
        assertEquals(2, b.today("s", Deck.Cards).all)
    }

    @Test fun `TODAY-2 three misses finish an item for today`() {
        val w = World(at("Mon", "10:00")); w.lecture("a", 1); w.items("a", 1); val id = w.items.keys.single(); repeat(2) { w.answer(id, Outcome.Wrong); assertEquals(1, w.book.today("s").left.size) }; w.answer(id, Outcome.Wrong); assertTrue(w.book.today("s").isDone); assertEquals(100, w.book.today("s").share.percent); assertFalse(w.book.progress(w.items.getValue(id)).known)
    }

    @Test fun `TODAY-3 what comes later on the same day is extra, and the rest joins the next day`() {
        val w = World(at("Tue", "10:00")); w.lecture("a", 1); w.lecture("b", null); w.items("a", 4); w.items("b", 6); val a = w.items.keys.take(4); for (i in a) w.answer(i, Outcome.Right); assertEquals(100, w.book.today("s").share.percent)
        w.now += 1000; w.lecture("b", w.now); w.now += 1000; var t = w.book.today("s"); assertEquals(100, t.share.percent); assertEquals(6, t.extra); assertEquals(0, t.extraDone); assertEquals(6, t.left.size)
        w.answer("b-4", Outcome.Right); w.items("a", 3, w.now + 1); w.now += 10; t = w.book.today("s"); assertEquals(9, t.extra); assertEquals(1, t.extraDone); assertEquals(100, t.share.percent)
        // Only one lecture: the numbers of the subject are the sum of its lectures.
        assertEquals(listOf(4, 6), listOf("a", "b").map { l -> w.book.today(listOf(w.lectures.getValue(l))).let { it.all + it.extra } }.let { (x, y) -> listOf(x - 3, y) })
        w.now = at("Wed", "10:00"); t = w.book.today("s"); assertEquals(0, t.extra); assertEquals(8, t.all)
    }

    @Test fun `TODAY-3 RESET-1 a reset begins today's work again at 0`() {
        fun numbers(t: TodaysWork) = listOf(t.done, t.all, t.extraDone, t.extra, t.left.size)
        val w = World(at("Tue", "10:00")); w.lecture("a", 1); w.items("a", 6); val ids = w.items.keys.toList(); for (i in ids.take(3)) w.answer(i, Outcome.Right); assertEquals(listOf(3, 6, 0, 0, 3), numbers(w.book.today("s")))
        w.now += 1000; val first = w.now; w.lecture("a", 1, resets = mapOf(Deck.Quiz to listOf(first))); w.now += 1000; assertEquals(listOf(1, 6, 0, 0, 5), numbers(w.book.today("s")), "Only the quiz begins again"); assertEquals(0, w.book.today("s", Deck.Quiz).done); assertEquals(1, w.book.today("s", Deck.Cards).done)
        w.answer(ids[0], Outcome.Right); assertEquals(listOf(2, 6, 0, 0, 4), numbers(w.book.today("s"))); w.now += 1000
        w.lecture("a", 1, resets = mapOf(Deck.Quiz to listOf(first, w.now), Deck.Cards to listOf(w.now))); w.now += 1000; assertEquals(listOf(0, 6, 0, 0, 6), numbers(w.book.today("s")))
        w.lecture("a", 1); assertEquals(3, w.book.today("s").done, "Undo brings everything back")
        // What was learned long ago and is not due is in today's list after it was reset.
        val l = World(at("Thu", "10:00")); l.lecture("a", 1); l.items("a", 2); for (i in l.items.keys) l.answers += i to PastAnswer(at("Mon"), 60, Outcome.Easy); assertEquals(0, l.book.today("s").all); l.lecture("a", 1, resets = Deck.entries.associateWith { listOf(l.now) }); l.now += 1000; assertEquals(listOf(0, 2, 0, 0, 2), numbers(l.book.today("s")))
    }

    @Test fun `TODAY-3 what was practiced before the lecture was started is part of its list`() {
        // Imported and practiced from the lecture, and only then put into Study.
        val made = at("Fri", "18:42"); val w = World(made); w.lecture("a", null, on = false); w.items("a", 95, made); val ids = w.items.keys.toList(); w.answer(ids[0], Outcome.Right); w.answer(ids[2], Outcome.Right)
        w.now += 1_000_000; val queued = w.now; w.lecture("a", null, queued); w.now += 1000; assertEquals(95, w.book.today("s").all); assertEquals(2, w.book.today("s").done)
        w.now += 1000; val started = w.now; w.lecture("a", started, queued); w.now += 1; var t = w.book.today("s"); assertEquals(95, t.all); assertEquals(2, t.done); assertEquals(0, t.extra)
        w.answer(ids[4], Outcome.Wrong); w.answer(ids[4], Outcome.Right); t = w.book.today("s"); assertEquals(3, t.done); assertEquals(95, t.all)
        w.now += 1000; w.lecture("a", started, queued, resets = Deck.entries.associateWith { listOf(w.now) }); w.now += 1000; t = w.book.today("s"); assertEquals(0, t.done); assertEquals(95, t.all); assertEquals(0, t.extra); assertEquals(95, t.left.size)
    }

    @Test fun `TODAY-3 today's percentage never goes down, whatever the user does except a reset`() {
        for (seed in 0 until 3000) {
            val r = kotlin.random.Random(seed); val w = World(at("Wed", "09:00")); val yesterday = at("Mon", "09:00")
            w.lecture("a", 1); w.items("a", r.nextInt(1, 9)); if (r.nextBoolean()) { w.lecture("b", if (r.nextBoolean()) 1 else null); w.items("b", r.nextInt(1, 6)) }
            for (i in w.items.keys) if (r.nextBoolean()) w.answers += i to PastAnswer(yesterday + r.nextLong(1000), 60, Outcome.entries[r.nextInt(1, 5)])
            var before = w.book.today("s"); val log = ArrayList<String>()
            repeat(40) {
                w.now += 60_000; var reset = false; val id = w.items.keys.random(r); val i = w.items.getValue(id); val l = w.lectures.getValue(i.lecture)
                when (r.nextInt(10)) {
                    in 0..3 -> { if (l.inQueue && !w.book.isStarted(l) || !i.isShown) return@repeat; /* As the app does with the first answer. */ if (l.inQueue && l.startedMs == null) w.lecture(l.id, w.now, l.queuedMs, true, l.resets); w.answer(id, Outcome.entries[r.nextInt(1, 5)]); log += "answer $id ${w.answers.last().second.outcome}" }
                    4 -> { w.change(id, false); log += "delete $id" }
                    5 -> if (!i.isShown) { w.change(id, true, w.now); log += "restore $id" }
                    6 -> { w.items(i.lecture, 2, w.now); log += "import ${i.lecture}" }
                    7 -> { w.lecture(l.id, l.startedMs, l.queuedMs, l.inQueue, l.resets + (i.deck to l.resets[i.deck].orEmpty() + w.now)); reset = true; log += "reset ${l.id} ${i.deck}" }
                    8 -> if (l.startedMs == null && l.inQueue) { w.lecture(l.id, w.now, l.queuedMs, true, l.resets); log += "start ${l.id}" }
                    else -> { w.lecture(l.id, l.startedMs ?: 1, w.now, !l.inQueue, l.resets); log += (if (l.inQueue) "remove " else "put back ") + l.id }
                }
                w.now += 1; val t = w.book.today("s")
                // While there is nothing at all, there is no percentage that could go down. A reset begins again (RESET-1).
                if (!reset && before.all > 0 && t.all > 0) assertTrue(t.done * before.all >= before.done * t.all, "seed $seed: ${before.done}/${before.all} became ${t.done}/${t.all} after ${log.takeLast(6)}")
                before = t
            }
        }
    }

    @Test fun `PROG-3 PROG-4 a subject counts started and finished lectures, not removed ones`() {
        val w = World(at("Wed", "10:00")); w.lecture("a", 1); w.items("a", 2); w.lecture("b", null); w.items("b", 2); w.lecture("gone", 1, on = false); w.items("gone", 2); w.lecture("done", 1, on = false, finished = true); w.items("done", 2)
        for (i in w.items.keys.filter { !it.startsWith("b") }) w.answers += i to right(at("Mon")); val s = w.book.ofSubject("s"); assertEquals(Share(4, 4), s.known); assertEquals(Share(4, 4), s.knownBefore)
        w.now += 1000; w.lecture("b", w.now); w.now += 1000; assertEquals(Share(4, 6), w.book.ofSubject("s").known); assertEquals(100, w.book.ofSubject("s").knownBefore.percent); assertEquals(listOf("b"), w.book.startedSince("s").map { it.id }); assertEquals(Share(2, 2), w.book.ofLecture("gone").known)
        // Since Monday morning, everything is new.
        assertEquals(0, w.book.ofSubject("s", w.book.monday).knownBefore.part)
    }

    @Test fun `QUEUE-6 QUEUE-7 QUEUE-9 the next lecture is offered at 80 percent and after two days`() {
        val w = World(at("Mon", "10:00")); w.lecture("a", 1); w.items("a", 5); w.lecture("b", null); w.lecture("c", null); val a = w.items.keys.toList()
        for (i in a.take(4)) w.answer(i, Outcome.Right); assertNull(w.book.offer("s", 80), "Only one day"); w.now = at("Tue", "10:00"); assertNull(w.book.offer("s", 80)); w.answer(a[4], Outcome.Wrong)
        assertEquals("b", w.book.offer("s", 80)!!.first.id); assertEquals("a", w.book.offer("s", 80)!!.second.id); assertNull(w.book.offer("s", 90)); assertEquals(2, w.book.waiting("s", 80)); assertEquals(0, w.book.waiting("s", 90))
        assertFalse(w.book.isLearned(w.lectures.getValue("a"))); for (i in a) w.answer(i, Outcome.Easy); w.now = at("Thu", "10:00"); for (i in a) w.answer(i, Outcome.Easy); assertTrue(w.book.isLearned(w.lectures.getValue("a"))); assertFalse(w.book.isLearned(w.lectures.getValue("b")), "Without questions nothing is learned")
        // A new lecture that was just started is the last one now.
        w.lecture("b", w.now); w.items("b", 1); assertNull(w.book.offer("s", 80))
    }

    @Test fun `SES-5 MAKE-7 RESET-1 what is due in a lecture, weak topics, and starting again`() {
        val w = World(at("Mon", "10:00")); w.lecture("a", null, on = false); w.items("a", 6); val ids = w.items.keys.toList(); assertEquals(3, w.book.due("a", Deck.Quiz).size); assertEquals(emptyList(), w.book.weakTopics("a"))
        w.answer(ids[0], Outcome.Wrong); w.answer(ids[1], Outcome.Right); w.answer(ids[4], Outcome.Right); assertEquals(listOf("topic 0"), w.book.weakTopics("a"), "Topic 1 is known, topic 2 was never asked"); assertEquals(emptyList(), w.book.weakTopics("a", 0)); assertEquals(2, w.book.due("a", Deck.Quiz).size, "One is done, one was wrong once")
        w.now += 1000; w.lecture("a", null, on = false, resets = mapOf(Deck.Quiz to listOf(w.now))); w.now += 1000; assertEquals(3, w.book.due("a", Deck.Quiz).size); assertEquals(Share(1, 6), w.book.ofLecture("a").known, "The cards keep theirs")
    }

    // ---- a session

    @Test fun `SES-1 due items come first, the oldest at the beginning, then new ones by lecture`() {
        val w = World(at("Fri", "10:00")); w.lecture("a", 1); w.lecture("b", 1); w.items("b", 6); w.items("a", 9); val a = w.items.keys.filter { it.startsWith("a") }
        for ((i, id) in a.withIndex()) if (i < 6) w.answers += id to PastAnswer(at(if (i < 3) "Tue" else "Mon"), 60, if (i % 3 == 0) Outcome.Wrong else Outcome.Right); val want = listOf(setOf(a[3]), setOf(a[0], a[4], a[5]), setOf(a[1], a[2]), a.drop(6).toSet(), w.items.keys.filter { it.startsWith("b") }.toSet())
        val orders = (0 until 20).map { w.book.inOrder(w.items.keys, kotlin.random.Random(it)) }; for (o in orders) { var at = 0; for (g in want) { assertEquals(g, o.subList(at, at + g.size).toSet()); at += g.size }; assertEquals(15, at) }; assertTrue(orders.toSet().size > 10, "Shuffled")
    }

    @Test fun `SES-3 a wrong item goes to the end until it is right, and after three misses it leaves`() {
        val s = Session(listOf("a", "b", "c")); s.answered(false); assertEquals("b", s.current); s.answered(true); s.answered(true); assertEquals("a", s.current); assertEquals(2, s.done); assertTrue(s.comesAgain); s.answered(false); assertFalse(s.comesAgain); s.answered(false); assertNull(s.current); assertEquals(3, s.done); assertEquals(2, s.atOnce)
        val t = Session(listOf("a", "b"), mapOf("a" to 2)); s.answered(true); assertFalse(t.comesAgain); t.answered(false); assertEquals("b", t.current); t.remove("b"); assertNull(t.current); assertEquals(2, t.done)
    }

    @Test fun `SES-2 steps never start in the right order`() { val r = kotlin.random.Random(1); repeat(2000) { val n = r.nextInt(2, 9); val s = Shuffle.wrong(n, r); assertNotEquals((0 until n).toList(), s); assertEquals((0 until n).toSet(), s.toSet()) } }

    @Test fun `GOAL-2 GOAL-3 GOAL-4 the clock stops after a minute without input and at once in the background`() {
        val all = ArrayList<Triple<String, Long, Long>>(); val c = StudyClock { l, a, b -> all += Triple(l, a, b) }; fun sum(l: String) = all.filter { it.first == l }.sumOf { it.third - it.second }
        c.input(5); assertFalse(c.isRunning, "Nothing is on the screen"); c.show("a", 1000); c.input(31_000); for (t in 32_000L..200_000L step 1000) c.tick(t); assertEquals(90_000, sum("a"), "30 seconds, and one minute more"); assertFalse(c.isRunning); assertEquals(0, c.open(200_000))
        c.input(300_000); c.input(330_000); assertEquals(30_000, c.open(330_000)); c.show("b", 340_000); assertEquals(130_000, sum("a")); c.input(345_000); c.away(350_000); assertEquals(10_000, sum("b")); c.input(360_000); c.tick(365_000); assertFalse(c.isRunning); c.back(400_000); c.stop(405_000); assertEquals(15_000, sum("b"))
        // Long work is saved in pieces, without gaps.
        all.clear(); c.show("a", 1_000_000); for (t in 1_000_000L..1_600_000L step 5000) c.input(t); c.stop(1_600_000); assertEquals(600_000, sum("a")); assertTrue(all.size in 4..6); assertTrue(all.zipWithNext().all { (x, y) -> x.third == y.second })
        // The clock of the device was set back.
        all.clear(); c.show("a", 2_000_000); c.input(1_000_000); c.input(1_010_000); c.stop(1_020_000); assertEquals(20_000, sum("a"))
    }
}
