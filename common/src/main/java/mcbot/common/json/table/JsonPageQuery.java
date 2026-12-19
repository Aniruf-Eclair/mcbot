package mcbot.common.json.table;

/**
 * @deprecated Use {@link mcbot.common.json.table.query.JsonPageQuery}.
 */
@Deprecated
public class JsonPageQuery extends mcbot.common.json.table.query.JsonPageQuery {

    @Override
    public JsonPageQuery eq(String fieldName, Object value) {
        super.eq(fieldName, value);
        return this;
    }

    @Override
    public JsonPageQuery page(int page) {
        super.page(page);
        return this;
    }

    @Override
    public JsonPageQuery size(int size) {
        super.size(size);
        return this;
    }
}