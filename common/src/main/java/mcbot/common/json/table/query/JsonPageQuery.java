package mcbot.common.json.table.query;

import mcbot.common.exception.CommonException;

/** Paged query: {@link JsonQuery} criteria plus page and size. */
public class JsonPageQuery {

    private final JsonQuery query = new JsonQuery();
    private int page = 1;
    private int size = 20;

    public JsonPageQuery eq(String fieldName, Object value) {
        query.eq(fieldName, value);
        return this;
    }

    public JsonPageQuery page(int page) {
        if (page < 1) {
            throw new CommonException("common.json_table.invalid_page", "page must be >= 1");
        }
        this.page = page;
        return this;
    }

    public JsonPageQuery size(int size) {
        if (size < 1) {
            throw new CommonException("common.json_table.invalid_size", "size must be >= 1");
        }
        this.size = size;
        return this;
    }

    public JsonQuery query() {
        return query;
    }

    public int page() {
        return page;
    }

    public int size() {
        return size;
    }
}