package mcbot.platform.ui;

import mcbot.platform.ui.annotation.Ui;
import org.junit.Assert;
import org.junit.Test;

public class UiResourceNamesTest {

    @Ui
    static class DevGreetingScreen {}

    @Ui("custom_panel")
    static class CustomPanel {}

    @Ui("already.xml")
    static class AlreadyXml {}

    @Test
    public void infersSnakeCaseFromClassName() {
        Assert.assertEquals(
                "mcbot:gui/dev_greeting.xml",
                UiResourceNames.xmlResourceId(
                        DevGreetingScreen.class, DevGreetingScreen.class.getAnnotation(Ui.class)));
    }

    @Test
    public void usesUiValueWhenSet() {
        Assert.assertEquals(
                "custom_panel.xml",
                UiResourceNames.xmlFileName(CustomPanel.class, CustomPanel.class.getAnnotation(Ui.class)));
    }

    @Test
    public void doesNotDoubleXmlSuffix() {
        Assert.assertEquals(
                "already.xml",
                UiResourceNames.xmlFileName(AlreadyXml.class, AlreadyXml.class.getAnnotation(Ui.class)));
    }

    @Test
    public void stripsViewSuffixOnce() {
        Assert.assertEquals("DevGreeting", UiResourceNames.simpleBaseName(DevGreetingView.class));
        Assert.assertEquals("dev_greeting", UiResourceNames.pascalToSnake("DevGreeting"));
    }

    static class DevGreetingView {}
}