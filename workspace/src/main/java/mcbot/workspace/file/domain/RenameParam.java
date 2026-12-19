package mcbot.workspace.file.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class RenameParam implements BasicParam {
    private final String source;
    private final String destination;
}
