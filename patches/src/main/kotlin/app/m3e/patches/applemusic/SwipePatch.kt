package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SWIPE = "Lapp/m3e/extension/SwipeAction;"
private const val CANVAS = "Landroid/graphics/Canvas;"
private const val DRAWABLE = "Landroid/graphics/drawable/Drawable;"
private const val VIEW = "Landroid/view/View;"

private fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
private fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
private fun Method.code() = implementation?.instructions?.toList().orEmpty()
private fun Method.draws() = code().withIndex().filter { (_, it) -> it.call()?.let { call -> call.name == "draw" && call.definingClass.startsWith("Landroid/graphics/drawable/") } == true }

/** Whether this draws what is beside a row of a list made of views while it is pulled: first a color, and then an icon on it. */
internal fun Method.isSwipe() = parameterTypes.size == 7 && parameterTypes[0].toString() == CANVAS && draws().size == 2

/** Lets such a list draw our card with the icon instead. */
internal fun MutableMethod.drawSwipe() {
    val draws = draws()
    val words = code().withIndex().filter { (_, it) -> it.call()?.let { call -> call.name == "drawText" && call.definingClass == CANVAS } == true }
    (draws + words).sortedByDescending { it.index }.forEach { (at, it) ->
        val call = it as FiveRegisterInstruction
        replaceInstruction(
            at,
            if (draws.none { draw -> draw.index == at }) "invoke-static { v${call.registerC}, v${call.registerD}, v${call.registerE}, v${call.registerF}, v${call.registerG} }, $SWIPE->drawText(${CANVAS}Ljava/lang/String;FFLandroid/graphics/Paint;)V"
            else "invoke-static { v${call.registerC}, v${call.registerD} }, $SWIPE->${if (at == draws.first().index) "drawCard" else "drawIcon"}($DRAWABLE$CANVAS)V",
        )
    }
    if (parameterTypes.size != 7) return addInstructions(0, "invoke-static/range { p2 .. p2 }, $SWIPE->item($VIEW)V")
    val row = code().indexOfFirst { it.opcode == Opcode.IGET_OBJECT && it.field()?.type == VIEW }
    if (row == -1) fail("row that is pulled")
    val register = (code()[row] as TwoRegisterInstruction).registerA
    addInstructions(row + 1, "invoke-static/range { v$register .. v$register }, $SWIPE->item($VIEW)V")
    addInstructions(0, "invoke-static/range { p4 .. p4 }, $SWIPE->pull(F)V")
}

/** Material has a container color for each of these actions, where Apple has blue, purple, orange and red. */
private val swipeColorsPatch: Patch = resourcePatch {
    dependsOn(colorRolesPatch)

    executeIfNeeded({ swipeColorsPatch }) {
        val colors = mapOf(
            "swipe_add_action_bg" to "secondary", "swipe_download_action_bg" to "secondary", "swipe_play_next_action_bg" to "primary",
            "swipe_play_last_action_bg" to "tertiary", "swipe_delete_action_bg" to "error", "swipe_selector_delete" to "error",
        ).mapValues { "@color/m3e_${it.value}_container" }
        document("res/values/colors.xml").use { it.setValues("color", colors) }
        document("res/values-night/colors.xml").use { it.setValues("color", colors - "swipe_selector_delete") }
    }
}

/** What appears beside a row that is pulled to a side, in every list: a card like those of the rows, in a color of Material. */
internal val swipePatch: Patch = bytecodePatch {
    // The queue does the same for its own list, and comes first.
    dependsOn(swipeColorsPatch, pinsCardPatch, queuePatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ swipePatch }) {
        // Lists made of views. Some of them use another library for this, which only says how much of the row is pulled.
        fun Method.isOtherSwipe() = parameters().let { it.size == 4 && it[1] == VIEW && it[2] == "F" && it[3] == CANVAS } && draws().isNotEmpty()
        val lists = mutableListOf<Pair<String, String>>()
        classDefForEach { type -> type.methods.filter { it.isSwipe() || it.isOtherSwipe() }.forEach { lists += type.type to it.name } }
        if (lists.size < 3) fail("lists with rows that can be pulled")
        lists.forEach { (type, name) -> mutableClassDefBy(type).methods.filter { it.name == name && (it.isSwipe() || it.isOtherSwipe()) }.forEach { it.drawSwipe() } }

        // Lists made with Jetpack Compose: what has the color of an action gives it to the background of something.
        val names = ComposeNames(this)
        val modifier = names.modifier
        val behind = listOf(modifier, "J", names.shape)
        fun Instruction.isBackground() = call()?.let { it.returnType == modifier && it.parameterTypes.map(CharSequence::toString) == behind } == true
        val actions = mutableSetOf<String>()
        classDefForEach { type -> if (type.methods.any { method -> method.strings().any { it.startsWith("SwipeAction(") } }) actions += type.type }
        fun Instruction.isColor() = opcode == Opcode.IGET_WIDE && field()?.definingClass in actions
        val boxes = mutableListOf<Pair<String, String>>()
        classDefForEach { type ->
            if (type.type !in actions) type.methods.filter { method -> method.code().let { code -> code.any { it.isColor() } && code.any { it.isBackground() } } }.forEach { boxes += type.type to it.name }
        }
        if (boxes.isEmpty()) fail("rows of Compose that can be pulled")
        mutableClassDefBy(SWIPE).apply {
            interfaces.add(drawFunction)
            addStatic(
                "card", modifier, behind, 1 + 4,
                """
                    invoke-static { p1, p2 }, $SWIPE->create(J)Ljava/lang/Object;
                    move-result-object v0
                    check-cast v0, $drawFunction
                    invoke-static { p0, v0 }, $drawInstead
                    move-result-object v0
                    return-object v0
                """,
            )
        }
        boxes.forEach { (type, name) ->
            mutableClassDefBy(type).methods.filter { it.name == name && it.code().any { code -> code.isColor() } }.forEach { box ->
                val at = box.code().withIndex().first { (index, it) -> it.isBackground() && box.code().take(index).any { code -> code.isColor() } }.index
                val call = box.code()[at] as FiveRegisterInstruction
                box.replaceInstruction(at, "invoke-static { v${call.registerC}, v${call.registerD}, v${call.registerE}, v${call.registerF} }, $SWIPE->card(${behind.joinToString("")})$modifier")
            }
        }
    }
}
