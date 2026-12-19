package mcbot.lua.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.function.Consumer;

/** SPI descriptor for a Lua library function (wired when a runtime is added). */
public record LuaLibraryFunction(String name, String description, String inputType, Consumer<JsonArray> validate,
                                 Invoke invoke) {
    @FunctionalInterface
    public interface Invoke {
        JsonElement call(JsonArray args) throws Exception;
    }
}