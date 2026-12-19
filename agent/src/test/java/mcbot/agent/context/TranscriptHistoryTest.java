package mcbot.agent.context;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class TranscriptHistoryTest extends AgentTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void loadConversationMessages_maps_roles_and_tool_result_user_lines() throws Exception {
        try (WorkspaceRoot workspace = openWorkspace()) {
            workspace.transcript()
                    .append(new Message(UUID.randomUUID().toString(), "user", List.of(new TextBlock("hello"))));
            workspace.transcript()
                    .append(new Message(UUID.randomUUID().toString(), "assistant", List.of(new TextBlock("hi there"))));
            workspace.transcript()
                    .append(new Message(
                            UUID.randomUUID().toString(),
                            "user",
                            List.of(new TextBlock("[tool_result echo id=c1] ok"))));
            List<ChatMessage> messages = TranscriptHistory.loadConversationMessages(workspace.transcript());
            assertEquals(3, messages.size());
            assertEquals("user", messages.get(0).getRole());
            assertEquals("hello", messages.get(0).getContent());
            assertEquals("assistant", messages.get(1).getRole());
            assertTrue(messages.get(2).getContent().startsWith("[tool_result "));
        }
    }

    @Test
    public void cap_keeps_recent_suffix_within_entry_and_char_limits() throws Exception {
        try (var workspace = openWorkspace()) {
            for (int i = 0; i < QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES + 5; i++) {
                workspace.transcript().append(new Message("id-" + i, "user", List.of(new TextBlock("m" + i))));
            }
            var capped = TranscriptHistory.loadConversationMessages(workspace.transcript());
            assertEquals(QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES, capped.size());
            assertEquals("m5", capped.get(0).getContent());
            assertEquals("m" + (QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES + 4),
                    capped.get(capped.size() - 1).getContent());
        }
    }

    private WorkspaceRoot openWorkspace() throws Exception {
        Path area = temporary.getRoot().toPath().resolve("world/mcbot-workspace");
        return WorkspaceRoot.open(area);
    }
}
