package mcbot.aniruf.experience.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.aniruf.experience.catalog.constant.CatalogLimits;
import mcbot.aniruf.experience.catalog.domain.TopicParam;
import mcbot.aniruf.experience.catalog.domain.TopicResult;
import mcbot.aniruf.experience.catalog.enums.TopicStatus;
import org.junit.Test;
public class CatalogLoadTest {

    private static final String TOPICS = CatalogLimits.TOPICS_RESOURCE;
    private static final String NOTE_ALPHA = CatalogLimits.NOTES_PREFIX + "alpha_topic.md";
    private static final String NOTE_BETA = CatalogLimits.NOTES_PREFIX + "beta_topic.md";

    @Test
    public void loadTwoHealthyNotesAreReadable() throws IOException {
        Path root = Files.createTempDirectory("catalog-ok");
        write(root, TOPICS, "alpha_topic\nbeta_topic\n");
        write(root, NOTE_ALPHA, "alpha body\n");
        write(root, NOTE_BETA, "beta body\n");

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        assertEquals(List.of("alpha_topic", "beta_topic"), catalog.topics());

        TopicResult alpha = catalog.read(new TopicParam("alpha_topic"));
        assertEquals(TopicStatus.FOUND, alpha.getStatus());
        assertEquals("alpha_topic", alpha.getTopic());
        assertEquals("alpha body", alpha.getText());

        TopicResult beta = catalog.read(new TopicParam("beta_topic"));
        assertEquals(TopicStatus.FOUND, beta.getStatus());
        assertEquals("beta body", beta.getText());
    }

    @Test
    public void badUtf8NoteIsUnavailableWhileSiblingReads() throws IOException {
        Path root = Files.createTempDirectory("catalog-utf8");
        write(root, TOPICS, "alpha_topic\nbeta_topic\n");
        writeBytes(root, NOTE_ALPHA, new byte[] {(byte) 0xFF, (byte) 0xFE, 0x0A});
        write(root, NOTE_BETA, "still good\n");

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        assertEquals(List.of("alpha_topic", "beta_topic"), catalog.topics());

        TopicResult broken = catalog.read(new TopicParam("alpha_topic"));
        assertEquals(TopicStatus.UNAVAILABLE, broken.getStatus());
        assertEquals("alpha_topic", broken.getTopic());
        assertNull(broken.getText());

        TopicResult good = catalog.read(new TopicParam("beta_topic"));
        assertEquals(TopicStatus.FOUND, good.getStatus());
        assertEquals("still good", good.getText());
    }

    @Test
    public void duplicateResourcePathMarksNoteUnavailable() throws IOException {
        Path root = Files.createTempDirectory("catalog-dup");
        write(root, TOPICS, "alpha_topic\n");
        write(root, NOTE_ALPHA, "body\n");
        Path note = root.resolve(NOTE_ALPHA);
        URL noteUrl = note.toUri().toURL();
        ClassLoader base = isolatedLoader(root);
        ClassLoader loader = new ClassLoader(null) {
            @Override
            public Enumeration<URL> getResources(String name) throws IOException {
                if (NOTE_ALPHA.equals(name)) {
                    return Collections.enumeration(List.of(noteUrl, noteUrl));
                }
                return base.getResources(name);
            }
        };

        ExperienceCatalog catalog = ExperienceCatalog.load(loader);
        TopicResult result = catalog.read(new TopicParam("alpha_topic"));
        assertEquals(TopicStatus.UNAVAILABLE, result.getStatus());
        assertEquals("alpha_topic", result.getTopic());
    }

    @Test
    public void emptyNoteAfterStripIsUnavailable() throws IOException {
        Path root = Files.createTempDirectory("catalog-empty");
        write(root, TOPICS, "alpha_topic\nbeta_topic\n");
        write(root, NOTE_ALPHA, "   \n\t\n");
        write(root, NOTE_BETA, "present\n");

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        assertEquals(TopicStatus.UNAVAILABLE, catalog.read(new TopicParam("alpha_topic")).getStatus());
        assertEquals(TopicStatus.FOUND, catalog.read(new TopicParam("beta_topic")).getStatus());
    }

    @Test
    public void oversizeNoteIsUnavailable() throws IOException {
        Path root = Files.createTempDirectory("catalog-big-note");
        write(root, TOPICS, "alpha_topic\n");
        byte[] big = new byte[CatalogLimits.MAX_NOTE_BYTES + 1];
        big[0] = 'x';
        writeBytes(root, NOTE_ALPHA, big);

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        assertEquals(TopicStatus.UNAVAILABLE, catalog.read(new TopicParam("alpha_topic")).getStatus());
    }

    @Test
    public void badManifestMakesCatalogUnavailable() throws IOException {
        Path root = Files.createTempDirectory("catalog-bad-manifest");
        write(root, TOPICS, "beta_topic\nalpha_topic\n");
        write(root, NOTE_ALPHA, "a\n");
        write(root, NOTE_BETA, "b\n");

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        assertTrue(catalog.topics().isEmpty());
        TopicResult result = catalog.read(new TopicParam("alpha_topic"));
        assertEquals(TopicStatus.UNAVAILABLE, result.getStatus());
        assertEquals("alpha_topic", result.getTopic());
    }

    @Test
    public void outOfBoundsManifestIdFailsCatalog() throws IOException {
        Path root = Files.createTempDirectory("catalog-bad-id");
        write(root, TOPICS, "Alpha_topic\n");
        write(root, NOTE_ALPHA, "ignored\n");

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        assertTrue(catalog.topics().isEmpty());
        assertEquals(TopicStatus.UNAVAILABLE, catalog.read(new TopicParam("alpha_topic")).getStatus());
    }

    @Test
    public void invalidReadInputsDoNotTouchClassLoaderAfterLoad() throws IOException {
        Path root = Files.createTempDirectory("catalog-no-io");
        write(root, TOPICS, "alpha_topic\n");
        write(root, NOTE_ALPHA, "body\n");

        CountingLoader loader = new CountingLoader(isolatedLoader(root));
        ExperienceCatalog catalog = ExperienceCatalog.load(loader);
        loader.resetCount();

        assertEquals(TopicStatus.INVALID_TOPIC, catalog.read(null).getStatus());
        assertEquals(TopicStatus.INVALID_TOPIC, catalog.read(new TopicParam()).getStatus());
        assertEquals(TopicStatus.INVALID_TOPIC, catalog.read(new TopicParam("../alpha_topic")).getStatus());
        assertEquals(TopicStatus.INVALID_TOPIC, catalog.read(new TopicParam("Alpha_topic")).getStatus());
        assertEquals(0, loader.getResourceLookups());

        assertEquals(TopicStatus.NOT_FOUND, catalog.read(new TopicParam("unlisted_fixture")).getStatus());
        assertEquals(0, loader.getResourceLookups());
    }

    @Test
    public void readReturnsFreshResultsWithoutMutatingCatalog() throws IOException {
        Path root = Files.createTempDirectory("catalog-fresh");
        write(root, TOPICS, "alpha_topic\n");
        write(root, NOTE_ALPHA, "body\n");

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        TopicResult first = catalog.read(new TopicParam("alpha_topic"));
        first.setText("mutated");
        TopicResult second = catalog.read(new TopicParam("alpha_topic"));
        assertEquals("body", second.getText());
        assertEquals("mutated", first.getText());
    }

    @Test
    public void oversizeManifestFailsCatalog() throws IOException {
        Path root = Files.createTempDirectory("catalog-big-manifest");
        byte[] big = new byte[CatalogLimits.MAX_MANIFEST_BYTES + 1];
        for (int i = 0; i < big.length; i++) {
            big[i] = 'a';
        }
        big[big.length - 1] = '\n';
        writeBytes(root, TOPICS, big);

        ExperienceCatalog catalog = ExperienceCatalog.load(isolatedLoader(root));
        assertTrue(catalog.topics().isEmpty());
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
            public Enumeration<URL> getResources(String name) throws IOException {
                Path file = root.resolve(name);
                if (Files.isRegularFile(file)) {
                    return Collections.enumeration(List.of(file.toUri().toURL()));
                }
                return Collections.emptyEnumeration();
            }
        };
    }

    private static final class CountingLoader extends ClassLoader {
        private final ClassLoader delegate;
        private final AtomicInteger resourceLookups = new AtomicInteger();

        CountingLoader(ClassLoader delegate) {
            super(null);
            this.delegate = delegate;
        }

        @Override
        public Enumeration<URL> getResources(String name) throws IOException {
            resourceLookups.incrementAndGet();
            return delegate.getResources(name);
        }

        void resetCount() {
            resourceLookups.set(0);
        }

        int getResourceLookups() {
            return resourceLookups.get();
        }
    }
}