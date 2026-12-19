package mcbot.workspace.shell.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;

@Data
public final class ShellResult implements BasicResult {
    private final String stdout;
    private final String workingDirectory;
    private final Integer exitCode;
}
