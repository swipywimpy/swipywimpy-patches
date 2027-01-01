package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION = "Lapp/m3e/extension/LinkRows;"
private const val LINK = "Lcom/apple/android/music/mediaapi/models/Link;"

/** The lists of links at the end of the New and Radio pages. */
internal val linkRowsPatch: Patch = bytecodePatch {
    dependsOn(screenPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ linkRowsPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier

        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        // row(changed, default, composer, onClick, modifier, label, hasDivider)
        fun MethodReference.isRow() = returnType == "V" && types().let {
            it.size == 7 && it[0] == "I" && it[1] == "I" && it[4] == modifier && it[5] == "Ljava/lang/String;" && it[6] == "Z"
        }
        // What happens on a tap is an object that knows the place of the row: (navigate, index, links, ...).
        fun MethodReference.isTap() = name == "<init>" && types().let { it.size >= 4 && it[1] == "I" && it[2] == "Ljava/util/List;" }
        fun Method.isList() = name == "invoke" && code().let { code ->
            code.any { it.call()?.let { call -> call.definingClass == LINK && call.name == "getLabel" } == true } &&
                code.any { it.call()?.isRow() == true }
        }

        val lists = mutableListOf<String>()
        classDefByOrNull { type ->
            if (type.methods.any { it.isList() }) lists += type.type
            false
        }
        if (lists.size < 2) fail("list of links")
        lateinit var row: MethodReference
        lists.forEach { type ->
            val list = mutableClassDefBy(type).methods.first { it.isList() }
            val code = list.code()
            val at = code.indexOfFirst { it.call()?.isRow() == true }
            row = code[at].call()!!
            val tap = code.take(at).lastOrNull { it.call()?.isTap() == true }?.call() ?: fail("place of links")
            val first = (code[at] as RegisterRangeInstruction).startRegister
            list.replaceInstruction(
                at, "invoke-static/range { v$first .. v${first + 6} }, ${row.definingClass}->m3eLink(${row.types().joinToString("")})V",
            )
            mutableClassDefBy(tap.definingClass).methods.first { it.name == "<init>" && it.parameters() == tap.types() }.let { setup ->
                setup.addInstructions(
                    setup.code().indexOfLast { it.opcode == Opcode.RETURN_VOID },
                    "invoke-static { p0, p2, p3 }, $EXTENSION->add(Ljava/lang/Object;ILjava/util/List;)V",
                )
            }
        }

        val rowClass = mutableClassDefBy(row.definingClass)
        val method = rowClass.methods.first { it.name == row.name && it.parameters() == row.types() }
        // The padding of the text: (modifier, start, top, end, bottom, which ones to leave out). It has no start.
        val text = method.code().indexOfLast {
            it.call()?.let { call -> call.returnType == modifier && call.types() == listOf(modifier, "F", "F", "F", "F", "I") } == true
        }
        if (text == -1) fail("text of links")
        val first = (method.code()[text] as RegisterRangeInstruction).startRegister
        val tapped = method.implementation!!.registerCount - 4
        method.addInstructions(
            text,
            """
                invoke-static/range { v$tapped .. v$tapped }, $EXTENSION->textStart(Ljava/lang/Object;)F
                move-result v${first + 1}
                const/16 v${first + 5}, 0x0
            """,
        )

        val corners = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))
        val background = names.findStatic("background", modifier, listOf(modifier, "J", names.shape))
        val empty = classDefByOrNull { type ->
            type.interfaces == listOf(modifier) && type.staticFields.singleOrNull()?.type == type.type && type.instanceFields.none()
        } ?: fail("empty modifier")
        // The list itself has space at the start only. There is 1dp above and below each row, which makes the gaps.
        rowClass.addStatic(
            "m3eLink", "V", row.types(), 13,
            """
                invoke-static { p3 }, $EXTENSION->topCorner(Ljava/lang/Object;)F
                move-result v0
                invoke-static { p3 }, $EXTENSION->bottomCorner(Ljava/lang/Object;)F
                move-result v1
                const/4 v2, 0x0
                invoke-static { v0, v0, v1, v1, v2 }, $corners
                move-result-object v5
                sget-object v0, ${empty.type}->${empty.staticFields.single().name}:${empty.type}
                const/4 v1, 0x0
                const/high16 v2, 0x3f800000
                const/high16 v3, 0x41a00000
                invoke-static { v0, v1, v2, v3, v2 }, ${names.padding(4)}
                move-result-object v0
                invoke-static { v0, v5 }, ${names.clip}
                move-result-object v0
                invoke-static { }, Lapp/m3e/extension/LibraryRows;->rowColor()J
                move-result-wide v2
                invoke-static { v0, v2, v3, v5 }, $background
                move-result-object p4
                const/4 p1, 0x0
                const/4 p6, 0x0
                invoke-static/range { p0 .. p6 }, $row
                return-void
            """,
        )
    }
}
