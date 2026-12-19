package mcbot.attention.algorithm.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class WordPathQueryParam implements BasicParam {
    /** Labels in the declaration's order, for both prefix and suffix queries. */
    private final List<String> labels;
}
