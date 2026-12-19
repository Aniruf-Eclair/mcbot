package mcbot.common.compat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;

import static org.junit.Assert.*;

public class ToolArgumentCorrectionTest {
    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static JsonObject normalized(JsonObject schema, String raw) {
        return JsonCompatibility.ARGUMENTS.normalize(schema, json(raw), IllegalArgumentException::new, ignored -> {})
                .getAsJsonObject();
    }

    @Test public void onlyUniqueSpellingCanRenameAnArgumentIncludingNestedFields() {
        var schema = json("""
                {"type":"object","properties":{"enabled":{"type":"boolean"},
                    "inner":{"type":"object","properties":{"level":{"type":"integer"}},
                      "required":["level"],"additionalProperties":false}}}
                """);
        var args = normalized(schema, """
                {"unrelated":true,"inner":{"amount":"12"}}
                """);
        assertTrue(args.has("unrelated"));
        assertFalse(args.has("enabled"));
        assertFalse(args.getAsJsonObject("inner").has("level"));
        assertFalse(ToolArgumentCorrection.accepts(schema, args));
        var repaired = normalized(schema, """
                {"enabeld":"yes","inner":"{\\"leevl\\":\\"12\\"}"}
                """);
        assertTrue(ToolArgumentCorrection.accepts(schema, repaired));
        assertTrue(repaired.get("enabled").getAsBoolean());
        assertEquals(12, repaired.getAsJsonObject("inner").get("level").getAsInt());
    }

    @Test public void ambiguousNamesCollisionsAndInvalidScalarsDoNotPass() {
        var schema = json("""
                {"properties":{"enabled":{"type":"boolean"},"target":{"type":"string"},
                   "targets":{"type":"string"},"count":{"type":"integer","minimum":1,"maximum":10}},
                   "required":["enabled"]}
                """);
        for (var raw : new String[]{"{}", "{\"enabled\":null}", "{\"enabled\":\"\"}", "{\"enabled\":\"nil\"}",
                "{\"enabled\":\"null\"}", "{\"enabled\":true,\"target\":42}", "{\"enabled\":true,\"count\":11}",
                "{\"enabled\":true,\"count\":false}", "{\"enabled\":true,\"count\":\"2.5\"}",
                "{\"enabled\":true,\"targets\":\"a\",\"targtes\":\"b\"}",
                "{\"enabled\":true,\"targett\":\"a\"}", "{\"enabld\":true,\"enabeld\":false}"}) {
            assertFalse(raw, ToolArgumentCorrection.accepts(schema, normalized(schema, raw)));
        }
        assertTrue(ToolArgumentCorrection.accepts(schema, normalized(schema, "{\"enabled\":\"off\",\"count\":\"4\"}")));
    }

    @Test public void enumCorrectionsAreUniqueAndLongIdentifiersRemainDistinct() {
        var schema = json("""
                {"properties":{"mode":{"type":"string","enum":["Fast","fast","cast"]},
                               "id":{"const":9007199254740992}}}
                """);
        assertTrue(ToolArgumentCorrection.accepts(schema, normalized(schema, "{\"mode\":\"fast\"}")));
        assertTrue(ToolArgumentCorrection.accepts(schema, normalized(schema, "{\"mode\":\"cas\"}")));
        assertFalse(ToolArgumentCorrection.accepts(schema, normalized(schema, "{\"mode\":\"FAST\"}")));
        assertFalse(ToolArgumentCorrection.accepts(schema, normalized(schema, "{\"mode\":\"last\"}")));
        assertFalse(ToolArgumentCorrection.accepts(schema, json("{\"id\":9007199254740993}")));
        assertTrue(ToolArgumentCorrection.accepts(schema, json("{\"id\":9007199254740992}")));
    }

    @Test public void nestedConstraintsApplyBeforeBinding() {
        var schema = json("""
                {"properties":{"names":{"type":"array","minItems":1,"items":{"type":"object",
                  "properties":{"name":{"oneOf":[{"pattern":"^a","minLength":2},{"const":"x"}]}},
                  "required":["name"],"additionalProperties":false}}}}
                """);
        assertTrue(ToolArgumentCorrection.accepts(schema, json("{\"names\":[{\"name\":\"apple\"}]}")));
        assertFalse(ToolArgumentCorrection.accepts(schema, json("{\"names\":[]}")));
        assertFalse(ToolArgumentCorrection.accepts(schema, json("{\"names\":[{\"name\":\"a\"}]}")));
        assertFalse(ToolArgumentCorrection.accepts(schema, json("{\"names\":[{}]}")));
        assertFalse(ToolArgumentCorrection.accepts(schema, json("{\"names\":[{\"name\":\"x\",\"extra\":0}]}")));
    }
}
