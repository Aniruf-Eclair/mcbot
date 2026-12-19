package mcbot.common.information.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RelationKind {
    APPLIES("Applied as", "实际采用"),
    CONSTRAINS("Constrains", "限定范围"),
    SELECTS("Selects", "选择输出"),
    TARGETS("Specifies target", "指定目标"),
    MEASURED_BY("Measured by", "对应实测结果");

    private final String englishName;
    private final String chineseName;
}
