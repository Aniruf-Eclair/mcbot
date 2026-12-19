package mcbot.common.json.table.service;

import java.util.List;
import java.util.Objects;
import mcbot.common.exception.CommonException;
import mcbot.common.json.table.mapper.JsonTableMapper;
import mcbot.common.json.table.query.JsonPage;
import mcbot.common.json.table.query.JsonPageQuery;
import mcbot.common.json.table.query.JsonQuery;

/**
 * Thin service base over a {@link JsonTableMapper}: upsert and convenience reads/deletes without
 * Minecraft or storage imports. Feature modules extend or compose this for business rules.
 */
public class JsonTableService<T> {

    private final JsonTableMapper<T> mapper;

    public JsonTableService(JsonTableMapper<T> mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    protected JsonTableMapper<T> mapper() {
        return mapper;
    }

    public T requireById(Object id) {
        T row = mapper.selectById(id);
        if (row == null) {
            throw new CommonException(
                    "common.json_table.not_found",
                    "No row with id '" + id + "'");
        }
        return row;
    }

    /** Updates when a row with the same id exists; otherwise inserts. */
    public void insertOrUpdate(T row) {
        try {
            mapper.update(row);
        } catch (CommonException ex) {
            if ("common.json_table.not_found".equals(ex.getCode())) {
                mapper.insert(row);
            } else {
                throw ex;
            }
        }
    }

    public List<T> listAll() {
        return mapper.query(new JsonQuery());
    }

    public JsonPage<T> listAllPage(int page, int size) {
        return mapper.queryPage(new JsonPageQuery().page(page).size(size));
    }

    /** Deletes by id; ignores missing rows. */
    public boolean deleteByIdQuiet(Object id) {
        try {
            mapper.deleteById(id);
            return true;
        } catch (CommonException ex) {
            if ("common.json_table.not_found".equals(ex.getCode())) {
                return false;
            }
            throw ex;
        }
    }
}