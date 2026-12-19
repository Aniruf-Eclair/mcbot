package mcbot.agent.compat;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class AgentArgumentCompatTest extends AgentTest {
    @Test
    public void mapsPositionalKeysBySchemaPropertyOrder() {
        var properties = new LinkedHashMap<String, Object>();
        properties.put("first_field", Map.of("type", "string"));
        properties.put("second_field", Map.of("type", "integer"));
        properties.put("third_flag", Map.of("type", "boolean"));
        var schema = Map.<String, Object>of("type", "object", "properties", properties);

        var mapped = AgentArgumentCompat.normalize(
                Map.of("arg0", "alpha", "arg1", 2, "Arg2", true), schema);

        assertEquals(Map.of("first_field", "alpha", "second_field", 2, "third_flag", true), mapped);
    }

    @Test
    public void mapsLogStyleArgsWhenPropertyOrderMatchesController() {
        var properties = new LinkedHashMap<String, Object>();
        properties.put("sections", Map.of("type", "array"));
        properties.put("radius", Map.of("type", "number"));
        properties.put("direction", Map.of("type", "string"));
        properties.put("x", Map.of("type", "number"));
        properties.put("y", Map.of("type", "number"));
        properties.put("z", Map.of("type", "number"));
        var schema = Map.<String, Object>of("type", "object", "properties", properties);

        var mapped = AgentArgumentCompat.normalize(Map.of(
                "arg0", List.of("nearby", "visible"),
                "arg1", 12,
                "arg2", "forward",
                "arg3", 23,
                "arg4", 109,
                "arg5", 1), schema);

        assertEquals(Map.of(
                "sections", List.of("nearby", "visible"),
                "radius", 12,
                "direction", "forward",
                "x", 23,
                "y", 109,
                "z", 1), mapped);
    }

    @Test
    public void leavesArgumentsUnchangedWhenSchemaFieldPresent() {
        var properties = new LinkedHashMap<String, Object>();
        properties.put("sections", Map.of("type", "array"));
        properties.put("radius", Map.of("type", "number"));
        var schema = Map.<String, Object>of("type", "object", "properties", properties);

        var original = Map.of("sections", List.of("body"), "arg1", 8);
        assertSame(original, AgentArgumentCompat.normalize(original, schema));
    }

    @Test
    public void leavesArgumentsUnchangedForUnknownKeys() {
        var properties = new LinkedHashMap<String, Object>();
        properties.put("alpha", Map.of("type", "string"));
        var schema = Map.<String, Object>of("type", "object", "properties", properties);

        Map<String, Object> original = Map.of("arg0", "x", "extra", 1);
        assertSame(original, AgentArgumentCompat.normalize(original, schema));
    }

    @Test
    public void leavesArgumentsUnchangedWhenSchemaHasNoProperties() {
        Map<String, Object> original = Map.of("arg0", "x");
        assertSame(original, AgentArgumentCompat.normalize(original, Map.<String, Object>of("type", "object")));
    }
}