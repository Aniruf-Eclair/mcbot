package mcbot.log.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import mcbot.log.broadcast.domain.PublicLogOptions;
import org.junit.After;
import org.junit.Test;

public class PublicLogSettingsTest {
    @After
    public void tearDown() {
        PublicLogSettings.reset();
    }

    @Test
    public void masterOff_isSilent() {
        PublicLogSettings.update(true, true, false);
        PublicLogSettings.update(false, true, false);
        assertFalse(PublicLogSettings.shouldEmitToolCallLine(false));
        assertFalse(PublicLogSettings.shouldEmitToolCallLine(true));
    }

    @Test
    public void masterOnBothSubsOff_isSilent() {
        PublicLogSettings.update(true, false, false);
        assertFalse(PublicLogSettings.shouldEmitToolCallLine(false));
        assertFalse(PublicLogSettings.shouldEmitToolCallLine(true));
    }

    @Test
    public void toolCallsOn_emitsSuccessAndFailure() {
        PublicLogSettings.update(true, true, false);
        assertTrue(PublicLogSettings.shouldEmitToolCallLine(false));
        assertTrue(PublicLogSettings.shouldEmitToolCallLine(true));
    }

    @Test
    public void errorsOnlyWithToolCalls_skipsSuccess() {
        PublicLogSettings.update(true, true, true);
        assertFalse(PublicLogSettings.shouldEmitToolCallLine(false));
        assertTrue(PublicLogSettings.shouldEmitToolCallLine(true));
    }

    @Test
    public void errorsOnlyWithoutToolCalls_isNoop() {
        PublicLogSettings.update(true, false, true);
        assertFalse(PublicLogSettings.shouldEmitToolCallLine(true));
    }

    @Test
    public void toolFilterAndAgentNoticesAreIndependent() {
        for (int mask = 0; mask < 16; mask++) {
            boolean enabled = (mask & 1) != 0;
            boolean errorsOnly = (mask & 2) != 0;
            boolean tools = (mask & 4) != 0;
            boolean agent = (mask & 8) != 0;
            PublicLogSettings.update(new PublicLogOptions(enabled, errorsOnly, tools, agent));

            assertEquals(enabled && tools && !errorsOnly, PublicLogSettings.shouldEmitToolCallLine(false));
            assertEquals(enabled && tools, PublicLogSettings.shouldEmitToolCallLine(true));
            assertEquals(agent, PublicLogSettings.snapshot().isAgentErrors());
        }
        PublicLogSettings.reset();
        assertEquals(new PublicLogOptions(false, false, false, false), PublicLogSettings.snapshot());
    }
}
