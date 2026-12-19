package mcbot.agent.catalog;

import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.agent.context.mapper.ChatConfigMapper;
import mcbot.common.config.ConfigSnapshot;

/** One authorized editor's independent optimistic baselines. Runs only on the settings disk lane. */
public final class AgentPanelSettings {
    private final ChatConfigMapper chat;
    private AgentSettingsSession models;
    private ConfigSnapshot context;

    public AgentPanelSettings(Path directory) {
        var catalog = new AgentCatalogMapper(directory);
        chat = new ChatConfigMapper(directory);
        catalog.initializeIfMissing();
        chat.initializeIfMissing();
        models = new AgentSettingsSession(catalog);
        context = chat.load();
    }

    public byte[] view() {
        return AgentSettingsWire.view(models.view(), context);
    }

    public byte[] apply(byte[] data, BooleanSupplier active, Runnable modelChanged) {
        var changes = AgentSettingsWire.readChanges(data);
        if (changes.getModels() != null) {
            var previous = models.selectedModel();
            models = models.save(changes.getModels(), active);
            if (!previous.equals(models.selectedModel())) modelChanged.run();
            return AgentSettingsWire.view(models.view(), null);
        }
        context = chat.save(context, changes.getContext(), active);
        return AgentSettingsWire.view(null, context);
    }
}
