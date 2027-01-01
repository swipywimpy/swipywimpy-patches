package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val MORPH = "Lapp/m3e/extension/PlayerMorph;"
private const val VIEW = "Landroid/view/View;"
private const val SCROLLER = "Landroid/widget/OverScroller;"
private const val INTERPOLATOR = "Landroid/view/animation/Interpolator;"

/** Tells the extension how far the player is open, and gives it a spring when it opens or closes by a tap. */
internal val playerMotionPatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ playerMotionPatch }) {
        fun Instruction.isStart() = ((this as? ReferenceInstruction)?.reference as? MethodReference)?.let {
            it.definingClass == SCROLLER && it.name == "startScroll" && it.parameterTypes.size == 5
        } == true

        val callback = classDefByOrNull { type ->
            type.type.startsWith("Lcom/apple/android/music/player/fragment/PlayerMainFragment$") &&
                type.superclass?.startsWith("Lcom/google/android/material/bottomsheet/BottomSheetBehavior$") == true
        } ?: fail("player sheet")
        // The cover that moves between the small and the big place.
        val art = callback.fields.singleOrNull { it.type == VIEW } ?: fail("moving cover")
        val callbacks = mutableClassDefBy(callback.type).methods
        callbacks.first { it.returnType == "V" && it.parameters() == listOf(VIEW, "F") }.addInstructions(
            0,
            """
                iget-object v0, p0, ${art.definingClass}->${art.name}:$VIEW
                invoke-static { p2, v0 }, $MORPH->onSlide(F$VIEW)V
            """,
        )
        val move = callbacks.first { it.returnType == "V" && it.parameters() == listOf("F") }
        val found = move.implementation!!.instructions.indexOfFirst {
            it.opcode == Opcode.IPUT_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).name == art.name
        }
        if (found == -1) fail("moving cover")
        val register = (move.implementation!!.instructions.toList()[found] as TwoRegisterInstruction).registerA
        move.addInstructions(found + 1, "invoke-static { v$register }, $MORPH->onArt($VIEW)V")

        // The player must stay where it is for as long as a finger has it.
        val activity = mutableClassDefBy("Lcom/apple/android/music/common/activity/BaseActivity;")
        if (activity.methods.any { it.name == "dispatchTouchEvent" }) fail("touches")
        activity.methods.add(
            ImmutableMethod(
                activity.type, "dispatchTouchEvent", listOf(ImmutableMethodParameter("Landroid/view/MotionEvent;", null, null)), "Z",
                AccessFlags.PUBLIC.value, null, null, ImmutableMethodImplementation(4, emptyList(), null, null),
            ).toMutable().apply {
                addInstructions(
                    0,
                    """
                        const/4 v0, 0x0
                        invoke-static { p1, v0 }, $MORPH->onTouch(Landroid/view/MotionEvent;Z)V
                        invoke-super { p0, p1 }, ${activity.superclass}->dispatchTouchEvent(Landroid/view/MotionEvent;)Z
                        move-result v1
                        const/4 v0, 0x1
                        invoke-static { p1, v0 }, $MORPH->onTouch(Landroid/view/MotionEvent;Z)V
                        return v1
                    """,
                )
            },
        )

        // On a page with a color of its own, the app mixes that color into the artist's name in the mini player.
        fun Instruction.isMix() = opcode == Opcode.INVOKE_STATIC && ((this as ReferenceInstruction).reference as MethodReference).let {
            it.returnType == "I" && it.parameterTypes.map(CharSequence::toString) == listOf("I", "I", "Z")
        }
        val recolor = classDefByOrNull { type ->
            type.type.startsWith("Lcom/apple/android/music/player/fragment/PlayerMainFragment$") &&
                type.methods.any { method -> method.name == "onChanged" && method.implementation?.instructions?.count { it.isMix() } == 2 }
        } ?: fail("colors of the mini player")
        mutableClassDefBy(recolor.type).methods.first { method -> method.name == "onChanged" && method.implementation!!.instructions.any { it.isMix() } }.let { method ->
            val all = method.implementation!!.instructions.toList()
            all.indices.filter { all[it].isMix() }.forEach { at ->
                val mix = all[at] as FiveRegisterInstruction
                method.replaceInstruction(
                    at, "invoke-static { v${mix.registerC}, v${mix.registerD}, v${mix.registerE} }, Lapp/m3e/extension/MiniBackground;->artist(IIZ)I",
                )
            }
        }

        // The class that slides views, which has a curve of its own for all of them.
        val slider = classDefByOrNull { type ->
            type.methods.any { it.returnType == "Z" && it.parameters() == listOf(VIEW, "I", "I") } && type.methods.any { method ->
                method.name == "<init>" && method.implementation?.instructions?.any {
                    ((it as? ReferenceInstruction)?.reference as? MethodReference)?.let { call ->
                        call.definingClass == SCROLLER && call.parameterTypes.size == 2
                    } == true
                } == true
            } && type.fields.any { it.type == "Landroid/view/VelocityTracker;" }
        } ?: fail("sliding views")
        val sliding = mutableClassDefBy(slider.type)
        fun only(what: String, parameters: List<String>) =
            sliding.methods.filter { it.returnType == "Z" && it.parameters() == parameters }.singleOrNull() ?: fail(what)
        only("slide to a place", listOf(VIEW, "I", "I")).addInstructions(0, "invoke-static/range { p1 .. p1 }, $MORPH->onSlideTo($VIEW)V")
        only("slide after a release", listOf("I", "I")).addInstructions(0, "invoke-static { }, $MORPH->onRelease()V")

        val settle = sliding.methods.first { method ->
            method.implementation?.instructions?.any { it.isStart() } == true
        }
        val start = settle.implementation!!.instructions.indexOfFirst { it.isStart() }
        val duration = (settle.implementation!!.instructions.toList()[start] as RegisterRangeInstruction).startRegister + 5
        settle.addInstructions(
            start,
            """
                invoke-static/range { v$duration .. v$duration }, $MORPH->duration(I)I
                move-result v$duration
            """,
        )

        val made = sliding.methods.first { it.name == "<clinit>" }.implementation!!.instructions
            .filter { it.opcode == Opcode.NEW_INSTANCE }.map { ((it as ReferenceInstruction).reference as TypeReference).type }
        val curve = classDefByOrNull { it.type in made && INTERPOLATOR in it.interfaces } ?: fail("curve of sliding views")
        mutableClassDefBy(curve.type).methods.first { it.name == "getInterpolation" }.addInstructions(
            0,
            """
                invoke-static { p1 }, $MORPH->interpolate(F)F
                move-result p1
                return p1
            """,
        )
    }
}
