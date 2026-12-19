package mcbot.common.json.table;

import lombok.Data;
import mcbot.common.json.table.annotation.JsonId;
import mcbot.common.json.table.annotation.JsonTable;

/** Test-only: @JsonTable entity that deliberately does not extend JsonTableRaw. */
@Data
@JsonTable("bad_json_table_without_raw")
class BadJsonTableWithoutRaw {
    @JsonId
    private String id;

    private String name;
}