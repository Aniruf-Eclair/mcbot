package mcbot.common.json.table.domain;

import lombok.Data;
import mcbot.common.json.table.annotation.JsonId;

/**
 * Mandatory superclass for every {@code @JsonTable} row type ({@code *Raw} classes). Mapper
 * registration rejects types that do not extend this class ({@code common.json_table.must_extend_raw}).
 *
 * <p>{@code deleted_flag} is a normal persisted column for application use; it is not wired to mapper
 * delete operations.
 *
 * <p>{@link mcbot.common.json.table.mapper.JsonTableMapper#deleteById},
 * {@link mcbot.common.json.table.mapper.JsonTableMapper#delete},
 * {@link mcbot.common.json.table.mapper.JsonTableMapper#deleteByIds}, and
 * {@link mcbot.common.json.table.mapper.JsonTableMapper#deleteList} remove matching rows from the JSON
 * array file and rewrite the file (physical delete). They do not set {@code deleted_flag} for soft-delete.
 */
@Data
public abstract class JsonTableRaw {
    @JsonId
    private String id;

    private Long updated_at;
    private Long created_at;
    private boolean deleted_flag;
}