package fi.vladi.mynest;

import org.junit.Test;
import static org.junit.Assert.*;

public class InterstitialWindowTest {
    @Test public void showsAtMostTwiceInRollingHalfHour() {
        assertTrue(InterstitialWindow.allows(1, -1, -1));
        assertFalse(InterstitialWindow.allows(600_000, 1, -1));
        assertTrue(InterstitialWindow.allows(600_001, 1, -1));
        assertFalse(InterstitialWindow.allows(1_800_000, 600_001, 1));
        assertTrue(InterstitialWindow.allows(1_800_001, 600_001, 1));
        assertFalse(InterstitialWindow.allows(0, 600_001, 1));
    }
    @Test public void needsFreshCompletionAtEachTransition() {
        InterstitialWindow gate = new InterstitialWindow();
        assertFalse(gate.transition(10, -1, -1)); // startup/navigation alone
        gate.completed();
        assertFalse(gate.transition(10, -1, -1));
        gate.completed();
        assertTrue(gate.transition(10, -1, -1));
        assertFalse(gate.transition(10, -1, -1)); // duplicate tap, failed/not ready does not queue a show
        gate.completed();
        assertTrue(gate.transition(11, -1, -1)); // failed SDK show did not consume budget
        gate.reset(); // only an actual display or disabled ads resets actions
        gate.completed();
        assertFalse(gate.transition(600_011, 11, -1));
        gate.completed();
        assertTrue(gate.transition(600_011, 11, -1));

        InterstitialWindow restarted = new InterstitialWindow();
        restarted.completed();
        restarted.completed();
        assertFalse(restarted.transition(1_800_010, 600_011, 11));
        restarted.completed();
        assertTrue(restarted.transition(1_800_011, 600_011, 11));
    }
}
