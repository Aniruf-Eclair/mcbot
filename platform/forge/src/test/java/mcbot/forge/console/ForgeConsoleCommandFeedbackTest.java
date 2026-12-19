package mcbot.forge.console;

import net.minecraft.network.chat.Component;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ForgeConsoleCommandFeedbackTest {

    @Test
    public void source_sendSystemMessage_appendsPlainText() {
        ForgeConsoleCommandFeedback feedback = new ForgeConsoleCommandFeedback();
        feedback.source().sendSystemMessage(Component.literal("hello"));
        assertEquals(1, feedback.lines().size());
        assertEquals("hello", feedback.lines().get(0));
    }

    @Test
    public void brigadierConsumer_recordsSuccessFlag() {
        ForgeConsoleCommandFeedback feedback = new ForgeConsoleCommandFeedback();
        feedback.brigadierConsumer().onCommandComplete(null, false, 0);
        assertFalse(feedback.brigadierSucceeded());
        assertFalse(feedback.commandSucceeded(1));
    }

    @Test
    public void commandSucceeded_requiresPositiveReturnAndBrigadier() {
        ForgeConsoleCommandFeedback feedback = new ForgeConsoleCommandFeedback();
        assertTrue(feedback.commandSucceeded(1));
        assertFalse(feedback.commandSucceeded(0));
    }
}