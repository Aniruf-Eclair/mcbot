package mcbot.agent.integration.lifecycle;

import java.nio.file.Path;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import mcbot.agent.catalog.AgentPanelSettings;
import mcbot.agent.catalog.AgentSettingsWire;
import mcbot.agent.task.AgentQueryQueue;
import mcbot.control.editor.ControlEdits;

/** World-bound control sessions. Each editor gets its own baselines on a disk lane independent of chat. */
public final class AgentControlEdits {
    private AgentControlEdits() {}

    /** The loader supplies its world settings page. Only serialized client-safe views cross this boundary. */
    public interface WorldPage {
        byte[] open(byte[] agentView);
        /** Return null when the request belongs to an Agent page. */
        byte[] apply(byte[] data, BooleanSupplier active);
    }

    public static ControlEdits open(Path directory, Executor server, LongSupplier clock,
                                    Supplier<CompletionStage<Boolean>> reset, Runnable modelChanged,
                                    Supplier<WorldPage> pages) {
        var disk = new AgentQueryQueue();
        Runnable notifyModelChange = () -> {
            try {
                server.execute(modelChanged);
            } catch (RejectedExecutionException stopping) {
                // The catalog has already been saved. Its previous world's HUD is gone.
            }
        };
        return new ControlEdits(() -> {
            var agent = new AgentPanelSettings(directory);
            var page = pages.get();
            return new ControlEdits.Session(() -> page.open(agent.view()), (data, active) -> {
                var view = page.apply(data, active);
                return view == null ? agent.apply(data, active, notifyModelChange) : view;
            });
        }, AgentSettingsWire::errorCode, server, disk::submit, disk::close, clock, reset);
    }
}
