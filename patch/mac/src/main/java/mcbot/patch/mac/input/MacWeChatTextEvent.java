package mcbot.patch.mac.input;

import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.macosx.CoreGraphics;
import org.lwjgl.system.macosx.ObjCRuntime;

final class MacWeChatTextEvent {
    private static final String WECHAT_BUNDLE = "com.tencent.xinWeChat";
    private static final long MSG_SEND = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
    private static final long NS_APPLICATION = ObjCRuntime.objc_getClass("NSApplication");
    private static final long NS_RUNNING_APPLICATION = ObjCRuntime.objc_getClass("NSRunningApplication");
    private static final long SHARED_APPLICATION = ObjCRuntime.sel_registerName("sharedApplication");
    private static final long CURRENT_EVENT = ObjCRuntime.sel_registerName("currentEvent");
    private static final long CG_EVENT = ObjCRuntime.sel_registerName("CGEvent");
    private static final long RUNNING_APPLICATION_WITH_PID = ObjCRuntime.sel_registerName("runningApplicationWithProcessIdentifier:");
    private static final long BUNDLE_IDENTIFIER = ObjCRuntime.sel_registerName("bundleIdentifier");
    private static final long UTF8_STRING = ObjCRuntime.sel_registerName("UTF8String");

    private MacWeChatTextEvent() {}

    static KeyText read() {
        long cocoaEvent = currentEvent();
        long quartzEvent = send(cocoaEvent, CG_EVENT);
        if (!isWeChatKey(quartzEvent, CoreGraphics.kCGEventKeyDown)) return null;

        String text = unicodeText(quartzEvent);
        return text.isEmpty() ? null : new KeyText(cocoaEvent, CoreGraphics.CGEventGetTimestamp(quartzEvent), text);
    }

    static boolean isRelease() {
        return isWeChatKey(send(currentEvent(), CG_EVENT), CoreGraphics.kCGEventKeyUp);
    }

    private static boolean isWeChatKey(long quartzEvent, int eventType) {
        if (quartzEvent == 0 || CoreGraphics.CGEventGetType(quartzEvent) != eventType) return false;
        int pid = (int) CoreGraphics.CGEventGetIntegerValueField(quartzEvent, CoreGraphics.kCGEventSourceUnixProcessID);
        if (pid <= 0) return false;
        long app = JNI.invokePPP(NS_RUNNING_APPLICATION, RUNNING_APPLICATION_WITH_PID, pid, MSG_SEND);
        long bundle = send(app, BUNDLE_IDENTIFIER);
        return WECHAT_BUNDLE.equals(MemoryUtil.memUTF8Safe(send(bundle, UTF8_STRING)));
    }

    static boolean isCurrent(long cocoaEvent, long timestamp) {
        if (cocoaEvent != currentEvent()) return false;
        long quartzEvent = send(cocoaEvent, CG_EVENT);
        return quartzEvent != 0 && CoreGraphics.CGEventGetTimestamp(quartzEvent) == timestamp;
    }

    private static long currentEvent() {
        return send(send(NS_APPLICATION, SHARED_APPLICATION), CURRENT_EVENT);
    }

    private static long send(long receiver, long selector) {
        return JNI.invokePPP(receiver, selector, MSG_SEND);
    }

    private static String unicodeText(long event) {
        try (var stack = MemoryStack.stackPush()) {
            var length = stack.mallocCLong(1);
            CoreGraphics.CGEventKeyboardGetUnicodeString(event, length, (ShortBuffer) null);
            int units = Math.toIntExact(length.get(0));
            if (units == 0) return "";
            var utf16 = stack.malloc(units * Character.BYTES).order(ByteOrder.nativeOrder());
            CoreGraphics.CGEventKeyboardGetUnicodeString(event, length, utf16.asShortBuffer());
            return utf16.asCharBuffer().toString();
        }
    }

    record KeyText(long event, long timestamp, String text) {}
}