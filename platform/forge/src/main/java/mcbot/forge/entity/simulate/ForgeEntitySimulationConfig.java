package mcbot.forge.entity.simulate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.storage.Storage;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** R0: optional {@code serverconfig/mcbot-server.toml} flag {@code entitySimulationEnabled}. */
final class ForgeEntitySimulationConfig {
    private static final Logger LOG = LoggerFactory.getLogger(ForgeEntitySimulationConfig.class);
    private static final Pattern ENTITY_SIMULATION_ENABLED =
            Pattern.compile("(?m)^\\s*entitySimulationEnabled\\s*=\\s*(true|false)\\s*$");

    private ForgeEntitySimulationConfig() {}

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    static boolean readEnabledFromServerConfig(MinecraftServer server) {
        Path config = Storage.world().serverConfigFile();
        try {
            if (!Files.isRegularFile(config)) {
                return false;
            }
            String text = Files.readString(config, StandardCharsets.UTF_8);
            var matcher = ENTITY_SIMULATION_ENABLED.matcher(text);
            if (!matcher.find()) {
                return false;
            }
            return Boolean.parseBoolean(matcher.group(1));
        } catch (Exception e) {
            LOG.warn("Failed to read entitySimulationEnabled from {}; defaulting to false: {}", config, e.toString());
            return false;
        }
    }
}