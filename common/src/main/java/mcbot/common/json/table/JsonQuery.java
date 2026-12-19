package mcbot.common.json.table;

/**
 * @deprecated Use {@link mcbot.common.json.table.query.JsonQuery}.
 */
@Deprecated
public class JsonQuery extends mcbot.common.json.table.query.JsonQuery {

    @Override
    public JsonQuery eq(String fieldName, Object value) {
        super.eq(fieldName, value);
        return this;
    }
}