package mcbot.lua.runtime;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import mcbot.lua.exception.LuaException;
import mcbot.lua.task.LuaTaskQueue;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.VarArgFunction;

/** One invocation. Only the fixed method names selected by the caller become functions. */
@RequiredArgsConstructor
public final class LuaMethodBindings {
    public static final int MAX_CALLS = 4;
    private final List<String> methods;
    private final BiFunction<String, JsonObject, JsonElement> dispatch;
    private final LuaValues values = new LuaValues();
    private int calls;

    void install(Globals globals, LuaTaskQueue.Gate gate) {
        for (String method : methods) {
            globals.set(method, new VarArgFunction() {
                @Override public Varargs invoke(Varargs args) {
                    if (args.narg() != 1 || !args.arg1().istable()
                            || !(values.json(args.arg1()) instanceof JsonObject fields)) {
                        throw new LuaError("Expected one named argument table");
                    }
                    if (++calls > MAX_CALLS) throw new LuaError("Lua host call limit exceeded");
                    try {
                        gate.checkpoint();
                        var receipt = invokeHost(method, fields);
                        gate.checkpoint();
                        return values.lua(receipt, 0);
                    } catch (InterruptedException cancelled) {
                        Thread.currentThread().interrupt();
                        throw new LuaError("Lua program stopped");
                    }
                }
            });
        }
    }

    private JsonElement invokeHost(String method, JsonObject fields) {
        try {
            return dispatch.apply(method, fields);
        } catch (LuaException failure) {
            throw new LuaError(method + " failed: " + failure.getMessage());
        } catch (RuntimeException failure) {
            throw new LuaError(method + " failed");
        }
    }

    JsonElement result(LuaValue value) {
        var result = values.json(value);
        if (result.toString().length() > 8192) throw new LuaError("Lua result too large. Return fewer fields");
        return result;
    }
}
