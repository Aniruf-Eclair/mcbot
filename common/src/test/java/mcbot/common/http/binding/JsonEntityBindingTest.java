package mcbot.common.http.binding;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import mcbot.common.basic.BasicParam;
import mcbot.common.http.JsonArgumentValues;
import org.junit.Test;

import static org.junit.Assert.*;

public class JsonEntityBindingTest {
    private enum Color { RED, BLUE }

  /** Lombok-style bindable bean (plain fields; common tests omit Lombok on the classpath). */
    private static class SampleParam implements BasicParam {
        String title;
        Integer count;
        Color color;
    }

    private record InputRecordSample(String title, Integer count, Color color) {}

    private static final JsonEntityBinding BINDING = new JsonEntityBinding(
            Void.class, "org.springframework.lang.Nullable",
            new JsonArgumentValues((message, cause) -> new IllegalArgumentException(message, cause)),
            element -> JsonFieldMeta.NONE);

    @Test
    public void bindsParamBeansWithSnakeCaseKeysAndEnumNames() {
        JsonObject args = JsonParser.parseString("""
                {"title":"hello","count":7,"color":"red"}
                """).getAsJsonObject();
        SampleParam sample = BINDING.bindBean(SampleParam.class, args);
        assertEquals("hello", sample.title);
        assertEquals(7, sample.count.intValue());
        assertEquals(Color.RED, sample.color);
    }

    @Test
    public void paramSchemaListsFieldsAndEnumValues() {
        JsonObject schema = BINDING.beanSchema(SampleParam.class);
        assertTrue(schema.getAsJsonObject("properties").has("title"));
        var color = schema.getAsJsonObject("properties").getAsJsonObject("color");
        assertEquals("string", color.get("type").getAsString());
        assertEquals(List.of("red", "blue"), color.getAsJsonArray("enum").asList().stream().map(e -> e.getAsString()).toList());
    }

    @Test
    public void beanSchemaMarksUndecoratedFieldsRequired() {
        class TitleHolder { String title; }
        JsonObject schema = BINDING.beanSchema(TitleHolder.class);
        assertEquals(1, schema.getAsJsonArray("required").size());
        assertEquals("title", schema.getAsJsonArray("required").get(0).getAsString());
    }

    @Test
    public void inputRecordBindingStillSupportedForTests() {
        JsonObject args = JsonParser.parseString("""
                {"title":"hello","count":7,"color":"red"}
                """).getAsJsonObject();
        InputRecordSample sample = BINDING.bindInputRecord(InputRecordSample.class, args);
        assertEquals("hello", sample.title());
        assertEquals(7, sample.count().intValue());
        assertEquals(Color.RED, sample.color());
    }

    @Test
    public void customMetaSuppliesIntegerDefault() {
        var binding = new JsonEntityBinding(
                Void.class, "org.springframework.lang.Nullable",
                new JsonArgumentValues((message, cause) -> new IllegalArgumentException(message, cause)),
                element -> {
                    if (!(element instanceof java.lang.reflect.Parameter parameter)) return JsonFieldMeta.NONE;
                    if ("count".equals(parameter.getName())) {
                        return new JsonFieldMeta("", "3", Double.NaN, Double.NaN, 0, Integer.MAX_VALUE, "");
                    }
                    return JsonFieldMeta.NONE;
                });
        JsonObject args = JsonParser.parseString("""
                {"title":"x","color":"blue"}
                """).getAsJsonObject();
        InputRecordSample sample = binding.bindInputRecord(InputRecordSample.class, args);
        assertEquals(3, sample.count().intValue());
    }
}