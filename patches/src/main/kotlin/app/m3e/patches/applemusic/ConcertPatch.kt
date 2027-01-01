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

/** The buttons for tickets and music, as a connected pair. */
internal val concertPatch: Patch = bytecodePatch {
    dependsOn(concertCardsPatch, composeButtonsPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ concertPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        fun Method.isPair() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 12 && it.take(2) == listOf(modifier, "J") && it.subList(3, 7) == listOf("Ljava/lang/String;", "Ljava/lang/String;", "I", "I") && it[7] == it[8]
        }
        fun MethodReference.isButton() = concertTypes().let { it.size == 11 && it[0] == "Ljava/lang/String;" && it[2] == modifier && it[3] == "Ljava/lang/Integer;" && it[4] == "J" && it[5] == "J" && it[7] == "Z" }
        val buttons = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isPair() } } ?: fail("buttons of a concert")).type)
        val pair = buttons.methods.first { it.isPair() }
        val single = buttons.methods.first { m -> m !== pair && m.parameters().take(2) == listOf(modifier, "J") && m.concertCode().any { it.concertCall()?.isButton() == true } }

        fun MutableMethod.style(places: List<Int>) {
            val calls = concertCode().indices.filter { concertCode()[it].concertCall()?.isButton() == true }
            if (calls.size != places.size) fail("buttons of a concert")
            calls.zip(places).reversed().forEach { (at, place) ->
                val first = (concertCode()[at] as RegisterRangeInstruction).startRegister
                // The last number says that the color of the text and the line around it were left out.
                addInstructions(
                    at,
                    """
                        const/16 v${first + 12}, $place
                        invoke-static/range { v${first + 12} .. v${first + 12} }, $CONCERT->content(I)J
                        move-result-wide v${first + 4}
                        invoke-static/range { v${first + 12} .. v${first + 12} }, $CONCERT->container(I)J
                        move-result-wide v${first + 6}
                        const/16 v${first + 9}, 0x0
                        const/16 v${first + 12}, 0x0
                    """,
                )
            }
        }
        val buttonCall = pair.concertCode().first { it.concertCall()?.isButton() == true }.concertCall()!!
        pair.style(listOf(1, 2))
        single.style(listOf(0))
        pair.concertNumber(16f, 4f)

        // The button that the whole app uses.
        mutableClassDefBy(buttonCall.definingClass).methods.first { it.name == buttonCall.name && it.parameters() == buttonCall.concertTypes() }.apply {
            val all = concertCode()
            val height = all.indices.singleOrNull { (all[it] as? NarrowLiteralInstruction)?.narrowLiteral == 48f.toRawBits() && all[it].opcode.name.startsWith("const") } ?: fail("height of buttons")
            val colors = all.firstOrNull { i -> i.concertCall()?.concertTypes()?.take(4) == List(4) { "J" } } as? RegisterRangeInstruction ?: fail("colors of buttons")
            val register = (all[height] as OneRegisterInstruction).registerA
            // This register and the next two are only used later.
            val container = colors.startRegister
            addInstructions(height + 1, "invoke-static/range { v$container .. v${container + 1} }, $CONCERT->height(J)F\nmove-result v$register")
        }

        // Google's button, whose shape has just been made.
        val pressShape = composeButtons.shape
        val button = mutableClassDefBy(pressShape.substringBefore("->"))
        button.addStatic(
            "m3eConnected", names.roundedShape, listOf(names.roundedShape, "J"), 9,
            """
                invoke-static { p1, p2 }, $CONCERT->side(J)I
                move-result v4
                if-nez v4, :connected
                return-object p0
                :connected
                const/4 v0, 0x0
                invoke-static { v0 }, Lapp/m3e/extension/ArtistPage;->corner(Z)Ljava/lang/Object;
                move-result-object v1
                check-cast v1, ${composeButtons.corner}
                const/4 v0, 0x1
                invoke-static { v0 }, Lapp/m3e/extension/ArtistPage;->corner(Z)Ljava/lang/Object;
                move-result-object v2
                check-cast v2, ${composeButtons.corner}
                new-instance v3, ${names.roundedShape}
                if-ne v4, v0, :last
                invoke-direct { v3, v1, v2, v2, v1 }, ${composeButtons.newShape}
                return-object v3
                :last
                invoke-direct { v3, v2, v1, v1, v2 }, ${composeButtons.newShape}
                return-object v3
            """,
        )
        fun List<String>.isSurface() = size == 13 && this[1] == modifier && this[2] == "Z" && this[3] == names.shape && subList(4, 7) == listOf("J", "J", "F") && takeLast(2) == listOf("I", "I")
        button.methods.first { m -> m.parameters().size == 13 && m.concertCode().any { it.concertCall()?.concertTypes()?.isSurface() == true } }.apply {
            val at = concertCode().indexOfFirst { it.concertCall()?.concertTypes()?.isSurface() == true }
            val first = (concertCode()[at] as RegisterRangeInstruction).startRegister
            addInstructions(
                at,
                """
                    check-cast v${first + 3}, ${names.roundedShape}
                    invoke-static/range { v${first + 3} .. v${first + 5} }, ${button.type}->m3eConnected(${names.roundedShape}J)${names.roundedShape}
                    move-result-object v${first + 3}
                """,
            )
        }
    }
}
