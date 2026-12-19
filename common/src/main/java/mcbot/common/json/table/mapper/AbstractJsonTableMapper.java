package mcbot.common.json.table.mapper;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import mcbot.common.json.table.query.JsonPage;
import mcbot.common.json.table.query.JsonPageQuery;
import mcbot.common.json.table.query.JsonQuery;

/**
 * Base for feature-module {@code *Mapper} types: holds a {@link JsonTableMapper} delegate from
 * {@link JsonTableMappers} and exposes typed helpers in subclasses only (no business rules).
 */
public abstract class AbstractJsonTableMapper<T> implements JsonTableMapper<T> {

    private final JsonTableMapper<T> delegate;

    protected AbstractJsonTableMapper(Class<T> entityType, Path dataDirectory) {
        this(JsonTableMappers.mapper(entityType, dataDirectory));
    }

    protected AbstractJsonTableMapper(JsonTableMapper<T> delegate) {
        this.delegate = delegate;
    }

    protected JsonTableMapper<T> delegate() {
        return delegate;
    }

    public void insert(T row) {
        delegate.insert(row);
    }

    public void update(T row) {
        delegate.update(row);
    }

    public void deleteById(Object id) {
        delegate.deleteById(id);
    }

    public void delete(T row) {
        delegate.delete(row);
    }

    public void deleteByIds(Collection<?> ids) {
        delegate.deleteByIds(ids);
    }

    public T selectById(Object id) {
        return delegate.selectById(id);
    }

    public List<T> query(JsonQuery query) {
        return delegate.query(query);
    }

    public JsonPage<T> queryPage(JsonPageQuery query) {
        return delegate.queryPage(query);
    }

    public void insertList(List<T> rows) {
        delegate.insertList(rows);
    }

    public void updateList(List<T> rows) {
        delegate.updateList(rows);
    }

    public void deleteList(List<T> rows) {
        delegate.deleteList(rows);
    }
}