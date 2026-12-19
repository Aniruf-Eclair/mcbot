package mcbot.common.json.table.example;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.json.table.annotation.JsonTable;
import mcbot.common.json.table.domain.JsonTableRaw;

/** Primary key lives on {@link JsonTableRaw} ({@code @JsonId} on base). */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonTable("id_only_row")
public class IdOnlyRaw extends JsonTableRaw {
    private String label;
}