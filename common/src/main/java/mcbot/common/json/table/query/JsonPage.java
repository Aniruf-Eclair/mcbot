package mcbot.common.json.table.query;

import java.util.List;

/** One page of JSON table query results. */
public record JsonPage<T>(List<T> items, long total, int page, int size) {
    public JsonPage {
        items = List.copyOf(items);
    }
}