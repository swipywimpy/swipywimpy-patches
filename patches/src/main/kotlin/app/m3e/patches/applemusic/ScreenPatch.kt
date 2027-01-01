package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch

/** Lets the extension know the app's screen, for colors that follow the app's own light and dark setting. */
internal val screenPatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ screenPatch }) {
        val screen = classDefByOrNull { it.type == "Lcom/apple/android/music/common/MainActivity;" } ?: fail("screen")
        val create = mutableClassDefBy(screen.type).methods.firstOrNull {
            it.name == "onCreate" && it.parameters() == listOf("Landroid/os/Bundle;")
        } ?: fail("start of the screen")
        create.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, Lapp/m3e/extension/M3E;->onScreen(Landroid/content/Context;)V",
        )
    }
}
