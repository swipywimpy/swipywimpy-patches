package app.m3e.patches.applemusic

import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.resourcePatch

/** Takes the profile picture out of the header of Home, so that the menu is where it is on the other tabs. */
internal val homePicturePatch: Patch = resourcePatch {
    executeIfNeeded({ homePicturePatch }) {
        document("res/layout/ep_listen_now_page_header_c2_profile.xml").use {
            // The app binds data to it and other views hold on to it, so it stays there, but past the edge of the screen. It gets
            // its size from the app when it has loaded, so nothing may be placed beside it.
            it.view("user_profile_badge").apply {
                listOf("End_toEndOf", "End_toStartOf").forEach { side -> removeAttribute("app:layout_constraint$side") }
                set(
                    "app:layout_constraintStart_toEndOf" to "parent",
                    "android:alpha" to "0.0",
                    "android:importantForAccessibility" to "no",
                )
            }
            it.view("header_page_c_top_main_title").set("app:layout_constraintEnd_toStartOf" to "@id/platter_more")
            it.view("platter_more").apply {
                removeAttribute("app:layout_constraintEnd_toStartOf")
                set(
                    "app:layout_constraintStart_toEndOf" to "@id/header_page_c_top_main_title",
                    "app:layout_constraintEnd_toEndOf" to "parent",
                    // The list keeps 20dp at the side, so the middle is 40dp from the edge, like that of the round button.
                    "android:layout_marginEnd" to "0.0dp",
                )
            }
            it.view("user_profile_monogram").set("android:alpha" to "0.0", "android:importantForAccessibility" to "no")
        }
    }
}
