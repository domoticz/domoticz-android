package de.duenndns.ssl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.concurrent.thread

class QuestionTest {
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
