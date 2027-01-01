package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val COLORS = "Lapp/m3e/extension/ButtonColors;"
private const val ROWS = "Lapp/m3e/extension/GridRows;"
private const val LIST = "Ljava/util/List;"

/** The function that draws an item of a page: its modifier, place, list, layout, and seven more. */
internal fun Method.drawsItem(modifier: String) =
    returnType == "V" && parameters().let { it.size == 11 && it[0] == modifier && it[1] == "I" && it[2] == LIST && it[4] == "Z" }

/**
 * Makes the covers in rows of a page begin where their headings do, in the class that draws its items. If that class is
 * shared with other pages, [onlyMarked] leaves those alone.
 */
internal fun BytecodePatchContext.shiftCovers(names: ComposeNames, type: String, onlyMarked: Boolean = false) {
    val modifier = names.modifier
    val items = mutableClassDefBy(type)
    val item = items.methods.firstOrNull { it.drawsItem(modifier) } ?: fail("items of a page")
    val layout = item.parameters()[3]
    items.addStatic(
        "m3eShift", modifier, listOf("Ljava/lang/Object;", modifier, "I", LIST, layout), 8,
        """
            ${if (onlyMarked) "invoke-static { p0 }, $ROWS->isMarked(Ljava/lang/Object;)Z\nmove-result v0\nif-eqz v0, :same" else ""}
            sget-object v0, $layout->Swiping:$layout
            if-ne p4, v0, :same
            invoke-static { p3, p2 }, $ROWS->coverShift(${LIST}I)F
            move-result v0
            const/4 v1, 0x0
            cmpl-float v2, v0, v1
            if-eqz v2, :same
            invoke-static { p1, v0, v1 }, ${names.offset}
            move-result-object p1
            :same
            return-object p1
        """,
    )
    // The last number tells which of the others are known to never change. That is no longer true for the modifier.
    item.addInstructions(
        0,
        """
            invoke-static/range { p0 .. p4 }, $type->m3eShift(Ljava/lang/Object;${modifier}I$LIST$layout)$modifier
            move-result-object v0
            move-object/from16 v1, p1
            if-eq v0, v1, :same
            move-object/from16 p1, v0
            move/from16 v0, p11
            and-int/lit8 v0, v0, -0xf
            move/from16 p11, v0
            :same
            nop
        """,
    )
}

/** The pages of people, and the button to follow someone. */
internal val profilePatch: Patch = bytecodePatch {
    dependsOn(gridRowsPatch, colorRolesPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ profilePatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        val names = ComposeNames(this)

        // People are drawn by a class of their own, and everything else by the one it extends.
        val people = classDefByOrNull { type ->
            type.methods.any { m -> m.drawsItem(names.modifier) && m.code().any { it.field()?.name == "SOCIAL_PROFILES" } && m.code().any { it.opcode == Opcode.INVOKE_SUPER_RANGE } }
        } ?: fail("rows of a profile")
        shiftCovers(names, people.type)
        // The page itself uses the one that is extended.
        val shared = people.superclass!!
        shiftCovers(names, shared, onlyMarked = true)
        mutableClassDefBy("Lcom/apple/android/music/social/fragments/SocialProfileFragment;").methods.first { it.name == "<init>" }.apply {
            val at = code().indexOfFirst { it.opcode == Opcode.IPUT_OBJECT && it.field()!!.type == shared }
            if (at < 0) fail("page of a profile")
            addInstructions(at + 1, "invoke-static { v${(code()[at] as TwoRegisterInstruction).registerA} }, $ROWS->mark(Ljava/lang/Object;)V")
        }

        // The button to follow someone is green with white text. In dark mode the main color is a light one.
        val style = classDefByOrNull { type -> type.methods.any { it.name == "<clinit>" && it.strings().containsAll(listOf("Filled", "OutlinedKey", "OutlinedSecondary")) } }?.type ?: fail("styles of the follow button")
        fun Method.isFollow() = returnType == "V" && AccessFlags.STATIC.isSet(accessFlags) &&
            parameters().let { it.size == 9 && it[0] == "Ljava/lang/String;" && it[2] == names.modifier && it[3] == "Z" && it[4] == "J" && it[5] == style }
        val follow = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isFollow() } } ?: fail("follow button")).type).methods.first { it.isFollow() }
        val code = follow.code()
        // The first color is the one of the button, if it was not given. The first constant one is white, for the text on it.
        val green = code.indices.firstOrNull { code[it].opcode == Opcode.IGET_WIDE } ?: fail("color of the follow button")
        val white = code.indices.firstOrNull { code[it].opcode == Opcode.SGET_WIDE } ?: fail("text of the follow button")
        listOf(white to "onPrimary", green to "primary").sortedByDescending { it.first }.forEach { (at, color) ->
            val register = (code[at] as OneRegisterInstruction).registerA
            follow.replaceInstruction(at, "invoke-static { }, $COLORS->$color()J")
            follow.addInstructions(at + 1, "move-result-wide v$register")
        }
    }
}
