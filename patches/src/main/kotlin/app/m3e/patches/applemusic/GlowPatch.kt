package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SOFT = "Lapp/m3e/extension/SoftPicture;"

private fun Instruction.isVersion() = opcode == Opcode.SGET && (this as ReferenceInstruction).reference.toString() == "Landroid/os/Build\$VERSION;->SDK_INT:I"

/** The colors behind the cards of Replay, which make the whole page stutter. */
internal val glowPatch: Patch = bytecodePatch {
    dependsOn(screenPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ glowPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        // Cards with still pictures, each with its own blur: blur(modifier, width, height, edge).
        val names = ComposeNames(this)
        val modifier = names.modifier
        val picture = "Landroid/graphics/Bitmap;"
        fun MethodReference.isBlur() = returnType == modifier && parameterTypes.size == 4 &&
            parameterTypes.take(3).map(CharSequence::toString) == listOf(modifier, "F", "F") && parameterTypes[3].startsWith("L")
        fun Method.call(at: Int) = (code()[at] as? ReferenceInstruction)?.reference as? MethodReference
        fun Method.isStack() = returnType == "V" && parameterTypes.count { it.toString() == picture } >= 3 &&
            code().any { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.isBlur() == true }
        val stacks = mutableListOf<String>()
        classDefByOrNull { type -> if (type.methods.any { it.isStack() }) stacks += type.type; false }
        if (stacks.isEmpty()) fail("pictures behind the cards of Replay")
        // scale(modifier, x, y, alpha, shadow, shape, which ones to leave out)
        val scale = names.findStatic("scale", modifier, listOf(modifier, "F", "F", "F", "F", names.shape, "I"))
        // The page keeps what makes these pictures, and only does it when the first card needs them.
        val page = mutableClassDefBy("Lcom/apple/android/music/replayinapp/ReplayInAppFragment;")
        val later = page.instanceFields.singleOrNull { field ->
            classDefByOrNull { it.type == field.type }?.let { type ->
                type.methods.any { it.name == "getValue" && it.parameterTypes.isEmpty() } &&
                    type.methods.singleOrNull { it.name == "<init>" }?.parameterTypes?.size == 1
            } == true
        } ?: fail("pictures of Replay")
        page.addStatic(
            "m3eEarly", "V", listOf(page.type), 2,
            "iget-object v0, p0, ${page.type}->${later.name}:${later.type}\ninvoke-static { v0 }, $SOFT->early(Ljava/lang/Object;)V\nreturn-void",
        )
        page.methods.first { it.name == "onCreateView" }.addInstructions(0, "invoke-static/range { p0 .. p0 }, ${page.type}->m3eEarly(${page.type})V")
        // The glow behind the page: three circles each at its top and its end. They are blurred again for every frame, in two layers as
        // large as the screen, even where they cannot be seen. Each circle is blurred once instead, and the layers do nothing then.
        fun Method.isGlow() = returnType == "V" && parameterTypes.take(3).map(CharSequence::toString) == List(3) { picture } && code().any { it.isVersion() }
        val glow = mutableClassDefBy((classDefByOrNull { type -> type.methods.count { it.isGlow() } == 2 } ?: fail("glow of Replay")).type)
        glow.addStatic(
            "m3eGrow", modifier, listOf(modifier), 8,
            """
                move-object v0, p0
                invoke-static { }, $SOFT->scaleX()F
                move-result v1
                invoke-static { }, $SOFT->scaleY()F
                move-result v2
                const/high16 v3, 0x3f800000
                const/4 v4, 0x0
                const/4 v5, 0x0
                const/16 v6, 0x824
                invoke-static/range { v0 .. v6 }, $scale
                move-result-object v0
                return-object v0
            """,
        )
        glow.methods.filter { it.isGlow() }.forEach { method ->
            val code = method.code()
            // image(picture, description, modifier, ...)
            val circles = code.indices.filter { at ->
                method.call(at)?.let { it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf(picture) } == true
            }
            if (circles.size != 3) fail("circles behind Replay")
            circles.reversed().forEach { at ->
                val image = (at until code.size).first { code[it].opcode == Opcode.INVOKE_STATIC_RANGE && method.call(it)!!.parameterTypes.getOrNull(2)?.toString() == modifier }
                val place = (code[image] as RegisterRangeInstruction).startRegister + 2
                method.addInstructions(image, "invoke-static/range { v$place .. v$place }, ${glow.type}->m3eGrow($modifier)$modifier\nmove-result-object v$place")
                val circle = (code[at] as FiveRegisterInstruction).registerD
                method.addInstructions(at, "invoke-static/range { v$circle .. v$circle }, $SOFT->circle($picture)$picture\nmove-result-object v$circle")
            }
            // Before Android 12, it makes no blur.
            val version = method.code().indexOfFirst { it.isVersion() }
            method.replaceInstruction(version, "const/16 v${(method.code()[version] as OneRegisterInstruction).registerA}, 30")
        }
        for (name in stacks) {
            val type = mutableClassDefBy(name)
            var blur: MethodReference? = null
            type.methods.filter { it.isStack() }.forEach { method ->
                val code = method.code()
                code.indices.filter { method.call(it)?.isBlur() == true }.reversed().forEach { at ->
                    blur = method.call(at)
                    val use = (at until code.size).firstOrNull {
                        method.call(it)?.let { call -> call.name == "<init>" && call.parameterTypes.map(CharSequence::toString) == listOf(picture) } == true
                    } ?: fail("picture behind a card of Replay")
                    val register = (code[use] as FiveRegisterInstruction).registerD
                    method.addInstructions(use, "invoke-static/range { v$register .. v$register }, $SOFT->picture($picture)$picture\nmove-result-object v$register")
                    val call = code[at] as FiveRegisterInstruction
                    method.replaceInstruction(
                        at,
                        "invoke-static { v${call.registerC}, v${call.registerD}, v${call.registerE}, v${call.registerF} }, " +
                            "$name->m3eBlur(${blur!!.parameterTypes.joinToString("")})$modifier",
                    )
                    method.addInstructions(at, "invoke-static/range { v$register .. v$register }, $SOFT->next($picture)V")
                }
            }
            type.addStatic(
                "m3eBlur", modifier, blur!!.parameterTypes.map(CharSequence::toString), 11,
                """
                    if-nez p3, :app
                    invoke-static { p1 }, $SOFT->prepare(F)Z
                    move-result v0
                    if-eqz v0, :app
                    move-object v0, p0
                    invoke-static { }, $SOFT->scaleX()F
                    move-result v1
                    invoke-static { }, $SOFT->scaleY()F
                    move-result v2
                    const/high16 v3, 0x3f800000
                    const/4 v4, 0x0
                    const/4 v5, 0x0
                    const/16 v6, 0x824
                    invoke-static/range { v0 .. v6 }, $scale
                    move-result-object v0
                    return-object v0
                    :app
                    invoke-static { p0, p1, p2, p3 }, $blur
                    move-result-object v0
                    return-object v0
                """,
            )
        }
    }
}
