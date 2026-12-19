package mcbot.platform.api.aniruf.frame;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Mutable per-server-tick aggregator of orthogonal action slots for the bound aniruf body.
 *
 * <p>Slots are keyed by {@link AnirufActionKey}; built-in keys are in {@link AnirufActionKeys}.
 * Writing the same key again <strong>replaces</strong> the previous value (last write wins).
 *
 * <p>Slots are inert until {@link #commit(AnirufAccessPorts)}; only then are motion, attack,
 * and interact ports on {@link AnirufAccessPorts} invoked.
 */
public final class AnirufActionFrame {

    @InfoParam(ParamTag.COLLECTION)
    private final Map<AnirufActionKey<?>, Object> slots = new HashMap<>();

    private AnirufActionFrame() {}

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public static AnirufActionFrame empty() {
        return new AnirufActionFrame();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public boolean isEmpty() {
        return slots.isEmpty();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public boolean contains(AnirufActionKey<?> key) {
        return slots.containsKey(key);
    }

    /**
     * Stores the param for {@code key}; a second write for the same key replaces the first.
     *
     * @throws IllegalArgumentException if {@code param} is null or not assignable to {@code key.paramType()}
     */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public <P> void put(AnirufActionKey<P> key, @InfoParam(ParamTag.GOAL) P param) {
        if (param == null) {
            throw new IllegalArgumentException("param must be non-null for key " + key.id());
        }
        if (!key.paramType().isInstance(param)) {
            throw new IllegalArgumentException(
                    "param type " + param.getClass().getName() + " does not match key " + key.id() + " ("
                            + key.paramType().getName() + ")");
        }
        slots.put(key, param);
    }

    /**
     * Applies all set slots to the platform access ports in a fixed order (documented and tested):
     *
     * <ol>
     *   <li>{@link AnirufActionKeys#LOOK look}
     *   <li>{@link AnirufActionKeys#BODY_TURN bodyTurn}
     *   <li>{@link AnirufActionKeys#LOCOMOTION locomotion}
     *   <li>{@link AnirufActionKeys#JUMP jump}
     *   <li>{@link AnirufActionKeys#ATTACK_ENTITY attackEntity}
     *   <li>{@link AnirufActionKeys#BREAK_BLOCK breakBlock}
     *   <li>{@link AnirufActionKeys#USE use}
     * </ol>
     *
     * <p>Unset keys are skipped. Order is {@link AnirufActionKey#phase()} ascending; equal phases
     * follow iteration order over the frame map.
     *
     * @param ports motion, attack, interact, and self ref for the bound body
     */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public void commit(AnirufAccessPorts ports) {
        if (slots.isEmpty()) {
            return;
        }
        List<Map.Entry<AnirufActionKey<?>, Object>> ordered = new ArrayList<>(slots.entrySet());
        ordered.sort(Comparator.comparingInt(e -> e.getKey().phase()));
        for (Map.Entry<AnirufActionKey<?>, Object> entry : ordered) {
            commitEntry(ports, entry.getKey(), entry.getValue());
        }
    }

    /**
     * Commits pulse keys only ({@link AnirufActionKeys#LOOK look}, {@link AnirufActionKeys#BODY_TURN body turn},
     * {@link AnirufActionKeys#JUMP jump}). Migration-era locomotion / attack / interact slots are ignored here.
     */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public void commitPulses(AnirufAccessPorts ports) {
        if (slots.isEmpty()) {
            return;
        }
        List<Map.Entry<AnirufActionKey<?>, Object>> ordered = new ArrayList<>(slots.entrySet());
        ordered.sort(Comparator.comparingInt(e -> e.getKey().phase()));
        for (Map.Entry<AnirufActionKey<?>, Object> entry : ordered) {
            AnirufActionKey<?> key = entry.getKey();
            if (!AnirufActionKeys.isPulse(key)) {
                continue;
            }
            commitEntry(ports, key, entry.getValue());
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @SuppressWarnings("unchecked")
    private static <P> void commitEntry(AnirufAccessPorts ports, AnirufActionKey<?> key,
            @InfoParam(ParamTag.GOAL) Object param) {
        ((AnirufActionKey<P>) key).commit(ports, (P) param);
    }
}
