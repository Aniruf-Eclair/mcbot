package mcbot.attention.algorithm;

import static java.util.concurrent.TimeUnit.SECONDS;
import static mcbot.attention.algorithm.WordGraphTest.path;
import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static mcbot.workspace.enums.WorkspaceScope.INSTANCE;
import static org.junit.Assert.*;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import mcbot.attention.algorithm.domain.WordGraphOpenParam;
import mcbot.attention.algorithm.domain.WordLabelQueryParam;
import mcbot.attention.exception.AttentionException;
import mcbot.common.information.InfoPathProvider;
import mcbot.common.information.domain.InfoPath;
import mcbot.platform.storage.Storage;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.session.WorkspaceSession;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WordGraphRuntimeTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static final InfoPath BUILTIN = path("fixture", "vitals", "method:vital", "param:health");
    private static final InfoPath CUSTOM = path("local", "vitals", "method:vital", "param:health", "param:current");
    private static final InfoPath SECOND = path("other", "vitals", "param:health", "param:current");
    private static final WordLabelQueryParam HEALTH = new WordLabelQueryParam("param:health");
    private static final WordGraphOpenParam INPUT = new WordGraphOpenParam(List.of(new InfoPathProvider() {
        @Override public String namespace() { return "fixture"; }
        @Override public List<InfoPath> paths() { return List.of(BUILTIN); }
    }));

    @After
    public void clearStorage() {
        Storage.clear();
    }

    @Test
    public void firstBootWritesBuiltinSnapshotAndKeepsTheMountPrivate() throws Exception {
        var roots = roots(folder.newFolder().toPath(), "a");
        try (var session = WorkspaceSession.open(roots, WordGraphStore.options());
             var runtime = WordGraphRuntime.open(INPUT, () -> session)) {
            assertEquals(BUILTIN, runtime.snapshot().path(BUILTIN.getKey()).orElseThrow());
            var attention = session.moduleFiles(WordGraphStore.OWNER);
            assertEquals(INSTANCE, attention.stat(WordGraphStore.BUILTIN).getSource());
            var json = JsonParser.parseString(attention.read(WordGraphStore.BUILTIN)).getAsJsonObject();
            assertEquals(Set.of("version", "paths"), json.keySet());
            assertEquals(1, json.get("version").getAsInt());
            var entry = json.getAsJsonArray("paths").get(0).getAsJsonObject();
            assertEquals(Set.of("source", "pathId", "labels"), entry.keySet());
            assertEquals("method:vital", entry.getAsJsonArray("labels").get(0).getAsString());
            assertThrows(WorkspaceException.class, () -> attention.stat(WordGraphStore.CUSTOM));
            assertFalse(Files.exists(roots.world().agentWorkspaceDirectory().resolve("attention")));

            for (var caller : List.of(MODEL, LUA, WorkspaceCaller.module("agent"))) {
                var files = session.files(caller);
                assertFalse(files.list("/").contains(WordGraphStore.ROOT));
                assertThrows(WorkspaceException.class, () -> files.list(WordGraphStore.ROOT));
                assertThrows(WorkspaceException.class, () -> files.read(WordGraphStore.BUILTIN));
                assertThrows(WorkspaceException.class, () -> files.write(new WriteParam(WordGraphStore.CUSTOM, "{}")));
            }
            runtime.close();
            assertThrows(WorkspaceException.class, attention::checkOpen);
            assertThrows(AttentionException.class, runtime::snapshot);
        }
    }

    @Test
    public void dynamicPathsAreDurableAcrossWorldsAndIsolatedAcrossInstances() throws Exception {
        var game = folder.newFolder().toPath();
        Storage.install(roots(game, "a"));
        try (var runtime = WordGraphRuntime.openCurrent(INPUT)) {
            var local = runtime.add(CUSTOM);
            var other = runtime.add(SECOND);
            assertTrue(await(local));
            assertTrue(await(other));
            assertFalse(await(runtime.add(CUSTOM)));
            assertFalse(await(runtime.remove(BUILTIN.getKey())));
            var conflict = path("local", "vitals", "method:vital", "param:oxygen");
            assertFailure("attention.word_graph.invalid_path", runtime.add(conflict));
            assertEquals(List.of(CUSTOM.getKey(), SECOND.getKey()), runtime.snapshot().outgoing(HEALTH).get(0).getPaths());
        }

        Storage.install(roots(game, "b"));
        try (var runtime = WordGraphRuntime.openCurrent(INPUT)) {
            var previous = runtime.snapshot();
            assertEquals(CUSTOM, previous.path(CUSTOM.getKey()).orElseThrow());
            assertTrue(await(runtime.remove(CUSTOM.getKey())));
            assertEquals(List.of(SECOND.getKey()), runtime.snapshot().outgoing(HEALTH).get(0).getPaths());
            assertTrue(await(runtime.remove(SECOND.getKey())));
            assertTrue(runtime.snapshot().outgoing(HEALTH).isEmpty());
            assertEquals(2, previous.outgoing(HEALTH).get(0).getPaths().size());
        }

        try (var runtime = WordGraphRuntime.openCurrent(INPUT)) {
            assertTrue(runtime.snapshot().path(CUSTOM.getKey()).isEmpty());
            assertTrue(runtime.snapshot().path(SECOND.getKey()).isEmpty());
            assertEquals(BUILTIN, runtime.snapshot().path(BUILTIN.getKey()).orElseThrow());
        }

        Storage.install(roots(game, "a"));
        try (var shared = WordGraphRuntime.openCurrent(INPUT)) {
            assertTrue(await(shared.add(CUSTOM)));
        }
        Storage.install(roots(folder.newFolder().toPath(), "a"));
        try (var separate = WordGraphRuntime.openCurrent(INPUT)) {
            assertTrue(separate.snapshot().path(CUSTOM.getKey()).isEmpty());
        }
    }

    @Test
    public void worldCopyDoesNotSatisfyTheInstanceMount() throws Exception {
        var roots = roots(folder.newFolder().toPath(), "a");
        var world = roots.world().agentWorkspaceDirectory();
        var lookalike = Files.createDirectories(world.resolve("attention")).resolve("custom-paths.json");
        Files.writeString(lookalike, "{\"version\":1,\"paths\":[{\"source\":\"local\",\"pathId\":\"vitals\","
                + "\"labels\":[\"method:vital\",\"param:health\",\"param:current\"]}]}");
        Storage.install(roots);
        try (var runtime = WordGraphRuntime.openCurrent(INPUT)) {
            assertTrue(runtime.snapshot().path(CUSTOM.getKey()).isEmpty());
        }
        try (var runtime = WordGraphRuntime.open(INPUT, () -> WorkspaceSession.openWorld(world, WordGraphStore.options()))) {
            assertEquals(BUILTIN, runtime.snapshot().path(BUILTIN.getKey()).orElseThrow());
            assertTrue(runtime.snapshot().path(CUSTOM.getKey()).isEmpty());
            assertFailure("attention.word_graph.read_only", runtime.add(CUSTOM));
        }
    }

    @Test
    public void unreadableOrInvalidCustomSnapshotsArePreserved() throws Exception {
        var roots = roots(folder.newFolder().toPath(), "a");
        var directory = Files.createDirectories(roots.instance().workspaceDirectory().resolve("attention"));
        var custom = directory.resolve("custom-paths.json");
        Storage.install(roots);
        for (byte[] contents : List.of(
                "{\"version\":2,\"paths\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "{\"version\":1,\"version\":1,\"paths\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                new byte[] {(byte) 0xff})) {
            Files.write(custom, contents);
            try (var runtime = WordGraphRuntime.openCurrent(INPUT)) {
                assertEquals(BUILTIN, runtime.snapshot().path(BUILTIN.getKey()).orElseThrow());
                assertFailure("attention.word_graph.read_only", runtime.add(CUSTOM));
                assertArrayEquals(contents, Files.readAllBytes(custom));
            }
        }
    }

    @Test
    public void failedWriteDoesNotPublishAndPreviousSnapshotSurvives() throws Exception {
        var roots = roots(folder.newFolder().toPath(), "a");
        Storage.install(roots);
        try (var runtime = WordGraphRuntime.openCurrent(INPUT)) {
            assertTrue(await(runtime.add(CUSTOM)));
            Storage.install(roots);
            assertFailure("workspace.closed", runtime.add(SECOND));
            assertEquals(CUSTOM, runtime.snapshot().path(CUSTOM.getKey()).orElseThrow());
            assertTrue(runtime.snapshot().path(SECOND.getKey()).isEmpty());
        }
        try (var runtime = WordGraphRuntime.openCurrent(INPUT)) {
            assertEquals(CUSTOM, runtime.snapshot().path(CUSTOM.getKey()).orElseThrow());
            assertTrue(runtime.snapshot().path(SECOND.getKey()).isEmpty());
        }
    }

    private static StorageRoots roots(Path game, String world) throws IOException {
        var save = Files.createDirectories(game.resolve("saves").resolve(world));
        return new StorageRoots(() -> game, () -> save);
    }

    private static boolean await(CompletionStage<Boolean> stage) throws Exception {
        return stage.toCompletableFuture().get(5, SECONDS);
    }

    private static void assertFailure(String code, CompletionStage<Boolean> stage) {
        var wrapped = assertThrows(ExecutionException.class, () -> await(stage));
        assertEquals(code, ((mcbot.common.exception.McbotException) wrapped.getCause()).getCode());
    }
}
