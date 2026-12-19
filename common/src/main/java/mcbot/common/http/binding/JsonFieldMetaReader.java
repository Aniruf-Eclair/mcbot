package mcbot.common.http.binding;

import java.lang.reflect.AnnotatedElement;

/** Reads {@link JsonFieldMeta} from fields, parameters, or other annotated program elements. */
@FunctionalInterface
public interface JsonFieldMetaReader {
    JsonFieldMeta read(AnnotatedElement element);
}