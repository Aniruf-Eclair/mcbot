package mcbot.forge.ui;

import static mcbot.control.editor.constant.ControlProtocol.*;

import java.util.function.Consumer;
import mcbot.agent.catalog.AgentSettingsWire;
import mcbot.agent.ui.AgentSettingsScreen;
import mcbot.control.panel.ui.ControlPanelScreen;
import mcbot.forge.aniruf.inventory.menu.ForgePublicLogWire;
import mcbot.platform.ui.UiHost;

/** Client assembly for a single authorized navigation. Only the pending page receives its reply. */
final class ForgeControlPanel implements AutoCloseable {
    private final AgentSettingsScreen models;
    private final ControlPanelScreen panel;

    ForgeControlPanel(byte[] data, Consumer<byte[]> send, Runnable onExit) {
        var view = AgentSettingsWire.readView(data);
        models = AgentSettingsScreen.embedded(view.getModels(), changes -> send.accept(AgentSettingsWire.changes(changes)));
        panel = ControlPanelScreen.show(models, AgentSettingsWire.context(view),
                changes -> send.accept(AgentSettingsWire.changes(changes)), () -> send.accept(resetContext()),
                ForgePublicLogWire.readView(data), logs -> send.accept(ForgePublicLogWire.page(logs)), onExit);
    }

    UiHost host() {
        return panel;
    }

    void saved(int code, byte[] data) {
        if (panel.isResetting()) {
            panel.resetFinished(code == CONTEXT_RESET && data.length == 0);
            return;
        }
        if (code != SAVED) {
            var error = AgentSettingsWire.message(code);
            if (models.isSaving()) models.saveFailed(error);
            else panel.saveFailed(error);
            return;
        }
        if (panel.isSavingLogs()) {
            panel.logsApplied(ForgePublicLogWire.readView(data));
            return;
        }
        var fresh = AgentSettingsWire.readView(data);
        if (models.isSaving()) models.applied(fresh.getModels());
        else panel.applied(AgentSettingsWire.context(fresh));
    }

    @Override public void close() {
        // A forced discard may skip the native window's onClosed callback.
        try {
            models.fireOnClose();
        } finally {
            panel.fireOnClose();
        }
    }
}
