package mcbot.common.json.table;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class JsonTableNamesTest {

    @Test
    public void snakeCaseFromClassName() {
        assertEquals("demo_widget_raw", JsonTableNames.toSnakeCase("DemoWidgetRaw"));
        assertEquals("demo_widget", JsonTableNames.stemFor(DemoWidgetRaw.class));
        assertEquals("demo_widget.json", JsonTableNames.fileNameFor(DemoWidgetRaw.class));
    }

    @mcbot.common.json.table.annotation.JsonTable("custom_stem")
    private static class CustomStem {}

    @Test
    public void jsonTableValueOverridesStem() {
        assertEquals("custom_stem.json", JsonTableNames.fileNameFor(CustomStem.class));
    }
}