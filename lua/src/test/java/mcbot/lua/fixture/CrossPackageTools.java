package mcbot.lua.fixture;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.Function;
import mcbot.mcp.annotation.Skill;
import mcbot.mcp.annotation.McpTool;
import mcbot.common.tool.ToolGuard;
import mcbot.lua.LuaBindingProvider;
import mcbot.lua.api.annotation.LuaTool;
import mcbot.lua.registry.LuaToolRegistry;

@McpTool.Group(guard = ToolGuard.NONE)
public final class CrossPackageTools {
    @McpTool
    @LuaTool(variants = Alias.class)
    @Skill
    String readFixture(Input input) {
        return input.value();
    }

    private record Input(String value) {}

    static final class Alias implements LuaTool.Variants {
        @Override public List<LuaTool.Variant> variants(JsonObject inputSchema) {
            return List.of(new LuaTool.Variant("read_alias", "Read an alias", inputSchema, "Fixture alias",
                    args -> args, args -> {}, result -> result));
        }
    }

    public record World(String source) {}

    public static final class Binding implements LuaBindingProvider {
        @Override public LuaToolRegistry.Bindings bindings(Function<Class<?>, Object> services) {
            var world = (World) services.apply(World.class);
            String source = world == null ? "offline" : world.source();
            var extension = new LuaToolRegistry.Extension(Input.class, () -> {
                var schema = new JsonObject();
                schema.addProperty("type", "object");
                schema.addProperty("title", source);
                schema.add("properties", new JsonObject());
                return schema;
            }, (args, call, arguments) -> new Input(source));
            return new LuaToolRegistry.Bindings(List.of(extension), List.of());
        }
    }
}