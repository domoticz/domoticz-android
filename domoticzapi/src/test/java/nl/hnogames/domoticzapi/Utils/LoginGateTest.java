package nl.hnogames.domoticzapi.Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LoginGateTest {
    @Test
    public void aWaiterWhichThrowsLeavesNobodyWaiting() {
        int[] told = new int[1];
        assertTrue(LoginGate.enter("gate", (needsCode, error) -> {
            throw new IllegalStateException("first");
        }));
        LoginGate.enter("gate", (needsCode, error) -> told[0]++);
        try {
            LoginGate.release("gate", false, null);
            fail("the failure is swallowed");
        } catch (IllegalStateException expected) {
            assertEquals("first", expected.getMessage());
        }
        assertEquals(1, told[0]);
    }
}
