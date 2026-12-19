package mcbot.forge.devtest;

import java.util.List;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.platform.console.Console;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Idempotent arena bootstrap via {@link Console#run} on the server thread. */
public final class DevWorldControlArenaSetup {

    private static final Logger LOG = LoggerFactory.getLogger(DevWorldControlArenaSetup.class);

    private DevWorldControlArenaSetup() {}

    /**
     * Runs the fixed command list once. Must be called on the server thread after {@link Console} is installed.
     *
     * @return {@code true} when every command reported success
     */
    public static boolean run(MinecraftServer server, ForgePlatformContext ctx) {
        if (server == null || ctx == null) {
            return false;
        }
        if (!server.isSameThread()) {
            throw new IllegalStateException("DevWorldControlArenaSetup.run must run on the server thread");
        }
        List<String> commands = DevWorldControlArenaLayout.consoleCommands();
        LOG.info(
                "Aniruf dev-world control: arena setup running {} console commands "
                        + "(origin block {},{} floor Y={})",
                commands.size(),
                DevWorldControlArenaLayout.RUNWAY_MIN_X,
                DevWorldControlArenaLayout.RUNWAY_MIN_Z,
                DevWorldControlArenaLayout.FLOOR_Y);
        for (String command : commands) {
            ConsoleCommandResult result = Console.run(new ConsoleCommandParam(command));
            if (!commandSucceeded(result)) {
                String detail = result != null ? String.join("; ", result.getLines()) : "null result";
                LOG.warn(
                        "Aniruf dev-world control: arena command failed: {} -> {}",
                        command,
                        detail);
                return false;
            }
            LOG.info("Aniruf dev-world control: arena command ok: {}", command);
        }
        LOG.info("Aniruf dev-world control: arena setup complete");
        return true;
    }

    /**
     * {@code fill … replace} on an already-correct volume can report failure with a zero-blocks message; treat that
     * as idempotent success.
     */
    private static boolean commandSucceeded(ConsoleCommandResult result) {
        if (result == null) {
            return false;
        }
        if (result.isSuccess()) {
            return true;
        }
        String detail = String.join(" ", result.getLines()).toLowerCase();
        return detail.contains("没有方块被填充") || detail.contains("no blocks were filled");
    }
}