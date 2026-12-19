package mcbot.agent;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.spi.ToolProvider;
import org.junit.Test;

/** Inspect production bytecode, including method references and inferred return types. */
public class AgentBoundariesTest extends AgentTest {
    private static final String PREFIX = "mcbot.agent.";

    @Test
    public void agentFeaturesHaveNoDependencyCyclesOrMemoryToPromptProjection() throws Exception {
        var classes = Path.of(AgentHost.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var report = new StringWriter();
        var output = new PrintWriter(report);
        var jdeps = ToolProvider.findFirst("jdeps").orElseThrow();
        int status = jdeps.run(output, output, "-verbose:class", "-filter:none", classes.toString());
        output.flush();
        assertEquals(report.toString(), 0, status);
        Map<String, Set<String>> edges = new HashMap<>();
        for (String line : report.toString().lines().toList()) {
            var parts = line.strip().split("\\s+");
            if (parts.length < 3 || !parts[0].startsWith(PREFIX) || !parts[2].startsWith(PREFIX)) continue;
            String from = feature(parts[0]);
            String to = feature(parts[2]);
            if (from.equals(to)) continue;
            edges.computeIfAbsent(from, ignored -> new HashSet<>()).add(to);
            if ("memory".equals(from)) {
                assertFalse(line, parts[2].startsWith(PREFIX + "context.PublicChatProjection"));
                assertFalse(line, parts[2].startsWith(PREFIX + "context.RecallProjection"));
            }
        }
        assertTrue(edges.keySet().containsAll(Set.of("runtime", "provider", "session", "memory", "context")));
        while (!edges.isEmpty()) {
            // Repeatedly discard owners whose dependencies have already been resolved.
            var remaining = Set.copyOf(edges.keySet());
            boolean progress = edges.values().removeIf(targets -> targets.stream().noneMatch(remaining::contains));
            assertTrue("Cyclic agent dependencies " + edges, progress);
        }
    }

    private static String feature(String className) {
        return className.substring(PREFIX.length()).split("[.$]", 2)[0];
    }
}
