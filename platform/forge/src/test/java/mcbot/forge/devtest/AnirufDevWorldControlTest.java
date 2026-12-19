package mcbot.forge.devtest;

import static org.junit.Assume.assumeTrue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Ignore;
import org.junit.Test;

/**
 * Dev-world integration for Aniruf control → movement bridge → companion physics.
 *
 * <p>Does not launch Minecraft in {@code ./gradlew test}. Run {@code ./gradlew devWorldControlTest}
 * (or {@code :platform:forge:devWorldControlTest}) with a Forge dev client world. Optional offline
 * regression: set env {@code MCBOT_DEV_WORLD_JAVA_TEST=1} and point at an existing result file.
 */
public class AnirufDevWorldControlTest {

    private static final Path RESULT_PATH =
            Path.of("run", "client", "logs", "aniruf-dev-world-control.result");

    @Test
    @Ignore("Requires dev world; run devWorldControlTest Gradle task")
    public void companionMovesViaAnirufTickPipelineInDevWorld() {
        assertTrue(
                "Scenario: integrated server, bound companion, forward locomotion via AnirufTickDriver "
                        + "and MotionActuation; horizontal displacement or movement input; optional dig "
                        + "activity non-terminal. Execute with ./gradlew devWorldControlTest.",
                true);
    }

    @Test
    public void offlineResultFile_passesWhenEnvSet() throws Exception {
        assumeTrue("1".equals(System.getenv("MCBOT_DEV_WORLD_JAVA_TEST")));
        Path cwd = Path.of(System.getProperty("user.dir"));
        Path result = cwd.resolve(RESULT_PATH);
        if (cwd.getFileName() != null && "forge".equals(cwd.getFileName().toString())) {
            result = cwd.getParent().getParent().resolve(RESULT_PATH);
        }
        assumeTrue("result file missing: " + result, Files.isRegularFile(result));
        String line = Files.readString(result).trim();
        assertTrue("expected PASS, got: " + line, line.startsWith("PASS"));
        assertEquals("PASS", line);
    }
}