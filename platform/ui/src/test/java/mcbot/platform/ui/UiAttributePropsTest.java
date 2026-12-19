package mcbot.platform.ui;

import org.junit.Assert;
import org.junit.Test;

public class UiAttributePropsTest {

    static class Child extends UiHost {
        public String title;
        public int count;
    }

    static class Parent extends UiHost {
        public String banner = "From parent";
    }

    @Test
    public void resolvesParentFieldReference() {
        final Parent parent = new Parent();
        Assert.assertEquals("From parent", UiAttributeProps.resolveAttributeValue("{banner}", parent));
        Assert.assertEquals("literal", UiAttributeProps.resolveAttributeValue("literal", parent));
    }

    @Test
    public void writesStringAndIntPropFields() throws Exception {
        final Child child = new Child();
        final var title = UiAttributeProps.publicPropField(Child.class, "title");
        final var count = UiAttributeProps.publicPropField(Child.class, "count");
        Assert.assertNotNull(title);
        Assert.assertNotNull(count);
        UiAttributeProps.writePropField(title, child, "Hello");
        UiAttributeProps.writePropField(count, child, "42");
        Assert.assertEquals("Hello", child.title);
        Assert.assertEquals(42, child.count);
    }

    @Test
    public void skipsReservedLayoutAttributes() {
        Assert.assertTrue(UiAttributeProps.isReserved("pos"));
        Assert.assertTrue(UiAttributeProps.isReserved("size"));
        Assert.assertFalse(UiAttributeProps.isReserved("name"));
    }
}