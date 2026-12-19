package mcbot.attention.algorithm.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class WordLabelQueryParam implements BasicParam {
    private final String labelId;
}
