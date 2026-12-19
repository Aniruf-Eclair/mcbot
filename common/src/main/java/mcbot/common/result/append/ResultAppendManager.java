package mcbot.common.result.append;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Getter;
import mcbot.common.basic.BasicResult;
import mcbot.common.exception.CommonException;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.result.append.enums.AppendStatus;

/**
 * A closed call's immutable relationships. Business objects are retained by reference, including
 * the typed original subject. No business object is copied or modified by the manager.
 */
public final class ResultAppendManager<T extends BasicResult> {
    /** Null on failure or cancellation before the subject was produced. */
    @Getter private final T result;
    @Getter private final AppendStatus status;
    private final Map<ResultAppend, List<ResultAppend>> children = new IdentityHashMap<>();

    ResultAppendManager(T result, AppendStatus status, Map<ResultAppend, List<ResultAppend>> collected) {
        this.result = result;
        this.status = status;
        // Keep collection order until we know which numbered positions share the end of the view.
        collected.forEach((parent, relations) -> children.put(parent, List.copyOf(relations)));
    }

    /** Direct relations in declared position order. Priority descends within each position, ties are stable. */
    public List<ResultAppend> getAppends() {
        return childrenOf(null);
    }

    /** Traverse using the actual relation returned by this manager, independent of DTO equality. */
    public List<ResultAppend> childrenOf(ResultAppend parent) {
        return arranged(parent, Integer.MAX_VALUE, null);
    }

    List<ResultAppend> collectedChildren(ResultAppend parent) {
        return children.getOrDefault(parent, List.of());
    }

    /**
     * Interleave the subject's visible fields with its direct attachments, mapped to the caller's
     * display type. Field values (including null, lists and nested objects) remain opaque.
     */
    public <F> List<F> orderedFields(List<F> fields, Function<? super ResultAppend, ? extends F> display) {
        return orderedFields(null, fields, display, null, null);
    }

    /**
     * Supply a relation from this manager to display its own fields, or null for the root.
     * Each direct attachment occupies one slot. Descendants belong to their own field view.
     * A container with non-filterable descendants stays available to the display mapper even
     * when the filter rejects it. The caller can then render that container's own fields.
     * Index N inserts before original visible field N, counting from one. Out-of-range indices
     * share a trailing slot. BEFORE and AFTER always sit outside the numbered slots.
     * Optional policies work within a slot, respecting fixed positions and visibility.
     */
    public <F> List<F> orderedFields(ResultAppend parent, List<F> fields,
                                     Function<? super ResultAppend, ? extends F> display,
                                     Predicate<? super ResultAppend> keep, Comparator<? super ResultAppend> order) {
        if (fields == null || display == null)
            throw new CommonException("common.append.invalid_view", "请提供有序字段和附加结果的展示映射。");
        var original = new ArrayList<>(fields);
        var output = new ArrayList<F>();
        int cursor = 0;
        for (var item : arranged(parent, original.size(), order)) {
            if (!visible(item, keep) && !hasRequiredDescendant(item)) continue;
            int offset = offset(item, original.size());
            while (cursor < offset) output.add(original.get(cursor++));
            output.add(display.apply(item));
        }
        while (cursor < original.size()) output.add(original.get(cursor++));
        return Collections.unmodifiableList(output);
    }

    /**
     * Without a field projection the subject stays whole. Index 1 precedes it, higher indices
     * follow it in declared order, inside BEFORE and AFTER. An absent subject adds no placeholder.
     */
    public List<BasicResult> ordered() {
        return ordered(null, null);
    }

    /**
     * Both policies are optional. Reorder contiguous movable siblings at the same position, then
     * filter individual results. A hidden fixed relation still separates sortable ranges.
     * Descendants have their own visibility rules even if their parent is hidden.
     */
    public List<BasicResult> ordered(Predicate<? super ResultAppend> keep, Comparator<? super ResultAppend> order) {
        var output = new ArrayList<BasicResult>();
        expand(null, keep, order, output);
        return List.copyOf(output);
    }

    private void expand(ResultAppend parent, Predicate<? super ResultAppend> keep,
                        Comparator<? super ResultAppend> order, List<BasicResult> output) {
        var items = arranged(parent, Integer.MAX_VALUE, order);
        int i = 0;
        while (i < items.size() && offset(items.get(i), 1) == 0) {
            expand(items.get(i++), keep, order, output);
        }
        if (parent == null) {
            if (result != null) output.add(result);
        } else if (visible(parent, keep)) {
            output.add(parent.getResult());
        }
        while (i < items.size()) expand(items.get(i++), keep, order, output);
    }

    private static boolean visible(ResultAppend item, Predicate<? super ResultAppend> keep) {
        return !item.isFilterable() || keep == null || keep.test(item);
    }

    private boolean hasRequiredDescendant(ResultAppend parent) {
        for (var item : collectedChildren(parent)) {
            if (!item.isFilterable() || hasRequiredDescendant(item)) return true;
        }
        return false;
    }

    /** Number of original visible fields preceding this attachment. */
    private static int offset(ResultAppend item, int fieldCount) {
        return switch (item.getPosition()) {
            case BEFORE -> 0;
            case AT_FIELD -> Math.min(item.getFieldIndex() - 1, fieldCount);
            case AFTER -> fieldCount;
        };
    }

    private List<ResultAppend> arranged(ResultAppend parent, int fieldCount, Comparator<? super ResultAppend> order) {
        var items = collectedChildren(parent);
        if (items.size() < 2) return items;
        var copy = new ArrayList<>(items);
        copy.sort(Comparator.comparing(ResultAppend::getPosition)
                .thenComparingInt(item -> offset(item, fieldCount))
                .thenComparing(ResultAppend::getPriority, Comparator.reverseOrder()));
        if (order == null) return Collections.unmodifiableList(copy);
        int start = 0;
        while (start < copy.size()) {
            var first = copy.get(start);
            if (!first.isSortable()) {
                start++;
                continue;
            }
            int end = start + 1;
            while (end < copy.size() && copy.get(end).isSortable()
                    && copy.get(end).getPosition() == first.getPosition()
                    && offset(copy.get(end), fieldCount) == offset(first, fieldCount)) end++;
            copy.subList(start, end).sort(order);
            start = end;
        }
        return Collections.unmodifiableList(copy);
    }
}
