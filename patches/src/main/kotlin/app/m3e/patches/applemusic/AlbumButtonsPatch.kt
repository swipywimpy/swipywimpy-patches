package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val IDS = "com.apple.android.music:id/"

/** The buttons of an album, as a connected group. Runs before the patch that gives round buttons their shapes. */
internal val albumButtonsPatch: Patch = bytecodePatch {
    dependsOn(concertCardsPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ albumButtonsPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        fun MutableMethod.number(what: String, from: Float, to: Float, times: Int) {
            val all = concertCode()
            val found = all.indices.filter { (all[it] as? NarrowLiteralInstruction)?.narrowLiteral == from.toRawBits() && all[it].opcode.name.startsWith("const") }
            if (found.size != times) fail("$what of albums (${found.size})")
            found.forEach { replaceInstruction(it, "const/high16 v${(all[it] as OneRegisterInstruction).registerA}, 0x${to.toRawBits().toString(16)}") }
        }
        fun find(call: MethodReference) = mutableClassDefBy(call.definingClass).methods.first { it.name == call.name && it.parameters() == call.concertTypes() }

        val strings = listOf("${IDS}button_shuffle", "${IDS}button_play", "${IDS}collection_state_menu_item")
        fun Method.isRow() = strings().containsAll(strings)
        val row = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isRow() } } ?: fail("buttons of albums")).type).methods.first { it.isRow() }
        val code = row.concertCode()
        val (shuffle, play, state) = strings.map { name ->
            val at = code.indexOfFirst { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == name }
            find(code.drop(at).first { it.opcode == Opcode.INVOKE_STATIC_RANGE && it.concertCall()!!.returnType == "V" }.concertCall()!!)
        }
        val width = code.firstNotNullOfOrNull { i -> i.concertCall()?.takeIf { it.returnType == modifier && it.concertTypes() == listOf(modifier, "F") && code.count { other -> other.concertCall()?.toString() == it.toString() } == 2 } }
            ?: fail("space between buttons of albums")
        row.number("space between buttons", 12f, 4f, 3)

        // Its fourth color is that of the icons.
        val style = shuffle.parameters().first { type -> classDefByOrNull { it.type == type }?.methods?.any { "CollectionActionButtonStyle(baseFillColor=" in it.strings().joinToString() } == true }
        val icon = classDefByOrNull { it.type == style }!!.methods.first { it.name == "<init>" }.concertCode().filter { it.opcode == Opcode.IPUT_WIDE }.getOrNull(3)
            ?.let { (it as ReferenceInstruction).reference as FieldReference } ?: fail("icons of albums")
        val buttons = mutableClassDefBy(shuffle.definingClass)
        buttons.addStatic(
            "m3eColor", "J", listOf(style), 3,
            """
                iget-wide v0, p0, $icon
                invoke-static { v0, v1 }, Lapp/m3e/extension/AlbumPage;->button(J)J
                move-result-wide v0
                return-wide v0
            """,
        )
        // No glass, but a wider button.
        val glass = shuffle.concertCode().firstNotNullOfOrNull { i -> i.concertCall()?.takeIf { it.returnType == modifier && it.definingClass == buttons.type && it.concertTypes().take(2) == listOf(modifier, style) } }
            ?: fail("glass of albums")
        find(glass).addInstructions(0, "const/high16 v0, 0x42900000\ninvoke-static { p0, v0 }, $width\nmove-result-object v0\nreturn-object v0")
        listOf(shuffle to 1, state to 2).forEach { (button, side) ->
            val at = button.concertCode().indexOfFirst { i -> i.concertCall()?.concertTypes()?.let { it.size == 14 && it.take(4) == listOf(modifier, modifier, "F", "Z") && it.subList(5, 9) == listOf("J", "J", "F", "I") } == true }
            if (at < 0) fail("small button of albums")
            val first = (button.concertCode()[at] as RegisterRangeInstruction).startRegister
            val own = button.parameters().indexOf(style)
            button.addInstructions(
                at,
                """
                    const/high16 v${first + 2}, 0x42600000
                    invoke-static/range { p$own .. p$own }, ${buttons.type}->m3eColor($style)J
                    move-result-wide v${first + 5}
                    const-wide/16 v${first + 7}, 0x0
                    const/16 v${first + 9}, $side
                    invoke-static/range { v${first + 9} .. v${first + 9} }, Lapp/m3e/extension/ArtistPage;->next(I)V
                    const/16 v${first + 9}, 0x0
                """,
            )
        }
        play.number("height of the main button", 48f, 56f, 1)

        // The main button has a shape, but not one that the other patch would find.
        val label = play.concertCode().firstNotNullOf { i -> i.concertCall()?.takeIf { it.definingClass == buttons.type && it.returnType == "V" } }
        val surface = find(label).concertCode().firstNotNullOfOrNull { i -> i.concertCall()?.takeIf { it.returnType == "V" && it.concertTypes().take(3) == listOf(modifier, "J", names.shape) } } ?: fail("main button of albums")
        var circle: String? = null
        classDefByOrNull { type ->
            circle = type.fields.firstOrNull { AccessFlags.STATIC.isSet(it.accessFlags) && it.type == names.roundedShape }?.let { "${it.definingClass}->${it.name}:${it.type}" }
            circle != null
        }
        find(surface).apply {
            val all = concertCode()
            // A long takes two registers.
            val shape = implementation!!.registerCount - parameters().sumOf { if (it == "J") 2L else 1L }.toInt() + 3
            val copy = all.firstOrNull { it.opcode == Opcode.MOVE_OBJECT_FROM16 && (it as TwoRegisterInstruction).registerB == shape } as? TwoRegisterInstruction ?: fail("shape of the main button of albums")
            val start = all.indexOfFirst { i -> i.concertCall()?.let { it.concertTypes() == listOf("I") && it.returnType.startsWith("L") } == true }
            addInstructions(start + 2, "sget-object v${copy.registerA}, ${circle ?: fail("circle")}")
        }
    }
}
