package mcbot.lua.runtime;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;

import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaClosure;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.BaseLib;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import mcbot.lua.exception.LuaException;
import mcbot.lua.registry.LuaToolRegistry;
import mcbot.lua.task.LuaExecutionTrace;
import mcbot.lua.task.LuaProgramRunner;
import mcbot.lua.task.LuaTaskQueue;

/** Text-only LuaJ interpreter. Each invocation has a private environment, host-free by default. */
public final class RestrictedLuaRunner<C> implements LuaProgramRunner<C> {
    private final RestrictedLuaBindings bindings;
    private final Function<C, LuaMethodBindings> methods;

    public RestrictedLuaRunner() {
        this(null);
    }

    private RestrictedLuaRunner(Function<C, LuaMethodBindings> methods) {
        this.methods = methods;
        bindings = null;
    }

    /** Opt in explicitly. Neither the default interpreter nor a workspace can inherit game bindings. */
    public static RestrictedLuaRunner<LuaMethodBindings> withMethods() {
        return new RestrictedLuaRunner<>(Function.identity());
    }

    /** Explicitly grant one non-game controller to a dedicated runner. Never used by public chat. */
    public RestrictedLuaRunner(LuaToolRegistry registry, Class<?> controller) {
        bindings = new RestrictedLuaBindings(registry, controller);
        methods = null;
    }

    @Override
    public JsonElement run(String source, C context, LuaTaskQueue.Gate gate, LuaExecutionTrace trace) throws Exception {
        LuaTaskQueue.validateSource(source);
        if (source.indexOf('\0') >= 0 || source.startsWith("\u001bLua")) {
            throw LuaException.invalidArgument("Only Lua source text is accepted");
        }
        gate.checkpoint();
        var input = new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8));
        var prototype = LuaC.instance.compile(input, "=script");
        gate.checkpoint();
        var globals = environment(gate);
        var host = methods == null ? null : methods.apply(context);
        if (host != null) host.install(globals, gate);
        var result = new LuaClosure(prototype, globals).call();
        if (host != null) return host.result(result);
        return switch (result.type()) {
            case LuaValue.TBOOLEAN -> new JsonPrimitive(result.toboolean());
            case LuaValue.TNUMBER -> Double.isFinite(result.todouble())
                    ? new JsonPrimitive(result.todouble()) : JsonNull.INSTANCE;
            case LuaValue.TSTRING -> new JsonPrimitive(result.tojstring());
            default -> JsonNull.INSTANCE;
        };
    }

    private Globals environment(LuaTaskQueue.Gate gate) {
        // BaseLib also defines load, dofile and pcall. Only copy the stateless functions below.
        var base = new Globals();
        base.load(new BaseLib());
        var globals = new Globals();
        for (var name : List.of("assert", "error", "type", "tonumber", "tostring")) {
            globals.set(name, base.get(name));
        }
        // Install the VM callback directly. Loading DebugLib would expose the hook to Lua code.
        globals.debuglib = new LuaExecutionBudget(gate);
        if (bindings != null) bindings.install(globals, gate);
        return globals;
    }
}
