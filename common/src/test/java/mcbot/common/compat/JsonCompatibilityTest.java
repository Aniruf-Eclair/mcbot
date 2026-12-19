package mcbot.common.compat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class JsonCompatibilityTest {
    @Test
    public void nameMatcherFindsSingleEditToolName() {
        var match = JsonCompatibility.NAMES.match("prevew", List.of("preview", "other"), s -> s, NameMatchKind.TOOL);
        assertEquals(1, match.candidates().size());
        assertEquals("preview", match.candidates().get(0));
    }

    @Test
    public void argumentNormalizerFuzzyRenamesFieldAndCoercesBoolean() {
        var schema = JsonParser.parseString("""
            {"type":"object","properties":{
              "enabled":{"type":"boolean"}
            }}""").getAsJsonObject();
        var args = JsonParser.parseString("{\"enabeld\":\"yes\"}").getAsJsonObject();
        var notes = new ArrayList<String>();
        var normalized = JsonCompatibility.ARGUMENTS.normalize(schema, args, IllegalArgumentException::new, notes::add)
            .getAsJsonObject();
        assertTrue(normalized.get("enabled").getAsBoolean());
        assertFalse(notes.isEmpty());
    }

    @Test
    public void argumentNormalizerCoercesEnumSpelling() {
        var schema = JsonParser.parseString("""
            {"type":"object","properties":{
              "mode":{"type":"string","enum":["fast","slow"]}
            }}""").getAsJsonObject();
        var args = JsonParser.parseString("{\"mode\":\"fas\"}").getAsJsonObject();
        var out = JsonCompatibility.ARGUMENTS.normalize(schema, args, IllegalArgumentException::new, p -> {})
            .getAsJsonObject();
        assertEquals("fast", out.get("mode").getAsString());
    }

    @Test
    public void toolEnvelopesStayStrictOutsideStringifiedArguments() {
        var parsed = ToolJson.readObject("{\"n\":1.25E-7,\"s\":\"\\tTRUE,}\"}", IllegalArgumentException::new);
        assertEquals("1.25E-7", parsed.get("n").getAsString());
        assertEquals("\tTRUE,}", parsed.get("s").getAsString());
        for (String invalid : List.of("{\"x\":TRUE}", "{\"x\":tRuE}", "{\"x\":1,}", "{\"x\":\"\\'\"}",
                "{\"x\":\"line\nbreak\"}", "{\"x\":null,\"x\":false}", "{} {}")) {
            assertThrows(IllegalArgumentException.class, () -> ToolJson.readObject(invalid, IllegalArgumentException::new));
        }
    }

    @Test
    public void stringAlternativesKeepTextEvenWhenItLooksLikeEncodedJson() {
        var schema = JsonParser.parseString("""
                {"type":"object","properties":{"text":{"anyOf":[{"type":"string"},{"type":"object"}]},
                "items":{"type":"array","items":{"type":"object"}}}}""").getAsJsonObject();
        var args = new JsonObject();
        String text = "{\"x\":1,}";
        args.addProperty("text", text);
        args.addProperty("items", "[\"{\\\"x\\\":1,}\",]");
        var normalized = StructuredArguments.normalize(schema, args, IllegalArgumentException::new);
        assertEquals(text, normalized.get("text").getAsString());
        assertEquals(1, normalized.getAsJsonArray("items").get(0).getAsJsonObject().get("x").getAsInt());
        assertTrue(args.get("items").isJsonPrimitive());
    }
}