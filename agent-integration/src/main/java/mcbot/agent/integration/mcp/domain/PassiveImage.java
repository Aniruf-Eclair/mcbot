package mcbot.agent.integration.mcp.domain;

import java.util.List;
import lombok.Value;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.attention.observation.domain.PassiveVisualFocus;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** An uncommitted image candidate. The focus is marked presented only after provider admission. */
@Value
public class PassiveImage {
    @InfoParam(ParamTag.EVIDENCE)
    ModelImage image;
    @InfoParam(ParamTag.SUBJECT)
    List<PassiveVisualFocus> focuses;
}
