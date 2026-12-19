package mcbot.agent;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.exception.AgentException;
import mcbot.agent.session.PublicChatLifecycle;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.session.WorkspaceSession;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class AgentHostTest extends AgentTest {
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void openAndCloseLifecycle() throws Exception {
        Path catalog = temporary.newFolder("catalog").toPath();
        Path workspace = temporary.newFolder("workspace").toPath();

        try (AgentHost host = AgentHost.open(catalog, workspace)) {
            assertTrue(host.isActive());
            host.catalog().load();
            host.workspace().files();
        }

        AgentHost inactive = AgentHost.bind(catalog, workspace);
        assertFalse(inactive.isActive());
        assertThrows(AgentException.class, inactive::catalog);
    }

    @Test
    public void firstActivationSeedsEveryProviderAndLaterWorldsKeepLocalEdits() throws Exception {
        Path directory = temporary.getRoot().toPath().resolve("mcbot-data");
        Path file = directory.resolve("agent_catalog.json");
        try (AgentHost first = AgentHost.bind(directory, temporary.newFolder("first").toPath())) {
            assertFalse(Files.exists(file));
            first.activate();
            var rows = JsonParser.parseString(Files.readString(file)).getAsJsonArray();
            assertEquals(1, rows.size());
            var row = rows.get(0).getAsJsonObject();
            assertEquals("minecraft", row.get("id").getAsString());
            assertEquals("ds", row.get("default_provider").getAsString());
            assertTrue(row.get("created_at").getAsLong() > 0);
            assertEquals(row.get("created_at"), row.get("updated_at"));
            var providers = row.getAsJsonObject("providers");
            assertEquals(AgentProvider.ordered().size(), providers.size());
            for (AgentProvider provider : AgentProvider.ordered()) {
                var slot = providers.getAsJsonObject(provider.id());
                for (String key : List.of("api_key", "base_url", "model")) {
                    assertEquals("", slot.get(key).getAsString());
                }
                assertFalse(slot.get("supports_thinking").getAsBoolean());
                assertFalse(slot.get("supports_thinking_effort").getAsBoolean());
            }
        }

        Path other = temporary.newFolder("other").toPath();
        for (String content : List.of("", "[]", "{broken", "[{\"id\":\"minecraft\",\"default_provider\":\"google\"}]")) {
            Files.writeString(file, content);
            try (AgentHost next = AgentHost.open(directory, other)) {
                next.activate();
                assertTrue(next.isActive());
                assertEquals(content, Files.readString(file));
            }
        }
    }

    @Test
    public void catalogSharedAcrossWorkspacesTranscriptIsolated() throws Exception {
        Path catalog = temporary.newFolder("shared-catalog").toPath();
        Path workspaceA = temporary.newFolder("world-a").toPath();
        Path workspaceB = temporary.newFolder("world-b").toPath();

        AgentCatalogDocument saved;
        try (AgentHost first = AgentHost.open(catalog, workspaceA)) {
            saved = first.catalog().mergeAndSave(
                    AgentCatalogDocuments.of(AgentProvider.CLAUDE.id(), Map.of(), false, false, 0L));
            first.workspace().transcript().append(userMessage("world-a-only"));
        }

        try (AgentHost second = AgentHost.open(catalog, workspaceB)) {
            assertEquals(saved.getDefaultProvider(), second.catalog().load().getDefaultProvider());
            assertTrue(second.workspace().transcript().load().isEmpty());
        }

        try (AgentHost reopenA = AgentHost.open(catalog, workspaceA)) {
            assertEquals(1, reopenA.workspace().transcript().load().size());
        }
    }

    @Test
    public void silenceRejectsWorkspaceAccess() throws Exception {
        Path catalog = temporary.newFolder("catalog").toPath();
        Path workspace = temporary.newFolder("workspace").toPath();

        AgentHost host = AgentHost.open(catalog, workspace);
        var workspaceRoot = host.workspace();
        host.silence();
        assertThrows(IOException.class, () -> workspaceRoot.transcript().load());
        assertThrows(AgentException.class, host::workspace);
        host.close();
    }

    @Test(timeout = 15000)
    public void resetOnImmediateRejoinRetiresHandlesEvenWhenTheSilenceJobWasCancelled() throws Exception {
        var catalog = temporary.newFolder("catalog").toPath();
        var previous = new CompletableFuture<WorkspaceFiles>();
        var release = new CompletableFuture<Void>();
        try (var world = WorkspaceSession.openWorld(temporary.newFolder("world").toPath());
             var host = AgentHost.bind(catalog, world);
             var chat = new PublicChatLifecycle(host, null)) {
            chat.submit(chat.generation(), () -> {
                previous.complete(host.workspace().files());
                // Simulate an interrupted request that has not unwound yet.
                release.join();
            }, () -> previous.completeExceptionally(new AssertionError("workspace unavailable")));
            var borrowed = previous.get(5, TimeUnit.SECONDS);
            chat.silence();
            chat.activate();
            var pending = chat.resetContext();
            release.complete(null);
            assertTrue(pending.toCompletableFuture().get(5, TimeUnit.SECONDS));
            assertThrows(WorkspaceException.class, borrowed::checkOpen);
            host.workspace().files().checkOpen();
        } finally {
            release.complete(null);
        }
    }

    private static Message userMessage(String text) {
        return new Message("u-test", "user", List.of(new TextBlock(text)));
    }
}
