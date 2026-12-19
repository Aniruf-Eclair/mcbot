package mcbot.agent.session;

import mcbot.agent.AgentTest;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardOpenOption.APPEND;
import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import mcbot.agent.AgentHost;
import mcbot.agent.context.TranscriptHistory;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.memory.ChatJournal;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.session.WorkspaceSession;
import mcbot.workspace.shell.domain.ShellParam;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Write the v1 on-disk format directly, without using the new storage adapter to seed recovery. */
public class LegacyWorkspaceTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final String PAGE = """
            [{"player":{"uuid":"p","recordedAt":"t","sender":"Dev","text":"你好"},
              "assistant":{"uuid":"a","recordedAt":"t","text":"在呢"},"silent":false}]
            """;
    private static final String SUMMARY = """
            {"summary":"仅闲聊","items":[]}
            """;
    private static final String ID = "h_" + hash(PAGE);
    private static final String TAIL = """
            {"uuid":"p2","recordedAt":"t","role":"user","publicChat":true,"content":[{"type":"text","text":"<Dev> 还在吗"}]}
            {"uuid":"a2","recordedAt":"t","role":"assistant","publicChat":true,"content":[{"type":"text","text":"还在"}]}
            """;

    private static String hash(String text) {
        return ChatJournal.digest(text.getBytes(UTF_8));
    }

    private static String envelope(String payload) {
        return "{\"version\":1,\"payload\":" + payload + ",\"sha256\":\"" + hash(payload) + "\"}";
    }

    private static long legacySave(Path workspace) throws IOException {
        Files.writeString(Files.createDirectories(workspace.resolve("sandbox")).resolve("before.lua"), "return 1");
        Path context = workspace.resolve("context");
        Path archive = Files.createDirectories(context.resolve("archive"));
        Files.writeString(archive.resolve(ID + ".json"), PAGE);
        Files.writeString(archive.resolve("summary-" + ID + ".json"), SUMMARY);
        String prefix = """
                {"uuid":"old","recordedAt":"t","role":"user","content":[{"type":"text","text":"%s"}]}
                {"uuid":"p","recordedAt":"t","role":"user","publicChat":true,"content":[{"type":"text","text":"<Dev> 你好"}]}
                {"uuid":"a","recordedAt":"t","role":"assistant","publicChat":true,"content":[{"type":"text","text":"在呢"}]}
                """.formatted("鱼".repeat(WorkspaceFiles.MAX_FILE_BYTES / 3 + 1));
        byte[] bytes = prefix.getBytes(UTF_8);
        Path raw = Files.write(context.resolve("transcript.jsonl"), bytes);
        Files.writeString(raw, TAIL, APPEND);
        String boundary = ChatJournal.digest(Arrays.copyOfRange(bytes, bytes.length - 4096, bytes.length));
        String saved = ("{\"through\":%d,\"boundary\":\"%s\",\"latestArchive\":\"%s\","
                + "\"summary\":\"仅闲聊\",\"turns\":[],\"echoKeys\":[],\"summaryArchive\":\"%s\"}")
                .formatted(bytes.length, boundary, ID, ID);
        String index = ("{\"entries\":[{\"id\":\"%s\",\"count\":1,\"firstAt\":\"t\",\"lastAt\":\"t\"}],"
                + "\"checkpoint\":%s,\"segments\":[{\"id\":\"%s\",\"digest\":\"%s\"}]}")
                .formatted(ID, saved.replace("仅闲聊", ""), ID, hash(SUMMARY));
        Files.writeString(context.resolve("context-index.json"), envelope(index));
        Files.writeString(context.resolve("session-context.json"), envelope(saved));
        return bytes.length;
    }

    private static PublicChatInput input() {
        return new PublicChatInput("<Dev> 你好", 32000, String::length, null, () -> false);
    }

    @Test
    public void restoresOldArchiveAndCheckpointInPlaceThenReadsAndAppendsOnlyTheSuffix() throws Exception {
        Path world = temporary.getRoot().toPath().resolve("world/mcbot-workspace");
        long through = legacySave(world);
        Path raw = world.resolve("context/transcript.jsonl");
        Object original = Files.getAttribute(raw, "basic:fileKey");
        try (var shared = WorkspaceSession.openWorld(world);
             var host = AgentHost.bind(temporary.newFolder("catalog").toPath(), shared)) {
            host.activate();
            var store = host.workspace().transcript();
            assertTrue(through > WorkspaceFiles.MAX_FILE_BYTES);
            assertEquals("workspace.limit", assertThrows(WorkspaceException.class,
                    () -> shared.moduleFiles("agent").read("/context/transcript.jsonl")).getCode());
            assertEquals("return 1", host.workspace().files().read("/sandbox/before.lua"));
            assertEquals(through + TAIL.getBytes(UTF_8).length, store.size());
            assertEquals(4, TranscriptHistory.loadConversationMessages(store, true).size());
            try (var cursor = store.cursor(through)) {
                assertTrue(cursor.advance());
                assertEquals("p2", cursor.entry().getUuid());
                assertTrue(cursor.advance());
                assertEquals("a2", cursor.entry().getUuid());
                assertFalse(cursor.advance());
                assertEquals(store.size(), cursor.position());
            }
            var session = new PublicChatSession(store);
            var frame = session.begin(input());
            assertEquals("仅闲聊", frame.getSummary());
            assertEquals(1, frame.getTurns().size());
            assertEquals("还在吗", frame.getTurns().get(0).getPlayer().getText());
            assertEquals("你好", session.readArchive(ID).get(0).getPlayer().getText());
            session.accept(frame, "收到");
            assertEquals(original, Files.getAttribute(raw, "basic:fileKey"));
            assertEquals(2, new PublicChatSession(store).begin(input()).getTurns().size());
        }
    }

    @Test
    public void resetRetiresOldWritersButLeavesSharedToolsAndConfigurationAliveAcrossReopen() throws Exception {
        Path world = temporary.getRoot().toPath().resolve("world/mcbot-workspace");
        Path catalog = temporary.newFolder("mcbot-data").toPath();
        Path models = Files.writeString(catalog.resolve("agent_catalog.json"), "[]");
        Path config = Files.writeString(catalog.resolve("agent_context.json"), "{\"custom\":true}");
        long through = legacySave(world);
        try (var shared = WorkspaceSession.openWorld(world)) {
            var model = shared.files(MODEL);
            var lua = shared.files(LUA);
            model.write(new WriteParam("/lua/scripts/demo.lua", "return 2"));
            try (var host = AgentHost.bind(catalog, shared)) {
                host.activate();
                var root = host.workspace();
                var store = root.transcript();
                var files = store.chatFiles();
                var old = new PublicChatSession(store);
                var frame = old.begin(input());
                try (var cursor = store.cursor(through)) {
                    assertTrue(cursor.advance());
                    root.archiveContext();
                    assertThrows(IOException.class, cursor::advance);
                }
                assertThrows(IOException.class, () -> old.accept(frame, "late"));
                assertThrows(IOException.class, () -> files.saveCheckpoint("late"));
                assertThrows(IOException.class, () -> files.saveIndex("late"));
                assertThrows(IOException.class, () -> files.saveSegment(ID, "late"));
                assertFalse(Files.exists(world.resolve("context")));
                try (var entries = Files.list(world.resolve("context-history"))) {
                    var history = entries.toList();
                    assertEquals(1, history.size());
                    Path retired = history.get(0);
                    assertEquals(PAGE, Files.readString(retired.resolve("archive/" + ID + ".json")));
                    assertEquals(SUMMARY, Files.readString(retired.resolve("archive/summary-" + ID + ".json")));
                    assertTrue(Files.size(retired.resolve("transcript.jsonl")) > through);
                    assertTrue(Files.isRegularFile(retired.resolve("session-context.json")));
                    assertTrue(Files.isRegularFile(retired.resolve("context-index.json")));
                    assertThrows(WorkspaceException.class, () -> model.read("/context-history/"
                            + retired.getFileName() + "/session-context.json"));
                }
                assertTrue(root.transcript().load().isEmpty());
                host.silence();
                assertThrows(WorkspaceException.class, () -> root.commands().run(new ShellParam("pwd")));
                assertThrows(IOException.class, root::archiveContext);
                assertEquals("return 1", model.read("/sandbox/before.lua"));
                assertEquals("return 2", lua.read("/lua/scripts/demo.lua"));
                host.activate();
                var fresh = new PublicChatSession(host.workspace().transcript());
                assertTrue(fresh.archives(0, 1).isEmpty());
                var current = fresh.begin(input());
                assertEquals("", current.getSummary());
                assertTrue(current.getTurns().isEmpty());
                assertEquals("", current.getRecalledHistory());
            }
            assertEquals("return 2", lua.read("/lua/scripts/demo.lua"));
            assertEquals("return 1", model.read("/sandbox/before.lua"));
        }
        try (var reopened = AgentHost.open(catalog, world)) {
            var session = new PublicChatSession(reopened.workspace().transcript());
            assertTrue(session.archives(0, 1).isEmpty());
            assertTrue(session.begin(input()).getTurns().isEmpty());
        }
        assertEquals("[]", Files.readString(models));
        assertEquals("{\"custom\":true}", Files.readString(config));
    }
}
