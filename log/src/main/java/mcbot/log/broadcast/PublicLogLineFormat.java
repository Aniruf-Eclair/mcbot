package mcbot.log.broadcast;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Plain one-line messages for {@link mcbot.platform.console.Console} broadcast. */
public final class PublicLogLineFormat {
    static final int MAX_LINE_CHARS = 200;
    private static final String PREFIX = "› ";

    private PublicLogLineFormat() {}

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.OUTCOME})
    public static String successLine(@InfoParam(ParamTag.NAME) String toolName) {
        return truncate(PREFIX + toolName);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.OUTCOME})
    public static String failureLine(@InfoParam(ParamTag.NAME) String toolName,
            @InfoParam(ParamTag.REASON) String reason) {
        String body = toolName;
        if (reason != null && !reason.isBlank()) {
            body = toolName + ": " + reason.strip();
        }
        return truncate(PREFIX + body);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    static String truncate(@InfoParam(ParamTag.DETAIL) String line) {
        if (line.length() <= MAX_LINE_CHARS) {
            return line;
        }
        return line.substring(0, MAX_LINE_CHARS - 1) + "…";
    }
}