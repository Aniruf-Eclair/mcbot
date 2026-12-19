package mcbot.attention.algorithm;

import static mcbot.attention.algorithm.enums.FocusPriority.*;
import static org.junit.Assert.*;

import java.util.Map;
import org.junit.Test;

public class SightHistoryTest {
    @Test public void boundedHistoryRefreshesPositiveHitsAndNeverReplacesThemWithLateOrConflictingSamples() {
        var sight = new SightHistory<String>(200, 2);
        assertEquals(ORIGINAL, sight.observe(1, Map.of("p", "ore", "q", "ore")).get("p"));
        assertEquals(ORIGINAL, sight.observe(2, Map.of("p", "ore")).get("p"));
        assertEquals(FIRST_SEEN, sight.observe(3, Map.of("r", "ore")).get("r"));
        assertEquals(FIRST_SEEN, sight.observe(3, Map.of("r", "ore")).get("r"));
        assertEquals(ORIGINAL, sight.observe(4, Map.of("p", "ore")).get("p"));
        assertEquals(FIRST_SEEN, sight.observe(5, Map.of("q", "ore")).get("q"));
        assertEquals(BLOCK_CHANGE, sight.observe(6, Map.of("p", "stone")).get("p"));
        assertTrue(sight.observe(6, Map.of("p", "ore")).isEmpty());
        assertTrue(sight.observe(4, Map.of("p", "ore")).isEmpty());
        assertEquals(ORIGINAL, sight.observe(7, Map.of("p", "stone")).get("p"));
        assertTrue(sight.observe(207, Map.of()).isEmpty());
        assertEquals(FIRST_SEEN, sight.observe(208, Map.of("p", "stone")).get("p"));
        assertEquals(ORIGINAL, sight.observe(409, Map.of("q", "ore")).get("q"));
    }
}
