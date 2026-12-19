package mcbot.agent.provider;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.Map;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.exception.AgentException;
import org.junit.Test;

public class ProviderResolverTest extends AgentTest {

    private static AgentCatalogDocument readyCatalog(String defaultProvider, AgentProvider slot) {
        return AgentCatalogDocuments.of(
                defaultProvider,
                Map.of(
                        slot,
                        AgentCatalogDocuments.slot(
                                "secret-key-value",
                                "https://example.test/v1",
                                "model-x",
                                false,
                                false)),
                false,
                false,
                0L);
    }

    @Test
    public void resolves_deepseek_alias_to_ds_slot() {
        AgentCatalogDocument catalog = readyCatalog("deepseek", AgentProvider.DS);
        ResolvedProvider resolved = ProviderResolver.resolve(catalog);
        assertEquals(AgentProvider.DS, resolved.getProvider());
        assertEquals("model-x", resolved.getModel());
    }

    @Test
    public void resolves_qw_alias_to_bailian_slot() {
        AgentCatalogDocument catalog = readyCatalog("qw", AgentProvider.BAILIAN);
        ResolvedProvider resolved = ProviderResolver.resolve(catalog);
        assertEquals(AgentProvider.BAILIAN, resolved.getProvider());
    }

    @Test
    public void rejects_unknown_default_provider() {
        AgentCatalogDocument catalog = readyCatalog("not-a-provider", AgentProvider.DS);
        AgentException ex = assertThrows(AgentException.class, () -> ProviderResolver.resolve(catalog));
        assertEquals(AgentException.INVALID_ARGUMENT, ex.getCode());
    }

    @Test
    public void rejects_codex_default_provider() {
        AgentCatalogDocument catalog = readyCatalog("codex", AgentProvider.CODEX);
        AgentException ex = assertThrows(AgentException.class, () -> ProviderResolver.resolve(catalog));
        assertEquals(AgentException.INVALID_ARGUMENT, ex.getCode());
    }

    @Test
    public void rejects_missing_api_key() {
        AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                "ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot("", "https://x/v1", "m", false, false)),
                false,
                false,
                0L);
        AgentException ex = assertThrows(AgentException.class, () -> ProviderResolver.resolve(catalog));
        assertEquals(AgentException.INVALID_ARGUMENT, ex.getCode());
    }

    @Test
    public void rejects_missing_base_url() {
        AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                "ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot("key", " ", "m", false, false)),
                false,
                false,
                0L);
        AgentException ex = assertThrows(AgentException.class, () -> ProviderResolver.resolve(catalog));
        assertEquals(AgentException.INVALID_ARGUMENT, ex.getCode());
    }

    @Test
    public void rejects_missing_model() {
        AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                "ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot("key", "https://x/v1", "", false, false)),
                false,
                false,
                0L);
        AgentException ex = assertThrows(AgentException.class, () -> ProviderResolver.resolve(catalog));
        assertEquals(AgentException.INVALID_ARGUMENT, ex.getCode());
    }
}