package mcbot.aniruf.navigation.enums;

/** UNREACHABLE and COMPLETE are scoped to the requested bounds and movement model. */
public enum SearchStatus {
    REACHED, COMPLETE, UNREACHABLE, INSUFFICIENT_DATA, BUDGET_EXHAUSTED
}
