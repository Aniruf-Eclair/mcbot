package mcbot.common.json.table.example;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.json.table.annotation.JsonTable;

@Data
@EqualsAndHashCode(callSuper = true)
@JsonTable("example_catalog")
public class ExampleCatalogRaw extends BaseLabeledRaw {
    private String name;

    public ExampleCatalogRaw() {}

    public ExampleCatalogRaw(String id, String name, String category) {
        setId(id);
        setName(name);
        setCategory(category);
    }
}