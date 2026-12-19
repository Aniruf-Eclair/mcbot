package mcbot.common.json.table;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.json.table.annotation.JsonTable;
import mcbot.common.json.table.domain.JsonTableRaw;

@Data
@EqualsAndHashCode(callSuper = true)
@JsonTable("demo_widget")
public class DemoWidgetRaw extends JsonTableRaw {
    private String name;
    private int quantity;
}