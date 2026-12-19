package mcbot.log.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PublicLogLineFormatTest {
    @Test
    public void successLine_usesPrefix() {
        assertEquals("› move", PublicLogLineFormat.successLine("move"));
    }

    @Test
    public void failureLine_includesReason() {
        assertEquals("› attack: timeout", PublicLogLineFormat.failureLine("attack", "timeout"));
    }

    @Test
    public void truncate_capsLength() {
        String longName = "x".repeat(PublicLogLineFormat.MAX_LINE_CHARS);
        String line = PublicLogLineFormat.successLine(longName);
        assertTrue(line.length() <= PublicLogLineFormat.MAX_LINE_CHARS);
        assertTrue(line.endsWith("…"));
    }
}