package mcbot.common.json.table.example;

import java.nio.file.Path;
import mcbot.common.exception.CommonException;
import mcbot.common.json.table.mapper.AbstractJsonTableMapper;
import mcbot.common.json.table.query.JsonQuery;

/** Feature-style mapper: JSON file access, queries, and persistence helpers. */
public class ExampleCatalogMapper extends AbstractJsonTableMapper<ExampleCatalogRaw> {

    public ExampleCatalogMapper(Path dataDirectory) {
        super(ExampleCatalogRaw.class, dataDirectory);
    }

    public ExampleCatalogRaw findByName(String name) {
        return query(new JsonQuery().eq("name", name)).stream().findFirst().orElse(null);
    }

    public ExampleCatalogRaw requireById(String id) {
        ExampleCatalogRaw row = selectById(id);
        if (row == null) {
            throw new CommonException(
                    "common.json_table.not_found",
                    "No row with id '" + id + "'");
        }
        return row;
    }

    public ExampleCatalogRaw requireNamed(String name) {
        ExampleCatalogRaw row = findByName(name);
        if (row == null) {
            throw new IllegalStateException("No catalog row named " + name);
        }
        return row;
    }

    /** Updates when a row with the same id exists; otherwise inserts. */
    public void saveOrUpdate(ExampleCatalogRaw row) {
        try {
            update(row);
        } catch (CommonException ex) {
            if ("common.json_table.not_found".equals(ex.getCode())) {
                insert(row);
            } else {
                throw ex;
            }
        }
    }

    /** Deletes by id; returns {@code false} when the row was already absent. */
    public boolean deleteByIdQuiet(String id) {
        try {
            deleteById(id);
            return true;
        } catch (CommonException ex) {
            if ("common.json_table.not_found".equals(ex.getCode())) {
                return false;
            }
            throw ex;
        }
    }
}