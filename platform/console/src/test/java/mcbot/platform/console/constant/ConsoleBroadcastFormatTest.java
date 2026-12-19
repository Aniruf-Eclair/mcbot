package mcbot.platform.console.constant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ConsoleBroadcastFormatTest {

    @Test
    public void rgbConstants_matchVanillaAndCustomBodyTints() {
        assertEquals(0xFFFFFF, ConsoleBroadcastFormat.LOG_BODY_RGB);
        assertEquals(0xFFFF55, ConsoleBroadcastFormat.WARN_LABEL_RGB);
        assertEquals(0xFFFFAA, ConsoleBroadcastFormat.WARN_BODY_RGB);
        assertEquals(0xFF5555, ConsoleBroadcastFormat.ERROR_LABEL_RGB);
        assertEquals(0xFFAAAA, ConsoleBroadcastFormat.ERROR_BODY_RGB);
    }

    @Test
    public void labelConstants_matchFormattedPrefixes() {
        assertEquals("[WARN] ", ConsoleBroadcastFormat.WARN_LABEL);
        assertEquals("[ERROR] ", ConsoleBroadcastFormat.ERROR_LABEL);
    }

    @Test
    public void formattedLog_returnsBodyOnly() {
        assertEquals("hello", ConsoleBroadcastFormat.formattedLog("hello"));
    }

    @Test
    public void formattedWarn_includesWarnLabel() {
        assertEquals("[WARN] watch out", ConsoleBroadcastFormat.formattedWarn("watch out"));
    }

    @Test
    public void formattedError_includesErrorLabel() {
        assertEquals("[ERROR] failed", ConsoleBroadcastFormat.formattedError("failed"));
    }
}