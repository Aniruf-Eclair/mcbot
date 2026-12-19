package mcbot.forge.console;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mcbot.platform.storage.Storage;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Optional {@code serverconfig/mcbot-server.toml} keys for console MCP. */
final class ForgeConsoleServerConfig {
    private static final Logger LOG = LoggerFactory.getLogger(ForgeConsoleServerConfig.class);
    static final int DEFAULT_MCP_PORT = 38471;

    private static final Pattern CONSOLE_ENABLED =
            Pattern.compile("(?m)^\\s*consoleEnabled\\s*=\\s*(true|false)\\s*$");
    private static final Pattern MCP_PORT =
            Pattern.compile("(?m)^\\s*mcpPort\\s*=\\s*(\\d+)\\s*$");

    record Settings(boolean consoleEnabled, int mcpPort) {}

    private ForgeConsoleServerConfig() {}

    static Settings read(MinecraftServer server) {
        Path config = Storage.world().serverConfigFile();
        boolean consoleEnabled = true;
        int mcpPort = DEFAULT_MCP_PORT;
        try {
            if (!Files.isRegularFile(config)) {
                return new Settings(consoleEnabled, mcpPort);
            }
            String text = Files.readString(config, StandardCharsets.UTF_8);
            Matcher enabled = CONSOLE_ENABLED.matcher(text);
            if (enabled.find()) {
                consoleEnabled = Boolean.parseBoolean(enabled.group(1));
            }
            Matcher port = MCP_PORT.matcher(text);
            if (port.find()) {
                int parsed = Integer.parseInt(port.group(1));
                if (parsed >= 1 && parsed <= 65535) {
                    mcpPort = parsed;
                } else {
                    LOG.warn("Ignored invalid mcpPort in {}; using {}", config, DEFAULT_MCP_PORT);
                }
            }
        } catch (Exception e) {
            LOG.warn("Failed to read console MCP settings from {}; using defaults: {}", config, e.toString());
        }
        return new Settings(consoleEnabled, mcpPort);
    }
}