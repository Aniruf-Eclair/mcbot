package mcbot.forge.aniruf.inventory.menu;

import java.nio.file.Path;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import mcbot.agent.integration.lifecycle.AgentControlEdits;
import mcbot.control.editor.ControlEdits;
import mcbot.control.panel.domain.PublicLogView;
import mcbot.forge.console.ForgePublicLogConfig;
import mcbot.log.broadcast.domain.PublicLogOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** One server owns the menu sessions, the world's log settings and its context reset target. */
public final class ForgeControlServer {
    private static MinecraftServer owner;
    private static ControlEdits current;

    private ForgeControlServer() {}

    public static void start(MinecraftServer server, Path directory, Supplier<CompletionStage<Boolean>> reset,
                             Runnable modelChanged, ForgePublicLogConfig logs) {
        if (current != null) current.close();
        owner = server;
        current = create(directory, server::execute, System::nanoTime, reset, modelChanged, logs);
    }

    public static ControlEdits create(Path directory, Executor server, LongSupplier clock,
                                      Supplier<CompletionStage<Boolean>> reset, Runnable modelChanged,
                                      ForgePublicLogConfig logs) {
        return AgentControlEdits.open(directory, server, clock, reset, modelChanged, () -> new LogPage(logs));
    }

    /** Per-editor baselines stay on the serial disk lane, never in a client request. */
    private static final class LogPage implements AgentControlEdits.WorldPage {
        private final ForgePublicLogConfig logs;
        private PublicLogOptions baseline;

        LogPage(ForgePublicLogConfig logs) {
            this.logs = logs;
            baseline = logs.snapshot();
        }

        @Override public byte[] open(byte[] agentView) {
            return ForgePublicLogWire.open(agentView, logView());
        }

        private PublicLogView logView() {
            return new PublicLogView(baseline.isEnabled(), baseline.isErrorsOnly(),
                    baseline.isToolCalls(), baseline.isAgentErrors());
        }

        @Override public byte[] apply(byte[] data, BooleanSupplier active) {
            var changes = ForgePublicLogWire.readChanges(data);
            if (changes == null) return null;
            baseline = logs.save(baseline, new PublicLogOptions(changes.isEnabled(), changes.isErrorsOnly(),
                    changes.isToolCalls(), changes.isAgentErrors()), active);
            return ForgePublicLogWire.page(logView());
        }
    }

    static ControlEdits forServer(MinecraftServer server) {
        return owner == server ? current : null;
    }

    public static void disconnect(ServerPlayer player) {
        var edits = forServer(player.getServer());
        if (edits == null) return;
        var online = owner.getPlayerList().getPlayer(player.getUUID());
        if (online == null || online == player) edits.disconnect(player.getUUID());
    }

    public static void tick(MinecraftServer server) {
        if (current != null && owner == server) current.tick();
    }

    public static void stop(MinecraftServer server) {
        if (current == null || owner != server) return;
        current.close();
        current = null;
        owner = null;
    }
}
