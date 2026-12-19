package mcbot.agent.catalog;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.enums.AgentProvider;
import org.junit.Test;

public class AgentCatalogCodecTest extends AgentTest {
    @Test
    public void readsPartialRuntimeWithAliasesAndLegacyFlags() {
        JsonObject raw = JsonParser.parseString("""
                {"providers": {"DeepSeek": {"model":"flash", "supports_thinking":"yes"},
                               "qw": {"api_key":"key"}, "google":null, "other":{}},
                 "minecraft_dev_prompt": "ON", "minecraft_thinking_off": 1}
                """).getAsJsonObject();
        AgentCatalogDocument decoded = AgentCatalogCodec.fromJson(raw);
        assertEquals("ds", decoded.getDefaultProvider());
        assertEquals("flash", AgentCatalogDocuments.provider(decoded, AgentProvider.DS).getModel());
        assertTrue(AgentCatalogDocuments.provider(decoded, AgentProvider.DS).isSupports_thinking());
        assertEquals("key", AgentCatalogDocuments.provider(decoded, AgentProvider.BAILIAN).getApi_key());
        assertTrue(decoded.isMinecraftDevPrompt());
        assertTrue(decoded.isMinecraftThinkingOff());
        assertFalse(AgentCatalogCodec.toJson(decoded).getAsJsonObject("providers").has("other"));
    }

    @Test
    public void roundTripsSnakeCaseCatalog() {
        AgentCatalogDocument original = AgentCatalogDocuments.of(
                "bailian",
                Map.of(AgentProvider.BAILIAN, AgentCatalogDocuments.slot(
                        "sk-test", "https://example.com", "qwen3.8-flash", true, false)),
                true,
                false,
                1_234_567_890L);
        JsonObject json = AgentCatalogCodec.toJson(original);
        assertEquals("bailian", json.get(AgentCatalogCodec.DEFAULT_PROVIDER).getAsString());
        assertTrue(json.get(AgentCatalogCodec.MINECRAFT_THINKING_OFF).getAsBoolean());
        assertEquals(1_234_567_890L, json.get(AgentCatalogCodec.UPDATED_AT).getAsLong());
        AgentCatalogDocument decoded = AgentCatalogCodec.fromJson(json);
        assertEquals("bailian", decoded.getDefaultProvider());
        assertEquals("sk-test", AgentCatalogDocuments.provider(decoded, AgentProvider.BAILIAN).getApi_key());
        assertEquals("qwen3.8-flash", AgentCatalogDocuments.provider(decoded, AgentProvider.BAILIAN).getModel());
        assertEquals(AgentProvider.ordered().size(), AgentCatalogDocuments.providers(decoded).size());
    }

    @Test
    public void saveIncludesAllProviders() {
        AgentCatalogDocument document = AgentCatalogDocuments.empty();
        JsonObject json = AgentCatalogCodec.toJson(document);
        JsonObject providers = json.getAsJsonObject(AgentCatalogCodec.PROVIDERS);
        for (AgentProvider provider : AgentProvider.ordered()) {
            assertTrue(providers.has(provider.id()));
        }
        assertFalse(json.get(AgentCatalogCodec.MINECRAFT_DEV_PROMPT).getAsBoolean());
    }
}