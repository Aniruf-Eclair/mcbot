package mcbot.common.information.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum InfoFrame {
    UNSPECIFIED("Unspecified", "未指定"),
    WORLD("World", "世界"),
    SELF("Self", "自身"),
    TARGET("Target", "目标");

    private final String englishName;
    private final String chineseName;
}
