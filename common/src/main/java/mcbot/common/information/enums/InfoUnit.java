package mcbot.common.information.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum InfoUnit {
    UNSPECIFIED("Unspecified", "未指定"),
    BLOCK("Block", "格"),
    TICK("Tick", "游戏刻"),
    MILLISECOND("Millisecond", "毫秒"),
    DEGREE("Degree", "度"),
    BLOCK_PER_TICK("Block per tick", "格/游戏刻");

    private final String englishName;
    private final String chineseName;
}
