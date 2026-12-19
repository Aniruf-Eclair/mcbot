package mcbot.lua.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.ServiceLoader;
import java.util.function.Function;

/** Contributes non-game Lua functions for the services of a Lua session. */
public interface LuaLibraryProvider {
    List<LuaLibraryFunction> functions(Function<Class<?>, Object> services);

    static List<LuaLibraryFunction> load(ClassLoader loader, Function<Class<?>, Object> services) {
        var functions = new LinkedHashMap<String, LuaLibraryFunction>();
        for (var provider : ServiceLoader.load(LuaLibraryProvider.class, loader)) {
            for (var function : provider.functions(services)) {
                if (functions.putIfAbsent(function.name(), function) != null)
                    throw new IllegalStateException("Duplicate Lua library function: " + function.name());
            }
        }
        return List.copyOf(functions.values());
    }
}
