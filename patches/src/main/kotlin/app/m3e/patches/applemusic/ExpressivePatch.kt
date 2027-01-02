package app.m3e.patches.applemusic

import app.m3e.patches.shared.Constants.APPLE_MUSIC
import app.morphe.patcher.patch.bytecodePatch

@Suppress("unused")
val expressivePatch = bytecodePatch(
    name = "Material 3 Expressive",
    description = "Redesigns the whole app with the official shapes, colors, motion and font of Material 3 Expressive. " +
        "Its parts can be turned off in the options. Warning: it is only tested with everything turned on. " +
        "Turning parts off can cause bugs, crashes or a mixed look.",
    default = true,
) {
    compatibleWith(APPLE_MUSIC)
    // The picture comes last, because the buttons also change the header of Home.
    dependsOn(colorRolesPatch, themePatch, fontPatch, playerPatch, topBarPatch, listsPatch, buttonsPatch, settingsPatch, controlsPatch, widgetPatch, homePicturePatch, aboutPatch, namesPatch)
    parts.forEach { it.option() }

    execute { }
}
