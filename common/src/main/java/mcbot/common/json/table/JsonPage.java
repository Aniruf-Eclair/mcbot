package mcbot.common.json.table;

import java.util.List;

/**
 * @deprecated Use {@link mcbot.common.json.table.query.JsonPage}.
 */
@Deprecated
public record JsonPage<T>(List<T> items, long total, int page, int size) {

    public JsonPage {
        items = List.copyOf(items);
    }

    /** Adapts a canonical page for legacy call sites. */
    public static <T> JsonPage<T> from(mcbot.common.json.table.query.JsonPage<T> page) {
        return new JsonPage<>(page.items(), page.total(), page.page(), page.size());
    }
}