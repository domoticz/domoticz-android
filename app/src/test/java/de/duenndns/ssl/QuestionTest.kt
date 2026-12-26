package de.duenndns.ssl

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Executor
import kotlin.concurrent.thread

class QuestionTest {
    @get:Rule val folder = TemporaryFolder()

    /**
     * A trust manager without Android. What it posts to the main thread is handed to [main]; anything which would show a
     * dialog throws, as Android is not there.
     */
    private fun manager(main: (Runnable) -> Unit): MemorizingTrustManager {
        val dir = folder.newFolder()
        val app = object : Application() {
            override fun getDir(name: String?, mode: Int) = dir
            override fun getMainLooper() = null
            override fun getSystemService(name: String) = null
        }
        return MemorizingTrustManager(app, null).also {
            it.mainThread = Executor { task -> main(task) }
        }
    }

    @Test(timeout = 5000) fun nothingIsShownWhileTheAppIsNotInFront() {
        val manager = manager { it.run() }
        manager.setForeground { false }
        assertEquals(MTMDecision.DECISION_ABORT, manager.interact("certificate", 0))
    }

    @Test(timeout = 5000) fun aQuestionWhichEndedWithoutAnAnswerClosesItsDialog() {
        var closed = 0
        var posted = 0
        val manager = manager {
            // the first thing posted shows the dialog, which registers itself
            if (posted++ == 0) {
                assertTrue(MemorizingTrustManager.whileOpen(MemorizingTrustManager.openDecisions.keys.single()) { closed++ })
            } else it.run()
        }
        manager.answerWithinMs = 50
        assertEquals(MTMDecision.DECISION_ABORT, manager.interact("certificate", 0))
        assertEquals(1, closed)
        assertTrue(MemorizingTrustManager.openDecisions.isEmpty())
    }

    @Test(timeout = 5000) fun anAnsweredQuestionDoesNotCloseItsDialogAgain() {
        var closed = 0
        var asked = 0
        val manager = manager {
            val id = MemorizingTrustManager.openDecisions.keys.single()
            asked = id
            MemorizingTrustManager.whileOpen(id) { closed++ }
            MemorizingTrustManager.interactResult(id, MTMDecision.DECISION_ONCE)
        }
        assertEquals(MTMDecision.DECISION_ONCE, manager.interact("certificate", 0))
        assertEquals(0, closed)
        assertFalse(MemorizingTrustManager.whileOpen(asked) {})
    }

    /** Writing them out would walk the map while other connections change it. */
    @Test(timeout = 5000) fun waitingDoesNotReadTheOtherOpenQuestions() {
        val other = object : MTMDecision() {
            override fun toString(): String = throw AssertionError("read without the lock")
        }
        val id = MemorizingTrustManager.createDecisionId(other)
        val manager = manager { }
        manager.answerWithinMs = 50
        try {
            assertEquals(MTMDecision.DECISION_ABORT, manager.interact("certificate", 0))
        } finally {
            MemorizingTrustManager.openDecisions.remove(id)
        }
    }

    @Test fun theIdOfAQuestionIsNotCountedFromZero() {
        val ids = List(4) { MemorizingTrustManager.createDecisionId(MTMDecision()) }
        ids.forEach { MemorizingTrustManager.openDecisions.remove(it) }
        assertFalse(ids.contains(MTMDecision.DECISION_INVALID))
        assertEquals(4, ids.distinct().size)
        assertFalse(ids.zipWithNext().all { (a, b) -> b == a + 1 })
    }

    @Test fun nobodyIsAskedWhileTheAppIsNotInFront() {
        assertFalse(Question.mayAsk { false })
        assertTrue(Question.mayAsk { true })
        assertTrue(Question.mayAsk(null))
    }

    @Test fun theAppTellsTheTrustManagerWhetherItIsInFront() {
        val source = File("src/main/java/nl/hnogames/domoticz/app/AppController.java").readText()
        assertTrue(source.contains("certificates.setForeground(AppController::isAppInForeground);"))
    }

    @Test(timeout = 5000) fun anUnansweredQuestionIsNotWaitedForForever() {
        assertEquals(MTMDecision.DECISION_ABORT, Question.await(MTMDecision(), 50))
    }

    @Test(timeout = 5000) fun anAnswerGivenBeforeTheWaitIsNotMissed() {
        val decision = MTMDecision().apply { state = MTMDecision.DECISION_ONCE }
        assertEquals(MTMDecision.DECISION_ONCE, Question.await(decision, 60_000))
    }

    @Test(timeout = 5000) fun anAnswerWakesTheWaitingThread() {
        val decision = MTMDecision()
        val user = thread {
            Thread.sleep(50)
            synchronized(decision) {
                decision.state = MTMDecision.DECISION_ALWAYS
                (decision as Object).notify()
            }
        }
        assertEquals(MTMDecision.DECISION_ALWAYS, Question.await(decision, 60_000))
        user.join()
    }
}
