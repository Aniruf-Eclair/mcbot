package mcbot.attention.algorithm.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.domain.InfoPathKey;

@Data
public final class WordGraphEdge implements BasicResult {
    private final String from;
    private final String to;
    private final List<InfoPathKey> paths;
}
