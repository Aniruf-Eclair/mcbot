package mcbot.lua.runtime;

import org.luaj.vm2.Lua;
import org.luaj.vm2.LuaClosure;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.DebugLib;

import mcbot.lua.task.LuaTaskQueue;

/** Per-invocation LuaJ hooks. Check allocations before the VM can expand one instruction into a large value. */
final class LuaExecutionBudget extends DebugLib {
    private static final int MAX_DEPTH = 48;
    private static final int MAX_VALUES = 256;
    private final LuaTaskQueue.Gate gate;
    private final LuaClosure[] calls = new LuaClosure[MAX_DEPTH];
    private final LuaValue[][] registers = new LuaValue[MAX_DEPTH][];
    private int depth;
    private int instructions = 100_000;
    private int slots = 16_384;
    private int concatBytes = 262_144;

    LuaExecutionBudget(LuaTaskQueue.Gate gate) {
        this.gate = gate;
    }

    @Override
    public void onCall(LuaClosure closure, Varargs args, LuaValue[] stack) {
        if (depth == MAX_DEPTH) throw new LuaError("Lua call depth limit exceeded");
        calls[depth] = closure;
        registers[depth] = stack;
        depth++;
    }

    @Override
    public void onReturn() {
        depth--;
        calls[depth] = null;
        registers[depth] = null;
    }

    @Override
    public String traceback(int level) {
        return "Lua call depth " + depth;
    }

    @Override
    public void onInstruction(int pc, Varargs values, int top) {
        if (--instructions < 0) throw new LuaError("Lua instruction limit exceeded");
        if (top > MAX_VALUES) throw new LuaError("Lua value count limit exceeded");
        try {
            gate.checkpoint();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new LuaError("Lua program stopped");
        }

        var closure = calls[depth - 1];
        var stack = registers[depth - 1];
        int instruction = closure.p.code[pc];
        int b = Lua.GETARG_B(instruction);
        int c = Lua.GETARG_C(instruction);
        switch (Lua.GET_OPCODE(instruction)) {
            // LuaJ's primitive metatables are shared by the JVM. Block implicit access to string libraries.
            case Lua.OP_GETTABLE, Lua.OP_SELF -> stack[b].checktable();
            case Lua.OP_GETTABUP -> closure.upValues[b].getValue().checktable();
            case Lua.OP_NEWTABLE -> slots -= 1 + b + c;
            case Lua.OP_SETTABLE -> {
                stack[Lua.GETARG_A(instruction)].checktable();
                slots--;
            }
            case Lua.OP_SETTABUP -> {
                closure.upValues[Lua.GETARG_A(instruction)].getValue().checktable();
                slots--;
            }
            case Lua.OP_SETLIST -> slots -= b == 0 ? top : b;
            case Lua.OP_CLOSURE -> slots -= 1 + closure.p.p[Lua.GETARG_Bx(instruction)].upvalues.length;
            case Lua.OP_CONCAT -> {
                for (int i = b; i <= c; i++) {
                    // Non-string operands are numbers or invalid. Allow space for a formatted double.
                    concatBytes -= stack[i].type() == LuaValue.TSTRING ? stack[i].rawlen() : 64;
                    if (concatBytes < 0) throw new LuaError("Lua string limit exceeded");
                }
            }
        }
        if (slots < 0) throw new LuaError("Lua allocation limit exceeded");
    }
}
