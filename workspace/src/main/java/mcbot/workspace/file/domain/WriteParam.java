package mcbot.workspace.file.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class WriteParam implements BasicParam {
    private final String path;
    private final String content;
}
