package mcbot.aniruf.information;

import java.util.List;
import mcbot.aniruf.mainhand.AnirufMainHandQueries;
import mcbot.common.information.InfoLabels;
import mcbot.common.information.InfoPathProvider;
import mcbot.common.information.domain.InfoLabel;
import mcbot.common.information.domain.InfoPath;
import mcbot.common.information.domain.InfoPathKey;
import mcbot.common.information.enums.MethodTag;

/** Concept paths for the digging-tool equipment check in {@link AnirufMainHandQueries}. */
public final class AnirufWordPaths implements InfoPathProvider {
    private static final String NAMESPACE = "aniruf";
    private static final InfoLabel MINING = new InfoLabel(NAMESPACE + ":mining", "Mining", "挖矿");
    private static final InfoLabel TOOL = new InfoLabel(NAMESPACE + ":digging_tool", "Digging tool", "挖掘工具");

    @Override
    public String namespace() {
        return NAMESPACE;
    }

    @Override
    public List<InfoLabel> labels() {
        return List.of(MINING, TOOL);
    }

    @Override
    public List<InfoPath> paths() {
        return List.of(
                new InfoPath(new InfoPathKey(NAMESPACE, "mining_tool"), List.of(MINING.getId(), TOOL.getId())),
                new InfoPath(new InfoPathKey(NAMESPACE, "tool_equipment"),
                        List.of(TOOL.getId(), InfoLabels.method(MethodTag.EQUIPMENT).getId())));
    }
}
