package mcbot.workspace.shell.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class ShellParam implements BasicParam {
    private final String command;
}
