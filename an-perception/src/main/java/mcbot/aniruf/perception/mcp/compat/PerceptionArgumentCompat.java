package mcbot.aniruf.perception.mcp.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Arrays;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import mcbot.aniruf.perception.survey.constant.SurveyLimits;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.mcp.wire.ModJson;

/** Only repair values that cannot reach the typed survey through the required enum array. */
public final class PerceptionArgumentCompat {
    private static final Set<String> SECTIONS = Arrays.stream(PerceptionSection.values())
            .map(Enum::name).collect(Collectors.toUnmodifiableSet());

    private PerceptionArgumentCompat() {}

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.ASSESSMENT})
    public static void recover(
            @InfoParam({ParamTag.CURRENT, ParamTag.CONSTRAINT}) JsonObject args, BiConsumer<String, String> report) {
        var sections = args.get("sections");
        if (sections == null || sections.isJsonNull()) {
            args.add("sections", ModJson.toTree(SurveyLimits.DEFAULT_SECTIONS));
            report.accept("sections", "MISSING");
        } else if (sections instanceof JsonArray requested && !requested.isEmpty()) {
            var valid = new JsonArray();
            for (var value : requested) {
                if (value instanceof JsonPrimitive text && text.isString() && SECTIONS.contains(text.getAsString()))
                    valid.add(value);
            }
            // A wholly unrecognizable request must fail validation, never turn into the empty default.
            if (!valid.isEmpty() && valid.size() != requested.size()) {
                args.add("sections", valid);
                report.accept("sections", "UNKNOWN_SECTION");
            }
        }
    }
}
