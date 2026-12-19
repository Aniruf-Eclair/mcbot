package mcbot.forge.ui;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class ForgeChatStatusHudTest {
    @Test public void anchorsInScaledCoordinatesAndHonorsHiddenGui() {
        for (int height : new int[]{240, 360, 720}) {
            assertEquals(height - 12, ForgeChatStatusHud.top(height, 9, false, false));
            assertEquals(height - 26, ForgeChatStatusHud.top(height, 9, true, false));
            assertEquals(-1, ForgeChatStatusHud.top(height, 9, false, true));
            assertEquals(-1, ForgeChatStatusHud.top(height, 9, true, true));
        }
    }
}
