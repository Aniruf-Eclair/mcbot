package mcbot.aniruf.perception.survey.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum EvidenceStrength {
    WEAK("weak"), MODERATE("moderate"), STRONG("strong");

    private final String label;
}
