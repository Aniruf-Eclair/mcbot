package mcbot.task.spec;

import java.util.Set;

/** Resource identifiers for task scheduling; no game semantics. */
public final class TaskResources {
    private TaskResources() {}

    /**
     * Sentinel resource: a spec that includes this id (typically via {@link TaskSpec#resources()} default)
     * conflicts with every other spec, including other exclusive tasks.
     */
    public static final String EXCLUSIVE = "task.resource.exclusive";

    public static final Set<String> EXCLUSIVE_SET = Set.of(EXCLUSIVE);
}