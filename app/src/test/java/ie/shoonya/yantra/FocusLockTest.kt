package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.FocusSessionEntity
import ie.shoonya.yantra.data.workspace.FocusLog
import ie.shoonya.yantra.domain.FocusLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.boolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * One clock across devices: which line of the log is a session's, and when another device's open
 * session stops you starting one here. Against `conformance/focus/lock.json`, which the web reads
 * too — the laptop and the phone must agree on both, or one would show a clock the other ended.
 */
class FocusLockTest {
    private val fixture = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
        .map { File(it, "conformance/focus/lock.json") }
        .first { it.exists() }
        .let { Json.parseToJsonElement(it.readText()).jsonObject }

    @Test fun `collapses the log the way the fixture says`() {
        for (case in fixture.getValue("collapse").jsonArray) {
            val o = case.jsonObject
            val lines = o.getValue("lines").jsonArray.map { it.jsonPrimitive.content }
            val expect = o.getValue("expect").jsonArray.map { it.jsonPrimitive.content }
            assertEquals(o.getValue("name").jsonPrimitive.content, expect, FocusLog.collapseLines(lines))
            // Order-free for the ends: reversed input lands on the same lines (ids may reorder).
            assertEquals(expect.toSet().filter { FocusLog.endedAt(it) != null }.toSet(),
                FocusLog.collapseLines(lines.reversed()).filter { FocusLog.endedAt(it) != null }.toSet())
        }
    }

    @Test fun `the lock goes stale and credits by the fixture`() {
        val lock = fixture.getValue("lock").jsonObject
        assertEquals(FocusLock.GRACE_MS, lock.getValue("graceMs").jsonPrimitive.long)
        assertEquals(FocusLock.OPEN_STALE_MS, lock.getValue("openStaleMs").jsonPrimitive.long)
        for (case in lock.getValue("cases").jsonArray) {
            val o = case.jsonObject
            val name = o.getValue("name").jsonPrimitive.content
            val s = session("x", started = o.getValue("startedMs").jsonPrimitive.long, planned = o.getValue("plannedSecs").jsonPrimitive.int)
            val now = o.getValue("now").jsonPrimitive.long
            assertEquals(name, o.getValue("stale").jsonPrimitive.boolean, FocusLock.isStale(s, now))
            assertEquals(name, o.getValue("credit").jsonPrimitive.int, FocusLock.credit(s, now))
        }
    }

    private fun session(id: String, started: Long = 0, planned: Int = 0, by: String? = "me", ended: Long? = null) =
        FocusSessionEntity(id = id, nodeId = "n", startedAt = started, endedAt = ended, plannedSecs = planned, by = by, createdAt = started, updatedAt = started)

    private val mine: (FocusSessionEntity) -> Boolean = { it.by == null || it.by == "me" }

    @Test fun `your open session on another device locks`() {
        val other = session("there", started = 1_000)
        assertEquals(other, FocusLock.elsewhere(listOf(other), hereId = null, isMine = mine, now = 60_000))
    }

    @Test fun `this device's own session does not lock it`() {
        val here = session("here", started = 1_000)
        assertNull(FocusLock.elsewhere(listOf(here), hereId = "here", isMine = mine, now = 60_000))
    }

    @Test fun `a teammate's clock is theirs`() {
        val theirs = session("t", started = 1_000, by = "someone")
        assertNull(FocusLock.elsewhere(listOf(theirs), hereId = null, isMine = mine, now = 60_000))
    }

    @Test fun `a stale session does not lock, a closed one never does`() {
        val stale = session("old", started = 0, planned = 1500)
        val closed = session("done", started = 0, ended = 30_000)
        assertNull(FocusLock.elsewhere(listOf(stale, closed), hereId = null, isMine = mine, now = 1500_000 + FocusLock.GRACE_MS + 1))
    }

    @Test fun `the newest of two open sessions is the one named`() {
        val a = session("a", started = 1_000)
        val b = session("b", started = 5_000)
        assertEquals(b, FocusLock.elsewhere(listOf(a, b), hereId = null, isMine = mine, now = 60_000))
    }

    @Test fun `the reader keeps the earliest end for entities too`() {
        val start = session("a", started = 0)
        val late = start.copy(endedAt = 900_000)
        val early = start.copy(endedAt = 300_000)
        assertEquals(listOf(early), FocusLog.collapse(listOf(late, start, early), { it.id }, { it.endedAt }))
        assertEquals(listOf(early), FocusLog.collapse(listOf(early, late), { it.id }, { it.endedAt }))
    }

    @Test fun `the device it ran on is the tenth field, kept to one line`() {
        val s = FocusSessionEntity(
            id = "d", nodeId = "n", startedAt = 1_000, plannedSecs = 0, by = null,
            device = "Galaxy\tS24\n", createdAt = 1_000, updatedAt = 1_000,
        )
        assertEquals("d\tn\t1000\t\t0\t\t1\tran_out\t\tGalaxy S24", ie.shoonya.yantra.data.workspace.WorkspaceReconciler.sessionLine(s))
        assertEquals("d\tn\t1000\t\t0\t\t1\tran_out", ie.shoonya.yantra.data.workspace.WorkspaceReconciler.sessionLine(s.copy(device = null)))
    }
}
