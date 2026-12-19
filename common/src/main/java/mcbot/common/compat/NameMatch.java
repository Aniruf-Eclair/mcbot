package mcbot.common.compat;

import java.util.List;

/** Candidates from fuzzy name lookup against a registered set. */
public record NameMatch<T>(List<T> candidates, boolean exact) {
    public T unique() { return candidates.size() == 1 ? candidates.get(0) : null; }
}