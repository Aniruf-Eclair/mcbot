package mcbot.mcp.dispatch;

import com.google.gson.JsonObject;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.compat.McpArgumentRecovery;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.mcp.wire.ModJson;
import org.junit.Test;

import static org.junit.Assert.*;

public class ToolCorrectionTest {
    private static final class FixtureMcpController {
        final List<String> calls = new ArrayList<>();

        @McpTool(description = "Preview")
        void preview(String targets) { calls.add("preview " + targets); }

        @McpTool(description = "Sample", agentExclude = "hidden")
        void sample(List<String> items, @Schema(defaultValue = "1") Integer count,
                    @Schema(defaultValue = "0") Integer hidden) {
            calls.add(items + " " + count + " " + hidden);
        }

        @McpTool(description = "Transfer")
        void transfer(String target) { calls.add("transfer " + target); }

        @McpTool(description = "Config")
        void configure(boolean enabled) { calls.add("configure " + enabled); }

        @McpTool(description = "Rename")
        void rename(String label) { calls.add("rename"); }

        @McpTool(description = "Tag")
        void tag(String label) { calls.add("tag"); }

        @McpTool(description = "Private target", agentExclude = "target")
        void inspect(String item, @Schema(defaultValue = "self") String target) { calls.add("inspect " + target); }

        @McpTool(description = "Review", agentExclude = "target")
        void review(String targets, @Schema(defaultValue = "self") String target) { calls.add("review " + targets); }

        @McpTool(description = "Original")
        void select(String mode) { calls.add("select " + mode); }

        @McpTool(description = "Other")
        void apply(String mode) { calls.add("apply " + mode); }
    }

    private static final class RecoverableController implements McpArgumentRecovery {
        int recoveries;
        int calls;

        @Override public void recoverArguments(JsonObject args, BiConsumer<String, String> report) {
            recoveries++;
            if (!args.has("item")) {
                args.addProperty("item", "default");
                report.accept("item", "MISSING");
            } else if (args.get("item").getAsString().equals("inject")) {
                args.addProperty("target", "unexpected");
            }
        }

        @McpTool(description = "Recoverable", agentExclude = "target")
        Map<String, String> inspect(String item, @Schema(defaultValue = "self") String target) {
            calls++;
            return Map.of("item", item);
        }
    }

    private final FixtureMcpController fixture = new FixtureMcpController();
    private final McpToolDispatcher dispatcher = new McpToolDispatcher(
            new McpToolRegistry(List.of(List.of(FixtureMcpController.class)), type -> fixture,
                    (entry, args) -> entry.invoke(args, ModJson.toMap(args)),
                    new McpToolRegistry.Bindings(List.of(), List.of(
                            new McpToolRegistry.SchemaPatch(FixtureMcpController.class, "select",
                                    schema -> schema.getAsJsonObject("properties").getAsJsonObject("mode")
                                            .add("enum", ModJson.toTree(List.of("fast")))),
                            new McpToolRegistry.SchemaPatch(FixtureMcpController.class, "apply",
                                    schema -> schema.getAsJsonObject("properties").getAsJsonObject("mode")
                                            .addProperty("const", "last"))))),
            new McpToolDispatcher.Session() {
                @Override public <T> CompletableFuture<T> submit(Supplier<T> op) {
                    return CompletableFuture.supplyAsync(op, Runnable::run);
                }

                @Override public Executor worker() { return Runnable::run; }
            });

    private JsonObject external(String name, Map<String, ?> arguments) {
        return dispatcher.call(ModJson.toTree(Map.of("arguments", arguments)).getAsJsonObject(), name, null).result();
    }

    private JsonObject model(String name, Map<String, ?> arguments) {
        return dispatcher.callModel(new ToolSelection(dispatcher.snapshot(), tool -> true), name, arguments).result();
    }

    @Test public void separatesOneVisibleNumericSiblingOnlyForAnEncodedContainer() {
        String joined = "[\"item\"]\n<parameter name=\"count\">16";
        assertFalse(model("sample", Map.of("items", joined)).has("isError"));
        assertFalse(external("sample", Map.of("items", joined + "</parameter>")).has("isError"));
        assertFalse(model("sample", Map.of("items", "[\"item\"]", "count", 3)).has("isError"));
        assertFalse(model("preview", Map.of("targets", joined)).has("isError"));
        assertEquals(List.of("[item] 16 0", "[item] 16 0", "[item] 3 0", "preview " + joined), fixture.calls);
    }

    @Test public void malformedConflictingAndHiddenSuffixesNeverExecute() {
        String joined = "[\"item\"]\n<parameter name=\"count\">16";
        for (var value : List.of(joined + " garbage", joined + "\n<parameter name=\"count\">2",
                joined.replace("count", "hidden"), joined.replace("count", "coun"),
                joined.replace("count", "look_at"), joined.replace("16", "1.5"),
                joined.replace("[\"item\"]", "[broken]"))) {
            assertTrue(value, model("sample", Map.of("items", value)).has("isError"));
        }
        assertTrue(model("sample", Map.of("items", joined, "count", 16)).has("isError"));
        assertTrue(model("sample", Map.of("items", joined, "count", 1)).has("isError"));
        assertTrue(fixture.calls.isEmpty());
    }

    @Test public void bothPathsResolveNamesAndArgumentsAndRejectUnknownKeys() {
        var corrected = Map.of("enabeld", "yes");
        assertFalse(model("configuer", corrected).has("isError"));
        assertFalse(external("configuer", corrected).has("isError"));
        for (var bad : List.of(Map.of("unrelated", true), Map.of("enabled", false, "enabeld", true))) {
            assertTrue(model("configure", bad).has("isError"));
            assertTrue(external("configure", bad).has("isError"));
        }
        assertEquals(List.of("configure true", "configure true"), fixture.calls);
    }

    @Test public void onlyTheRequestedToolCanRepairItsOwnFieldsAndSelectors() {
        assertFalse(model("preview", Map.of("target", "one")).has("isError"));
        assertFalse(external("preview", Map.of("target", "two")).has("isError"));
        assertFalse(model("select", Map.of("mode", "last")).has("isError"));
        assertFalse(external("select", Map.of("mode", "last")).has("isError"));
        assertFalse(model("select", Map.of("mode", "fas")).has("isError"));
        assertFalse(external("preview", Map.of("targets", "three")).has("isError"));
        assertEquals(List.of("preview one", "preview two", "select fast", "select fast", "select fast",
                "preview three"), fixture.calls);
    }

    @Test public void ambiguityUnknownSelectorsAndHiddenKeysDoNotExecute() {
        assertTrue(model("preview", Map.of("label", "two candidates")).has("isError"));
        assertTrue(external("preview", Map.of("label", "two candidates")).has("isError"));
        assertTrue(model("select", Map.of("mode", "unrecognized")).has("isError"));
        assertTrue(external("select", Map.of("mode", "unrecognized")).has("isError"));
        assertThrows(McpException.class, () -> model("t", Map.of("target", "unknown")));
        assertTrue(external("t", Map.of("target", "unknown")).has("isError"));
        assertTrue(model("inspect", Map.of("target", "hidden")).has("isError"));
        assertTrue(model("preview", Map.of("item", "a", "target", "hidden")).has("isError"));
        assertTrue(fixture.calls.isEmpty());
        assertTrue(external("preview", Map.of("item", "a", "target", "hidden")).get("isError").getAsBoolean());
        assertFalse(external("inspect", Map.of("item", "a", "target", "allowed")).has("isError"));
        assertEquals(List.of("inspect allowed"), fixture.calls);
    }

    @Test public void namesRequireAnExactOrUniqueSpellingAndExplicitCallsRemainIndependent() {
        for (String written : List.of(" ", "p", "prev", "view", "peview", "select_extra", "other:preview")) {
            assertThrows(McpException.class, () -> model(written, Map.of("targets", "one")));
            assertTrue(external(written, Map.of("targets", "one")).get("isError").getAsBoolean());
        }
        assertFalse(model("prevew", Map.of("targets", "two")).has("isError"));
        assertFalse(external(" PREVIEW ", Map.of("targets", "two")).has("isError"));
        assertEquals(List.of("preview two", "preview two"), fixture.calls);
    }

    @Test public void hiddenNamesCannotBeReinterpretedAsNearMatchesAfterCaseNormalization() {
        var registry = new McpToolRegistry(List.of(List.of(FixtureMcpController.class)), type -> fixture,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)), McpToolRegistry.Bindings.NONE);
        var visible = List.of(registry.find("review"));
        assertNull(registry.resolveMcpCall("PREVIEW", visible));
        assertNull(registry.resolveMcpCall("peview", visible));
        assertSame(visible.get(0), registry.resolveMcpCall("REVIEW", visible));
        for (var field : List.of("target", "TARGET", "target_", "targetz")) {
            assertTrue(model("review", Map.of(field, "one")).get("isError").getAsBoolean());
        }
        assertFalse(model("review", Map.of("TARGETS", "two")).has("isError"));
        assertEquals(List.of("review two"), fixture.calls);
    }

    @Test public void optInRecoveryCannotOverrideCatalogOrModelProjection() {
        assertTrue(model("inspect", Map.of()).get("isError").getAsBoolean());
        var previous = dispatcher.snapshot();
        var recovering = new RecoverableController();
        dispatcher.refresh(() -> new McpToolRegistry(List.of(List.of(RecoverableController.class)), type -> recovering,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)), McpToolRegistry.Bindings.NONE));
        assertThrows(McpException.class, () -> dispatcher.callModel(new ToolSelection(previous, tool -> true), "inspect", Map.of()));
        for (String field : List.of("target", "TARGET", "unrelated")) {
            assertTrue(model("inspect", Map.of(field, "hidden")).get("isError").getAsBoolean());
        }
        assertEquals(0, recovering.recoveries);
        assertTrue(model("inspect", Map.of("item", "inject")).get("isError").getAsBoolean());
        assertEquals(0, recovering.calls);
        var reply = model("inspect", Map.of());
        assertFalse(reply.has("isError"));
        String text = reply.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
        var result = ModJson.parseObject(text);
        assertEquals("default", result.get("item").getAsString());
        assertEquals(ModJson.toTree(List.of(Map.of("field", "item", "reason", "MISSING"))), result.get("issues"));
        assertEquals(1, recovering.calls);
    }

    @Test public void wrongKeysCannotBeRoutedToAnotherMatchingTool() {
        for (String name : List.of("rename", "renmae")) {
            assertTrue(model(name, Map.of("target", "x")).get("isError").getAsBoolean());
            assertTrue(external(name, Map.of("target", "x")).get("isError").getAsBoolean());
        }
        assertTrue(fixture.calls.isEmpty());
    }
}
