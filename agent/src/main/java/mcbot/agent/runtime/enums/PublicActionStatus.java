package mcbot.agent.runtime.enums;

/** Final evidence from the executor. A timeout does not establish whether an operation took effect. */
public enum PublicActionStatus {
    SUCCESS, FAILED, TIMEOUT, UNKNOWN, INTERRUPTED
}
