package mcbot.agent.session;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.ProtectedEvents;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.protection.ContextProtection;
import mcbot.agent.protection.ContextWorkDependencies;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ContextProtectionSessionTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void workLeaseSurvivesRevisionBumpAndBlocksPrefixRemoval() {
        var protection = new ContextProtection();
        var work = new ContextWorkDependencies(protection);
        work.registerWork("build", "task:house", Set.of("p0"), "house");
        var turns = List.of(turn("p0", "a0"), turn("p1", "a1"), turn("p2", "a2"));
        assertEquals(0, ProtectedEvents.maxArchivablePrefix(turns, protection.aggregateCompactionEventIds(), 0));
        protection.release("build");
        assertEquals(3, ProtectedEvents.maxArchivablePrefix(turns, protection.aggregateCompactionEventIds(), 0));
        work.registerWork("build", "task:house", Set.of("p0"), "house");
        protection.register(ProtectionLease.builder()
                .leaseId("w2")
                .subset(ProtectionSubset.WORK)
                .owner("task:2")
                .reason(ProtectionReason.WORK_DEPENDENCY)
                .eventIds(Set.of("p0"))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        assertTrue(protection.aggregateEventIds().contains("p0"));
        assertFalse(protection.aggregateCompactionEventIds().isEmpty());
    }

    @Test
    public void archiveAndCheckpointShareRemovablePrefix() throws Exception {
        Path world = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(world)) {
            var protection = new ContextProtection();
            var work = new ContextWorkDependencies(protection);
            var store = root.transcript();
            seed(store, "p0", "u0", "p1", "u1", "p2", "u2", "p3", "u3");
            work.registerWork("w", "task:build", Set.of("p0"), "build");

            var session = new PublicChatSession(store, null, protection);
            var frame = session.begin(input("<Dev> now"), mcbot.agent.context.ChatConfig.DEFAULTS);
            assertEquals(4, frame.getTurns().size());
            assertEquals("p0", frame.getTurns().get(0).getPlayer().getUuid());

            session.accept(frame, "ok");
            assertEquals(5, session.begin(input("<Dev> again")).getTurns().size());

            work.releaseWork("w");
            var removable = ProtectedEvents.maxArchivablePrefix(
                    session.begin(input("<Dev> tail")).getTurns(), protection.aggregateCompactionEventIds(), 1);
            assertTrue(removable >= 1);
        }
    }

    @Test
    public void recoverSkipsWhenNothingRemovable() {
        var protection = new ContextProtection();
        protection.register(ProtectionLease.builder()
                .leaseId("w")
                .subset(ProtectionSubset.WORK)
                .owner("task:1")
                .reason(ProtectionReason.WORK_DEPENDENCY)
                .eventIds(Set.of("p0"))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        var turns = List.of(turn("p0", "a0"));
        assertEquals(0, ProtectedEvents.maxArchivablePrefix(turns, protection.aggregateCompactionEventIds(), 0));
    }

    private static PublicChatInput input(String line) {
        return new PublicChatInput(line, 1_000_000, mcbot.agent.context.ConversationWindow::estimateTokens, null,
                () -> false);
    }

    private static void seed(TranscriptStore store, String... pairs) throws IOException {
        for (int i = 0; i < pairs.length; i += 2) {
            store.appendPublic(new Message(pairs[i], "user", List.of(new TextBlock(pairs[i + 1]))), null);
            store.appendPublicOutcome(new Message(pairs[i].replace('p', 'a'), "assistant", List.of(new TextBlock("r"))),
                    List.of());
        }
    }

    private static PublicChatTurn turn(String playerId, String assistantId) {
        return new PublicChatTurn(new PublicChatLine(playerId, null, "A", "p"),
                new PublicChatLine(assistantId, null, null, "a"), false, List.of(), false);
    }
}