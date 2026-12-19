package mcbot.aniruf.behavior.information;

import java.util.List;
import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.common.information.InfoLabels;
import mcbot.common.information.InfoPathProvider;
import mcbot.common.information.domain.InfoPath;
import mcbot.common.information.domain.InfoPathKey;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** The positional destination described by {@link MoveToParam}. */
public final class BehaviorWordPaths implements InfoPathProvider {
    private static final String NAMESPACE = "an-behavior";

    @Override
    public String namespace() {
        return NAMESPACE;
    }

    @Override
    public List<InfoPath> paths() {
        return List.of(new InfoPath(new InfoPathKey(NAMESPACE, "movement_destination_position"), List.of(
                InfoLabels.method(MethodTag.MOVEMENT).getId(),
                InfoLabels.param(ParamTag.DESTINATION).getId(),
                InfoLabels.param(ParamTag.POSITION).getId())));
    }
}
