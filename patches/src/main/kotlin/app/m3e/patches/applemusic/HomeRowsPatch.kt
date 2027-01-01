package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION = "Lapp/m3e/extension/ShiftedItem;"
private const val LIST = "Landroidx/recyclerview/widget/RecyclerView;"

/** Makes the rows on Home begin where their headings do, as part of the layout of the list. */
internal val homeRowsPatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ homeRowsPatch }) {
        // Adds up the space around an item. The names of the methods of this class are obfuscated.
        val space = mutableClassDefBy(LIST).methods.singleOrNull {
            it.returnType == "Landroid/graphics/Rect;" &&
                it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;")
        } ?: fail("item space")
        val code = space.implementation!!.instructions.toList()
        // The other return is for space that was measured before.
        val end = code.indexOfLast { it.opcode == Opcode.RETURN_OBJECT }
        if (code[end - 1].opcode != Opcode.IPUT_BOOLEAN) fail("end of item space")
        val rect = (code[end] as OneRegisterInstruction).registerA
        // The place of an item in the list, and how many there are. The first is static and asks what holds the item.
        fun Method.calls() = implementation?.instructions?.mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }.orEmpty()
        val list = mutableClassDefBy(LIST)
        val holder = (LIST.dropLast(1) + "\$d0;").takeIf { name -> classDefByOrNull { it.type == name } != null } ?: fail("holder of an item")
        val position = list.methods.firstOrNull {
            AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "I" && it.parameters() == listOf("Landroid/view/View;") &&
                it.calls().any { call -> call.definingClass == holder && call.returnType == "I" }
        } ?: fail("place of an item")
        val adapter = list.methods.first { it.name == "getAdapter" && it.parameterTypes.isEmpty() }.returnType
        val count = classDefByOrNull { it.type == adapter }!!.methods.singleOrNull {
            AccessFlags.ABSTRACT.isSet(it.accessFlags) && it.returnType == "I" && it.parameterTypes.isEmpty()
        } ?: fail("number of items")
        list.addStatic(
            "m3eSpace", "V", listOf(LIST, "Landroid/view/View;", "Landroid/graphics/Rect;"), 5,
            """
                invoke-virtual { p0 }, $LIST->getAdapter()$adapter
                move-result-object v1
                const/4 v0, 0x0
                if-eqz v1, :none
                invoke-virtual { v1 }, $adapter->${count.name}()I
                move-result v0
                :none
                invoke-static { p1 }, $LIST->${position.name}(Landroid/view/View;)I
                move-result v1
                invoke-static { p1, p2, v1, v0 }, $EXTENSION->addSpace(Landroid/view/View;Landroid/graphics/Rect;II)V
                return-void
            """,
        )
        space.addInstructions(
            end,
            "invoke-static { p0, p1, v$rect }, $LIST->m3eSpace(${LIST}Landroid/view/View;Landroid/graphics/Rect;)V",
        )

        // Decides where a row stops after a swipe, by the edge of an item.
        fun Instruction.edge() = ((this as? ReferenceInstruction)?.reference as? MethodReference)
            ?.takeIf { it.definingClass == "Landroid/view/View;" }?.name?.takeIf { it == "getLeft" || it == "getRight" }
        fun Method.stops() = returnType == "[I" && parameterTypes.size == 2 && parameterTypes[1].toString() == "Landroid/view/View;" &&
            implementation?.instructions?.mapNotNull { it.edge() }?.toSet() == setOf("getLeft", "getRight")
        val stop = classDefByOrNull { type -> type.methods.any { it.stops() } } ?: fail("row stop")
        mutableClassDefBy(stop.type).methods.first { it.stops() }.apply {
            implementation!!.instructions.toList().forEachIndexed { at, call ->
                val edge = call.edge() ?: return@forEachIndexed
                val item = (call as FiveRegisterInstruction).registerC
                replaceInstruction(at, "invoke-static { v$item }, $EXTENSION->${edge.removePrefix("get").lowercase()}(Landroid/view/View;)I")
            }
        }
    }
}
