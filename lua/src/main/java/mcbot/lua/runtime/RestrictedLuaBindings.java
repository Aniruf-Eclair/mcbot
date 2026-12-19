package mcbot.lua.runtime;

import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.List;
import mcbot.common.exception.McbotException;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.lua.exception.LuaException;
import mcbot.lua.registry.LuaToolRegistry;
import mcbot.lua.task.LuaTaskQueue;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.VarArgFunction;

/** String-only worker bindings. No userdata, reflective access, dynamic lookup or arbitrary tool name. */
final class RestrictedLuaBindings {
    private final LuaToolRegistry registry;
    private final List<LuaToolRegistry.Entry> entries;

    RestrictedLuaBindings(LuaToolRegistry registry, Class<?> controller) {
        this.registry = registry;
        entries = registry.luaEntries().stream()
                .filter(entry -> entry.method().getDeclaringClass() == controller && controller.isInstance(entry.target()))
                .toList();
        if (entries.isEmpty()) throw LuaException.invalidState("Missing Lua tool binding");
        for (var entry : entries) {
            if (entry.meta().thread() != ToolThread.WORKER || entry.meta().guard() != ToolGuard.NONE)
                throw LuaException.invalidState("Only unguarded worker functions can be bound to this runner");
        }
    }

    void install(Globals globals, LuaTaskQueue.Gate gate) {
        var budget = new CallBudget();
        for (var entry : entries) {
            String toolName = entry.meta().name();
            var input = entry.schema().getAsJsonObject("inputSchema");
            var fields = List.copyOf(input.getAsJsonObject("properties").keySet());
            globals.set(toolName, new VarArgFunction() {
                @Override public Varargs invoke(Varargs args) {
                    if (args.narg() != fields.size()) throw new LuaError("Invalid argument count");
                    var arguments = new JsonObject();
                    for (int i = 0; i < fields.size(); i++) {
                        var value = args.arg(i + 1);
                        if (value.type() != LuaValue.TSTRING) throw new LuaError("String argument required");
                        budget.charge(value.rawlen());
                        arguments.addProperty(fields.get(i), value.tojstring());
                    }
                    try {
                        budget.call();
                        gate.checkpoint();
                        return budget.convert(registry.callLuaTool(toolName, arguments));
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                        throw new LuaError("Lua program stopped");
                    } catch (McbotException error) {
                        throw new LuaError(error.getCode() + " " + error.getMessage());
                    }
                }
            });
        }
    }

    /** Host calls and values returned by them are outside the VM's instruction and allocation accounting. */
    private static final class CallBudget {
        private int calls = 64;
        private int bytes = 1024 * 1024;
        private int slots = 4096;

        void call() {
            if (--calls < 0) throw new LuaError("Lua host call limit exceeded");
        }

        void charge(int amount) {
            if (amount > bytes) throw new LuaError("Lua host byte limit exceeded");
            bytes -= amount;
        }

        LuaValue convert(Object result) {
            if (result instanceof Boolean value) return LuaValue.valueOf(value);
            if (result instanceof String text) return string(text);
            if (result instanceof List<?> items && items.size() <= slots) {
                slots -= items.size();
                var table = new LuaTable();
                int index = 1;
                for (Object item : items) {
                    if (!(item instanceof String text)) throw new LuaError("Expected list of strings");
                    table.set(index++, string(text));
                }
                return table;
            }
            throw new LuaError("Unsupported or oversized Lua tool result");
        }

        private LuaValue string(String text) {
            charge(text.getBytes(StandardCharsets.UTF_8).length);
            return LuaValue.valueOf(text);
        }
    }
}
