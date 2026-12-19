package mcbot.common.http;

import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import mcbot.common.basic.BasicParam;
import mcbot.common.basic.BasicResult;

/** Pluggable encoders for {@link BasicJsonCodec}; populated from feature modules at class init. */
public final class BasicJsonSupport {
    private static final List<Function<BasicResult, JsonElement>> RESULT_ENCODERS = new ArrayList<>();
    private static final List<Function<BasicParam, JsonElement>> PARAM_ENCODERS = new ArrayList<>();

    private BasicJsonSupport() {}

    public static synchronized void registerResult(Function<BasicResult, JsonElement> encoder) {
        RESULT_ENCODERS.add(encoder);
    }

    public static synchronized void registerParam(Function<BasicParam, JsonElement> encoder) {
        PARAM_ENCODERS.add(encoder);
    }

    static JsonElement result(BasicResult value) {
        for (var encoder : RESULT_ENCODERS) {
            JsonElement json = encoder.apply(value);
            if (json != null) return json;
        }
        throw new IllegalArgumentException("Unsupported BasicResult: " + value.getClass().getName());
    }

    static JsonElement param(BasicParam value) {
        for (var encoder : PARAM_ENCODERS) {
            JsonElement json = encoder.apply(value);
            if (json != null) return json;
        }
        throw new IllegalArgumentException("Unsupported BasicParam: " + value.getClass().getName());
    }
}