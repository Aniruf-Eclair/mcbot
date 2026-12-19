package mcbot.agent.context.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class TextBlock implements BasicParam {
    private final String type = "text";
    private final String text;
}
