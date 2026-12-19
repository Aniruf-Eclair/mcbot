package mcbot.attention.algorithm.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.InfoPathProvider;

@Data
public final class WordGraphOpenParam implements BasicParam {
    private final List<InfoPathProvider> providers;
}
