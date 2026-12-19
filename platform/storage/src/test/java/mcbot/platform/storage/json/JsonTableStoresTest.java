package mcbot.platform.storage.json;

import java.nio.file.Files;
import java.nio.file.Path;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.json.table.annotation.JsonTable;
import mcbot.common.json.table.domain.JsonTableRaw;
import mcbot.common.json.table.mapper.JsonTableMapper;
import mcbot.common.json.table.mapper.JsonTableNames;
import mcbot.common.json.table.query.JsonQuery;
import mcbot.platform.storage.Storage;
import mcbot.platform.storage.StorageRoots;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class JsonTableStoresTest {

    @Data
    @EqualsAndHashCode(callSuper = true)
    @JsonTable("demo_widget")
    public static class DemoWidgetRaw extends JsonTableRaw {
        private String name;

        DemoWidgetRaw() {}

        DemoWidgetRaw(String id, String name) {
            setId(id);
            this.name = name;
        }
    }

    @After
    public void tearDown() {
        Storage.clear();
    }

    @Test
    public void mapper_customDirectory_writesSnakeCaseFile() throws Exception {
        Path dir = Files.createTempDirectory("json-tables");
        JsonTableMapper<DemoWidgetRaw> mapper = JsonTableStores.mapper(DemoWidgetRaw.class, dir);
        mapper.insert(new DemoWidgetRaw("1", "hello"));
        assertTrue(Files.exists(dir.resolve(JsonTableNames.fileNameFor(DemoWidgetRaw.class))));
        assertEquals(1, mapper.query(new JsonQuery().eq("name", "hello")).size());
    }

    @Test
    public void mapper_defaultDirectory_usesMcbotDataUnderGameDir() throws Exception {
        Path gameDir = Files.createTempDirectory("game");
        Storage.install(new StorageRoots(() -> gameDir, () -> gameDir.resolve("world")));
        JsonTableMapper<DemoWidgetRaw> mapper = JsonTableStores.mapper(DemoWidgetRaw.class);
        mapper.insert(new DemoWidgetRaw("x", "y"));
        Path expected = gameDir.resolve("mcbot-data").resolve(JsonTableNames.fileNameFor(DemoWidgetRaw.class));
        assertTrue(Files.exists(expected));
    }
}