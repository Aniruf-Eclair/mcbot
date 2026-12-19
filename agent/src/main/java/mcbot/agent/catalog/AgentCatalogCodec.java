package mcbot.agent.catalog;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.EnumMap;
import java.util.Locale;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.domain.AgentCatalogProviderSlot;
import mcbot.agent.catalog.domain.AgentCatalogRaw;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.exception.AgentException;

/** The standalone catalog and JsonTable row share the same fields except for the row id. */
public final class AgentCatalogCodec {
    public static final String DEFAULT_PROVIDER = "default_provider";
    public static final String PROVIDERS = "providers";
    public static final String MINECRAFT_THINKING_OFF = "minecraft_thinking_off";
    public static final String MINECRAFT_DEV_PROMPT = "minecraft_dev_prompt";
    public static final String UPDATED_AT = "updated_at";
    public static final String API_KEY = "api_key";
    public static final String BASE_URL = "base_url";
    public static final String MODEL = "model";
    public static final String SUPPORTS_THINKING = "supports_thinking";
    public static final String SUPPORTS_THINKING_EFFORT = "supports_thinking_effort";
    public static final String SUPPORTS_IMAGE_INPUT = "supports_image_input";

    private static final Gson GSON = new Gson();

    private AgentCatalogCodec() {}

    public static AgentCatalogRaw toRow(String id, AgentCatalogDocument catalog) {
        AgentCatalogRaw row = new AgentCatalogRaw();
        row.setId(id);
        row.setDefault_provider(catalog.getDefaultProvider());
        row.setMinecraft_thinking_off(catalog.isMinecraftThinkingOff());
        row.setMinecraft_dev_prompt(catalog.isMinecraftDevPrompt());
        row.setUpdated_at(catalog.getUpdatedAt());
        AgentCatalogDocuments.providers(catalog).forEach((provider, slot) -> row.getProviders().put(provider.id(), slot));
        return row;
    }

    public static AgentCatalogDocument fromRow(AgentCatalogRaw row) {
        var slots = new EnumMap<AgentProvider, AgentCatalogProviderSlot>(AgentProvider.class);
        if (row.getProviders() != null) {
            for (var entry : row.getProviders().entrySet()) {
                AgentProvider provider = AgentProvider.fromId(entry.getKey()).orElse(null);
                AgentCatalogProviderSlot slot = entry.getValue();
                if (provider != null && slot != null) {
                    slots.put(provider, AgentCatalogDocuments.normalizeSlot(slot));
                }
            }
        }
        String defaultProvider = row.getDefault_provider();
        return AgentCatalogDocuments.of(
                defaultProvider == null ? AgentProvider.DS.id() : defaultProvider,
                slots,
                row.isMinecraft_thinking_off(),
                row.isMinecraft_dev_prompt(),
                row.getUpdated_at());
    }

    public static JsonObject toJson(AgentCatalogDocument catalog) {
        if (catalog == null) {
            throw AgentException.invalidArgument("catalog 不能为空");
        }
        JsonObject json =
                GSON.toJsonTree(toRow(null, AgentCatalogMerge.normalizeStored(catalog))).getAsJsonObject();
        json.remove("id");
        json.remove("created_at");
        json.remove("deleted_flag");
        return json;
    }

    public static AgentCatalogDocument fromJson(JsonObject json) {
        if (json == null) {
            return AgentCatalogDocuments.empty();
        }
        AgentCatalogRaw row = new AgentCatalogRaw();
        if (json.has(DEFAULT_PROVIDER) && !json.get(DEFAULT_PROVIDER).isJsonNull()) {
            row.setDefault_provider(text(json, DEFAULT_PROVIDER));
        }
        row.setMinecraft_thinking_off(flag(json, MINECRAFT_THINKING_OFF));
        row.setMinecraft_dev_prompt(flag(json, MINECRAFT_DEV_PROMPT));
        JsonElement updatedAt = json.get(UPDATED_AT);
        if (updatedAt != null && !updatedAt.isJsonNull()) {
            try {
                row.setUpdated_at(updatedAt.getAsLong());
            } catch (RuntimeException error) {
                throw AgentException.invalidArgument("updated_at 须为 Unix 秒数", error);
            }
        }
        JsonElement providers = json.get(PROVIDERS);
        if (providers != null && providers.isJsonObject()) {
            providers.getAsJsonObject().entrySet().forEach(entry -> {
                if (entry.getValue().isJsonObject()) {
                    JsonObject slot = entry.getValue().getAsJsonObject();
                    row.getProviders().put(entry.getKey(), AgentCatalogDocuments.slot(
                            text(slot, API_KEY),
                            text(slot, BASE_URL),
                            text(slot, MODEL),
                            flag(slot, SUPPORTS_THINKING),
                            flag(slot, SUPPORTS_THINKING_EFFORT),
                            flag(slot, SUPPORTS_IMAGE_INPUT)));
                }
            });
        }
        return fromRow(row);
    }

    private static String text(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static boolean flag(JsonObject json, String key) {
        return switch (text(json, key).strip().toLowerCase(Locale.ROOT)) {
            case "1", "true", "yes", "on" -> true;
            default -> false;
        };
    }
}