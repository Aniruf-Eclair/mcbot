package mcbot.common.information;

import java.util.List;
import mcbot.common.information.domain.InfoLabel;
import mcbot.common.information.domain.InfoPath;

/** A capability contributes its vocabulary and directed concept paths at assembly. */
public interface InfoPathProvider {
    String namespace();

    default List<InfoLabel> labels() {
        return List.of();
    }

    List<InfoPath> paths();
}
