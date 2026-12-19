package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.exception.AgentException;
import mcbot.agent.protection.ContextWorkDependencies;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.runtime.port.PublicChatLua;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class EndedWorkWindowTest extends AgentTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test public void terminalReceiptPrecedesWindowAndUnknownOwnerStaysProtected() throws Exception {
        try (var root = WorkspaceRoot.open(temp.newFolder().toPath())) {
            var session = new PublicChatSession(root.transcript());
            var work = new ContextWorkDependencies(session.protection());
            PublicChatLua lua = new PublicChatLua() {
                public boolean endedWork(String lease) { return "done".equals(lease); }
                public List<CompletableFuture<LuaOutcome>> submitAll(List<String> sources) { throw new AssertionError(); }
                public void close() {}
                public void cancelAll() {}
            };
            var delivery = new PublicChatLuaDelivery(lua, Runnable::run, ignored -> {}, ignored -> {}, () -> false);
            var options = QueryOptions.builder().publicSession(session).publicChat(true).luaDelivery(delivery)
                    .transcript(root.transcript()).userText("<Dev> now").modelClient((s, c) -> null).build();
            try (var query = new PublicChatQuery(options, () -> false)) {
                var messages = query.begin("", List.of(), new QuerySkills(List.of(), options));
                var turn = new PublicChatTurn(new PublicChatLine("p", null, "Dev", "old".repeat(800)),
                        new PublicChatLine("a", null, null, "ok"), false, List.of(), false);
                messages.addAll(0, PublicChatProjection.history(turn));
                work.registerWork("done", "task:done", Set.of("p"), "done");
                var window = query.queryWindow(messages, "", List.of(), 138, 32000);
                assertEquals(1, window.size());
                query.guardModelRequest(window, messages, "", List.of(), 138);
                assertTrue(session.protection().aggregateMandatoryEventIds().isEmpty());
                work.registerWork("unknown", "task:unknown", Set.of("p"), "unknown");
                assertThrows(AgentException.class, () -> query.queryWindow(messages, "", List.of(), 138, 32000));
                session.protection().bumpSessionGeneration();
                work.registerWork("late", "task:late", Set.of("p"), "late");
                assertTrue(session.protection().aggregateMandatoryEventIds().isEmpty());
            }
        }
    }
}
