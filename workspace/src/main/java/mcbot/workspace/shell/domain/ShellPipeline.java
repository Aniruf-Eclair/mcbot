package mcbot.workspace.shell.domain;

import java.util.List;
import lombok.Data;

@Data
public final class ShellPipeline {
    private final List<List<String>> stages;
    private final String input;
    private final String output;
    private final boolean append;
}
