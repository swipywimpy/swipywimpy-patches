package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** The endless circles of Jetpack Compose become the loading indicator of Material 3 Expressive. */
internal val loadingPatch: Patch = bytecodePatch {
    dependsOn(pinsCardPatch, colorRolesPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ loadingPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Any?.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        // Draws an arc: where, from, how far, color and line.
        fun MethodReference.isArc() = returnType == "V" && parameterTypes.map(CharSequence::toString).let {
            it.size == 5 && it.subList(1, 4) == listOf("F", "F", "J") && it[0].startsWith("L") && it[4].startsWith("L")
        }
        val circles = mutableListOf<String>()
        classDefForEach { type ->
            // The endless ones read three or more animated values, the others get their progress.
            val animated = type.fields.groupBy { it.type }.any { (name, all) -> name.startsWith("L") && all.size >= 3 }
            if (animated && type.methods.any { m -> m.name == "invoke" && m.code().count { it.opcode == Opcode.INVOKE_STATIC_RANGE && it.call()?.isArc() == true } == 2 }) {
                circles += type.type
            }
        }
        if (circles.isEmpty()) fail("loading circles")
        circles.forEach { name ->
            val draw = mutableClassDefBy(name).methods.first { m -> m.name == "invoke" && m.code().any { it.call()?.isArc() == true } }
            val code = draw.code()
            val arcs = code.indices.filter { code[it].opcode == Opcode.INVOKE_STATIC_RANGE && code[it].call()?.isArc() == true }
            val start = (code[arcs.last()] as RegisterRangeInstruction).startRegister
            val end = (arcs.last() until code.size).first {
                code[it].opcode == Opcode.SGET_OBJECT && (code[it] as ReferenceInstruction).reference.toString() == "Lkotlin/Unit;->a:Lkotlin/Unit;"
            }
            draw.addInstructions(end, "invoke-static { v$start, v${start + 3}, v${start + 4} }, Lapp/m3e/extension/LoadingShape;->compose(Ljava/lang/Object;J)V")
            arcs.reversed().forEach { draw.removeInstruction(it) }
        }
    }
}
