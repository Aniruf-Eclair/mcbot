package mcbot.common.compat;

/** How registered names are compared to caller input. */
public enum NameMatchKind {
    /** Tool or method names (colon is a separator). */
    TOOL,
    /** JSON object property names. */
    FIELD
}