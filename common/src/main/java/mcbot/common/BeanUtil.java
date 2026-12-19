package mcbot.common;

import mcbot.common.exception.CommonException;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.BeanUtils;

/** Bean 属性拷贝，抄自 ax-admin {@code BeanUtil}（Spring {@link BeanUtils}）。 */
public final class BeanUtil {
    private BeanUtil() {}

    /** 把 source 的属性拷到已有 target。 */
    public static void copyProperties(Object source, Object target) {
        if (source == null || target == null) return;
        BeanUtils.copyProperties(source, target);
    }

    /** 新建 target 类型实例并拷贝 source 属性。 */
    public static <T> T beanCopy(Object source, Class<T> target) {
        if (source == null || target == null) return null;
        try {
            T instance = target.getDeclaredConstructor().newInstance();
            BeanUtils.copyProperties(source, instance);
            return instance;
        } catch (ReflectiveOperationException ex) {
            throw new CommonException("common.bean_copy", "Cannot copy to " + target.getName(), ex);
        }
    }

    /** 列表逐项 {@link #beanCopy}。 */
    public static <S, T> List<T> beanListCopy(List<S> source, Class<T> target) {
        if (source == null || source.isEmpty()) return Collections.emptyList();
        return source.stream().map(item -> beanCopy(item, target)).collect(Collectors.toList());
    }
}
