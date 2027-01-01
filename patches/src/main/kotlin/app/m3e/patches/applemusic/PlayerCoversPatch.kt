package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val COVERS = "Lapp/m3e/extension/PlayerCovers;"
private const val COVER = "Lcom/apple/android/music/player/PlayerTransitionImageView;"
private const val IMAGE = "Landroid/widget/ImageView;"
private const val BITMAP = "Landroid/graphics/Bitmap;"

/** Tells the extension which covers of the player have a picture, before one of them starts to move. */
internal val playerCoversPatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ playerCoversPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()

        // What receives a picture for a cover. Both methods first do what they do for any picture, and then get the view.
        val target = classDefByOrNull { type ->
            type.type.startsWith(COVER.dropLast(1) + "$") && type.methods.any { it.returnType == "V" && it.parameters() == listOf(BITMAP) } &&
                type.methods.any { it.returnType == "V" && it.parameters() == listOf("Landroid/graphics/drawable/Drawable;") }
        } ?: fail("loading of covers")
        val methods = mutableClassDefBy(target.type).methods
        fun after(parameter: String, call: (view: Int) -> String) {
            val method = methods.first { it.returnType == "V" && it.parameters() == listOf(parameter) }
            val code = method.code()
            val found = code.indexOfFirst {
                it.opcode == Opcode.IGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).type == COVER
            }
            if (found < 1) fail("view of a cover")
            method.addInstructions(found + 1, call((code[found] as TwoRegisterInstruction).registerA))
        }
        after(BITMAP) { "invoke-static { v$it, p1 }, $COVERS->onLoaded($IMAGE$BITMAP)V" }
        after("Landroid/graphics/drawable/Drawable;") { "invoke-static { v$it }, $COVERS->onFailed($IMAGE)V" }

        // A page waits for its cover and then starts to appear.
        fun Method.start() = code().indexOfFirst {
            it.opcode == Opcode.INVOKE_VIRTUAL && ((it as ReferenceInstruction).reference as MethodReference).name == "startPostponedEnterTransition"
        }
        val pages = classDefByOrNull { type ->
            type.type.startsWith("Lcom/apple/android/music/player/fragment/") && type.methods.any { it.start() != -1 }
        } ?: fail("start of a page of the player")
        val start = mutableClassDefBy(pages.type).methods.first { it.start() != -1 }
        val at = start.start()
        val register = (start.code()[at] as FiveRegisterInstruction).registerC
        val page = pages.fields.firstNotNullOfOrNull { field ->
            classDefByOrNull { it.type == field.type }?.takeIf { type -> type.methods.any { it.returnType == COVER && it.parameterTypes.isEmpty() } }
        } ?: fail("page of the player")
        val cover = page.methods.first { it.returnType == COVER && it.parameterTypes.isEmpty() }
        if (register == 0) fail("free register")
        start.addInstructions(
            at,
            """
                invoke-virtual { v$register }, ${page.type}->${cover.name}()$COVER
                move-result-object v0
                invoke-static { v0 }, $COVERS->onStart($IMAGE)V
            """,
        )
    }
}
