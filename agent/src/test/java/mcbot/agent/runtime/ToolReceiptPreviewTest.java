package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import com.google.gson.JsonParser;
import org.junit.Test;

public class ToolReceiptPreviewTest extends AgentTest {
    @Test public void budgetKeepsCorrectionAndAppliedArgumentsWithoutTheLargePayload() {
        String raw = """
                {"issues":[{"field":"sections","reason":"MISSING","input":"PRIVATE"}],
                 "applied":{"sections":["body","nearby","visible"],"radius":12},
                 "payload":"%s"}
                """.formatted("x".repeat(10_000));
        String text = ToolReceiptPreview.fit(raw, 8192, value -> value.length() <= 180);
        var preview = JsonParser.parseString(text).getAsJsonObject();
        assertTrue(preview.get("truncated").getAsBoolean());
        assertEquals(JsonParser.parseString(raw).getAsJsonObject().get("applied"), preview.get("applied"));
        assertEquals(JsonParser.parseString("""
                [{"field":"sections","reason":"MISSING"}]
                """), preview.get("issues"));
        assertFalse(text.contains("PRIVATE"));
        assertTrue(text.length() <= 180);
        assertEquals(text, ToolReceiptPreview.fit(text, 180, value -> true));
        assertEquals("{\"truncated\":true}", ToolReceiptPreview.fit(raw, 40, value -> true));
    }

    @Test public void neverProjectsUnboundedArgumentsOrNestedIssueDetails() {
        String raw = """
                {"issues":[{"field":{"raw":"PRIVATE"},"reason":"PRIVATE"},{"field":"size","reason":"CORRECTED"}],
                 "applied":{"size":2,"input":{"text":"PRIVATE"}},"payload":"%s"}
                """.formatted("x".repeat(5000));
        String preview = ToolReceiptPreview.fit(raw, 128, value -> true);
        assertTrue(preview.contains("CORRECTED"));
        assertFalse(preview.contains("PRIVATE") || preview.contains("applied"));
    }
}
