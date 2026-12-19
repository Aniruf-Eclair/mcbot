package mcbot.mcp.dispatch.port;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Read-only, per-call view of a completed model tool. Indices are zero-based in both directions. */
@FunctionalInterface
public interface ModelResultOrder {
    /** Only explicit, visible string parameters are available. Return full permutations of sortable root lists. */
    @InfoMethod(MethodTag.ASSESSMENT)
    Map<Field, List<Integer>> order(Method method, @InfoParam(ParamTag.GOAL) IntFunction<String> explicitString,
                                    @InfoParam(ParamTag.RESULT) Object result);
}
