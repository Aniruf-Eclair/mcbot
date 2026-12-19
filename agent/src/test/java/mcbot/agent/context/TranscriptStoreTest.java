package mcbot.agent.context;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class TranscriptStoreTest extends AgentTest {
    private static final Message USER = new Message("u1", "user", List.of(new TextBlock("你好\n\"world\"")));
    private static final Message ASSISTANT = new Message("a1", "assistant", List.of(new TextBlock("收到")));

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private Path area;
    private Path context;
    private Path file;

    @Before
    public void paths() {
        area = temporary.getRoot().toPath().resolve("world/mcbot-workspace");
        context = area.resolve("context");
        file = context.resolve("transcript.jsonl");
    }

    @Test
    public void appendsOneLinePerMessageAndReloadsInOrderWithoutTouchingCatalog() throws IOException {
        Path catalog = temporary.newFolder("mcbot-data").toPath().resolve("agent_catalog.json");
        Files.writeString(catalog, "[{\"api_key\":\"fake-provider-secret\"}]");
        byte[] original = Files.readAllBytes(catalog);
        try (var root = WorkspaceRoot.open(area)) {
            assertTrue(root.transcript().load().isEmpty());
            assertFalse(Files.exists(context));
            root.transcript().append(USER);
            assertEquals(USER.getContent(), root.transcript().load().get(0).getContent());
            root.transcript().append(ASSISTANT);
        }
        List<String> lines = Files.readAllLines(file);
        assertEquals(2, lines.size());
        var first = JsonParser.parseString(lines.get(0)).getAsJsonObject();
        assertEquals("user", first.get("role").getAsString());
        assertEquals("text", first.getAsJsonArray("content").get(0).getAsJsonObject().get("type").getAsString());
        Instant.parse(first.get("recordedAt").getAsString());
        assertFalse(Files.readString(file).contains("api_key"));
        assertFalse(Files.readString(file).contains("fake-provider-secret"));
        assertArrayEquals(original, Files.readAllBytes(catalog));
        try (var reopened = WorkspaceRoot.open(area)) {
            var history = reopened.transcript().load();
            assertEquals(2, history.size());
            assertEquals(USER.getUuid(), history.get(0).getUuid());
            assertEquals(USER.getContent(), history.get(0).getContent());
            assertEquals("assistant", history.get(1).getRole());
            assertEquals(ASSISTANT.getContent(), history.get(1).getContent());
        }
    }

    @Test
    public void separateWorldsAndClosedHandlesCannotShareHistory() throws IOException {
        TranscriptStore stale;
        try (var first = WorkspaceRoot.open(area);
                var second = WorkspaceRoot.open(temporary.newFolder("other").toPath())) {
            stale = first.transcript();
            stale.append(USER);
            assertTrue(second.transcript().load().isEmpty());
            second.transcript().append(ASSISTANT);
            assertEquals(1, stale.load().size());
            assertEquals(USER.getUuid(), stale.load().get(0).getUuid());
        }
        assertThrows(IOException.class, stale::load);
        assertThrows(IOException.class, () -> stale.append(ASSISTANT));
    }

    @Test
    public void missingFileIsEmptyButCorruptLinesAreReported() throws IOException {
        try (var root = WorkspaceRoot.open(area)) {
            Files.createDirectory(context);
            assertTrue(root.transcript().load().isEmpty());
            assertFalse(Files.exists(file));
            root.transcript().append(USER);
            Files.writeString(file, "\n  \n", StandardOpenOption.APPEND);
            assertEquals(1, root.transcript().load().size());
            Files.writeString(file, "{", StandardOpenOption.APPEND);
            var failure = assertThrows(IOException.class, root.transcript()::load);
            assertTrue(failure.getMessage().contains("line 4"));
        }
    }

    @Test
    public void redirectedContextOrTranscriptCannotReadOrWriteAnotherWorld() throws IOException {
        Path other = temporary.newFolder("other").toPath();
        Path target = Files.writeString(other.resolve("transcript.jsonl"), "private");
        try (var root = WorkspaceRoot.open(area)) {
            Files.createSymbolicLink(context, other);
            assertThrows(IOException.class, root.transcript()::load);
            assertThrows(IOException.class, () -> root.transcript().append(USER));
            Files.delete(context);
            Files.createDirectory(context);
            Files.createSymbolicLink(file, target);
            assertThrows(IOException.class, root.transcript()::load);
            assertThrows(IOException.class, () -> root.transcript().append(USER));
            assertEquals("private", Files.readString(target));
        }
    }
}
