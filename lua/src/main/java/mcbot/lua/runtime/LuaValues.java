package mcbot.lua.runtime;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

/** Per-script bridge. Charge every traversal, including repeated references to the same subtable. */
final class LuaValues {
    private static final int MAX_DEPTH = 16;
    private final Set<LuaTable> active = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<LuaTable> arrays = Collections.newSetFromMap(new IdentityHashMap<>());
    private int remainingValues = 16_384;
    private int remainingBytes = 262_144;

    JsonElement json(LuaValue value) {
        charge(active.size());
        return switch (value.type()) {
            case LuaValue.TNIL -> JsonNull.INSTANCE;
            case LuaValue.TBOOLEAN -> new JsonPrimitive(value.toboolean());
            case LuaValue.TNUMBER -> new JsonPrimitive(finite(value.todouble()));
            case LuaValue.TSTRING -> new JsonPrimitive(text(value));
            case LuaValue.TTABLE -> table(value.checktable());
            default -> throw new LuaError("Unsupported Lua value type");
        };
    }

    private JsonElement table(LuaTable table) {
        if (!active.add(table)) throw new LuaError("Cyclic Lua table");
        var object = new JsonObject();
        int count = 0;
        int max = 0;
        LuaValue key = LuaValue.NIL;
        while (true) {
            var pair = table.next(key);
            key = pair.arg1();
            if (key.isnil()) break;
            if (key.type() == LuaValue.TSTRING && count == 0) {
                object.add(text(key), json(pair.arg(2)));
            } else if (key.type() == LuaValue.TNUMBER && key.isint() && key.toint() > 0 && object.size() == 0) {
                max = Math.max(max, key.toint());
                if (++count > remainingValues) throw new LuaError("Lua value limit exceeded");
            } else {
                throw new LuaError("Use string keys or a dense array starting at 1");
            }
        }
        if (max != count) throw new LuaError("Sparse Lua array");
        if (count > 0 || object.size() == 0 && arrays.contains(table)) {
            var array = new JsonArray();
            for (int i = 1; i <= count; i++) array.add(json(table.rawget(i)));
            active.remove(table);
            return array;
        }
        active.remove(table);
        return object;
    }

    LuaValue lua(JsonElement value, int depth) {
        charge(depth);
        if (value.isJsonNull()) return LuaValue.NIL;
        if (value instanceof JsonPrimitive scalar) {
            if (scalar.isBoolean()) return LuaValue.valueOf(scalar.getAsBoolean());
            if (scalar.isNumber()) return LuaValue.valueOf(finite(scalar.getAsDouble()));
            return string(scalar.getAsString());
        }
        var table = new LuaTable();
        if (value instanceof JsonArray list) {
            arrays.add(table);
            int index = 1;
            for (var item : list) table.rawset(index++, lua(item, depth + 1));
        } else {
            for (var field : value.getAsJsonObject().entrySet()) {
                table.rawset(string(field.getKey()), lua(field.getValue(), depth + 1));
            }
        }
        return table;
    }

    private void charge(int depth) {
        if (depth > MAX_DEPTH) throw new LuaError("Lua table depth limit exceeded");
        if (--remainingValues < 0) throw new LuaError("Lua value limit exceeded");
    }

    private String text(LuaValue value) {
        if ((remainingBytes -= value.rawlen()) < 0) throw new LuaError("Lua transfer limit exceeded");
        return value.tojstring();
    }

    private LuaValue string(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if ((remainingBytes -= bytes.length) < 0) throw new LuaError("Lua transfer limit exceeded");
        return LuaValue.valueOf(bytes);
    }

    private static double finite(double number) {
        if (!Double.isFinite(number)) throw new LuaError("Non-finite Lua number");
        return number;
    }
}
