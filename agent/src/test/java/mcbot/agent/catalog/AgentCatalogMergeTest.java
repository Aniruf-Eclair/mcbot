package mcbot.agent.catalog;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Map;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.enums.AgentProvider;
import org.junit.Test;

public class AgentCatalogMergeTest extends AgentTest {
    @Test
    public void mergeSkipsMaskedApiKey() {
        AgentCatalogDocument base = AgentCatalogDocuments.of(
                "ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot(
                        "secret-key", "", "deepseek-flash", false, false)),
                false,
                false,
                0L);
        AgentCatalogDocument overlay = AgentCatalogDocuments.of(
                "ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot(
                        "secr***-key", "", "", false, false)),
                false,
                false,
                0L);
        AgentCatalogDocument merged = AgentCatalogMerge.mergeSave(base, overlay);
        assertEquals("secret-key", AgentCatalogDocuments.provider(merged, AgentProvider.DS).getApi_key());
    }

    @Test
    public void mergeSkipsEmptyModelAndBaseUrl() {
        AgentCatalogDocument base = AgentCatalogDocuments.of(
                "ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot(
                        "", "https://api.deepseek.com", "deepseek-flash", false, false)),
                false,
                false,
                0L);
        AgentCatalogDocument overlay = AgentCatalogDocuments.of(
                "ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot(
                        "", "", "", false, false)),
                false,
                false,
                0L);
        AgentCatalogDocument merged = AgentCatalogMerge.mergeSave(base, overlay);
        assertEquals("https://api.deepseek.com", AgentCatalogDocuments.provider(merged, AgentProvider.DS).getBase_url());
        assertEquals("deepseek-flash", AgentCatalogDocuments.provider(merged, AgentProvider.DS).getModel());
    }

    @Test
    public void maskCatalogHidesSecrets() {
        AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                "ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot(
                        "abcdefgh1234", "", "", false, false)),
                false,
                false,
                0L);
        String masked = AgentCatalogDocuments.provider(
                AgentCatalogMerge.maskForClient(catalog), AgentProvider.DS).getApi_key();
        assertTrue(AgentCatalogMerge.isMaskedSecret(masked));
        assertEquals("abcd***1234", masked);
    }
}