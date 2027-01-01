package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val EXTENSION = "Lapp/m3e/extension/LibraryRows;"
private const val SECTION = "Lcom/apple/android/music/library/model/LibrarySections;"
private const val STATE = "Lcom/apple/android/music/library/model/LibraryState;"
private const val PINS = "Lcom/apple/android/music/library3/librarypin/LibraryPinKt;"
private const val PIN_CORNER = 12f

/** The menu and the pinned covers on the Library screen. */
internal val libraryRowsPatch: Patch = bytecodePatch {
    dependsOn(screenPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ libraryRowsPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        val background = names.findStatic("background", modifier, listOf(modifier, "J", names.shape))
        val corners = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))
        val corner = names.findStatic("corner", names.roundedShape, listOf("F"))
        val padding = names.padding(2)

        // The list of rows is only known to the code that makes them, so it is remembered for the rows themselves.
        val list = classDefByOrNull { type ->
            type.methods.any { "library-section-item-" in it.strings() } && type.methods.any {
                it.name == "<init>" && it.parameters().let { p -> p.size == 4 && p[0] == "Ljava/util/List;" && p[2] == STATE }
            }
        } ?: fail("list")
        mutableClassDefBy(list.type).methods.first { it.name == "<init>" }.addInstructions(
            0,
            "invoke-static { p3, p1 }, $EXTENSION->setRows(Ljava/lang/Object;Ljava/util/List;)V",
        )

        fun isRow(parameters: List<String>) = parameters.size == 6 && parameters[1] == SECTION && parameters[2] == STATE
        val rowClass = classDefByOrNull { type -> type.methods.any { it.returnType == "V" && isRow(it.parameters()) && it.name != "<init>" } }
            ?: fail("menu row")
        val mutableRow = mutableClassDefBy(rowClass.type)
        val row = mutableRow.methods.first { it.returnType == "V" && isRow(it.parameters()) }
        val composer = row.parameters()[4]
        val code = row.implementation!!.instructions.toList()

        fun call(at: Int) = (code[at] as? ReferenceInstruction)?.reference as? MethodReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun find(what: String, from: Int = 0, matches: (MethodReference) -> Boolean) =
            (from until code.size).firstOrNull { call(it)?.let(matches) == true } ?: fail(what)
        fun result(at: Int) = (code[at + 1] as? OneRegisterInstruction)
            ?.takeIf { it.opcode == Opcode.MOVE_RESULT_OBJECT }?.registerA ?: fail("result")

        // Compose skips rows that did not change, but a row also has to follow when it becomes the first or last one.
        val skip = find("skipping") { it.returnType == "Z" && it.types() == listOf("I", "Z") }
        val apply = find("backdrop") { it.returnType == modifier && it.types().let { p -> p.size == 2 && p[1] == modifier && p[0] != modifier } }
        val clickable = find("touch area", apply) { it.returnType == modifier && it.types().let { p -> p.size == 6 && p[1] == "Z" } }
        val icon = find("icon", clickable) { it.definingClass == SECTION && it.name == "getIconResource" }
        val tint = find("icon color", icon) { it.name == "<init>" && it.types() == listOf("J", "I") }
        val image = find("icon image", tint) { it.returnType == "V" && it.types().getOrNull(2) == modifier }
        val gap = find("space after the icon", image) { it.returnType == "F" && it.types() == listOf(composer, "I") }
        val divider = code.indices.last {
            code[it].opcode == Opcode.INVOKE_STATIC && call(it)!!.let { c ->
                c.definingClass == rowClass.type && c.types() == listOf(modifier, composer, "I")
            }
        }

        fun addHelper(name: String, returns: String, parameters: List<String>, registers: Int, smali: String) =
            mutableRow.methods.add(
                ImmutableMethod(
                    rowClass.type,
                    name,
                    parameters.map { ImmutableMethodParameter(it, null, null) },
                    returns,
                    AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                    null,
                    null,
                    ImmutableMethodImplementation(registers, emptyList(), null, null),
                ).toMutable().apply { addInstructions(0, smali) },
            )
        // 1dp above and below, which makes the gaps between rows.
        addHelper(
            "m3eRow", modifier, listOf(modifier, SECTION, STATE), 8,
            """
                invoke-static { p2, p1 }, $EXTENSION->topCorner(Ljava/lang/Object;Ljava/lang/Object;)F
                move-result v0
                invoke-static { p2, p1 }, $EXTENSION->bottomCorner(Ljava/lang/Object;Ljava/lang/Object;)F
                move-result v1
                const/4 v2, 0x0
                invoke-static { v0, v0, v1, v1, v2 }, $corners
                move-result-object v0
                const/4 v1, 0x0
                const v2, 0x3f800000
                invoke-static { p0, v1, v2 }, $padding
                move-result-object p0
                invoke-static { p0, v0 }, ${names.clip}
                move-result-object p0
                invoke-static { }, $EXTENSION->rowColor()J
                move-result-wide v2
                invoke-static { p0, v2, v3, v0 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        // 8dp above and below the contents, inside of the touch area. At the sides, they are in line with the pinned covers.
        addHelper(
            "m3eInside", modifier, listOf(modifier), 3,
            """
                const v0, 0x41400000
                const v1, 0x41000000
                invoke-static { p0, v0, v1 }, $padding
                move-result-object p0
                return-object p0
            """,
        )
        // The icons are 40dp with their margins, so the tile only needs a shape and a color.
        addHelper(
            "m3eTile", modifier, listOf(modifier), 5,
            """
                const v0, 0x41400000
                invoke-static { v0 }, $corner
                move-result-object v0
                invoke-static { }, $EXTENSION->tileColor()J
                move-result-wide v2
                invoke-static { p0, v2, v3, v0 }, $background
                move-result-object p0
                return-object p0
            """,
        )

        // From the end, so that positions stay right.
        row.replaceInstruction(divider, "nop")
        val gapRegister = (code[gap + 1] as OneRegisterInstruction).registerA
        row.addInstructions(gap + 2, "const v$gapRegister, 0x41200000")
        val iconModifier = (code[image] as RegisterRangeInstruction).startRegister + 2
        row.addInstructions(
            image,
            """
                invoke-static/range { v$iconModifier .. v$iconModifier }, ${rowClass.type}->m3eTile($modifier)$modifier
                move-result-object v$iconModifier
            """,
        )
        val color = (code[tint] as FiveRegisterInstruction).registerD
        row.addInstructions(
            tint,
            """
                invoke-static { }, $EXTENSION->iconColor()J
                move-result-wide v$color
            """,
        )
        val inside = result(clickable)
        row.addInstructions(
            clickable + 2,
            """
                invoke-static/range { v$inside .. v$inside }, ${rowClass.type}->m3eInside($modifier)$modifier
                move-result-object v$inside
            """,
        )
        val outer = code[apply] as FiveRegisterInstruction
        val shaped = result(apply)
        val section = row.parameterRegister(1)
        // The result's register is free until then.
        row.replaceInstruction(apply, "invoke-static { v${outer.registerC}, v$shaped }, ${call(apply)}")
        row.addInstructions(
            apply,
            """
                move-object/from16 v$shaped, v$section
                invoke-static { v${outer.registerD}, v$shaped, v${copyOfState(row, code)} }, ${rowClass.type}->m3eRow($modifier$SECTION$STATE)$modifier
                move-result-object v$shaped
            """,
        )
        row.addInstructions(skip, "const/4 v${(code[skip] as FiveRegisterInstruction).registerE}, 0x1")

        // Pinned covers, except for artists, who have round ones.
        val pin = mutableClassDefBy(PINS).methods.first {
            it.returnType == "V" && it.parameters() == listOf("Lcom/apple/android/music/mediaapi/models/MediaEntity;", composer, "I")
        }
        val pinCode = pin.implementation!!.instructions.toList()
        val shape = pinCode.indices.lastOrNull {
            pinCode[it].opcode == Opcode.IGET_OBJECT &&
                ((pinCode[it] as ReferenceInstruction).reference as FieldReference).type == names.roundedShape
        } ?: fail("pinned cover")
        val shapeRegister = (pinCode[shape] as TwoRegisterInstruction).registerA
        pin.addInstructions(
            shape + 1,
            """
                const v$shapeRegister, ${PIN_CORNER.toRawBits()}
                invoke-static/range { v$shapeRegister .. v$shapeRegister }, $corner
                move-result-object v$shapeRegister
            """,
        )
    }
}

/** The register that holds a parameter of a static method, all of which take one register here. */
private fun MutableMethod.parameterRegister(index: Int) =
    implementation!!.registerCount - parameterTypes.size + index

/** The low register that the row copies its state to at the start, which instructions with several registers need. */
private fun copyOfState(row: MutableMethod, code: List<Instruction>): Int {
    val state = row.parameterRegister(2)
    return code.take(8).firstNotNullOfOrNull {
        (it as? TwoRegisterInstruction)?.takeIf { move -> move.registerB == state }?.registerA
    } ?: fail("menu state")
}
