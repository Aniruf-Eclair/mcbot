package mcbot.aniruf.experience.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.junit.Test;

public class EdgeResourceTest {

    private static final String EXPECTED_TEXT =
            "临边移动前，先核对下一步的落脚面和下方落差。支撑情况不明时，先停下观察。";

    @Test
    public void topicsIndexListsOnlyEdgeMovement() throws IOException {
        String raw = readUniqueResource("mcbot/experience/topics.txt");
        assertFalse("topics.txt must not have a UTF-8 BOM", raw.startsWith("\uFEFF"));
        assertEquals(List.of("edge_movement"), raw.lines().toList());
    }

    @Test
    public void edgeMovementNoteMatchesReadmeAndHasNoScriptTags() throws IOException {
        String raw = readUniqueResource("mcbot/experience/notes/edge_movement.md");
        assertEquals(EXPECTED_TEXT, raw.strip());
        assertNoScriptTags(raw);
    }

    private static void assertNoScriptTags(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        assertFalse(lower.contains("<lua"));
        assertFalse(lower.contains("<script"));
        assertFalse(lower.contains("<message"));
        assertFalse(lower.contains("<silence"));
        assertFalse(lower.contains("<continue"));
        assertFalse(lower.contains("<wait"));
        assertFalse(lower.contains("<finish"));
        assertFalse(text.contains("minecraft."));
    }

    private static String readUniqueResource(String path) throws IOException {
        ClassLoader loader = EdgeResourceTest.class.getClassLoader();
        List<URL> urls = Collections.list(loader.getResources(path));
        assertEquals("expected exactly one classpath resource: " + path, 1, urls.size());
        try (InputStream stream = loader.getResourceAsStream(path)) {
            assertNotNull("missing classpath resource: " + path, stream);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}