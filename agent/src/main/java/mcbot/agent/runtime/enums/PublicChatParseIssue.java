package mcbot.agent.runtime.enums;

/** Fixed diagnostics only. Never copy a tag, attribute or message from the response into a log. */
public enum PublicChatParseIssue {
    UNKNOWN_TAG,
    BROKEN_TAG,
    TRAILING_TEXT,
    CONTROL_CONFLICT,
    EMPTY_MESSAGE,
    UNEXPECTED_MARKUP,
    TOO_MANY_MESSAGES,
    INVALID_SCRIPT,
    INVALID_CONDITION,
    MISSING_SCRIPT,
    MIXED_RECEIPT
}
