package mcbot.common.json.table.mapper;

import java.util.Collection;
import java.util.List;
import mcbot.common.json.table.query.JsonPage;
import mcbot.common.json.table.query.JsonPageQuery;
import mcbot.common.json.table.query.JsonQuery;

/** MyBatis-style mapper for a single JSON array file table. */
public interface JsonTableMapper<T> {

    void insert(T row);

    void update(T row);

    void deleteById(Object id);

    void delete(T row);

    /** Deletes rows by primary key; missing ids throw {@code common.json_table.not_found}. */
    void deleteByIds(Collection<?> ids);

    T selectById(Object id);

    List<T> query(JsonQuery query);

    JsonPage<T> queryPage(JsonPageQuery query);

    void insertList(List<T> rows);

    void updateList(List<T> rows);

    void deleteList(List<T> rows);
}