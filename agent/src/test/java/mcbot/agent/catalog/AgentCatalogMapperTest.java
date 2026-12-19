package mcbot.agent.catalog;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.agent.exception.AgentException;
import mcbot.common.exception.CommonException;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class AgentCatalogMapperTest extends AgentTest {
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private Path directory;
    private Path file;
    private AgentCatalogMapper mapper;

    @Before
    public void setUp() {
        directory = temporary.getRoot().toPath().resolve("mcbot-data");
        file = directory.resolve("agent_catalog.json");
        mapper = new AgentCatalogMapper(directory);
    }

    @Test
    public void missingTableReturnsDefaultsWithoutCreatingDirectory() {
        AgentCatalogDocument empty = mapper.load();
        assertEquals("ds", empty.getDefaultProvider());
        assertFalse(empty.isMinecraftThinkingOff());
        assertFalse(empty.isMinecraftDevPrompt());
        assertEquals(Long.valueOf(0), empty.getUpdatedAt());
        var masked = AgentCatalogMerge.maskForClient(empty);
        assertEquals("ds", masked.getDefaultProvider());
        assertEquals(Long.valueOf(0), masked.getUpdatedAt());
        assertThrows(AgentException.class, () -> mapper.mergeAndSave(null));
        assertFalse(Files.exists(directory));
    }

    @Test
    public void saveReplacesSingleSnakeCaseRowAndRefreshesTimestamp() throws IOException {
        AgentCatalogDocument saved = mapper.save(AgentCatalogDocuments.of(" QW ",
                Map.of(AgentProvider.BAILIAN, AgentCatalogDocuments.slot(
                        "key", "https://example.com", "model-a", true, true)), true, true, 0L));
        assertTrue(saved.getUpdatedAt() > 0);
        JsonObject row = rows().get(0).getAsJsonObject();
        assertEquals("minecraft", row.remove("id").getAsString());
        assertTrue(row.remove("created_at").getAsLong() > 0);
        if (row.has("deleted_flag")) {
            assertFalse(row.remove("deleted_flag").getAsBoolean());
        }
        assertEquals(AgentCatalogCodec.toJson(saved), row);
        assertEquals("bailian", row.get("default_provider").getAsString());
        JsonObject slot = row.getAsJsonObject("providers").getAsJsonObject("bailian");
        assertEquals("key", slot.get("api_key").getAsString());
        assertEquals("https://example.com", slot.get("base_url").getAsString());
        assertTrue(slot.get("supports_thinking").getAsBoolean());
        assertTrue(slot.get("supports_thinking_effort").getAsBoolean());
        AgentCatalogDocument reloaded = new AgentCatalogMapper(directory).load();
        assertEquals(saved.getUpdatedAt(), reloaded.getUpdatedAt());
        assertTrue(reloaded.isMinecraftThinkingOff());
        assertTrue(reloaded.isMinecraftDevPrompt());
        assertEquals("model-a", AgentCatalogDocuments.provider(reloaded, AgentProvider.BAILIAN).getModel());

        mapper.save(AgentCatalogDocuments.empty());
        assertEquals(1, rows().size());
        assertEquals("", AgentCatalogDocuments.provider(mapper.load(), AgentProvider.BAILIAN).getApi_key());
    }

    @Test
    public void mergeUpsertsAndPreservesCredentialsAndUnmentionedProviders() throws IOException {
        mapper.mergeAndSave(AgentCatalogDocuments.of("google", Map.of(
                AgentProvider.GOOGLE, AgentCatalogDocuments.slot("short", "url", "old", false, false),
                AgentProvider.DS, AgentCatalogDocuments.slot("another", "", "other", true, true)),
                true, false, 0L));
        var patch = AgentCatalogDocuments.of("unknown", Map.of(
                AgentProvider.GOOGLE, AgentCatalogDocuments.slot("***", " ", " new ", true, false)),
                false, true, 0L);
        new AgentCatalogMapper(directory).mergeAndSave(patch);
        assertEquals(1, rows().size());
        AgentCatalogDocument merged = mapper.load();
        assertEquals("google", merged.getDefaultProvider());
        assertFalse(merged.isMinecraftThinkingOff());
        assertTrue(merged.isMinecraftDevPrompt());
        assertEquals("short", AgentCatalogDocuments.provider(merged, AgentProvider.GOOGLE).getApi_key());
        assertEquals("url", AgentCatalogDocuments.provider(merged, AgentProvider.GOOGLE).getBase_url());
        assertEquals("new", AgentCatalogDocuments.provider(merged, AgentProvider.GOOGLE).getModel());
        assertTrue(AgentCatalogDocuments.provider(merged, AgentProvider.GOOGLE).isSupports_thinking());
        assertTrue(AgentCatalogDocuments.provider(merged, AgentProvider.DS).isSupports_thinking_effort());
        assertEquals("***", AgentCatalogDocuments.provider(
                AgentCatalogMerge.maskForClient(merged), AgentProvider.GOOGLE).getApi_key());
    }

    @Test
    public void maskedViewRoundTripsWithinOneInstanceWithoutReplacingStoredKey() throws IOException {
        var overlay = AgentCatalogDocuments.of("qw", Map.of(AgentProvider.BAILIAN,
                AgentCatalogDocuments.slot("abcd-secret-1234", "", "old", true, false)), true, false, 0L);
        var saved = AgentCatalogMerge.maskForClient(mapper.mergeAndSave(overlay));
        assertEquals("bailian", saved.getDefaultProvider());
        assertTrue(saved.isMinecraftThinkingOff());
        assertEquals("abcd***1234", AgentCatalogDocuments.provider(saved, AgentProvider.BAILIAN).getApi_key());
        JsonArray table = rows();
        assertEquals(1, table.size());
        assertEquals("minecraft", table.get(0).getAsJsonObject().get("id").getAsString());

        var nextWorld = new AgentCatalogMapper(directory);
        var read = AgentCatalogMerge.maskForClient(nextWorld.load());
        assertEquals(saved, read);
        AgentCatalogDocuments.provider(read, AgentProvider.BAILIAN).setModel("new");
        var updated = AgentCatalogMerge.maskForClient(nextWorld.mergeAndSave(read));
        assertEquals("abcd***1234", AgentCatalogDocuments.provider(updated, AgentProvider.BAILIAN).getApi_key());
        var stored = AgentCatalogDocuments.provider(mapper.load(), AgentProvider.BAILIAN);
        assertEquals("abcd-secret-1234", stored.getApi_key());
        assertEquals("new", stored.getModel());

        var other = new AgentCatalogMapper(temporary.getRoot().toPath().resolve("other/mcbot-data"));
        var otherView = AgentCatalogMerge.maskForClient(other.load());
        assertEquals("ds", otherView.getDefaultProvider());
        assertEquals("", AgentCatalogDocuments.provider(otherView, AgentProvider.BAILIAN).getApi_key());
    }

    @Test
    public void loadsPartialTableWithoutRewritingIt() throws IOException {
        Files.createDirectories(directory);
        String original = """
                [{"id":"minecraft","default_provider":"Qwen",
                  "providers":{"qw":{"model":"flash"},"unknown":{"model":"ignored"}}}]
                """;
        Files.writeString(file, original);
        AgentCatalogDocument loaded = mapper.load();
        assertEquals("bailian", loaded.getDefaultProvider());
        assertEquals("flash", AgentCatalogDocuments.provider(loaded, AgentProvider.BAILIAN).getModel());
        assertEquals("", AgentCatalogDocuments.provider(loaded, AgentProvider.BAILIAN).getApi_key());
        assertEquals(AgentProvider.ordered().size(), AgentCatalogDocuments.providers(loaded).size());
        assertEquals(original, Files.readString(file));
    }

    @Test
    public void invalidTableIsNotOverwritten() throws IOException {
        Files.createDirectories(directory);
        Files.writeString(file, "{}");
        assertThrows(CommonException.class, mapper::load);
        CommonException error = assertThrows(CommonException.class,
                () -> mapper.mergeAndSave(AgentCatalogDocuments.empty()));
        assertEquals("common.json_table.invalid_json", error.getCode());
        assertEquals("{}", Files.readString(file));
    }

    private JsonArray rows() throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonArray();
    }
}
