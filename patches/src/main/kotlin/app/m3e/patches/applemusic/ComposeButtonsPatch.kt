package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val OBJECT = "Ljava/lang/Object;"
private const val SOURCE = "Lapp/m3e/extension/PressSource;"
private const val CORNER = "Lapp/m3e/extension/MorphCorner;"
private const val VIDEO = "Lapp/m3e/extension/VideoButtons;"
private const val LAYER = "Lapp/m3e/extension/ButtonLayer;"
private const val ROUND = "Lapp/m3e/extension/RoundButtons;"
private const val COLORS = "Lapp/m3e/extension/ButtonColors;"

/** What other patches need from here: obfuscated names around buttons. */
internal class ComposeButtons(
    /** The interface that a button reports its touches to. */
    val source: String,
    /** The function that returns the shape of a button for its touch source and composer. */
    val shape: String,
    /** The constructor of a shape with four corners, which are [corner]s. */
    val newShape: String,
    val corner: String,
    private val start: String,
    private val remembered: String,
    private val empty: String,
    private val create: String,
    private val end: String,
) {
    /** Makes a touch source that stays the same while the button exists. All three are registers. */
    fun rememberSource(composer: String, result: String, temporary: String) = """
        const $temporary, 0x4d334502
        invoke-virtual { $composer, $temporary }, $start
        invoke-virtual { $composer }, $remembered
        move-result-object $result
        sget-object $temporary, $empty
        if-ne $result, $temporary, :known
        invoke-static { $composer }, $create
        move-result-object $result
        :known
        const/4 $temporary, 0x0
        invoke-virtual { $composer, $temporary }, $end
        invoke-static { $result }, $SOURCE->of($OBJECT)$OBJECT
        move-result-object $result
        check-cast $result, $source
    """
}

internal lateinit var composeButtons: ComposeButtons

/**
 * The app has Google's own buttons for Jetpack Compose, but from before Material 3 Expressive. This adds what is new in it:
 * the shape changes while a button is pressed, and the colors are those of the current color roles.
 */
internal val composeButtonsPatch: Patch = bytecodePatch {
    dependsOn(composeStatePatch, colorRolesPatch, screenPatch, pinsCardPatch, concertCardsPatch, albumButtonsPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ composeButtonsPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun Method.calls() = code().mapNotNull { it.call() }
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun find(what: String, matches: (ClassDef) -> Boolean) = classDefByOrNull(matches) ?: fail(what)
        fun type(name: String) = find(name) { it.type == name }
        fun List<Instruction>.at(what: String, from: Int = 0, matches: (Instruction) -> Boolean): Int =
            (from until size).firstOrNull { matches(this[it]) } ?: fail(what)
        fun List<Instruction>.before(what: String, from: Int, matches: (Instruction) -> Boolean): Int =
            (from downTo 0).firstOrNull { matches(this[it]) } ?: fail(what)

        val names = ComposeNames(this)
        val modifier = names.modifier
        val shape = names.shape
        val background = names.findStatic("background", modifier, listOf(modifier, "J", shape))

        // All buttons with a label are drawn by one function, on a surface that takes clicks.
        fun List<String>.isSurface() = size == 13 && this[1] == modifier && this[2] == "Z" && this[3] == shape &&
            subList(4, 7) == listOf("J", "J", "F") && takeLast(2) == listOf("I", "I")
        fun Method.isButton() = parameters().let { it.size == 13 && it[1] == modifier && it[2] == "Z" && it[3] == shape && it[4].startsWith("L") } &&
            calls().any { it.returnType == "V" && it.types().isSurface() }
        val buttons = mutableClassDefBy(find("button") { type -> type.methods.any { it.isButton() } }.type)
        val button = buttons.methods.first { it.isButton() }
        val code = button.code()
        val surfaceAt = code.at("button surface") { it.call()?.types()?.isSurface() == true }
        val surface = code[surfaceAt].call()!!
        val source = surface.types()[8]
        val content = surface.types()[9]
        val composer = surface.types()[10]

        // Touch events. A press knows its place, and what ends one knows the press.
        val sourceType = type(source)
        val event = sourceType.methods.first { it.returnType == "Z" }.parameters().single()
        val press = find("press") { type ->
            type.interfaces.size == 1 && type.fields.any { it.type == "J" } && type.methods.any { it.name == "<init>" && it.parameters() == listOf("J") } &&
                classDefByOrNull { it.type == type.interfaces[0] }?.interfaces?.contains(event) == true
        }
        val ends = mutableListOf<String>()
        classDefByOrNull { type ->
            if (type.interfaces == press.interfaces && type.fields.any { it.type == press.type }) ends += type.type
            false
        }
        if (ends.size != 2) fail("end of a press")
        // Replaced as a whole, because the empty one has too few registers.
        val states = mutableClassDefBy("Lapp/m3e/extension/ComposeState;")
        states.methods.remove(states.methods.first { it.name == "press" })
        states.addStatic(
            "press", "I", listOf(OBJECT), 2,
            """
                instance-of v0, p0, ${press.type}
                if-eqz v0, :other
                const/4 v0, 0x1
                return v0
                :other
                ${ends.joinToString("\n") { "instance-of v0, p0, $it\nif-nez v0, :end" }}
                const/4 v0, 0x0
                return v0
                :end
                const/4 v0, -0x1
                return v0
            """,
        )

        /** Adds a method that an obfuscated interface asks for. */
        fun implement(type: String, method: Method, registers: Int, smali: String) = mutableClassDefBy(type).methods.add(
            ImmutableMethod(
                type, method.name, method.parameters().map { ImmutableMethodParameter(it, null, null) }, method.returnType,
                AccessFlags.PUBLIC.value, null, null, ImmutableMethodImplementation(registers, emptyList(), null, null),
            ).toMutable().apply { addInstructions(0, smali) },
        )
        mutableClassDefBy(SOURCE).interfaces.add(source)
        sourceType.methods.forEach { method ->
            val parameters = method.parameters().indices.joinToString("") { ", p${it + 1}" }
            val result = if (method.returnType == "Z") "" else "-object"
            implement(
                SOURCE, method, method.parameters().size + 3,
                """
                    ${if (method.parameters().firstOrNull() == event) "invoke-virtual { p0, p1 }, $SOURCE->note($OBJECT)V" else ""}
                    invoke-virtual { p0 }, $SOURCE->source()$OBJECT
                    move-result-object v0
                    check-cast v0, $source
                    invoke-interface { v0$parameters }, $source->${method.name}(${method.parameters().joinToString("")})${method.returnType}
                    move-result$result v0
                    return$result v0
                """,
            )
        }

        val corners = generateSequence(type(names.roundedShape)) { t -> t.superclass?.let { parent -> classDefByOrNull { it.type == parent } } }
            .flatMap { it.methods }.first { m -> m.name == "<init>" && m.parameters().size == 4 && m.parameters().distinct().size == 1 }
        val corner = corners.parameters().first()
        mutableClassDefBy(CORNER).interfaces.add(corner)
        type(corner).methods.single().let { method ->
            implement(
                CORNER, method, method.parameters().size + 3,
                "invoke-virtual { p0, p1, p2 }, $CORNER->corner(J)F\nmove-result v0\nreturn v0",
            )
        }

        // Compose keeps things between two drawings in groups. The button does this for its own touch source.
        val createAt = code.at("new touch source") {
            it.call()?.let { c -> c.types().size == 1 && c.returnType != source && classDefByOrNull { t -> t.type == c.returnType }?.interfaces?.contains(source) == true } == true
        }
        val create = code[createAt].call()!!
        val impl = create.types().single()
        val rememberedAt = code.before("kept value", createAt) { it.call()?.let { c -> c.returnType == OBJECT && c.types().isEmpty() } == true }
        val startAt = code.before("start of a group", rememberedAt) { it.call()?.let { c -> c.returnType == "V" && c.types() == listOf("I") } == true }
        val end = code[code.at("end of a group", createAt) { it.call()?.let { c -> c.returnType == "V" && c.types() == listOf("Z") } == true }].call()!!
        val emptyAt = code.before("empty value", startAt) { it.opcode == Opcode.SGET_OBJECT }

        fun MethodReference.isAnimation() = returnType == readableState && types().let { it.size == 6 && it[0] == "F" && it[2] == "Ljava/lang/String;" && it[4] == "I" && it[5] == "I" }
        fun MethodReference.isSpring() = types() == listOf("F", "F", OBJECT, "I")
        // There is another one for sizes, which does not make a spring itself.
        fun Method.animates() = AccessFlags.STATIC.isSet(accessFlags) && isAnimation() && calls().any { it.isSpring() }
        val animations = find("animation") { type -> type.methods.any { it.animates() } }
        val animation = animations.methods.first { it.animates() }
        val spring = animation.calls().first { it.isSpring() }

        // The same spring that Google uses for the shape: it does not overshoot, and has a stiffness of 1600.
        buttons.addStatic(
            "m3eShape", names.roundedShape, listOf(source, impl), 10,
            """
                const v0, 0x4d334501
                invoke-virtual { p1, v0 }, ${code[startAt].call()}
                invoke-static { p0 }, $SOURCE->target($OBJECT)F
                move-result v0
                const v1, 0x3f800000
                const v2, 0x44c80000
                const/4 v3, 0x0
                const/4 v4, 0x0
                invoke-static { v1, v2, v3, v4 }, $spring
                move-result-object v1
                const-string v2, "ButtonShape"
                move-object v3, p1
                const/4 v5, 0x0
                invoke-static/range { v0 .. v5 }, ${animations.type}->${animation.name}(${animation.parameters().joinToString("")})${animation.returnType}
                move-result-object v0
                const/4 v1, 0x0
                invoke-virtual { p1, v1 }, $end
                invoke-interface { v0 }, $readableState->getValue()$OBJECT
                move-result-object v0
                check-cast v0, Ljava/lang/Number;
                invoke-virtual { v0 }, Ljava/lang/Number;->floatValue()F
                move-result v0
                new-instance v1, $CORNER
                invoke-direct { v1, v0 }, $CORNER-><init>(F)V
                new-instance v0, ${names.roundedShape}
                invoke-direct { v0, v1, v1, v1, v1 }, ${corners.definingClass}-><init>(${corner.repeat(4)})V
                return-object v0
            """,
        )
        val shapeFunction = "${buttons.type}->m3eShape($source$impl)${names.roundedShape}"
        composeButtons = ComposeButtons(
            source, shapeFunction, "${corners.definingClass}-><init>(${corner.repeat(4)})V", corner, code[startAt].call().toString(), code[rememberedAt].call().toString(),
            code[emptyAt].field().toString(), create.toString(), end.toString(),
        )
        // For a call whose registers have the content in between.
        buttons.addStatic(
            "m3eShape", names.roundedShape, listOf(source, content, composer), 4,
            """
                check-cast p2, $impl
                invoke-static { p0, p2 }, $shapeFunction
                move-result-object v0
                return-object v0
            """,
        )

        val colors = button.parameters()[4]
        val colorsType = type(colors)
        val fields = colorsType.methods.first { it.name == "<init>" && it.parameters() == List(4) { "J" } }.code()
            .filter { it.opcode == Opcode.IPUT_WIDE }.map { it.field()!! }
        if (fields.size != 4) fail("button colors")
        buttons.addStatic(
            "m3eColors", colors, listOf(colors), 11,
            """
                iget-wide v1, p0, ${fields[0]}
                iget-wide v3, p0, ${fields[1]}
                iget-wide v5, p0, ${fields[2]}
                iget-wide v7, p0, ${fields[3]}
                invoke-static { v1, v2, v3, v4 }, $COLORS->content(JJ)J
                move-result-wide v3
                invoke-static { v1, v2, v5, v6 }, $COLORS->disabledContainer(JJ)J
                move-result-wide v5
                invoke-static { v1, v2, v7, v8 }, $COLORS->disabledContent(JJ)J
                move-result-wide v7
                invoke-static { v1, v2 }, $COLORS->container(J)J
                move-result-wide v1
                new-instance v0, $colors
                invoke-direct/range { v0 .. v8 }, $colors-><init>(JJJJ)V
                return-object v0
            """,
        )
        val first = (code[surfaceAt] as RegisterRangeInstruction).startRegister
        button.addInstructions(
            surfaceAt,
            """
                invoke-static/range { v${first + 10} .. v${first + 10} }, $SOURCE->of($OBJECT)$OBJECT
                move-result-object v${first + 10}
                check-cast v${first + 10}, $source
                invoke-static/range { v${first + 10} .. v${first + 12} }, ${buttons.type}->m3eShape($source$content$composer)${names.roundedShape}
                move-result-object v${first + 3}
            """,
        )
        // By now the button knows its colors, and does not use them yet.
        val colorsRegister = (code[code.at("button color") { it.opcode == Opcode.IGET_WIDE && it.field()!!.definingClass == colors }] as TwoRegisterInstruction).registerB
        button.addInstructions(
            emptyAt,
            """
                invoke-static/range { v$colorsRegister .. v$colorsRegister }, ${buttons.type}->m3eColors($colors)$colors
                move-result-object v$colorsRegister
            """,
        )

        // Some buttons are 36 dp high, which is not one of the official sizes.
        val buttonCall = "${buttons.type}->${button.name}(${button.parameters().joinToString("")})V"
        val lowButtons = mutableListOf<Pair<String, String>>()
        fun Method.lowHeights() = code().let { all ->
            all.indices.filter { i ->
                (all[i] as? NarrowLiteralInstruction)?.narrowLiteral == 36f.toRawBits() &&
                    all.getOrNull(i + 1)?.call()?.let { it.returnType == modifier && it.types() == listOf(modifier, "F") } == true
            }
        }
        classDefByOrNull { type ->
            type.methods.filter { m -> m.calls().any { it.toString() == buttonCall } && m.lowHeights().isNotEmpty() }
                .forEach { lowButtons += type.type to it.name + it.parameters().joinToString("") }
            false
        }
        if (lowButtons.isEmpty()) fail("height of small buttons")
        lowButtons.forEach { (type, signature) ->
            mutableClassDefBy(type).methods.first { it.name + it.parameters().joinToString("") == signature }.apply {
                lowHeights().forEach { at ->
                    replaceInstruction(at, "const/high16 v${(code()[at] as OneRegisterInstruction).registerA}, 0x42200000")
                }
            }
        }

        // Icon buttons have a function of their own.
        fun Method.isIconButton() = parameters().let { it.size == 8 && it[0] == modifier && it[2] == "Z" && it[3] == shape && it[7] == "I" } &&
            calls().let { calls -> calls.any { it.toString() == background } && calls.any { it.toString() == create.toString() } }
        val iconButton = mutableClassDefBy(find("icon button") { type -> type.methods.any { it.isIconButton() } }.type).methods.first { it.isIconButton() }
        val iconCode = iconButton.code()
        val iconCreate = iconCode.at("icon button source") { it.call()?.toString() == create.toString() }
        val iconComposer = (iconCode[iconCreate] as FiveRegisterInstruction).registerC
        val iconSource = (iconCode[iconCode.at("icon button source", iconCreate) { it.opcode == Opcode.CHECK_CAST }] as OneRegisterInstruction).registerA
        val iconShape = (iconCode[iconCode.at("icon button shape", iconCreate) { it.call()?.toString() == names.clip }] as FiveRegisterInstruction).registerD
        val iconEnd = iconCode.at("icon button group", iconCreate) { it.call()?.toString() == end.toString() }
        iconButton.addInstructions(
            iconEnd + 1,
            """
                invoke-static { v$iconSource }, $SOURCE->of($OBJECT)$OBJECT
                move-result-object v$iconSource
                check-cast v$iconSource, $source
                invoke-static { v$iconSource, v$iconComposer }, $shapeFunction
                move-result-object v$iconShape
            """,
        )

        // The buttons on top of videos have a style with two sizes and four colors.
        val composerRegisterCall = { method: Method -> method.code().firstNotNullOf { i -> i.takeIf { it.call()?.toString() == create.toString() } } as FiveRegisterInstruction }
        fun ClassDef.isStyle() = methods.any { m -> m.name == "<init>" && m.parameters().let { it.size == 6 && it.take(4) == listOf("F", "F", "J", "J") && it[4] == it[5] } }
        fun Method.styleOf(at: Int) = parameters().getOrNull(at)?.takeIf { it.startsWith("L") && it.contains('$') }
        fun Method.isVideoButton() = returnType == "V" && AccessFlags.STATIC.isSet(accessFlags) && parameters().let { it.size == 7 && it[0] == modifier && it[3] == "Z" && it[5] == composer && it[6] == "I" } &&
            styleOf(1) != null && calls().any { it.toString() == create.toString() } && calls().any { it.toString() == background }
        val videoClass = find("video button") { type -> type.methods.any { it.isVideoButton() } }
        val videoButton = mutableClassDefBy(videoClass.type).methods.first { it.isVideoButton() }
        val style = videoButton.styleOf(1)!!
        val styleType = mutableClassDefBy(style)
        if (!styleType.isStyle()) fail("video button style")
        styleType.methods.first { it.name == "<init>" }.apply {
            // After the call to the super constructor. The first size is that of the button, the second one that of its icon.
            addInstructions(
                1,
                """
                    invoke-static { p3, p4, p1 }, $VIDEO->iconColor(JF)J
                    move-result-wide p3
                    invoke-static { p2, p1 }, $VIDEO->icon(FF)F
                    move-result p2
                    invoke-static { p1 }, $VIDEO->size(F)F
                    move-result p1
                """,
            )
        }
        val videoCode = videoButton.code()
        val circleAt = videoCode.at("video button shape") { it.opcode == Opcode.SGET_OBJECT && it.field()!!.type == names.roundedShape }
        val circle = (videoCode[circleAt] as OneRegisterInstruction).registerA
        val videoComposer = composerRegisterCall(videoButton).registerC
        val videoStyle = (videoCode[videoCode.at("video button style") { it.opcode == Opcode.IGET_WIDE && it.field()!!.definingClass == style }] as TwoRegisterInstruction).registerB
        val videoCast = videoCode.at("video button source", circleAt) { it.opcode == Opcode.CHECK_CAST && (it as ReferenceInstruction).reference.toString() == source }
        val videoSource = (videoCode[videoCast] as OneRegisterInstruction).registerA
        buttons.addStatic(
            "m3eSource", source, listOf(impl), 3,
            "${composeButtons.rememberSource("p0", "v0", "v1")}\nreturn-object v0",
        )
        buttons.addStatic(
            "m3eVideoShape", names.roundedShape, listOf(OBJECT, impl), 8,
            """
                invoke-static { p1 }, ${buttons.type}->m3eSource($impl)$source
                move-result-object v0
                invoke-static { p0, v0 }, $VIDEO->source($OBJECT$OBJECT)$OBJECT
                move-result-object v0
                check-cast v0, $source
                invoke-static { v0, p1 }, $shapeFunction
                move-result-object v1
                invoke-static { p0 }, $VIDEO->join($OBJECT)V
                invoke-static { }, Lapp/m3e/extension/PlainButtons;->isJoined()Z
                move-result v2
                if-eqz v2, :alone
                ${listOf(1, 0, 0, 1).withIndex().joinToString("\n") { (register, start) -> """
                    const/4 v${register + 2}, $start
                    invoke-static { v${register + 2} }, Lapp/m3e/extension/PlainButtons;->corner(Z)$OBJECT
                    move-result-object v${register + 2}
                    check-cast v${register + 2}, $corner
                """ }}
                new-instance v1, ${names.roundedShape}
                invoke-direct { v1, v2, v3, v4, v5 }, ${composeButtons.newShape}
                :alone
                invoke-static { v1, v0 }, Lapp/m3e/extension/PlainButtons;->morph($OBJECT$OBJECT)V
                return-object v1
            """,
        )
        videoButton.addInstructions(
            videoCast + 1,
            """
                invoke-static/range { v$videoSource .. v$videoSource }, Lapp/m3e/extension/PlainButtons;->source($OBJECT)$OBJECT
                move-result-object v$videoSource
                check-cast v$videoSource, $source
            """,
        )
        videoButton.addInstructions(
            circleAt + 1,
            """
                invoke-static { v$videoStyle, v$videoComposer }, ${buttons.type}->m3eVideoShape($OBJECT$impl)${names.roundedShape}
                move-result-object v$circle
            """,
        )
        // Play and pause take turns inside of an area that takes the touches for both.
        fun Method.isPlayButton() = returnType == "V" && AccessFlags.STATIC.isSet(accessFlags) && parameters() == listOf(modifier, "Z", style, button.parameters()[0], "Z", composer, "I")
        val play = mutableClassDefBy(find("video play button") { type -> type.methods.any { it.isPlayButton() } }.type).methods.first { it.isPlayButton() }
        val playCode = play.code()
        val clickAt = playCode.at("video play touch") { it.call()?.let { c -> c.returnType == modifier && c.types().size == 7 && c.types()[1] == source } == true }
        val clickStart = (playCode[clickAt] as RegisterRangeInstruction).startRegister
        val playComposer = playCode.at("composer") { it.call()?.definingClass == impl }.let { (playCode[it] as FiveRegisterInstruction).registerC }
        val playStyle = playCode.first { it.opcode == Opcode.MOVE_OBJECT_FROM16 || it.opcode == Opcode.MOVE_OBJECT } as TwoRegisterInstruction
        play.addInstructions(
            clickAt,
            """
                invoke-static/range { v$playComposer .. v$playComposer }, ${buttons.type}->m3eSource($impl)$source
                move-result-object v${clickStart + 1}
                invoke-static { v${playStyle.registerA}, v${clickStart + 1} }, $VIDEO->link($OBJECT$OBJECT)V
            """,
        )

        // Pages with a round confirm button draw white on the main color, which is a light one in dark mode.
        val colorType = colorBoxType(names, this)
        fun Method.isConfirm() = returnType == "V" && parameters().let { it.size == 9 && it[0] == modifier && it[2] == "Ljava/lang/String;" && it[4] == colorType && it[8] == "I" }
        val confirmClass = find("confirm button") { type -> type.methods.any { it.isConfirm() } }
        val confirm = confirmClass.methods.first { it.isConfirm() }
        val white = type(colorType).let { color ->
            // The first constants are black and white. White has all bits of its color set.
            val start = color.methods.first { it.name == "<clinit>" }.code()
            val constant = start.indices.firstOrNull { i -> (start[i] as? com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction)?.wideLiteral == 0xFFFFFFFFL } ?: fail("white")
            start[start.at("white", constant) { it.opcode == Opcode.SPUT_WIDE }].field()!!.toString()
        }
        val pages = mutableListOf<String>()
        classDefByOrNull { type ->
            if (type.type != confirmClass.type && type.methods.any { m -> m.calls().any { it.definingClass == confirmClass.type && it.name == confirm.name && it.types() == confirm.parameters() } } &&
                type.methods.any { m -> m.code().any { it.opcode == Opcode.SGET_WIDE && it.field().toString() == white } }
            ) pages += type.type
            false
        }
        if (pages.isEmpty()) fail("pages with a confirm button")
        pages.forEach { page ->
            mutableClassDefBy(page).methods.forEach { method ->
                val pageCode = method.code()
                pageCode.indices.reversed().filter { pageCode[it].opcode == Opcode.SGET_WIDE && pageCode[it].field().toString() == white }.forEach { at ->
                    val register = (pageCode[at] as OneRegisterInstruction).registerA
                    method.replaceInstruction(at, "invoke-static { }, $COLORS->onPrimary()J")
                    method.addInstructions(at + 1, "move-result-wide v$register")
                }
            }
        }

        // The other round buttons, which the app draws by hand from a round shape and an area that takes clicks.
        val onClick = button.parameters()[0]
        fun MethodReference.isClick() = returnType == modifier && types().let { it.size == 6 && it[0] == modifier && it[1] == "Z" && it[2] == "Ljava/lang/String;" && it[4] == onClick && it[5] == "I" }
        fun MethodReference.isTouch() = returnType == modifier && types().let { it.size == 7 && it[0] == modifier && it[1] == source && it[3] == "Z" && it[5] == onClick && it[6] == "I" }
        fun Instruction.isCircle() = opcode == Opcode.SGET_OBJECT && field()!!.type == names.roundedShape
        /** Two buttons are 28 and 32 dp high, and have corners of half of that. */
        fun Method.pills() = code().let { all ->
            var radius = 0
            all.indices.filter { i ->
                (all[i] as? NarrowLiteralInstruction)?.narrowLiteral?.takeIf { it > 0x10000 }?.let { radius = it }
                all[i].call()?.let { it.returnType == names.roundedShape && it.types() == listOf("F") } == true && radius in listOf(14f.toRawBits(), 16f.toRawBits())
            }
        }
        fun Method.canBeRound() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && onClick in parameters() && composer in parameters() &&
            parameters().none { it == "Ljava/util/List;" || it.startsWith("Lcom/apple/") && !it.endsWith("SocialProfileStatus;") } &&
            (code().any { it.isCircle() } || calls().any { it.isClick() } && calls().any { it.toString() == names.clip } && pills().isNotEmpty())
        fun Method.isRound() = canBeRound() && calls().any { it.isClick() || it.isTouch() }
        fun Method.key() = "$definingClass->$name(${parameters().joinToString("")})$returnType"
        val handled = setOf(videoButton.key(), button.key(), iconButton.key())
        val rounds = mutableListOf<Method>()
        classDefByOrNull { type ->
            // Those pages have rows with a round picture or check mark, which are not buttons.
            if (type.type !in pages && type.type != confirmClass.type) rounds += type.methods.filter { it.isRound() && it.key() !in handled }
            false
        }
        if (rounds.isEmpty()) fail("round buttons")
        val roundKeys = rounds.map { it.key() }.toSet()
        // These have the shape, but leave the clicks to one of the others.
        val outer = mutableListOf<Method>()
        classDefByOrNull { type ->
            if (type.type !in pages) outer += type.methods.filter { m -> m.canBeRound() && !m.isRound() && m.calls().any { it.toString() in roundKeys } }
            false
        }
        val takesOver = outer.flatMap { it.calls() }.map { it.toString() }.filter { it in roundKeys }.toSet()

        val click = rounds.firstNotNullOf { m -> m.calls().firstOrNull { it.isClick() } }
        val touch = (rounds + iconButton).firstNotNullOf { m -> m.calls().firstOrNull { it.isTouch() } }
        val ripple = iconButton.calls().first { it.types() == listOf("F", "I", "J", "Z") }
        // One of them paints a circle by itself, inside of a layer that is cut to a circle.
        val function = drawFunction
        fun MethodReference.isEffect() = returnType == modifier && types() == listOf(modifier, function)
        fun List<Instruction>.effectClass(at: Int) = (at downTo maxOf(0, at - 14)).firstOrNull { this[it].opcode == Opcode.NEW_INSTANCE }
            ?.let { (this[it] as ReferenceInstruction).reference.toString() }?.let { name -> classDefByOrNull { it.type == name } }
        fun ClassDef.isCircleLayer() = methods.any { m -> m.name == "invoke" && m.code().any { it.isCircle() } }
        fun ClassDef.isFill() = methods.any { it.name == "<init>" && it.parameters() == listOf("J", "I") }
        var layerReady = false
        val iconFixes = mutableListOf<Pair<app.morphe.patcher.util.proxy.mutableTypes.MutableMethod, String>>()
        (rounds + outer).forEachIndexed { number, found ->
            val hands = if (found in outer) 1 else 0
            val takes = if (found.key() in takesOver) 1 else 0
            buttons.addStatic(
                "m3eStart$number", "V", listOf(impl), 5,
                """
                    ${composeButtons.rememberSource("p0", "v0", "v1")}
                    const/4 v1, $hands
                    const/4 v2, $takes
                    invoke-static { v0, v1, v2 }, $ROUND->start(${OBJECT}ZZ)$OBJECT
                    move-result-object v0
                    check-cast v0, $source
                    invoke-static { v0, p0 }, $shapeFunction
                    move-result-object v1
                    const/16 v2, $number
                    invoke-static { v2, v1, v0 }, $ROUND->set(I$OBJECT$OBJECT)V
                    return-void
                """,
            )
            buttons.addStatic(
                "m3eRound$number", names.roundedShape, emptyList(), 1,
                """
                    const/16 v0, $number
                    invoke-static { v0 }, $ROUND->shape(I)$OBJECT
                    move-result-object v0
                    check-cast v0, ${names.roundedShape}
                    return-object v0
                """,
            )
            // Takes the place of the app's call, so it has the same parameters.
            buttons.addStatic(
                "m3eTouch$number", modifier, touch.types(), 9,
                """
                    const/16 v0, $number
                    invoke-static { v0, p1 }, $ROUND->source(I$OBJECT)$OBJECT
                    move-result-object p1
                    check-cast p1, $source
                    invoke-static/range { p0 .. p6 }, $touch
                    move-result-object v0
                    return-object v0
                """,
            )
            // This one has no touch source, but the other one has no name for the action. The numbers say what was left out.
            buttons.addStatic(
                "m3eClick$number", modifier, click.types(), 14,
                """
                    if-eqz p2, :unnamed
                    and-int/lit8 v0, p5, 0x2
                    if-nez v0, :unnamed
                    invoke-static/range { p0 .. p5 }, $click
                    move-result-object v0
                    return-object v0
                    :unnamed
                    const/4 v0, 0x0
                    const/4 v1, 0x7
                    const-wide/16 v2, 0x0
                    const/4 v4, 0x0
                    invoke-static { v0, v1, v2, v3, v4 }, $ripple
                    move-result-object v2
                    move-object v0, p0
                    const/4 v1, 0x0
                    move v3, p1
                    move-object v4, p3
                    move-object v5, p4
                    and-int/lit8 v6, p5, 0x5
                    shl-int/lit8 v6, v6, 0x2
                    or-int/lit8 v6, v6, 0x8
                    invoke-static/range { v0 .. v6 }, ${buttons.type}->m3eTouch$number(${touch.types().joinToString("")})$modifier
                    move-result-object v0
                    return-object v0
                """,
            )
            val method = mutableClassDefBy(found.definingClass).methods.first { it.key() == found.key() }
            val all = method.code()
            val pills = if (all.any { it.isCircle() }) emptyList() else found.pills()
            val icon = found.parameters().indexOf("I")
            // The first number of these is the icon.
            if (found in outer && icon >= 0) {
                val register = "p" + found.parameters().take(icon).sumOf { if (it == "J" || it == "D") 2L else 1L }
                iconFixes += method to "invoke-static/range { $register .. $register }, $ROUND->icon(I)I\nmove-result $register"
            }
            val begin = all.at("start of a round button") { it.call()?.let { c -> c.returnType == impl && c.types() == listOf("I") } == true } + 1
            all.indices.reversed().forEach { at ->
                val instruction = all[at]
                if (instruction.isCircle() || at - 1 in pills) {
                    val register = (instruction as OneRegisterInstruction).registerA
                    method.addInstructions(at + 1, "invoke-static { }, ${buttons.type}->m3eRound$number()${names.roundedShape}\nmove-result-object v$register")
                }
                instruction.call()?.takeIf { it.isClick() || it.isTouch() }?.let { call ->
                    val range = instruction as RegisterRangeInstruction
                    method.replaceInstruction(
                        at,
                        "invoke-static/range { v${range.startRegister} .. v${range.startRegister + range.registerCount - 1} }, " +
                            "${buttons.type}->m3e${if (call.isClick()) "Click" else "Touch"}$number(${call.types().joinToString("")})$modifier",
                    )
                }
                instruction.call()?.takeIf { it.isEffect() }?.let { call ->
                    val made = all.effectClass(at) ?: return@let
                    val registers = instruction as FiveRegisterInstruction
                    val helper = when {
                        made.isCircleLayer() -> {
                            if (!layerReady) {
                                // The same as the app's own one, but with a shape that is given.
                                val original = made.methods.first { it.name == "invoke" }
                                val steps = original.code().let { c -> c.subList(0, c.indexOfFirst { it.isCircle() } + 6).mapNotNull { it.call() }.filter { it.definingClass != OBJECT }.takeLast(3) }
                                if (steps.map { it.types() } != listOf(listOf("Z"), listOf(shape), listOf("I"))) fail("button layer")
                                mutableClassDefBy(LAYER).interfaces.add(function)
                                implement(
                                    LAYER, original, 4,
                                    """
                                        check-cast p1, ${steps[0].definingClass}
                                        const/4 v0, 0x1
                                        invoke-interface { p1, v0 }, ${steps[0]}
                                        iget-object v1, p0, $LAYER->shape:$OBJECT
                                        check-cast v1, $shape
                                        invoke-interface { p1, v1 }, ${steps[1]}
                                        invoke-interface { p1, v0 }, ${steps[2]}
                                        sget-object v0, Lkotlin/Unit;->a:Lkotlin/Unit;
                                        return-object v0
                                    """,
                                )
                                layerReady = true
                            }
                            "m3eLayer$number" to """
                                invoke-static { }, ${buttons.type}->m3eRound$number()${names.roundedShape}
                                move-result-object v0
                                new-instance v1, $LAYER
                                invoke-direct { v1, v0 }, $LAYER-><init>($OBJECT)V
                                invoke-static { p0, v1 }, $call
                                move-result-object v0
                                return-object v0
                            """
                        }
                        made.isFill() -> "m3eFill$number" to """
                            check-cast p1, ${made.type}
                            iget-wide v0, p1, ${made.type}->${made.fields.first { it.type == "J" }.name}:J
                            invoke-static { }, ${buttons.type}->m3eRound$number()${names.roundedShape}
                            move-result-object v2
                            invoke-static { p0, v0, v1, v2 }, $background
                            move-result-object v0
                            return-object v0
                        """
                        else -> return@let
                    }
                    buttons.addStatic(helper.first, modifier, call.types(), 5, helper.second)
                    method.replaceInstruction(at, "invoke-static { v${registers.registerC}, v${registers.registerD} }, ${buttons.type}->${helper.first}($modifier$function)$modifier")
                }
                if (at == begin) {
                    val register = (instruction as OneRegisterInstruction).registerA
                    method.addInstructions(at + 1, "invoke-static/range { v$register .. v$register }, ${buttons.type}->m3eStart$number($impl)V")
                }
            }
        }

        iconFixes.forEach { (method, smali) -> method.addInstructions(0, smali) }

        // Filter chips are Google's own too, but have the colors and shape that the app gives them.
        fun Method.isChip() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 13 && it[0] == "Z" && it[1] == onClick && it[2] == content && it[3] == modifier && it[4] == "Z" && it[6] == shape && it[10] == composer
        }
        val chip = mutableClassDefBy(find("filter chip") { type -> type.methods.any { it.isChip() } }.type).methods.first { it.isChip() }
        val chipColors = chip.parameters()[7]
        if (type(chipColors).methods.none { it.name == "<init>" && it.parameters() == List(13) { "J" } }) fail("filter chip colors")
        listOf("m3eChipColors" to "chip", "m3eGroupColors" to "groupChip").forEach { (name, color) ->
            buttons.addStatic(
                name, chipColors, emptyList(), 27,
                List(13) { it }.joinToString("\n") { i -> "const/16 v0, $i\ninvoke-static { v0 }, $COLORS->$color(I)J\nmove-result-wide v${1 + 2 * i}" } +
                    "\nnew-instance v0, $chipColors\ninvoke-direct/range { v0 .. v26 }, $chipColors-><init>(${"J".repeat(13)})V\nreturn-object v0",
            )
        }
        val rounded = names.findStatic("rounded shape", names.roundedShape, listOf("F")) { it.type != names.roundedShape }
        buttons.addStatic(
            "m3eChipShape", names.roundedShape, emptyList(), 1,
            "const/high16 v0, 0x41000000\ninvoke-static { v0 }, $rounded\nmove-result-object v0\nreturn-object v0",
        )
        // The ones above the list of concerts are a group of buttons, which are 40dp high and have no line around them.
        val chipCode = chip.code()
        val line = chip.parameters()[9]
        val madeAt = chipCode.at("line around a filter chip") { it.opcode == Opcode.INVOKE_STATIC && it.call()!!.returnType == line } + 1
        val made = (chipCode[madeAt] as OneRegisterInstruction).registerA
        val outlined = chipCode.at("filter chip", madeAt) { i ->
            i.opcode == Opcode.INVOKE_STATIC_RANGE && i.call()!!.types().let { it.size == 16 && it[10] == line && it[11] == "F" }
        }
        val height = (chipCode[outlined] as RegisterRangeInstruction).startRegister + 11
        val heightAt = (outlined downTo madeAt).firstOrNull { chipCode[it].opcode == Opcode.SGET && (chipCode[it] as OneRegisterInstruction).registerA == height } ?: fail("height of a filter chip")
        buttons.addStatic(
            "m3eChipLine", line, listOf(line, shape), 3,
            """
                invoke-static { p1 }, $CONCERT->isFilter($OBJECT)Z
                move-result v0
                if-eqz v0, :other
                const/4 p0, 0x0
                :other
                return-object p0
            """,
        )
        // The registers after these two are written again before they are read.
        chip.addInstructions(
            heightAt + 1,
            """
                move-object/from16 v${height + 1}, p6
                invoke-static { v$height, v${height + 1} }, $CONCERT->filterHeight(F$OBJECT)F
                move-result v$height
            """,
        )
        chip.addInstructions(
            madeAt + 1,
            """
                move-object/from16 v${made + 1}, p6
                invoke-static { v$made, v${made + 1} }, ${buttons.type}->m3eChipLine($line$shape)$line
                move-result-object v$made
            """,
        )
        chip.addInstructions(
            0,
            """
                invoke-static/range { p6 .. p6 }, $CONCERT->isFilter($OBJECT)Z
                move-result v0
                if-nez v0, :group
                invoke-static { }, ${buttons.type}->m3eChipShape()${names.roundedShape}
                move-result-object p6
                invoke-static { }, ${buttons.type}->m3eChipColors()$chipColors
                move-result-object p7
                goto :ready
                :group
                invoke-static { }, ${buttons.type}->m3eGroupColors()$chipColors
                move-result-object p7
                :ready
                nop
            """,
        )

        // Labels get their color from the button they are on, unless they ask for another one.
        val surfaceMethod = type(surface.definingClass).methods.first { it.name == surface.name && it.parameters() == surface.types() }.code()
        val providedAt = surfaceMethod.at("content color") { i ->
            i.call()?.let { it.returnType.startsWith("L") && it.types().size == 2 && it.types()[0] == "J" && it.types()[1].startsWith("L") } == true
        }
        // The surface reads another value of this type before, so it is the last one that counts.
        val localType = surfaceMethod[providedAt].call()!!.types()[1]
        val localColor = surfaceMethod[surfaceMethod.before("content color", providedAt) { it.opcode == Opcode.SGET_OBJECT && it.field()!!.type == localType }].field()
        val readLocal = type(composer).methods.filter { m -> m.returnType == OBJECT && m.parameters().size == 1 && m.parameters()[0].startsWith("L") && m.parameters()[0] != OBJECT }
            .let { if (it.size == 1) it.single() else fail("local value") }
        fun Method.isText() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" &&
            parameters().let { it.size == 21 && it[0] == "Ljava/lang/String;" && it[1] == modifier && it[2] == "J" && it[3] == "J" && it[17] == composer }
        val texts = mutableClassDefBy(find("text") { type -> type.methods.any { it.isText() } }.type)
        val text = texts.methods.first { it.isText() }
        val colorBox = type(colorBoxType(names, this))
        val value = colorBox.fields.single { it.type == "J" && !AccessFlags.STATIC.isSet(it.accessFlags) }
        texts.addStatic(
            "m3eColor", "J", listOf("J", composer), 8,
            """
                sget-object v0, $localColor
                invoke-interface { p2, v0 }, $composer->${readLocal.name}(${readLocal.parameters().single()})$OBJECT
                move-result-object v0
                check-cast v0, ${colorBox.type}
                iget-wide v0, v0, ${colorBox.type}->${value.name}:J
                invoke-static { p0, p1, v0, v1 }, $COLORS->text(JJ)J
                move-result-wide v0
                return-wide v0
            """,
        )
        // Longs count twice.
        val composerRegister = text.parameters().take(17).sumOf { if (it == "J") 2L else 1L }
        text.addInstructions(
            0,
            """
                move-wide/from16 v0, p2
                move-object/from16 v2, p$composerRegister
                invoke-static { v0, v1, v2 }, ${texts.type}->m3eColor(J$composer)J
                move-result-wide v0
                move-wide/from16 p2, v0
            """,
        )
    }
}

/** The class for a color that can be missing, which the round buttons at the top of pages have. */
private fun colorBoxType(names: ComposeNames, context: app.morphe.patcher.patch.BytecodePatchContext): String {
    fun Method.isRoundButton() = returnType == "V" && parameters().size == 8 && parameters().first() == names.modifier &&
        implementation?.instructions?.toList().orEmpty().any { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "getFloatingElementColorScheme" }
    return context.classDefByOrNull { type -> type.methods.any { it.isRoundButton() } }?.methods?.first { it.isRoundButton() }?.parameters()?.get(3)
        ?: fail("color type")
}
