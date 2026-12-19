package mcbot.platform.console;

import java.util.List;
import mcbot.platform.console.domain.ConsoleCommandResult;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ConsoleCommandBatchTest {

    @Test
    public void parseNonBlankLines_skipsBlankAndTrims() {
        assertEquals(
                List.of("say hi", "time set day"),
                ConsoleCommandBatch.parseNonBlankLines("  say hi \n\n  time set day\r\n  "));
    }

    @Test
    public void aggregate_combinesLinesAndRequiresAllSuccess() {
        ConsoleCommandResult a = ConsoleCommandResult.ok(List.of("line-a"), true);
        ConsoleCommandResult b = ConsoleCommandResult.ok(List.of("line-b1", "line-b2"), true);
        ConsoleCommandResult c = ConsoleCommandResult.ok(List.of("fail-msg"), false);

        ConsoleCommandResult allOk = ConsoleCommandBatch.aggregate(List.of(a, b));
        assertTrue(allOk.isSuccess());
        assertEquals("line-a\nline-b1\nline-b2", allOk.getOutput());
        assertEquals(List.of("line-a", "line-b1", "line-b2"), allOk.getLines());

        ConsoleCommandResult mixed = ConsoleCommandBatch.aggregate(List.of(a, c));
        assertFalse(mixed.isSuccess());
        assertEquals("line-a\nfail-msg", mixed.getOutput());
    }
}