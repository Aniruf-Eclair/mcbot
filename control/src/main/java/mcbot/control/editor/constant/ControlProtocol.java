package mcbot.control.editor.constant;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

public final class ControlProtocol {
    // Keep room for the request envelope below the vanilla C2S limit.
    public static final int MAX_BYTES = 24 * 1024;
    public static final long REQUEST_TIMEOUT = TimeUnit.SECONDS.toNanos(20);
    public static final long EDIT_TIMEOUT = TimeUnit.MINUTES.toNanos(10);
    public static final int SAVED = 0;
    public static final int FAILED = 1;
    // Config saves use JSON and non-negative result codes. The reset never carries a path or config.
    private static final byte[] RESET_CONTEXT = "reset-public-context".getBytes(StandardCharsets.US_ASCII);
    public static final int CONTEXT_RESET = -1;

    private ControlProtocol() {}

    public static byte[] resetContext() {
        return RESET_CONTEXT.clone();
    }

    public static boolean isResetContext(byte[] bytes) {
        return Arrays.equals(RESET_CONTEXT, bytes);
    }

    public static boolean validPayload(byte[] bytes) {
        return bytes != null && bytes.length > 0 && bytes.length <= MAX_BYTES;
    }
}
