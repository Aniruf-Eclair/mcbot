package mcbot.common.json.table.example;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.json.table.domain.JsonTableRaw;

@Data
@EqualsAndHashCode(callSuper = true)
class BaseLabeledRaw extends JsonTableRaw {
    private String category;
}