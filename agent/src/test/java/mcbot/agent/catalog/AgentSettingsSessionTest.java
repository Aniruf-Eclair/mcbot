package mcbot.agent.catalog;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import mcbot.agent.catalog.domain.AgentProviderEdit;
import mcbot.agent.catalog.domain.AgentSettingsParam;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.ProviderResolver;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class AgentSettingsSessionTest extends AgentTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private static final String SECRET = "fake-credential-file-only";
    private static final String URL = "https://example.com/chat";
    private AgentCatalogMapper mapper;

    @Before
    public void setUp() {
        mapper = new AgentCatalogMapper(temp.getRoot().toPath());
        mapper.save(AgentCatalogDocuments.of("ds", Map.of(
                AgentProvider.DS, AgentCatalogDocuments.slot(SECRET, URL, "primary", true, true),
                AgentProvider.BAILIAN, AgentCatalogDocuments.slot("qwen-test", URL, "other", false, true),
                AgentProvider.CODEX, AgentCatalogDocuments.slot("ignored", "", "untouched", false, false)
        ), false, true, 0L));
    }

    @Test
    public void imageInputDefaultsOffAndOnlyFollowsTheSameEndpointAndModel() {
        assertFalse(ProviderResolver.resolve(mapper.load()).isImageInputEnabled());
        var json = AgentCatalogCodec.toJson(mapper.load());
        json.getAsJsonObject("providers").getAsJsonObject("ds").addProperty("supports_image_input", true);
        mapper.save(AgentCatalogCodec.fromJson(json));
        assertTrue(ProviderResolver.resolve(mapper.load()).isImageInputEnabled());
        assertTrue(AgentCatalogCodec.toJson(AgentCatalogMerge.maskForClient(mapper.load()))
                .getAsJsonObject("providers").getAsJsonObject("ds").get("supports_image_input").getAsBoolean());

        var same = new AgentProviderEdit("primary", URL, "");
        new AgentSettingsSession(mapper).save(new AgentSettingsParam("ds", Map.of("ds", same), true, false));
        assertTrue(ProviderResolver.resolve(mapper.load()).isImageInputEnabled());
        for (var changed : List.of(new AgentProviderEdit("different", URL, ""),
                new AgentProviderEdit("primary", "https://other.example", "other-key"))) {
            mapper.save(AgentCatalogCodec.fromJson(json));
            new AgentSettingsSession(mapper).save(new AgentSettingsParam("ds", Map.of("ds", changed), true, false));
            assertFalse(ProviderResolver.resolve(mapper.load()).isImageInputEnabled());
        }
    }

    @Test
    public void viewsContainNoCredentialsOrEmbeddedUrlTokens() {
        var view = new AgentSettingsSession(mapper).view();
        assertEquals("ds", view.getDefaultProvider());
        assertEquals(5, view.getProviders().size());
        assertTrue(view.getProviders().get("ds").isHasKey());
        assertFalse(view.getProviders().get("google").isHasKey());
        assertFalse(view.getProviders().containsKey("codex"));
        var wire = new Gson().toJson(view);
        assertFalse(wire.contains("fake"));
        assertFalse(wire.contains("only"));
        assertFalse(wire.contains("qwen-test"));
        assertFalse(wire.contains("ignored"));
        for (String url : List.of("https://name:private@example.com", URL + "?key=private",
                URL + "#private", URL + "/" + SECRET)) {
            mapper.save(AgentCatalogDocuments.of("ds", Map.of(
                    AgentProvider.DS, AgentCatalogDocuments.slot(SECRET, url, SECRET, true, true)), false, false, 0L));
            var hidden = new AgentSettingsSession(mapper).view().getProviders().get("ds");
            assertEquals("", hidden.getBaseUrl());
            assertEquals("", hidden.getModel());
        }
    }

    @Test
    public void switchProviderAndMergeDraftsWithoutLosingKeysOrCapabilities() {
        var original = mapper.load();
        var session = new AgentSettingsSession(mapper);
        var edit = new AgentProviderEdit("new-model", URL, " ");
        session.save(new AgentSettingsParam("qw", Map.of("bailian", edit), true, false));
        var after = mapper.load();
        assertEquals("bailian", after.getDefaultProvider());
        var qwen = after.getProviders().get(AgentProvider.BAILIAN);
        assertEquals("qwen-test", qwen.getApi_key());
        assertEquals("new-model", qwen.getModel());
        assertTrue(qwen.isSupports_thinking_effort());
        assertFalse(qwen.isSupports_thinking());
        assertTrue(after.isMinecraftThinkingOff());
        assertFalse(after.isMinecraftDevPrompt());
        for (var id : AgentProvider.ordered()) {
            if (id != AgentProvider.BAILIAN) assertEquals(original.getProviders().get(id), after.getProviders().get(id));
        }
        assertEquals("new-model", ProviderResolver.resolve(after).getModel());
        assertThrows(AgentException.class, () -> session.save(new AgentSettingsParam("ds", Map.of(), false, false)));
    }

    @Test
    public void invalidOrUnsupportedInputsDoNotTouchDisk() {
        var original = mapper.load();
        var session = new AgentSettingsSession(mapper);
        for (String selected : List.of("other", "codex", "", "google")) {
            assertThrows(AgentException.class, () -> session.save(new AgentSettingsParam(selected, Map.of(), false, true)));
        }
        var validEdit = new AgentProviderEdit("new", URL, SECRET);
        for (String provider : List.of("unknown", "codex")) {
            assertThrows(AgentException.class, () -> session.save(new AgentSettingsParam(
                    "ds", Map.of(provider, validEdit), false, true)));
        }
        assertThrows(AgentException.class, () -> session.save(new AgentSettingsParam(
                "ds", Map.of("qw", validEdit, "bailian", validEdit), false, true)));
        for (var edit : List.of(new AgentProviderEdit("new", URL, "fake***only"),
                new AgentProviderEdit("new", "https://other.example", ""),
                new AgentProviderEdit("new", "https://user:pass@example.com", SECRET),
                new AgentProviderEdit("new", URL + "?token=spoof", SECRET),
                new AgentProviderEdit("new", "file:///tmp/host", SECRET),
                new AgentProviderEdit("new", URL, "a".repeat(513)),
                new AgentProviderEdit("new", URL, "line\nbreak"))) {
            var error = assertThrows(AgentException.class, () -> session.save(new AgentSettingsParam(
                    "ds", Map.of("ds", edit), false, false)));
            assertFalse(error.getMessage().contains(SECRET));
            assertFalse(error.getMessage().contains("spoof"));
            assertEquals(original, mapper.load());
        }
    }

    @Test
    public void endpointChangeRequiresNewKeyAndDoesNotLogTheDraft() {
        var draft = new AgentProviderEdit("r1", "https://proxy.example/v1", "other-test-secret");
        var params = new AgentSettingsParam("ds", Map.of("ds", draft), false, true);
        assertFalse(draft.toString().contains("other-test-secret"));
        assertFalse(params.toString().contains("other-test-secret"));
        new AgentSettingsSession(mapper).save(params);
        var slot = mapper.load().getProviders().get(AgentProvider.DS);
        assertEquals("other-test-secret", slot.getApi_key());
        assertEquals("https://proxy.example/v1", slot.getBase_url());
        assertTrue(slot.isSupports_thinking());
        assertTrue(slot.isSupports_thinking_effort());
    }

    @Test
    public void sameSecondConcurrentEditsAndExternalKeyChangesInvalidateOlderDrafts() throws Exception {
        var first = new AgentSettingsSession(mapper);
        var second = new AgentSettingsSession(new AgentCatalogMapper(temp.getRoot().toPath()));
        first.save(new AgentSettingsParam("bailian", Map.of(), false, true));
        assertThrows(AgentException.class, () -> second.save(new AgentSettingsParam("ds", Map.of(), true, false)));
        var third = new AgentSettingsSession(mapper);
        var file = temp.getRoot().toPath().resolve("agent_catalog.json");
        var changed = Files.readString(file).replace(SECRET, "external-replacement");
        Files.writeString(file, changed);
        assertThrows(AgentException.class, () -> third.save(new AgentSettingsParam("ds", Map.of(), false, true)));
        assertEquals(changed, Files.readString(file));
    }
}
