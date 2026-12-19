package mcbot.lua.task;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import mcbot.lua.model.LuaModelQueue;
import mcbot.lua.runtime.LuaMethodBindings;
import mcbot.lua.runtime.RestrictedLuaRunner;
import org.junit.Test;

public class LuaMethodRunnerTest {
    private final List<JsonObject> calls = new ArrayList<>();

    private LuaTaskQueue.Snapshot run(String source) throws Exception {
        var replies = new LinkedBlockingQueue<LuaTaskQueue.Snapshot>();
        try (var queue = LuaTaskQueues.serial(Map.of(), replies::add, RestrictedLuaRunner.withMethods(), null, null)) {
            queue.submit(source, new LuaMethodBindings(List.of("check"), (name, args) -> {
                assertEquals("check", name);
                calls.add(args);
                return JsonParser.parseString("{\"items\":[{\"id\":\"甲\"}],\"empty\":[],\"ok\":false}");
            }));
            var result = replies.poll(5, TimeUnit.SECONDS);
            assertNotNull(result);
            return result;
        }
    }

    @Test public void namedFieldsArraysAndFalsyValuesRoundTrip() throws Exception {
        var result = run("""
                assert(io == nil and os == nil and dofile == nil and require == nil and load == nil)
                assert(file_read == nil and run_command == nil and lua_execute == nil and walk == nil)
                local data = check({select={'body', 'visible'}, distance=1.25})
                check({reference_id=data.items[1].id})
                return {a=data.empty,b={data.ok,'42',-3},c={}}
                """);
        assertEquals(result.error(), "completed", result.status());
        assertEquals(JsonParser.parseString("{\"a\":[],\"b\":[false,\"42\",-3],\"c\":{}}"), result.result());
        assertEquals(JsonParser.parseString("{\"select\":[\"body\",\"visible\"],\"distance\":1.25}"), calls.get(0));
        assertEquals("甲", calls.get(1).get("reference_id").getAsString());
        assertTrue(run("return nil").result().isJsonNull());
        assertFalse(run("return false").result().getAsBoolean());
    }

    @Test public void cancellationInterruptsAHostWaitAndReleasesTheSerialLane() throws Exception {
        try (var queue = new LuaModelQueue()) {
            var started = new CountDownLatch(1);
            var stopped = new CountDownLatch(1);
            var bindings = new LuaMethodBindings(List.of("check"), (name, args) -> {
                started.countDown();
                try {
                    new CountDownLatch(1).await();
                } catch (InterruptedException interrupted) {
                    stopped.countDown();
                    Thread.currentThread().interrupt();
                }
                return new JsonObject();
            });
            var first = queue.submit("return check({})", bindings);
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var next = queue.submit("return 42", new LuaMethodBindings(List.of(), (name, args) -> null));
            assertFalse(next.isDone());
            first.cancel(false);
            assertTrue(stopped.await(5, TimeUnit.SECONDS));
            assertEquals(42, next.get(5, TimeUnit.SECONDS).result().getAsInt());
        }
    }

    @Test public void invalidOrOversizedValuesDoNotReachTheHost() throws Exception {
        for (String source : List.of("check()", "check(42)", "check({}, {})", "check({'a'})", "check({x=check})",
                "check({x={1,z=true}})", "check({x={[5]=4}})", "check({x=0/0})",
                "local a={}; a.self=a; check(a)", "local a={}; for i=1,25 do a={a} end; check({a=a})",
                "local a={}; for i=1,15 do a={a,a} end; check({a=a})",
                "local s='x'; for i=1,15 do s=s..s end; return s", "return check", "return 1/0",
                "local t={};t[1]=t;return t", "while true do end")) {
            assertEquals(source, "failed", run(source).status());
        }
        assertTrue(calls.isEmpty());
        assertTrue(run("for i=1,100 do check({}) end").error().contains("host call limit"));
        assertEquals(LuaMethodBindings.MAX_CALLS, calls.size());
    }
}
