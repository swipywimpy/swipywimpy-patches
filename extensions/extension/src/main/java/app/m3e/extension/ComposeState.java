package app.m3e.extension;

import android.view.View;

/** Access to parts of Jetpack Compose. The patch fills these in, because the names are obfuscated. */
final class ComposeState {
    private ComposeState() {
    }

    /** Makes a state. What is drawn from it is drawn again when it changes. */
    static Object create(Object value) {
        return null;
    }

    static Object get(Object state) {
        return null;
    }

    static void set(Object state, Object value) {
    }

    /** 1 if a touch event presses a button, -1 if it ends that, and otherwise 0. */
    static int press(Object event) {
        return 0;
    }

    /** Whether the coordinates of a part of a page are still in use. */
    static boolean isAttached(Object coordinates) {
        return false;
    }

    /** Where it is on the screen, as two floats in one. */
    static long position(Object coordinates) {
        return 0;
    }

    /** Its size, as two ints in one. */
    static long size(Object coordinates) {
        return 0;
    }

    /** Whether something at a place in a Compose view, given as two floats in one, can scroll up. */
    static boolean canScroll(View view, long place, int direction) {
        return false;
    }
}
