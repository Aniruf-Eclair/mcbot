package mcbot.mcp.dispatch.port;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.result.append.domain.ResultAppend;

/** Read-only display suggestion for one completed model call. Never retain the result or callbacks. */
@FunctionalInterface
public interface ModelResultView {
    /**
     * Return zero-based source indices for visible root lists. Ordinary views require filterable for
     * omissions and sortable for reordering. The host's trusted view may supply both without annotations.
     * At most one attachment on the root BasicResult may accompany this suggestion.
     * Only explicit visible string arguments are supplied.
     */
    @InfoMethod(MethodTag.ASSESSMENT)
    Map<Field, List<Integer>> project(Method method, @InfoParam(ParamTag.GOAL) IntFunction<String> explicitString,
                                      @InfoParam(ParamTag.RESULT) Object result,
                                      @InfoParam(ParamTag.SUMMARY) Consumer<ResultAppend> append);
}
