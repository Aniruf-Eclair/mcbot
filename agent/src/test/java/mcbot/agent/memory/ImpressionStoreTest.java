package mcbot.agent.memory;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.memory.domain.ChatSource;
import mcbot.agent.memory.domain.ImpressionProvenance;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.MemorySourceKind;
import mcbot.agent.memory.enums.UsageMode;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ImpressionStoreTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

  private static final String ARCHIVE = "h_" + "b".repeat(64);

    @Test
    public void persistsValidatedImpressionsBesideJournal() throws Exception {
        var world = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(world)) {
            TranscriptStore store = root.transcript();
            ImpressionStore impressions = new ImpressionStore(store.chatFiles());
            var row = new MemoryImpression(
                    "imp-store",
                    "commitment",
                    KnowledgeAttr.HISTORICAL,
                    UsageMode.CLUE,
                    List.of(new MemorySource(
                            MemorySourceKind.CHAT, new ChatSource(null, UUID.randomUUID().toString()), null, null)),
                    EvidenceAvailability.RETRIEVABLE,
                    new ImpressionProvenance(null, null, null, 7L),
                    100L,
                    null,
                    null,
                    "玩家答应回来开工",
                    null,
                    "任务句柄仍持有");
            assertTrue(impressions.remember(row));
        }
        try (var root = WorkspaceRoot.open(world)) {
            ImpressionStore impressions = new ImpressionStore(root.transcript().chatFiles());
            impressions.restore();
            assertEquals(1, impressions.index().size());
            assertEquals("imp-store", impressions.index().get("imp-store").getImpressionId());
        }
    }
}