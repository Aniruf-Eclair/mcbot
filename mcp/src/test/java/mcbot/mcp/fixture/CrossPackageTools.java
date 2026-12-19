package mcbot.mcp.fixture;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.Function;
import mcbot.McpBindingProvider;
import mcbot.mcp.annotation.Skill;
import mcbot.mcp.annotation.McpTool;
import mcbot.common.tool.ToolGuard;
import mcbot.mcp.registry.McpToolRegistry;

@McpTool.Group(guard = ToolGuard.NONE)
public final class CrossPackageTools {
    @McpTool
    @Skill
    String readFixture(Input input) {
        return input.value();
    }

    private record Input(String value) {}

    public record World(String source) {}

    public static final class Binding implements McpBindingProvider {
        @Override public McpToolRegistry.Bindings bindings(Function<Class<?>, Object> services) {
            var world = (World) services.apply(World.class);
            String source = world == null ? "offline" : world.source();
            var extension = new McpToolRegistry.Extension(Input.class, () -> {
                var schema = new JsonObject();
                schema.addProperty("type", "object");
                schema.addProperty("title", source);
                schema.add("properties", new JsonObject());
                return schema;
            }, (args, call, arguments) -> new Input(source));
            return new McpToolRegistry.Bindings(List.of(extension), List.of());
        }
    }
}