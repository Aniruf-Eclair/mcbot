package mcbot.agent.provider;

import java.net.http.HttpClient;
import java.util.Optional;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.domain.AgentCatalogProviderSlot;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.exception.AgentException;

public final class ProviderResolver {

    private ProviderResolver() {}

    public static ResolvedProvider resolve(AgentCatalogDocument catalog) {
        if (catalog == null) {
            throw AgentException.invalidArgument("Catalog is null");
        }
        String defaultRaw = catalog.getDefaultProvider();
        Optional<AgentProvider> provider = AgentProvider.fromId(defaultRaw);
        if (provider.isEmpty()) {
            String label = defaultRaw == null ? "" : defaultRaw.trim();
            throw AgentException.invalidArgument("Unknown default provider: " + label);
        }
        AgentProvider name = provider.get();
        if (name == AgentProvider.CODEX) {
            throw AgentException.invalidArgument(
                    "Codex provider is not supported for catalog HTTP completion");
        }
        AgentCatalogProviderSlot slot = AgentCatalogDocuments.provider(catalog, name);
        String apiKey = trim(slot.getApi_key());
        String baseUrl = trim(slot.getBase_url());
        String model = trim(slot.getModel());
        if (apiKey.isEmpty()) {
            throw AgentException.invalidArgument(
                    "Provider slot is not ready: missing api_key for " + name.id());
        }
        if (baseUrl.isEmpty()) {
            throw AgentException.invalidArgument(
                    "Provider slot is not ready: missing base_url for " + name.id());
        }
        if (model.isEmpty()) {
            throw AgentException.invalidArgument(
                    "Provider slot is not ready: missing model for " + name.id());
        }
        return new ResolvedProvider(name, apiKey, baseUrl, model,
                slot.isSupports_thinking() && !catalog.isMinecraftThinkingOff(), slot.isSupports_image_input());
    }

    public static ChatCompletionClient clientFor(ResolvedProvider resolved, HttpClient httpClient) {
        return createClient(resolved, new ProviderHttpSupport(httpClient, null));
    }

    static ChatCompletionClient createClient(ResolvedProvider resolved, ProviderHttpSupport request) {
        return switch (resolved.getProvider()) {
            case DS, BAILIAN, OPENAI -> new OpenAiCompatClient(resolved, request);
            case CLAUDE -> new ClaudeHttpClient(resolved, request);
            case GOOGLE -> new GoogleHttpClient(resolved, request);
            case CODEX -> throw AgentException.invalidArgument(
                    "Codex provider is not supported for catalog HTTP completion");
        };
    }

    public static ChatCompletionClient resolveClient(AgentCatalogDocument catalog, HttpClient httpClient) {
        return clientFor(resolve(catalog), httpClient);
    }

    private static String trim(String raw) {
        return raw == null ? "" : raw.trim();
    }
}
