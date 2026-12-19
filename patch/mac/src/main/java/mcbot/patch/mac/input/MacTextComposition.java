package mcbot.patch.mac.input;

import org.lwjgl.glfw.GLFWNativeCocoa;
import org.lwjgl.system.JNI;
import org.lwjgl.system.macosx.ObjCRuntime;

final class MacTextComposition {
    private static final long MSG_SEND = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
    private static final long CONTENT_VIEW = ObjCRuntime.sel_registerName("contentView");
    private static final long CONFORMS_TO_PROTOCOL = ObjCRuntime.sel_registerName("conformsToProtocol:");
    private static final long TEXT_INPUT_CLIENT = ObjCRuntime.objc_getProtocol("NSTextInputClient");
    private static final long HAS_MARKED_TEXT = ObjCRuntime.sel_registerName("hasMarkedText");
    private static final long UNMARK_TEXT = ObjCRuntime.sel_registerName("unmarkText");
    private static final long INPUT_CONTEXT = ObjCRuntime.sel_registerName("inputContext");
    private static final long DISCARD_MARKED_TEXT = ObjCRuntime.sel_registerName("discardMarkedText");
    private static final long GLFW_CONTENT_VIEW = ObjCRuntime.objc_getClass("GLFWContentView");
    private static final long MARKED_TEXT = GLFW_CONTENT_VIEW == 0 ? 0
            : ObjCRuntime.class_getInstanceVariable(GLFW_CONTENT_VIEW, "markedText");
    private static final long IS_KIND_OF_CLASS = ObjCRuntime.sel_registerName("isKindOfClass:");
    private static final long LENGTH = ObjCRuntime.sel_registerName("length");
    private static final long RETAIN = ObjCRuntime.sel_registerName("retain");
    private static final long RELEASE = ObjCRuntime.sel_registerName("release");

    private MacTextComposition() {}

    static boolean isActive(long window) {
        return hasMarkedText(contentView(window));
    }

    static long retainLastUnit(long window) {
        long mark = glfwMarkedText(contentView(window));
        if (!isSingleUnit(mark)) return 0;
        // GLFW replaces this object on every setMarkedText call. Keep its address from being reused.
        return JNI.invokePPP(mark, RETAIN, MSG_SEND);
    }

    static void finishBackspace(long window, long previousMark) {
        long view = contentView(window);
        // If Cocoa left the exact last unit in place, GLFW is still holding the deleted preedit.
        if (glfwMarkedText(view) == previousMark && isSingleUnit(previousMark)) {
            JNI.invokePPV(view, UNMARK_TEXT, MSG_SEND);
        }
        JNI.invokePPV(previousMark, RELEASE, MSG_SEND);
    }

    static void finish(long window) {
        long view = contentView(window);
        // GLFW 3.3.1 sends committed characters without clearing the view's marked text.
        if (hasMarkedText(view)) JNI.invokePPV(view, UNMARK_TEXT, MSG_SEND);
    }

    static void discard(long window) {
        long view = contentView(window);
        if (!isTextInputClient(view)) return;
        long context = JNI.invokePPP(view, INPUT_CONTEXT, MSG_SEND);
        if (context != 0) JNI.invokePPV(context, DISCARD_MARKED_TEXT, MSG_SEND);
        JNI.invokePPV(view, UNMARK_TEXT, MSG_SEND);
    }

    private static long contentView(long window) {
        return JNI.invokePPP(GLFWNativeCocoa.glfwGetCocoaWindow(window), CONTENT_VIEW, MSG_SEND);
    }

    private static long glfwMarkedText(long view) {
        if (view == 0 || MARKED_TEXT == 0
                || !JNI.invokePPPZ(view, IS_KIND_OF_CLASS, GLFW_CONTENT_VIEW, MSG_SEND)) return 0;
        return ObjCRuntime.object_getIvar(view, MARKED_TEXT);
    }

    private static boolean isSingleUnit(long mark) {
        return mark != 0 && JNI.invokePPJ(mark, LENGTH, MSG_SEND) == 1;
    }

    private static boolean hasMarkedText(long view) {
        return isTextInputClient(view) && JNI.invokePPZ(view, HAS_MARKED_TEXT, MSG_SEND);
    }

    private static boolean isTextInputClient(long view) {
        return view != 0 && JNI.invokePPPZ(view, CONFORMS_TO_PROTOCOL, TEXT_INPUT_CLIENT, MSG_SEND);
    }
}