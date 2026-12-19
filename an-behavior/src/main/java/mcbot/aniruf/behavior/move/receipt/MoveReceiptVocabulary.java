package mcbot.aniruf.behavior.move.receipt;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.enums.MoveStage;
import mcbot.aniruf.behavior.move.enums.MoveStopReason;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import mcbot.aniruf.perception.scene.enums.SceneReferenceStatus;

/** Authoritative movement receipt codes emitted by {@code an-behavior}. */
public final class MoveReceiptVocabulary {
    public static final Set<String> OUTCOMES = enumNames(MoveOutcome.values());
    public static final Set<String> STAGES = enumNames(MoveStage.values());
    public static final Set<String> STOP_REASONS = union(
            OUTCOMES,
            enumNames(MoveStopReason.values()),
            enumNames(Obstruction.values()),
            enumNames(SceneReferenceStatus.values()).stream()
                    .filter(code -> !"RESOLVED".equals(code))
                    .collect(Collectors.toUnmodifiableSet()));

    private MoveReceiptVocabulary() {}

    private static Set<String> enumNames(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).collect(Collectors.toUnmodifiableSet());
    }

    @SafeVarargs
    private static Set<String> union(Set<String>... groups) {
        return Stream.of(groups).flatMap(Set::stream).collect(Collectors.toUnmodifiableSet());
    }
}