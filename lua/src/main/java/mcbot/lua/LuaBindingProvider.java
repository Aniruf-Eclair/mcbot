package mcbot.lua;

import java.util.function.Function;
import mcbot.lua.registry.LuaToolRegistry;

/** Contributes feature-owned argument bindings or schema patches to the Lua tool registry. */
public interface LuaBindingProvider {
    LuaToolRegistry.Bindings bindings(Function<Class<?>, Object> services);
}