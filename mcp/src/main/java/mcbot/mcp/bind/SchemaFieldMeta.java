package mcbot.mcp.bind;

import io.swagger.v3.oas.annotations.media.Schema;
import java.lang.reflect.AnnotatedElement;
import mcbot.common.http.binding.JsonFieldMeta;
import mcbot.common.http.binding.JsonFieldMetaReader;

/** Adapts Swagger {@link Schema} on MCP tool parameters to loader-neutral {@link JsonFieldMeta}. */
final class SchemaFieldMeta implements JsonFieldMetaReader {
    static final SchemaFieldMeta READER = new SchemaFieldMeta();

    private SchemaFieldMeta() {}

    @Override
    public JsonFieldMeta read(AnnotatedElement element) {
        Schema schema = element.getAnnotation(Schema.class);
        if (schema == null) return JsonFieldMeta.NONE;
        return new JsonFieldMeta(
                schema.description(),
                schema.defaultValue(),
                parseBound(schema.minimum()),
                parseBound(schema.maximum()),
                schema.minLength(),
                schema.maxLength(),
                schema.pattern());
    }

    private static double parseBound(String text) {
        if (text == null || text.isEmpty()) return Double.NaN;
        return Double.parseDouble(text);
    }
}