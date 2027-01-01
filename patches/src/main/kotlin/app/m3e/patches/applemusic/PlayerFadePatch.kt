package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val VIEW = "Landroid/view/View;"

/** Keeps the controls of the player at full strength while its pages fade into each other. */
internal val playerFadePatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ playerFadePatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()

        val main = classDefByOrNull { it.type == "Lcom/apple/android/music/player/fragment/PlayerMainFragment;" } ?: fail("player")
        val enter = main.methods.firstOrNull { method ->
            method.code().any {
                it.opcode == Opcode.INVOKE_VIRTUAL && ((it as ReferenceInstruction).reference as MethodReference).name == "setEnterTransition"
            }
        } ?: fail("pages of the player")
        val animator = "Landroid/animation/ObjectAnimator;"
        fun Method.isFade() = returnType == animator && parameters() == listOf(VIEW, "F", "F")
        // It fades a view from one strength to another, and only makes an animation if those are different.
        val fade = enter.code().filter { it.opcode == Opcode.NEW_INSTANCE }.firstNotNullOfOrNull { made ->
            val type = ((made as ReferenceInstruction).reference as TypeReference).type
            classDefByOrNull { it.type == type }?.takeIf { it.methods.any { method -> method.isFade() } }
        } ?: fail("fade between the pages of the player")
        mutableClassDefBy(fade.type).methods.first { it.isFade() }.addInstructionsWithLabels(
            0,
            """
                invoke-static { p1, p2, p3 }, Lapp/m3e/extension/PlayerFade;->animator(${VIEW}FF)$animator
                move-result-object v0
                if-eqz v0, :other
                return-object v0
                :other
                nop
            """,
        )
    }
}
