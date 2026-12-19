package mcbot.aniruf.experience.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import mcbot.aniruf.experience.catalog.constant.CatalogLimits;
import mcbot.aniruf.experience.catalog.domain.TopicParam;
import mcbot.aniruf.experience.catalog.domain.TopicResult;
import mcbot.aniruf.experience.catalog.enums.TopicStatus;
import org.junit.Test;

public class CatalogSmokeTest {

    private static final String EXPECTED_EDGE_TEXT =
            "临边移动前，先核对下一步的落脚面和下方落差。支撑情况不明时，先停下观察。";

    private static final String TOPICS = CatalogLimits.TOPICS_RESOURCE;
    private static final String NOTE_EDGE = CatalogLimits.NOTES_PREFIX + "edge_movement.md";

    @Test
    public void productionEdgeMovementIsFoundWithReadmeText() {
        ExperienceCatalog catalog =
                ExperienceCatalog.load(CatalogSmokeTest.class.getClassLoader());
        assertTrue(catalog.topics().contains("edge_movement"));

        TopicResult result = catalog.read(new TopicParam("edge_movement"));
        assertEquals(TopicStatus.FOUND, result.getStatus());
        assertEquals("edge_movement", result.getTopic());
        assertEquals(EXPECTED_EDGE_TEXT, result.getText());
    }

    @Test
    public void unlistedTopicIsNotFoundWhenManifestHealthy() {
        ExperienceCatalog catalog =
                ExperienceCatalog.load(CatalogSmokeTest.class.getClassLoader());
        TopicResult result = catalog.read(new TopicParam("unlisted_fixture"));
        assertEquals(TopicStatus.NOT_FOUND, result.getStatus());
        assertEquals("unlisted_fixture", result.getTopic());
        assertNull(result.getText());
    }

    @Test
    public void invalidTopicInputsReturnInvalidTopicWithNullFields() {
        ExperienceCatalog catalog =
                ExperienceCatalog.load(CatalogSmokeTest.class.getClassLoader());

        assertInvalid(catalog.read(null));
        assertInvalid(catalog.read(new TopicParam()));
        assertInvalid(catalog.read(new TopicParam("")));
        assertInvalid(catalog.read(new TopicParam("   ")));
        assertInvalid(catalog.read(new TopicParam("../a")));
        assertInvalid(catalog.read(new TopicParam("Edge")));
    }

    @Test
    public void corruptedManifestMakesLegalTopicUnavailable() throws IOException {
        Path root = Files.createTempDirectory("smoke-bad-manifest");
        write(root, TOPICS, "z_topic\nedge_movement\n");
        write(root, NOTE_EDGE, "ignored\n");

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        assertTrue(catalog.topics().isEmpty());
        TopicResult result = catalog.read(new TopicParam("edge_movement"));
        assertEquals(TopicStatus.UNAVAILABLE, result.getStatus());
        assertEquals("edge_movement", result.getTopic());
        assertNull(result.getText());
    }

    @Test
    public void listedTopicWithCorruptedNoteIsUnavailable() throws IOException {
        Path root = Files.createTempDirectory("smoke-bad-note");
        write(root, TOPICS, "edge_movement\n");
        writeBytes(root, NOTE_EDGE, new byte[] {(byte) 0xFF, (byte) 0xFE, 0x0A});

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        TopicResult result = catalog.read(new TopicParam("edge_movement"));
        assertEquals(TopicStatus.UNAVAILABLE, result.getStatus());
        assertEquals("edge_movement", result.getTopic());
        assertNull(result.getText());
    }

    @Test
    public void concurrentReadsOnSameInstanceDoNotInterfere() throws Exception {
        ExperienceCatalog catalog =
                ExperienceCatalog.load(CatalogSmokeTest.class.getClassLoader());
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<TopicResult>> tasks = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                tasks.add(() -> catalog.read(new TopicParam("edge_movement")));
            }
            for (Future<TopicResult> future : pool.invokeAll(tasks)) {
                TopicResult result = future.get();
                assertEquals(TopicStatus.FOUND, result.getStatus());
                assertEquals(EXPECTED_EDGE_TEXT, result.getText());
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void mutatingOneReadResultDoesNotAffectSubsequentReads() {
        ExperienceCatalog catalog =
                ExperienceCatalog.load(CatalogSmokeTest.class.getClassLoader());
        TopicResult first = catalog.read(new TopicParam("edge_movement"));
        first.setText("mutated-by-caller");
        TopicResult second = catalog.read(new TopicParam("edge_movement"));
        assertEquals(EXPECTED_EDGE_TEXT, second.getText());
        assertEquals("mutated-by-caller", first.getText());
    }

    @Test
    public void separateLoadersWithSameIdKeepDistinctBodies() throws IOException {
        ExperienceCatalog production =
                ExperienceCatalog.load(CatalogSmokeTest.class.getClassLoader());

        Path root = Files.createTempDirectory("smoke-alt-body");
        String alternate = "fixture-only edge movement guidance.";
        write(root, TOPICS, "edge_movement\n");
        write(root, NOTE_EDGE, alternate + "\n");
        ExperienceCatalog fixture = ExperienceCatalog.load(isolatedLoader(root));

        TopicResult fromProduction = production.read(new TopicParam("edge_movement"));
        TopicResult fromFixture = fixture.read(new TopicParam("edge_movement"));

        assertEquals(TopicStatus.FOUND, fromProduction.getStatus());
        assertEquals(TopicStatus.FOUND, fromFixture.getStatus());
        assertEquals(EXPECTED_EDGE_TEXT, fromProduction.getText());
        assertEquals(alternate, fromFixture.getText());
        assertNotEquals(fromProduction.getText(), fromFixture.getText());

        fromProduction.setText("touched production snapshot");
        TopicResult productionAgain = production.read(new TopicParam("edge_movement"));
        assertEquals(EXPECTED_EDGE_TEXT, productionAgain.getText());
        assertEquals(alternate, fixture.read(new TopicParam("edge_movement")).getText());
    }

    @Test
    public void twoCatalogInstancesDoNotCrossPollinate() {
        ClassLoader loader = CatalogSmokeTest.class.getClassLoader();
        ExperienceCatalog firstCatalog = ExperienceCatalog.load(loader);
        ExperienceCatalog secondCatalog = ExperienceCatalog.load(loader);

        TopicResult fromFirst = firstCatalog.read(new TopicParam("edge_movement"));
        fromFirst.setText("mutated on first catalog");

        TopicResult fromSecond = secondCatalog.read(new TopicParam("edge_movement"));
        assertEquals(TopicStatus.FOUND, fromSecond.getStatus());
        assertEquals(EXPECTED_EDGE_TEXT, fromSecond.getText());

        TopicResult firstAgain = firstCatalog.read(new TopicParam("edge_movement"));
        assertEquals(EXPECTED_EDGE_TEXT, firstAgain.getText());
    }

    private static void assertInvalid(TopicResult result) {
        assertEquals(TopicStatus.INVALID_TOPIC, result.getStatus());
        assertNull(result.getTopic());
        assertNull(result.getText());
    }

    private static void write(Path root, String resource, String text) throws IOException {
        writeBytes(root, resource, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeBytes(Path root, String resource, byte[] bytes) throws IOException {
        Path file = root.resolve(resource);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
    }

    private static ClassLoader isolatedLoader(Path root) {
        return new ClassLoader(null) {
            @Override
            public java.util.Enumeration<URL> getResources(String name) throws IOException {
                Path file = root.resolve(name);
                if (Files.isRegularFile(file)) {
                    return Collections.enumeration(List.of(file.toUri().toURL()));
                }
                return Collections.emptyEnumeration();
            }
        };
    }
}