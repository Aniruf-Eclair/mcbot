package mcbot.common.information;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import mcbot.common.information.domain.InfoLabel;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import org.junit.Test;

public class InfoLabelsTest {
    @Test
    public void publicLabelIdsAreStableAndQualifiedByTagKind() {
        assertEquals("method:exploration", InfoLabels.method(MethodTag.EXPLORATION).getId());
        assertEquals("param:exploration", InfoLabels.param(ParamTag.EXPLORATION).getId());
        assertEquals(MethodTag.VITAL.getChineseName(), InfoLabels.method(MethodTag.VITAL).getChineseName());
        var vocabulary = InfoLabels.standard();
        assertEquals(MethodTag.values().length + ParamTag.values().length, vocabulary.size());
        assertEquals(vocabulary.size(), vocabulary.stream().map(InfoLabel::getId).distinct().count());
        assertFalse(InfoLabels.isExtensionNamespace("method"));
        assertFalse(InfoLabels.isExtensionNamespace("param"));
    }
}
