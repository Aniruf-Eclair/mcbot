package mcbot.aniruf.perception.survey;

import static org.junit.Assert.*;

import java.util.List;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import org.junit.Test;

public class PerceptionSurveyTest {
    @Test
    public void dedupesSectionsPreservingFirstOccurrenceOrder() {
        var normalized = PerceptionSurvey.validate(new PerceptionParam(
                List.of(PerceptionSection.visible, PerceptionSection.nearby, PerceptionSection.visible),
                null, null, null, null, null));

        assertEquals(List.of(PerceptionSection.visible, PerceptionSection.nearby), normalized.getSections());
    }

    @Test
    public void dropsBlockAndCoordinatesWhenBlockRequestedWithoutFullCoordinates() {
        var normalized = PerceptionSurvey.validate(new PerceptionParam(
                List.of(PerceptionSection.nearby, PerceptionSection.block),
                8.0, null, 1.0, null, 3.0));

        assertEquals(List.of(PerceptionSection.nearby), normalized.getSections());
        assertNull(normalized.getX());
        assertNull(normalized.getY());
        assertNull(normalized.getZ());
    }

    @Test
    public void dropsDirectionWhenVisibleSectionMissing() {
        var normalized = PerceptionSurvey.validate(new PerceptionParam(
                List.of(PerceptionSection.nearby),
                null, SurveyDirection.forward, null, null, null));

        assertNull(normalized.getDirection());
    }

    @Test
    public void keepsDirectionWhenVisibleSectionPresent() {
        var normalized = PerceptionSurvey.validate(new PerceptionParam(
                List.of(PerceptionSection.visible),
                null, SurveyDirection.forward, null, null, null));

        assertEquals(SurveyDirection.forward, normalized.getDirection());
    }

    @Test
    public void suppliesDefaultsToTypedRequestsWithoutSections() {
        var normalized = PerceptionSurvey.validate(new PerceptionParam(
                null, null, SurveyDirection.forward, null, null, null));

        assertEquals(List.of(PerceptionSection.body, PerceptionSection.nearby, PerceptionSection.visible),
                normalized.getSections());
        assertEquals(12.0, normalized.getRadius(), 0);
        assertEquals(SurveyDirection.forward, normalized.getDirection());
    }
}
