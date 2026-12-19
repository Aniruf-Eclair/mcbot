package mcbot.common.json.table.query;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Fluent AND-equality query over entity fields (reflection). */
public class JsonQuery {

    private final List<Criterion> criteria = new ArrayList<>();

    public JsonQuery eq(String fieldName, Object value) {
        criteria.add(new Criterion(fieldName, value));
        return this;
    }

    public List<Criterion> criteria() {
        return Collections.unmodifiableList(criteria);
    }

    public record Criterion(String fieldName, Object value) {}
}