package mcbot.common.json.table.example;

import java.nio.file.Path;
import mcbot.common.json.table.mapper.JsonTableMapper;
import mcbot.common.json.table.mapper.JsonTableMappers;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class JsonTableExampleTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private Path dataDir;

    @Before
    public void setUp() throws Exception {
        JsonTableMappers.clearCacheForTests();
        dataDir = temp.getRoot().toPath();
    }

    @After
    public void tearDown() {
        JsonTableMappers.clearCacheForTests();
    }

    @Test
    public void jsonIdOnBaseRowType() {
        JsonTableMapper<IdOnlyRaw> idMapper = JsonTableMappers.mapper(IdOnlyRaw.class, dataDir);
        IdOnlyRaw row = new IdOnlyRaw();
        row.setId("1");
        row.setLabel("L");
        idMapper.insert(row);
        assertEquals("L", idMapper.selectById("1").getLabel());
    }

    @Test
    public void catalogMapperPattern() {
        ExampleCatalogMapper mapper = new ExampleCatalogMapper(dataDir);
        mapper.saveOrUpdate(new ExampleCatalogRaw("1", "apple", "fruit"));
        mapper.saveOrUpdate(new ExampleCatalogRaw("1", "Apple", "fruit"));
        assertEquals("Apple", mapper.requireById("1").getName());
        assertEquals("fruit", mapper.requireNamed("Apple").getCategory());
        assertTrue(mapper.deleteByIdQuiet("1"));
        assertTrue(!mapper.deleteByIdQuiet("1"));
    }
}