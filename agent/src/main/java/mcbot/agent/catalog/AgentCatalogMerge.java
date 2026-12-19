package mcbot.agent.catalog;

import java.util.EnumMap;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.domain.AgentCatalogProviderSlot;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.exception.AgentException;

public final class AgentCatalogMerge {
    private AgentCatalogMerge() {}

    public static AgentCatalogDocument normalizeStored(AgentCatalogDocument raw) {
        if (raw == null) {
            return AgentCatalogDocuments.empty();
        }
        String provider = AgentProvider.fromId(raw.getDefaultProvider()).orElse(AgentProvider.DS).id();
        return AgentCatalogDocuments.of(
                provider,
                AgentCatalogDocuments.providers(raw),
                raw.isMinecraftThinkingOff(),
                raw.isMinecraftDevPrompt(),
                raw.getUpdatedAt());
    }

    public static AgentCatalogDocument mergeSave(AgentCatalogDocument base, AgentCatalogDocument overlay) {
        if (base == null || overlay == null) {
            throw AgentException.invalidArgument("catalog 不能为空");
        }
        String provider = AgentProvider.fromId(overlay.getDefaultProvider())
                .map(AgentProvider::id).orElse(base.getDefaultProvider());
        var merged = new EnumMap<>(AgentCatalogDocuments.providers(base));
        for (AgentProvider name : AgentProvider.ordered()) {
            if (!AgentCatalogDocuments.hasProvider(overlay, name)) {
                continue;
            }
            AgentCatalogProviderSlot previous = AgentCatalogDocuments.provider(base, name);
            AgentCatalogProviderSlot patch = AgentCatalogDocuments.provider(overlay, name);
            String key = patch.getApi_key().strip();
            merged.put(name, AgentCatalogDocuments.slot(
                    key.isEmpty() || isMaskedSecret(key) ? previous.getApi_key() : key,
                    patch.getBase_url().isBlank() ? previous.getBase_url() : patch.getBase_url().strip(),
                    patch.getModel().isBlank() ? previous.getModel() : patch.getModel().strip(),
                    patch.isSupports_thinking(),
                    patch.isSupports_thinking_effort(),
                    patch.isSupports_image_input()));
        }
        return AgentCatalogDocuments.of(
                provider, merged, overlay.isMinecraftThinkingOff(), overlay.isMinecraftDevPrompt(), base.getUpdatedAt());
    }

    public static AgentCatalogDocument maskForClient(AgentCatalogDocument catalog) {
        if (catalog == null) {
            throw AgentException.invalidArgument("catalog 不能为空");
        }
        var masked = new EnumMap<AgentProvider, AgentCatalogProviderSlot>(AgentProvider.class);
        AgentCatalogDocuments.providers(catalog).forEach((name, slot) -> masked.put(name, AgentCatalogDocuments.slot(
                maskSecret(slot.getApi_key()),
                slot.getBase_url(),
                slot.getModel(),
                slot.isSupports_thinking(),
                slot.isSupports_thinking_effort(),
                slot.isSupports_image_input())));
        return AgentCatalogDocuments.of(
                catalog.getDefaultProvider(),
                masked,
                catalog.isMinecraftThinkingOff(),
                catalog.isMinecraftDevPrompt(),
                catalog.getUpdatedAt());
    }

    public static boolean isMaskedSecret(String value) {
        return value != null && value.contains("***");
    }

    private static String maskSecret(String key) {
        if (key.isEmpty()) {
            return "";
        }
        return key.length() <= 8 ? "***" : key.substring(0, 4) + "***" + key.substring(key.length() - 4);
    }
}