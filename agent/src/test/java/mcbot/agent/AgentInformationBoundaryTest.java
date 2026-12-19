package mcbot.agent;

import mcbot.agent.AgentTest;

import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * R1 guard: {@code :agent} production sources must not reference MC information tags
 * ({@code mcbot.common.information}, {@code @InfoMethod}, {@code @InfoParam},
 * {@code MethodTag}, {@code ParamTag}). Integration and gameplay modules keep those APIs.
 */
public class AgentInformationBoundaryTest extends AgentTest {
    private static final Path MAIN_JAVA = Path.of("src/main/java");

    /** Relative paths under {@code src/main/java} allowed to mention information tags (empty for R1). */
    private static final Set<String> ALLOWLIST = Set.of();

    private static final List<Pattern> FORBIDDEN = List.of(
            Pattern.compile("mcbot\\.common\\.information"),
            Pattern.compile("@Info(?:Method|Param)\\b"),
            Pattern.compile("\\bMethodTag\\b"),
            Pattern.compile("\\bParamTag\\b"));

    @Test
    public void productionSourcesHaveNoMcInformationTags() throws IOException {
        if (!Files.isDirectory(MAIN_JAVA)) {
            fail("Run from mod/agent module root; missing " + MAIN_JAVA.toAbsolutePath());
        }
        var violations = new ArrayList<String>();
        try (Stream<Path> files = Files.walk(MAIN_JAVA)) {
            files.filter(p -> p.toString().endsWith(".java")).forEach(path -> {
                String relative = MAIN_JAVA.relativize(path).toString().replace('\\', '/');
                if (ALLOWLIST.contains(relative)) return;
                List<String> lines;
                try {
                    lines = Files.readAllLines(path);
                } catch (IOException e) {
                    throw new RuntimeException(path.toString(), e);
                }
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    for (Pattern pattern : FORBIDDEN) {
                        if (pattern.matcher(line).find()) {
                            violations.add(relative + ":" + (i + 1) + ": " + line.strip());
                            break;
                        }
                    }
                }
            });
        }
        if (!violations.isEmpty()) {
            fail("Agent production code must not use MC information tags (see ALLOWLIST in test):\n"
                    + String.join("\n", violations));
        }
    }
}