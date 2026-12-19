package mcbot.common.information;

import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Future;
import java.util.function.BiPredicate;
import mcbot.common.exception.CommonException;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.annotation.InfoReturn;
import mcbot.common.information.domain.InfoCallParam;
import mcbot.common.information.domain.InfoRelation;
import mcbot.common.information.domain.InfoRule;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Bind once at registration and reuse for completed invocations of the same method.
 * Only declared paths are read. No method invocation, scheduling or result retention.
 */
public final class InfoRelations {
    private static final String INVALID_RULE = "common.information.invalid_rule";
    private final Map<InfoRelation, BiPredicate<List<?>, Object>> rules = new LinkedHashMap<>();
    private final MethodType signature;
    private final MethodType boxed;
    private final Class<?> resultType;

    public static InfoRelations bind(Method method) {
        return new InfoRelations(method);
    }

    private InfoRelations(Method method) {
        if (method == null) throw invalid("缺少信息方法。");
        var info = method.getAnnotation(InfoMethod.class);
        boolean declared = info != null && info.relations().length > 0;
        signature = MethodType.methodType(method.getReturnType(), method.getParameterTypes());
        boxed = signature.wrap();
        resultType = declared ? completedType(method, boxed.returnType()) : null;
        if (!declared) return;
        for (var provider : info.relations()) {
            try {
                register(method, provider.getConstructor().newInstance());
            } catch (ReflectiveOperationException ex) {
                throw new CommonException(INVALID_RULE, "无法创建信息关系提供方 " + provider.getName(), ex);
            }
        }
    }

    /** Returns validated declarations, including those conditional on the invocation. */
    public List<InfoRelation> declarations() {
        return List.copyOf(rules.keySet());
    }

    /** Only relations supported by both present endpoints and the provider's condition are returned. */
    public List<InfoRelation> resolve(InfoCallParam call) {
        if (rules.isEmpty() || call == null || call.getResult() == null) return List.of();
        Object result = call.getResult();
        Object[] args = call.getArguments();
        if (!resultType.isInstance(result) || result instanceof Future<?> || result instanceof CompletionStage<?>
                || args == null || args.length != signature.parameterCount()) {
            throw invalidCall();
        }
        for (int i = 0; i < args.length; i++) {
            if (args[i] == null ? signature.parameterType(i).isPrimitive() : !boxed.parameterType(i).isInstance(args[i])) {
                throw invalidCall();
            }
        }
        List<?> arguments = Collections.unmodifiableList(Arrays.asList(args));
        var matches = new ArrayList<InfoRelation>();
        rules.forEach((edge, accepts) -> {
            if (arguments.get(edge.getInputIndex()) != null && accepts.test(arguments, result)) matches.add(edge);
        });
        return List.copyOf(matches);
    }

    private <R> void register(Method method, InfoRelationProvider<R> provider) {
        var type = provider.resultType();
        if (type != resultType) throw invalid("关系声明与方法的完成结果类型不匹配 " + method);
        var definitions = provider.rules();
        if (definitions == null) throw invalid("信息关系清单为空 " + method);
        for (var rule : definitions) {
            var fields = new ArrayList<Field>();
            var edge = describe(method, rule, fields);
            var condition = rule.getCondition();
            if (rules.putIfAbsent(edge, (args, result) ->
                    present(result, fields) && condition.test(args, type.cast(result))) != null) {
                throw invalid("重复的信息关系 " + edge);
            }
        }
    }

    private InfoRelation describe(Method method, InfoRule<?> rule, List<Field> fields) {
        if (rule == null || rule.getInputIndex() == null || rule.getInputIndex() < 0
                || rule.getInputIndex() >= signature.parameterCount() || rule.getOutputPath() == null
                || rule.getKind() == null || rule.getCondition() == null) {
            throw invalid("信息关系声明无效 " + method);
        }
        var parameter = method.getParameters()[rule.getInputIndex()];
        String name = rule.getExpectedInputName();
        if (name != null && (!parameter.isNamePresent() || !name.equals(parameter.getName()))) {
            throw invalid("信息关系输入与参数位置不匹配 " + name + " in " + method);
        }
        var input = tags(parameter.getAnnotation(InfoParam.class), parameter.getName());
        var parents = new ArrayList<List<ParamTag>>();
        var path = rule.getOutputPath();
        List<ParamTag> output;
        List<MethodTag> outputTopics;
        if (path.isEmpty()) {
            var returned = method.getAnnotation(InfoReturn.class);
            if (returned == null || returned.value().length == 0) throw invalid("缺少返回值信息标签 " + method);
            output = List.of(returned.value());
            outputTopics = topics(null, resultType);
        } else {
            var current = resultType;
            for (String part : path.split("\\.", -1)) {
                Field field = findField(current, part);
                if (field == null || Modifier.isStatic(field.getModifiers()) || !field.trySetAccessible()) {
                    throw invalid("无效的信息输出字段 " + path + " in " + method);
                }
                fields.add(field);
                parents.add(tags(field.getAnnotation(InfoParam.class), path));
                current = field.getType();
            }
            output = parents.remove(parents.size() - 1);
            outputTopics = topics(fields.get(fields.size() - 1).getAnnotation(InfoEntity.class), current);
        }
        return new InfoRelation(rule.getInputIndex(), parameter.getName(), input, rule.getKind(),
                path, List.copyOf(parents), output, topics(parameter.getAnnotation(InfoEntity.class), parameter.getType()),
                outputTopics);
    }

    /** A local declaration specializes the value type for this occurrence. */
    private static List<MethodTag> topics(InfoEntity local, Class<?> type) {
        var info = local != null ? local : type.getAnnotation(InfoEntity.class);
        return info == null ? List.of() : List.of(info.value());
    }

    private static List<ParamTag> tags(InfoParam info, String name) {
        if (info == null || info.value().length == 0) throw invalid("缺少信息标签 " + name);
        return List.of(info.value());
    }

    private static Field findField(Class<?> type, String name) {
        for (Class<?> owner = type; owner != null; owner = owner.getSuperclass()) {
            for (var field : owner.getDeclaredFields()) {
                if (field.getName().equals(name)) return field;
            }
        }
        return null;
    }

    private static boolean present(Object value, List<Field> fields) {
        try {
            for (Field field : fields) {
                value = field.get(value);
                if (value == null) return false;
            }
            return true;
        } catch (IllegalAccessException ex) {
            throw new CommonException("common.information.inaccessible", "无法读取关联结果。", ex);
        }
    }

    private static Class<?> completedType(Method method, Class<?> type) {
        if (!CompletionStage.class.isAssignableFrom(type) && !Future.class.isAssignableFrom(type)) return type;
        if (method.getGenericReturnType() instanceof ParameterizedType async
                && async.getActualTypeArguments().length == 1
                && async.getActualTypeArguments()[0] instanceof Class<?> result) return result;
        throw invalid("异步结果须声明具体的完成类型 " + method);
    }

    private static CommonException invalid(String message) {
        return new CommonException(INVALID_RULE, message);
    }

    private static CommonException invalidCall() {
        return new CommonException("common.information.invalid_call", "请提供声明顺序的入参及对应的已完成结果。");
    }
}
