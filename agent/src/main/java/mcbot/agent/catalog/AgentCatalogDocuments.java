package mcbot.agent.catalog;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.domain.AgentCatalogProviderSlot;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.exception.AgentException;

public final class AgentCatalogDocuments {
    private static final AgentCatalogProviderSlot EMPTY_SLOT = emptySlot();

    private AgentCatalogDocuments() {}

    public static AgentCatalogDocument empty() {
        return of(AgentProvider.DS.id(), Map.of(), false, false, 0L);
    }

    /** For local selection changes only. Never include a credential or an endpoint. */
    public static String selectedModel(AgentCatalogDocument catalog) {
        return AgentProvider.fromId(catalog.getDefaultProvider())
                .map(id -> id.id() + ":" + provider(catalog, id).getModel().strip())
                .orElse("");
    }

    public static AgentCatalogDocument of(
            String defaultProvider,
            Map<AgentProvider, AgentCatalogProviderSlot> providers,
            boolean minecraftThinkingOff,
            boolean minecraftDevPrompt,
            Long updatedAt) {
        if (defaultProvider == null) {
            throw AgentException.invalidArgument("default_provider 不能为空");
        }
        EnumMap<AgentProvider, AgentCatalogProviderSlot> slots = new EnumMap<>(AgentProvider.class);
        if (providers != null) {
            for (Map.Entry<AgentProvider, AgentCatalogProviderSlot> entry : providers.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    slots.put(entry.getKey(), entry.getValue());
                }
            }
        }
        AgentCatalogDocument document = new AgentCatalogDocument();
        document.setDefaultProvider(defaultProvider);
        document.setProviders(Collections.unmodifiableMap(slots));
        document.setMinecraftThinkingOff(minecraftThinkingOff);
        document.setMinecraftDevPrompt(minecraftDevPrompt);
        document.setUpdatedAt(updatedAt == null ? 0L : updatedAt);
        return document;
    }

    public static AgentCatalogProviderSlot emptySlot() {
        return slot("", "", "", false, false);
    }

    public static AgentCatalogProviderSlot slot(
            String apiKey,
            String baseUrl,
            String model,
            boolean supportsThinking,
            boolean supportsThinkingEffort) {
        return slot(apiKey, baseUrl, model, supportsThinking, supportsThinkingEffort, false);
    }

    public static AgentCatalogProviderSlot slot(
            String apiKey, String baseUrl, String model, boolean supportsThinking,
            boolean supportsThinkingEffort, boolean supportsImageInput) {
        return new AgentCatalogProviderSlot(
                apiKey == null ? "" : apiKey,
                baseUrl == null ? "" : baseUrl,
                model == null ? "" : model,
                supportsThinking,
                supportsThinkingEffort,
                supportsImageInput);
    }

    /** Normalizes partial JsonTable slots that may omit constructor-side coalescing. */
    public static AgentCatalogProviderSlot normalizeSlot(AgentCatalogProviderSlot raw) {
        if (raw == null) {
            return emptySlot();
        }
        return slot(
                raw.getApi_key(),
                raw.getBase_url(),
                raw.getModel(),
                raw.isSupports_thinking(),
                raw.isSupports_thinking_effort(),
                raw.isSupports_image_input());
    }

    public static AgentCatalogProviderSlot provider(AgentCatalogDocument catalog, AgentProvider name) {
        if (name == null) {
            throw AgentException.invalidArgument("provider 不能为空");
        }
        Map<AgentProvider, AgentCatalogProviderSlot> providers = catalog.getProviders();
        if (providers == null) {
            return EMPTY_SLOT;
        }
        return providers.getOrDefault(name, EMPTY_SLOT);
    }

    /** An omitted provider in a partial runtime must leave the stored capability flags intact. */
    public static boolean hasProvider(AgentCatalogDocument catalog, AgentProvider name) {
        Map<AgentProvider, AgentCatalogProviderSlot> providers = catalog.getProviders();
        return providers != null && providers.containsKey(name);
    }

    public static Map<AgentProvider, AgentCatalogProviderSlot> providers(AgentCatalogDocument catalog) {
        EnumMap<AgentProvider, AgentCatalogProviderSlot> complete = new EnumMap<>(AgentProvider.class);
        for (AgentProvider provider : AgentProvider.ordered()) {
            complete.put(provider, provider(catalog, provider));
        }
        return Collections.unmodifiableMap(complete);
    }

    public static AgentCatalogDocument withUpdatedAt(AgentCatalogDocument catalog, Long next) {
        return of(
                catalog.getDefaultProvider(),
                catalog.getProviders(),
                catalog.isMinecraftThinkingOff(),
                catalog.isMinecraftDevPrompt(),
                next);
    }
}
