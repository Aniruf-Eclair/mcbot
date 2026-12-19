package mcbot.workspace.file.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class ReadRangeParam implements BasicParam {
    private final String path;
    private final Long offset;
    private final Integer count;
}
