package mcbot.common.json.table;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.stream.IntStream;
import mcbot.common.exception.CommonException;
import mcbot.common.json.table.mapper.JsonTableMapper;
import mcbot.common.json.table.mapper.JsonTableMappers;
import mcbot.common.json.table.query.JsonPage;
import mcbot.common.json.table.query.JsonPageQuery;
import mcbot.common.json.table.query.JsonQuery;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class FileJsonTableMapperTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private Path dataDir;
    private JsonTableMapper<DemoWidgetRaw> mapper;

    @Before
    public void setUp() throws Exception {
        JsonTableMappers.clearCacheForTests();
        dataDir = temp.getRoot().toPath();
        mapper = JsonTableMappers.mapper(DemoWidgetRaw.class, dataDir);
    }

    @After
    public void tearDown() {
        JsonTableMappers.clearCacheForTests();
    }

    @Test
    public void deprecatedPackageMapperFactoryReturnsDeprecatedType() {
        mcbot.common.json.table.JsonTableMapper<DemoWidgetRaw> legacy =
                mcbot.common.json.table.JsonTableMappers.mapper(DemoWidgetRaw.class, dataDir);
        assertNotNull(legacy);
        legacy.insert(widget("legacy", "ok", 1));
        assertNotNull(legacy.selectById("legacy"));
    }

    @Test
    public void readOnMissingFileDoesNotCreateFile() throws Exception {
        Path file = dataDir.resolve("demo_widget.json");
        assertTrue(!Files.exists(file));

        assertNull(mapper.selectById("x"));
        assertEquals(0, mapper.query(new JsonQuery()).size());
        assertEquals(0, mapper.queryPage(new JsonPageQuery().page(1).size(10)).total());
        assertTrue(!Files.exists(file));
    }

    @Test
    public void createIfMissingPublishesOneCompleteRowAndNeverReplacesAnExistingFile() throws Exception {
        Path file = dataDir.resolve("demo_widget.json");
        var winners = IntStream.range(0, 12).parallel()
                .filter(i -> JsonTableMappers.createIfMissing(DemoWidgetRaw.class, dataDir,
                        widget("a", "first", i))).toArray();
        assertEquals(1, winners.length);
        assertEquals(winners[0], mapper.selectById("a").getQuantity());
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class) != null) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        }
        try (var files = Files.list(dataDir)) {
            assertEquals(List.of(file), files.toList());
        }
        for (String original : List.of("", "[]", "{broken", "[{\"id\":\"user\"}]")) {
            Files.writeString(file, original);
            assertFalse(JsonTableMappers.createIfMissing(DemoWidgetRaw.class, dataDir, widget("b", "second", 2)));
            assertEquals(original, Files.readString(file));
        }
    }

    @Test
    public void createsEmptyArrayFileOnFirstInsert() throws Exception {
        Path file = dataDir.resolve("demo_widget.json");
        assertTrue(!Files.exists(file));

        DemoWidgetRaw row = widget("a", "alpha", 1);
        mapper.insert(row);

        assertTrue(Files.exists(file));
        String body = Files.readString(file, StandardCharsets.UTF_8).trim();
        assertTrue(body.startsWith("["));
        assertTrue(body.contains("\"id\": \"a\""));
    }

    @Test
    public void crudAndQuery() {
        mapper.insert(widget("1", "one", 10));
        mapper.insert(widget("2", "two", 20));
        mapper.insert(widget("3", "three", 10));

        DemoWidgetRaw loaded = mapper.selectById("2");
        assertNotNull(loaded);
        assertEquals("two", loaded.getName());

        loaded.setQuantity(25);
        mapper.update(loaded);
        assertEquals(25, mapper.selectById("2").getQuantity());

        List<DemoWidgetRaw> tens = mapper.query(new JsonQuery().eq("quantity", 10));
        assertEquals(2, tens.size());

        JsonPage<DemoWidgetRaw> page = mapper.queryPage(
                new JsonPageQuery().eq("quantity", 10).page(1).size(1));
        assertEquals(2, page.total());
        assertEquals(1, page.items().size());
        assertEquals(1, page.page());
        assertEquals(1, page.size());

        mapper.deleteById("1");
        assertNull(mapper.selectById("1"));

        DemoWidgetRaw doomed = widget("3", "three", 10);
        mapper.delete(doomed);
        assertNull(mapper.selectById("3"));
    }

    @Test
    public void listOperations() {
        mapper.insertList(List.of(
                widget("10", "x", 1),
                widget("11", "y", 2)));
        assertEquals(2, mapper.query(new JsonQuery()).size());

        mapper.updateList(List.of(
                widget("10", "x-up", 3),
                widget("11", "y-up", 4)));
        assertEquals("x-up", mapper.selectById("10").getName());

        mapper.deleteList(List.of(widget("10", null, 0), widget("11", null, 0)));
        assertEquals(0, mapper.query(new JsonQuery()).size());
    }

    @Test
    public void deleteByIdsRemovesMultipleWithoutIndexShift() {
        mapper.insertList(List.of(
                widget("a", "A", 1),
                widget("b", "B", 2),
                widget("c", "C", 3)));
        mapper.deleteByIds(List.of("a", "b"));
        assertEquals(1, mapper.query(new JsonQuery()).size());
        assertEquals("c", mapper.selectById("c").getId());
    }

    @Test
    public void queryPageWithEmptyCriteriaPaginatesFullTable() {
        for (int i = 1; i <= 5; i++) {
            mapper.insert(widget(Integer.toString(i), "n" + i, i));
        }
        JsonPage<DemoWidgetRaw> page1 = mapper.queryPage(new JsonPageQuery().page(1).size(2));
        assertEquals(5, page1.total());
        assertEquals(2, page1.items().size());

        JsonPage<DemoWidgetRaw> page3 = mapper.queryPage(new JsonPageQuery().page(3).size(2));
        assertEquals(5, page3.total());
        assertEquals(1, page3.items().size());
    }

    @Test(expected = CommonException.class)
    public void insertDuplicateIdFails() {
        mapper.insert(widget("dup", "a", 1));
        mapper.insert(widget("dup", "b", 2));
    }

    @Test
    public void duplicateIdUsesExpectedCode() {
        mapper.insert(widget("dup", "a", 1));
        try {
            mapper.insert(widget("dup", "b", 2));
        } catch (CommonException ex) {
            assertEquals("common.json_table.duplicate_id", ex.getCode());
            return;
        }
        throw new AssertionError("expected CommonException");
    }

    @Test(expected = CommonException.class)
    public void updateMissingFails() {
        mapper.update(widget("missing", "n", 1));
    }

    @Test
    public void jsonTableNotExtendingRawFailsWithExpectedCode() {
        try {
            JsonTableMappers.mapper(BadJsonTableWithoutRaw.class, dataDir);
        } catch (CommonException ex) {
            assertEquals("common.json_table.must_extend_raw", ex.getCode());
            return;
        }
        throw new AssertionError("expected CommonException");
    }

    @Test
    public void invalidJsonThrows() throws Exception {
        Path file = dataDir.resolve("demo_widget.json");
        Files.createDirectories(dataDir);
        Files.writeString(file, "{not-json", StandardCharsets.UTF_8);
        JsonTableMappers.clearCacheForTests();
        JsonTableMapper<DemoWidgetRaw> fresh = JsonTableMappers.mapper(DemoWidgetRaw.class, dataDir);
        try {
            fresh.selectById("x");
        } catch (CommonException ex) {
            assertEquals("common.json_table.invalid_json", ex.getCode());
            return;
        }
        throw new AssertionError("expected CommonException");
    }

    private static DemoWidgetRaw widget(String id, String name, int quantity) {
        DemoWidgetRaw w = new DemoWidgetRaw();
        w.setId(id);
        w.setName(name);
        w.setQuantity(quantity);
        return w;
    }
}
