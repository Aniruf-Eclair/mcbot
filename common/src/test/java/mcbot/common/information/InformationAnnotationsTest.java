package mcbot.common.information;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.Character.UnicodeScript;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.information.enums.ParamTagKind;
import mcbot.common.information.enums.RelationKind;
import org.junit.Test;

public class InformationAnnotationsTest {
    private interface Navigation {
        @InfoMethod({MethodTag.NAVIGATION, MethodTag.INTENTION})
        RouteResult plan(@InfoParam({ParamTag.GOAL, ParamTag.CONSTRAINT}) RouteParam param);
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    private static class RouteParam extends AnirufParam {
        @InfoParam({ParamTag.PREFERENCE, ParamTag.EXPLORATION})
        private boolean explore;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    private static class RouteResult extends AnirufResult {
        @InfoParam(ParamTag.DETAIL)
        private Destination destination;
    }

    @Data
    private static class Destination {
        @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
        private String referenceId;
    }

    @Test
    public void readsMethodAndParameterTagsIndependently() throws ReflectiveOperationException {
        var method = Navigation.class.getDeclaredMethod("plan", RouteParam.class);
        assertArrayEquals(new MethodTag[] {MethodTag.NAVIGATION, MethodTag.INTENTION},
                method.getAnnotation(InfoMethod.class).value());
        assertArrayEquals(new ParamTag[] {ParamTag.GOAL, ParamTag.CONSTRAINT},
                method.getParameters()[0].getAnnotation(InfoParam.class).value());
    }

    @Test
    public void readsFieldsOnInputsResultsAndNestedValues() throws ReflectiveOperationException {
        var explore = RouteParam.class.getDeclaredField("explore");
        assertArrayEquals(new ParamTag[] {ParamTag.PREFERENCE, ParamTag.EXPLORATION},
                explore.getAnnotation(InfoParam.class).value());
        var destination = RouteResult.class.getDeclaredField("destination");
        assertArrayEquals(new ParamTag[] {ParamTag.DETAIL}, destination.getAnnotation(InfoParam.class).value());
        var reference = destination.getType().getDeclaredField("referenceId");
        assertArrayEquals(new ParamTag[] {ParamTag.TARGET, ParamTag.REFERENCE},
                reference.getAnnotation(InfoParam.class).value());
    }

    @Test
    public void allTagsExposeBilingualLogNamesAndKeepTheirEnumIdentifiers() {
        for (var tag : MethodTag.values()) {
            assertLogNames(tag, tag.getEnglishName(), tag.getChineseName());
        }
        for (var tag : ParamTag.values()) {
            assertLogNames(tag, tag.getEnglishName(), tag.getChineseName());
            assertNotNull(tag.name(), tag.getKind());
        }
        for (var kind : ParamTagKind.values()) {
            assertLogNames(kind, kind.getEnglishName(), kind.getChineseName());
        }
        for (var kind : RelationKind.values()) {
            assertLogNames(kind, kind.getEnglishName(), kind.getChineseName());
        }
        for (var unit : InfoUnit.values()) {
            assertLogNames(unit, unit.getEnglishName(), unit.getChineseName());
        }
        for (var frame : InfoFrame.values()) {
            assertLogNames(frame, frame.getEnglishName(), frame.getChineseName());
        }
    }

    @Test
    public void separatesNumericAttributesFromQualifiersAndContext() {
        assertKind(ParamTagKind.ATTRIBUTE, ParamTag.HEALTH, ParamTag.HUNGER, ParamTag.SATURATION,
                ParamTag.OXYGEN, ParamTag.ARMOR, ParamTag.DURABILITY);
        assertKind(ParamTagKind.QUALIFIER, ParamTag.CURRENT, ParamTag.CAPACITY, ParamTag.PREVIOUS,
                ParamTag.EXPECTED, ParamTag.DELTA, ParamTag.TREND);
        assertKind(ParamTagKind.IDENTITY, ParamTag.IDENTITY, ParamTag.DIMENSION, ParamTag.REFERENCE);
        assertKind(ParamTagKind.RELATION, ParamTag.SUBJECT, ParamTag.TARGET);
        assertKind(ParamTagKind.STRUCTURE, ParamTag.EVIDENCE, ParamTag.DETAIL);
        assertKind(ParamTagKind.CONTEXT, ParamTag.TIMESTAMP, ParamTag.SAMPLE_TICK, ParamTag.POSITION, ParamTag.STATUS);
    }

    @Test
    public void distinguishesSpatialMeasurementsFromContextAndRelations() {
        assertKind(ParamTagKind.SPATIAL_ROLE, ParamTag.ENTITY_ORIGIN, ParamTag.BOUNDING_BOX_CENTER,
                ParamTag.EYE, ParamTag.BLOCK_CELL, ParamTag.YAW, ParamTag.PITCH, ParamTag.HEAD_YAW, ParamTag.BODY_YAW);
        assertKind(ParamTagKind.CONTEXT, ParamTag.POSITION, ParamTag.ORIENTATION, ParamTag.VELOCITY);
        assertKind(ParamTagKind.RELATION, ParamTag.ORIGIN);
        assertEquals("格/游戏刻", InfoUnit.BLOCK_PER_TICK.getChineseName());
    }

    private static void assertKind(ParamTagKind kind, ParamTag... tags) {
        for (var tag : tags) assertEquals(tag.name(), kind, tag.getKind());
    }

    private static void assertLogNames(Enum<?> tag, String english, String chinese) {
        assertEquals(tag.name(), tag.toString());
        assertTrue(tag.name(), english.codePoints().anyMatch(c -> UnicodeScript.of(c) == UnicodeScript.LATIN));
        assertTrue(tag.name(), chinese.codePoints().anyMatch(c -> UnicodeScript.of(c) == UnicodeScript.HAN));
    }

    @Test
    public void collectionLabelsDistinguishAnActivityFromAGroupOfValues() {
        assertEquals("Gathering", MethodTag.COLLECTION.getEnglishName());
        assertEquals("收集", MethodTag.COLLECTION.getChineseName());
        assertEquals("Collection", ParamTag.COLLECTION.getEnglishName());
        assertEquals("集合", ParamTag.COLLECTION.getChineseName());
    }
}
