package mcbot.workspace.shell.constant;

public final class ShellLimits {
    public static final int MAX_COMMAND_CHARS = 8192;
    public static final int MAX_STAGES = 32;
    public static final int MAX_OPERATIONS = 512;
    public static final int MAX_OUTPUT_BYTES = 1024 * 1024;
    public static final int TIMEOUT_MS = 2000;

    private ShellLimits() {}
}
