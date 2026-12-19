package mcbot.lua.task;

import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import static org.junit.Assert.*;

public class LuaDefaultRunnerTest {
    private final LinkedBlockingQueue<LuaTaskQueue.Snapshot> results = new LinkedBlockingQueue<>();

    @Test
    public void factoryDoesNotReportRuntimeErrorsAsSuccess() throws Exception {
        try (var queue = LuaTaskQueues.serial(Map.of(), results::add)) {
            queue.submit("error('broken')", null);
            assertEquals("failed", terminal().status());
        }
    }

    @Test
    public void constructorDoesNotReportMalformedProgramsAsSuccess() throws Exception {
        try (var queue = new LuaTaskQueue<>(Map.of(), results::add)) {
            queue.submit("return )", null);
            assertEquals("failed", terminal().status());
        }
    }

    @Test
    public void defaultQueuesExecuteStatementsAndPreservePrimitiveResults() throws Exception {
        try (var factory = LuaTaskQueues.serial(Map.of(), results::add);
             var direct = new LuaTaskQueue<>(Map.of(), results::add)) {
            for (var queue : List.of(factory, direct)) {
                queue.submit("local a = {1,2,3}; local n = 0; for i=1,#a do n=n+a[i] end; return n", null);
                assertEquals(6, success().result().getAsInt());
                queue.submit("a = 42", null);
                assertTrue(success().result().isJsonNull());
                queue.submit("assert(a == nil); return nil", null);
                assertTrue(success().result().isJsonNull());
                queue.submit("return false", null);
                assertFalse(success().result().getAsBoolean());
                queue.submit("return '42' .. '元'", null);
                assertEquals("42元", success().result().getAsString());
                for (var source : List.of("assert(false, 'bad')", "error('failed')", "local x = )")) {
                    queue.submit(source, null);
                    assertFalse(failure().error().isBlank());
                }
            }
        }
    }

    @Test
    public void excludesHostLibrariesAndBinaryChunks() throws Exception {
        try (var queue = LuaTaskQueues.serial(Map.of("move", (ctx, args, gate) -> {
            throw new AssertionError("host must not be visible");
        }), results::add)) {
            queue.submit("""
                    assert(_G == nil and debug == nil and io == nil and os == nil)
                    assert(luajava == nil and java == nil and package == nil and require == nil)
                    assert(coroutine == nil and pcall == nil and xpcall == nil)
                    assert(load == nil and loadfile == nil and dofile == nil and loadstring == nil)
                    assert(print == nil and collectgarbage == nil and move == nil and string == nil)
                    assert(rawget == nil and getmetatable == nil and setmetatable == nil)
                    return type(tonumber('123'))
                    """, null);
            assertEquals("number", success().result().getAsString());
            for (var source : List.of("\u001bLua", "return 42\0", "('x'):rep(100)", "io.open('file')")) {
                queue.submit(source, null);
                failure();
            }
        }
    }

    @Test
    public void boundsComputationAndAllocationThenStartsTheNextProgram() throws Exception {
        try (var queue = LuaTaskQueues.serial(Map.of(), results::add)) {
            queue.submit("while true do end", null);
            queue.submit("local function f() return f() + 1 end; return f()", null);
            queue.submit("local s='xx'; for i=1,22 do s=s..s end; return #s", null);
            queue.submit("local a={}; for i=1,20000 do a[i]=i end", null);
            queue.submit("return 42", null);
            assertTrue(failure().error().contains("instruction limit"));
            assertTrue(failure().error().contains("call depth limit"));
            assertTrue(failure().error().contains("string limit"));
            assertTrue(failure().error().contains("allocation limit"));
            assertEquals(42, success().result().getAsInt());
        }
    }

    @Test
    public void evictedFailuresCannotReappearAsSuccess() throws Exception {
        try (var queue = LuaTaskQueues.serial(Map.of(), results::add)) {
            long failed = queue.submit("error('failed')", null).id();
            failure();
            for (int i = 0; i < 32; i++) {
                queue.submit("return 42", null);
                success();
            }
            assertTrue(queue.status(failed).isEmpty());
            assertEquals(32, queue.view().recent().size());
        }
    }

    private LuaTaskQueue.Snapshot success() throws InterruptedException {
        var result = terminal();
        assertEquals(result.error(), "completed", result.status());
        return result;
    }

    private LuaTaskQueue.Snapshot failure() throws InterruptedException {
        var result = terminal();
        assertEquals("failed", result.status());
        assertNotNull(result.error());
        return result;
    }

    private LuaTaskQueue.Snapshot terminal() throws InterruptedException {
        var result = results.poll(5, TimeUnit.SECONDS);
        assertNotNull("missing terminal result", result);
        return result;
    }
}
