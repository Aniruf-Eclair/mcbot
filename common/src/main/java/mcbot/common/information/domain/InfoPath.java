package mcbot.common.information.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicResult;

/** A declared, directed sequence of vocabulary IDs. */
@Data
public final class InfoPath implements BasicResult {
    private final InfoPathKey key;
    private final List<String> labels;
}
