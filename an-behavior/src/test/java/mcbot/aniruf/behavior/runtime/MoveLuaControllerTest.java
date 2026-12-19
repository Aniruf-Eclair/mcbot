package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.runtime.MoveMcpControllerTest.drive;
import static org.junit.Assert.*;

import java.util.List;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.lua.MoveLuaController;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.lua.contrib.LuaToolContributions;
import mcbot.lua.registry.LuaToolRegistry;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.console.ConsoleMcpWiring;
import org.junit.Test;

public class MoveLuaControllerTest {
    static LuaToolRegistry registry(MoveMcpController move) {
        return LuaToolContributions.load(MoveLuaControllerTest.class.getClassLoader()).worldRegistry(
                type -> type == MoveLuaController.class ? move : null,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)), type -> null);
    }

    @Test public void discoversTheSameSkillsAndNamedInputsAsMcp() throws Exception {
        try (var world = new MoveWorld()) {
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var lua = registry(move);
            var mcp = ConsoleMcpWiring.worldRegistry(null, getClass().getClassLoader(),
                    type -> type == MoveMcpController.class ? move : null);
            assertEquals(List.of("move_to", "walk"), lua.luaEntries().stream().map(e -> e.meta().name()).toList());
            for (var entry : lua.luaEntries()) {
                var name = entry.meta().name();
                assertSame(move, entry.target());
                assertEquals(ToolGuard.COMPANION, entry.meta().guard());
                assertEquals(ToolThread.TICK, entry.meta().thread());
                var definition = mcp.worldDefinitions().get(name);
                assertEquals(definition.getDescription(), entry.meta().description());
                assertEquals(definition.getSkill(), lua.readLuaToolSkill(name));
                assertEquals(mcp.find(name).schema().get("inputSchema"), entry.schema().get("inputSchema"));
            }
        }
    }

    @Test public void returnsTheMovementTicketOutcomeAfterTheWorldTicks() throws Exception {
        try (var world = new MoveWorld()) {
            world.put(0, MoveWorld.STONE, 20);
            var body = world.body;
            var lua = registry(new MoveMcpController(body.moves, Runnable::run));
            var invalid = (McpTool.ResultFuture<?>) lua.callLuaTool("move_to", ModJson.parseObject("{}"));
            assertTrue(invalid.isDone());
            assertEquals(INVALID_TARGET, ((WalkResult) invalid.join()).getOutcome());
            assertTrue(world.plans.isEmpty());

            var path = (McpTool.ResultFuture<?>) lua.callLuaTool("move_to",
                    ModJson.parseObject("{\"x\":10.25,\"y\":64,\"z\":0.5}"));
            assertTrue(path.additionalWaitMs > 0);
            assertFalse(path.isDone());
            drive(body, path);
            assertEquals(10.25, body.x, .16);
            assertEquals(ARRIVED, ((WalkResult) path.join()).getOutcome());

            var walk = (McpTool.ResultFuture<?>) lua.callLuaTool("walk",
                    ModJson.parseObject("{\"angle\":37,\"distance\":1}"));
            assertFalse(walk.isDone());
            drive(body, walk);
            var result = (WalkResult) walk.join();
            assertEquals(COMPLETED, result.getOutcome());
            assertEquals(1, result.getForwardProgress(), .081);
        }
    }
}
