package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val CONCERT = "Lapp/m3e/extension/ConcertPage;"
private const val STRING = "Ljava/lang/String;"

internal fun Method.concertCode() = implementation?.instructions?.toList().orEmpty()
internal fun Instruction.concertCall() = (this as? ReferenceInstruction)?.reference as? MethodReference
internal fun MethodReference.concertTypes() = parameterTypes.map(CharSequence::toString)

private fun BytecodePatchContext.withString(text: String): MutableMethod {
    val type = classDefByOrNull { type -> type.methods.any { text in it.strings() } } ?: fail("concert page")
    return mutableClassDefBy(type.type).methods.first { text in it.strings() }
}

internal fun MutableMethod.concertNumber(from: Float, to: Float) {
    val at = concertCode().indices.singleOrNull { concertCode()[it].opcode.name.startsWith("const") && (concertCode()[it] as? NarrowLiteralInstruction)?.narrowLiteral == from.toRawBits() }
        ?: fail("size on concert pages")
    replaceInstruction(at, "const v${(concertCode()[at] as OneRegisterInstruction).registerA}, 0x${to.toRawBits().toString(16)}")
}

/**
 * The date and place of a concert, as two connected cards instead of a glass one with a line. Their icons become round
 * buttons. This comes before the patch for all round buttons, which then finds them and gives them their shape.
 */
internal val concertCardsPatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ concertCardsPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        val shape = names.shape
        val background = names.findStatic("background", modifier, listOf(modifier, "J", shape))
        val round = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))

        // The glass card.
        withString("concert_details_info_card").apply {
            val at = concertCode().indexOfFirst { i -> i.concertCall()?.concertTypes()?.let { it.size == 9 && it[0] == modifier && it[4] == "J" && it[5] == "Z" } == true }
            if (at < 0) fail("card of a concert")
            val first = (concertCode()[at] as RegisterRangeInstruction).startRegister
            addInstructions(at, "const-wide/16 v${first + 4}, 0x0\nconst/16 v${first + 6}, 0x0")
        }
        // The line becomes the space between the two.
        withString("concert_details_divider").apply {
            val at = concertCode().indexOfFirst { i -> i.concertCall()?.concertTypes()?.take(3) == listOf(modifier, "F", "J") }
            if (at < 0) fail("line of a concert")
            val first = (concertCode()[at] as RegisterRangeInstruction).startRegister
            addInstructions(at, "const/high16 v${first + 1}, 0x40000000\nconst-wide/16 v${first + 2}, 0x0")
        }

        val cell = withString("concert_info_cell")
        if (cell.parameters().let { it.size != 8 || it[5] != STRING }) fail("row of a concert")
        val cells = mutableClassDefBy(cell.definingClass)
        cells.addStatic(
            "m3eCell", modifier, listOf(modifier, STRING), 7,
            """
                invoke-static { p1 }, $CONCERT->top($STRING)F
                move-result v0
                invoke-static { p1 }, $CONCERT->bottom($STRING)F
                move-result v1
                const/4 v2, 0x0
                invoke-static { v0, v0, v1, v1, v2 }, $round
                move-result-object v0
                invoke-static { p0, v0 }, ${names.clip}
                move-result-object p0
                invoke-static { }, $CONCERT->card()J
                move-result-wide v2
                invoke-static { p0, v2, v3, v0 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        cells.addStatic(
            "m3eIcon", modifier, listOf(modifier, names.roundedShape), 5,
            """
                invoke-static { p0, p1 }, ${names.clip}
                move-result-object p0
                invoke-static { }, $CONCERT->iconButton()J
                move-result-wide v0
                invoke-static { p0, v0, v1, p1 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        cells.addStatic(
            "m3eInside", modifier, listOf(modifier), 2,
            "const/high16 v0, 0x41000000\ninvoke-static { p0, v0 }, ${names.padding(1)}\nmove-result-object v0\nreturn-object v0",
        )
        var circle: String? = null
        classDefByOrNull { type ->
            circle = type.fields.firstOrNull { AccessFlags.STATIC.isSet(it.accessFlags) && it.type == names.roundedShape }?.let { "${it.definingClass}->${it.name}:${it.type}" }
            circle != null
        }
        cell.apply {
            val all = concertCode()
            val clickAt = all.indexOfFirst { i -> i.concertCall()?.let { it.returnType == modifier && it.concertTypes().let { t -> t.size == 6 && t[0] == modifier && t[1] == "Z" && t[2] == STRING && t[5] == "I" } } == true }
            val paddingAt = all.indexOfFirst { i -> i.concertCall()?.let { it.returnType == modifier && it.concertTypes() == listOf(modifier, "F", "F", "I") } == true }
            if (clickAt < 0 || paddingAt < 0) fail("row of a concert")
            val click = (all[clickAt] as RegisterRangeInstruction).startRegister
            val result = (all[clickAt + 1] as OneRegisterInstruction).registerA
            // The next thing that is read gets a register that is free until then.
            val free = (all.drop(clickAt).first { it.opcode == Opcode.SGET_OBJECT } as OneRegisterInstruction).registerA
            val inside = "${cells.type}->m3eInside($modifier)$modifier"
            addInstructions(clickAt + 2, "invoke-static { v$result }, $inside\nmove-result-object v$result")
            addInstructions(
                clickAt,
                """
                    sget-object v$free, ${circle ?: fail("circle")}
                    invoke-static { v$click, v$free }, ${cells.type}->m3eIcon($modifier${names.roundedShape})$modifier
                    move-result-object v$click
                """,
            )
            // The two sizes of the space are set right before the call.
            val padding = all[paddingAt] as FiveRegisterInstruction
            val sizes = listOf(padding.registerD, padding.registerE)
            if (sizes[1] != sizes[0] + 1) fail("space in a row of a concert")
            addInstructions(
                paddingAt - 2,
                """
                    move-object v${sizes[0]}, v${padding.registerC}
                    move-object/from16 v${sizes[1]}, p5
                    invoke-static/range { v${sizes[0]} .. v${sizes[1]} }, ${cells.type}->m3eCell($modifier$STRING)$modifier
                    move-result-object v${padding.registerC}
                """,
            )
            concertNumber(20f, 16f)
            concertNumber(80f, 72f)
        }
    }
}
