package mcbot.control.editor;

import static mcbot.control.editor.constant.ControlProtocol.EDIT_TIMEOUT;
import static mcbot.control.editor.constant.ControlProtocol.REQUEST_TIMEOUT;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SettingsNavigationTest {
    private final List<Boolean> exits = new ArrayList<>();
    private final SettingsNavigation navigation = new SettingsNavigation(exits::add, 0);

    @Test
    public void cancelOrEscapeDefersCloseUntilTheNativeMenuReplacesTheEditor() {
        navigation.editing(1);
        assertTrue(navigation.requestReturn(2));
        assertTrue(navigation.leaving());
        assertEquals(List.of(true), exits);
        navigation.removed();
        navigation.finish();
        assertEquals(List.of(true), exits);
    }

    @Test
    public void acknowledgedSaveCanReturnButEscapeDuringSaveOnlyCloses() {
        navigation.editing(1);
        navigation.saving(2);
        assertTrue(navigation.saving());
        assertFalse(navigation.requestReturn(3));
        navigation.removed();
        navigation.finish();
        assertEquals(List.of(false), exits);

        var next = new SettingsNavigation(exits::add, 4);
        next.editing(5);
        next.saving(6);
        next.editing(7);
        assertFalse(next.saving());
        assertTrue(next.requestReturn(8));
        next.removed();
        next.finish();
        assertEquals(List.of(false, true), exits);
    }

    @Test
    public void externalRemovalNeverOpensThePreviousMenu() {
        navigation.editing(1);
        navigation.removed();
        assertTrue(navigation.leaving());
        assertFalse(navigation.requestReturn(2));
        navigation.finish();
        assertEquals(List.of(false), exits);
    }

    @Test
    public void secondEscapeAndTimeoutLeaveWithoutAnotherRequest() {
        navigation.editing(1);
        assertTrue(navigation.requestReturn(2));
        assertFalse(navigation.requestReturn(3));
        assertFalse(navigation.expired(2 + REQUEST_TIMEOUT - 1));
        assertTrue(navigation.expired(2 + REQUEST_TIMEOUT));
        navigation.finish();
        assertEquals(List.of(true), exits);
    }

    @Test
    public void staleEditorCannotBeginReturn() {
        assertTrue(navigation.expired(REQUEST_TIMEOUT));
        navigation.editing(1);
        assertFalse(navigation.expired(EDIT_TIMEOUT));
        assertFalse(navigation.requestReturn(1 + EDIT_TIMEOUT));
        navigation.finish();
        assertEquals(List.of(false), exits);
    }
}
