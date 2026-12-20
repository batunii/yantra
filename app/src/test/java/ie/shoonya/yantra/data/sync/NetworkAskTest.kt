package ie.shoonya.yantra.data.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkAskTest {
    private var t = 0L
    private fun activity() = NetworkActivity(askWindowNanos = 10, now = { t })

    @Test fun workTheAppStartsIsNotAsked() = runBlocking {
        val n = activity()
        n.during(NetworkWords.SYNCING) { assertFalse(n.asked.value) }
    }

    @Test fun anAskCoversSeveralStepsInARow() = runBlocking {
        val n = activity()
        n.markAsked()
        // A token check, idle, then the sync: one ask.
        n.during(NetworkWords.CHECKING) { assertTrue(n.asked.value) }
        t += 3
        n.during(NetworkWords.SYNCING) {
            assertTrue(n.asked.value)
            n.during(NetworkWords.RENEWING) { assertTrue(n.asked.value) }
        }
    }

    @Test fun workAfterTheWindowIsTheAppsOwnAgain() = runBlocking {
        val n = activity()
        n.markAsked()
        n.during(NetworkWords.SYNCING) { t += 20 }
        assertFalse(n.asked.value)
        n.during(NetworkWords.SYNCING) { assertFalse(n.asked.value) }
    }

    @Test fun anAskThatNeverReachedTheNetworkLapses() = runBlocking {
        val n = activity()
        n.markAsked()
        t += 20
        n.enter(NetworkWords.SYNCING)
        assertFalse(n.asked.value)
        n.leave()
    }
}
