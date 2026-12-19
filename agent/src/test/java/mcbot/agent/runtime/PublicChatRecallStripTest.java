package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import com.google.gson.JsonParser;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.memory.ChatJournal;
import mcbot.agent.memory.ImpressionStore;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.memory.domain.ChatCheckpoint;
import mcbot.agent.memory.domain.ChatSource;
import mcbot.agent.memory.domain.ImpressionProvenance;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.MemorySourceKind;
import mcbot.agent.memory.enums.UsageMode;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** M3.5 — recall stripped under tight query budgets ({@code ContextBudgetGuard}). */
public class PublicChatRecallStripTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final UUID DEV = UUID.randomUUID();

    @Test
    public void protectedContextOverflowStripClearsRecalledHistoryOnModelEnvelope() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            seedArchive(root.transcript());
            rememberImpression(root, "imp-strip", "火柴盒基地", 0L);
            var session = new PublicChatSession(root.transcript());
            var options = QueryOptions.builder()
                    .transcript(root.transcript())
                    .publicChat(true)
                    .publicSession(session)
                    .playerUuid(DEV)
                    .userText("火柴盒基地")
                    .modelClient(tightModel())
                    .build();
            var query = new PublicChatQuery(options, () -> false);
            var messages = query.begin("", List.of(), new QuerySkills(List.of(), options));
            String beforeGuard = messages.get(messages.size() - 1).getContent();
            assertTrue(beforeGuard.contains("recalled_history"));
            assertTrue(beforeGuard.contains("imp-strip"));
            var pinned = messages.get(messages.size() - 1);
            session.protection()
                    .register(ProtectionLease.builder()
                            .leaseId("pinned-current")
                            .subset(ProtectionSubset.WORK)
                            .owner("test:recall-strip")
                            .reason(ProtectionReason.WORK_DEPENDENCY)
                            .eventIds(Set.copyOf(pinned.getWireEventIds()))
                            .sessionGeneration(session.protection().sessionGeneration())
                            .build());
            String eventId = pinned.getWireEventIds().iterator().next();
            var player = new PublicChatLine(eventId, "t", "Dev", "火柴盒基地");
            int stripped = ConversationWindow.estimateTokens(PublicChatProjection.current(player, "", null));
            int recalled = ConversationWindow.estimateTokens(pinned);
            assertTrue(recalled > stripped);
            int budget = stripped + Math.max(8, (recalled - stripped) / 2);
            query.guardModelRequest(messages, messages, "", List.of(), budget);
            String latest = messages.get(messages.size() - 1).getContent();
            assertFalse(latest.contains("recalled_history"));
            assertFalse(latest.contains("imp-strip"));
        }
    }

    private static QueryModelClient tightModel() {
        return new QueryModelClient() {
            @Override
            public int inputBudget() {
                return 400;
            }

            @Override
            public int contextWindowTokens() {
                return 8_192;
            }

            @Override
            public ModelTurn complete(String system, List<mcbot.agent.context.domain.ChatMessage> messages) {
                throw new AssertionError("no model");
            }
        };
    }

    private static void seedArchive(mcbot.agent.context.TranscriptStore store) throws IOException {
        var journal = new ChatJournal(store);
        var turn = new PublicChatTurn(
                new mcbot.agent.context.domain.PublicChatLine("seed", "t", "Dev", "seed", DEV),
                new mcbot.agent.context.domain.PublicChatLine("aseed", "t", null, ""),
                true);
        var user = turn.getPlayer();
        store.appendPublic(
                new Message(user.getUuid(), "user", List.of(new TextBlock("<Dev> seed"))), user.getPlayerUuid());
        store.appendPublic(new Message(turn.getAssistant().getUuid(), TranscriptStore.PUBLIC_SILENCE, List.of()));
        long size = store.size();
        journal.archive(
                List.of(turn),
                new ChatCheckpoint(size, ChatJournal.digest(store.boundary(size)), journal.lastId(), "", List.of(), List.of()),
                null);
    }

    private static void rememberImpression(WorkspaceRoot root, String id, String text, long generation)
            throws IOException {
        var impression = new MemoryImpression(
                id,
                "location",
                KnowledgeAttr.HISTORICAL,
                UsageMode.CLUE,
                List.of(new MemorySource(
                        MemorySourceKind.CHAT,
                        new ChatSource(null, "evt-strip", DEV, "Dev"),
                        null,
                        null)),
                EvidenceAvailability.RETRIEVABLE,
                new ImpressionProvenance(null, null, null, generation),
                100L,
                null,
                null,
                text,
                null,
                null);
        var store = new ImpressionStore(root.transcript().chatFiles());
        store.restore();
        assertTrue(store.remember(impression));
    }
}