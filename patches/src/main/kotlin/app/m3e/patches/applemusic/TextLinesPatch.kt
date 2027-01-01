package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val LINES = "Lapp/m3e/extension/TextLines;"
private const val TEXT = "Ljava/lang/CharSequence;"
private const val PAINT = "Landroid/text/TextPaint;"
private const val METRICS = "Landroid/text/BoringLayout\$Metrics;"
private const val BORING = "Landroid/text/BoringLayout;"

/** Lines are equally high with every script, and titles that are too long keep the marks behind them. */
internal val textLinesPatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ textLinesPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference

        listOf("CustomTextView", "EditorsTextParagraph").forEach { view ->
            mutableClassDefBy("Lcom/apple/android/music/common/views/$view;").methods.first {
                it.name == "setText" && it.parameters() == listOf(TEXT, "Landroid/widget/TextView\$BufferType;")
            }.addInstructions(0, "invoke-static/range { p0 .. p1 }, $LINES->prepare(Landroid/widget/TextView;$TEXT)V")
        }

        // Compose has one function for texts with several lines, and two for those with a single one.
        fun Instruction.isSeveral() = call()?.name == "setUseLineSpacingFromFallbacks"
        fun Instruction.isMeasured() = opcode == Opcode.INVOKE_STATIC && call()?.let { it.definingClass == BORING && it.name == "isBoring" && it.parameterTypes.size == 5 } == true
        fun Instruction.isSingle() = opcode == Opcode.INVOKE_DIRECT_RANGE && call()?.let { it.definingClass == BORING && it.name == "<init>" && it.parameterTypes.size == 11 } == true
        val kinds = listOf<Instruction.() -> Boolean>({ isSeveral() }, { isMeasured() }, { isSingle() })
        val found = MutableList<Pair<String, String>?>(3) { null }
        // The part that shortens titles: three texts, and the result of a layout.
        var titles: String? = null
        classDefByOrNull { type ->
            type.methods.forEach { method ->
                val code = method.code()
                kinds.forEachIndexed { i, isKind ->
                    if (found[i] == null && code.any { it.isKind() } && method.parameters().firstOrNull() == TEXT) found[i] = type.type to method.name + method.parameters()
                }
                if (method.name == "invoke" && "…" in method.strings() && type.fields.count { it.type == "Ljava/lang/String;" } == 3 &&
                    code.any { it.call()?.let { c -> c.definingClass == "Ljava/lang/Integer;" && c.name == "max" } == true }
                ) titles = type.type
            }
            false
        }
        kinds.forEachIndexed { i, isKind ->
            val (type, key) = found[i] ?: fail("height of lines $i")
            val method = mutableClassDefBy(type).methods.first { it.name + it.parameters() == key }
            val code = method.code()
            val at = code.indexOfFirst { it.isKind() }
            when (i) {
                0 -> {
                    val value = (code[at] as FiveRegisterInstruction).registerD
                    method.addInstructions(at, "invoke-static { }, $LINES->isHigher()Z\nmove-result v$value")
                    method.addInstructions(0, "invoke-static/range { p0 .. p0 }, $LINES->prepare($TEXT)V\ninvoke-static/range { p0 .. p1 }, $LINES->even($TEXT$PAINT)$TEXT\nmove-result-object p0")
                }
                // All it does is to ask this.
                1 -> {
                    val types = listOf(TEXT, PAINT, "Landroid/text/TextDirectionHeuristic;")
                    if (method.parameters() != types || method.returnType != METRICS) fail("height of a line")
                    method.addInstructions(0, "invoke-static { p0, p1, p2 }, $LINES->measure(${types.joinToString("")})$METRICS\nmove-result-object p0\nreturn-object p0")
                }
                else -> (code[at] as RegisterRangeInstruction).startRegister.let {
                    method.addInstructions(at, "invoke-static/range { v${it + 1} .. v${it + 1} }, $LINES->isHigher($TEXT)Z\nmove-result v${it + 11}")
                }
            }
        }

        val shorten = mutableClassDefBy(titles ?: fail("titles that are too long")).methods.first { it.name == "invoke" && "…" in it.strings() }
        val code = shorten.code()
        val visible = code.indexOfFirst { it.call()?.let { c -> c.returnType == "I" && c.parameterTypes.map(CharSequence::toString) == listOf("I", "Z") } == true }
        val texts = code.indices.filter { code[it].opcode == Opcode.IGET_OBJECT && (code[it] as ReferenceInstruction).reference.toString().endsWith(":Ljava/lang/String;") }
        val marks = texts.firstOrNull { it > visible }
        if (visible == -1 || marks == null || texts[0] > visible || code[visible + 1].opcode != Opcode.MOVE_RESULT) fail("end of titles")
        val (title, mark) = listOf(texts[0], marks).map { (code[it] as TwoRegisterInstruction).registerA }
        shorten.addInstructions(
            marks + 1,
            """
                invoke-static { v$title, v$mark, v${(code[visible + 1] as OneRegisterInstruction).registerA} }, $LINES->shorten(Ljava/lang/String;Ljava/lang/String;I)Ljava/lang/String;
                move-result-object v$mark
                return-object v$mark
            """,
        )
    }
}
