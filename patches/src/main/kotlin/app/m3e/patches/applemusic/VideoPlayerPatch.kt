package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val VIDEO = "Lapp/m3e/extension/VideoButtons;"
private const val SEEK = "Lapp/m3e/extension/VideoSeek;"
private const val OBJECT = "Ljava/lang/Object;"
private const val MODEL = "Lcom/apple/android/music/player2/FullScreenVideoViewModel;"

/**
 * The full screen video player: its three main buttons become a connected group in the colors of the cover, and its seek
 * bar the one of the music player.
 */
internal val videoPlayerPatch: Patch = bytecodePatch {
    dependsOn(composeButtonsPatch, composeStatePatch, pinsCardPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ videoPlayerPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun find(what: String, matches: (ClassDef) -> Boolean) = classDefByOrNull(matches) ?: fail(what)
        val names = ComposeNames(this)
        val modifier = names.modifier
        val background = names.findStatic("background", modifier, listOf(modifier, "J", names.shape))

        // button(modifier, style, on click, enabled, content, composer, changed) has one size, for its width and height.
        fun Method.usesShape() = code().any { it.call()?.name == "m3eVideoShape" }
        val buttonClass = mutableClassDefBy(find("video button") { type -> type.methods.any { it.usesShape() } }.type)
        val button = buttonClass.methods.first { it.usesShape() }
        val style = button.parameters()[1]
        val code = button.code()
        val fill = code.indexOfFirst { it.call()?.toString() == background }.takeIf { it >= 0 } ?: fail("color of video buttons")
        val sizeAt = (fill until code.size).firstOrNull { code[it].call()?.let { c -> c.returnType == modifier && c.types() == listOf(modifier, "F") } == true }
            ?: fail("size of video buttons")
        val sizeField = (sizeAt downTo fill).map { code[it] }.first { it.opcode == Opcode.IGET }.field()!!
        if (sizeField.definingClass != style) fail("style of video buttons")
        val sizeCall = code[sizeAt].call()!!
        val size = find("size") { it.type == sizeCall.definingClass }.methods.first { it.name == sizeCall.name && it.parameters() == sizeCall.types() }.code()
        val element = size.mapNotNull { it.call() }.first { it.name == "<init>" }
        val then = size.last { it.call()?.returnType == modifier }.call()!!
        val inspector = size.first { it.opcode == Opcode.SGET_OBJECT }.field()!!
        if (element.types().take(5) != listOf("F", "F", "F", "F", "Z") || element.types().size != 6) fail("size modifier")
        // element(least width, least height, most width, most height, enforced, ...)
        buttonClass.addStatic(
            "m3eSize", modifier, listOf(modifier, "F"), 9,
            """
                sget-object v6, $inspector
                new-instance v0, ${element.definingClass}
                invoke-static { p1 }, $VIDEO->width(F)F
                move-result v1
                move v2, p1
                move v3, v1
                move v4, p1
                const/4 v5, 0x1
                invoke-direct/range { v0 .. v6 }, $element
                invoke-interface { p0, v0 }, $then
                move-result-object p0
                return-object p0
            """,
        )
        buttonClass.addStatic(
            "m3eBackground", modifier, listOf(modifier, "J", names.shape, style), 6,
            """
                iget v0, p4, $sizeField
                invoke-static { p1, p2, v0 }, $VIDEO->background(JF)J
                move-result-wide p1
                invoke-static { p0, p1, p2, p3 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        // The space between the buttons. The chain that they are in does not use the margins of its parts.
        buttonClass.addStatic(
            "m3eClip", modifier, listOf(modifier, names.shape, style), 6,
            """
                invoke-static { p2 }, $VIDEO->before($OBJECT)F
                move-result v0
                invoke-static { p2 }, $VIDEO->after($OBJECT)F
                move-result v1
                const/4 v2, 0x0
                invoke-static { p0, v0, v2, v1, v2 }, ${names.padding(4)}
                move-result-object p0
                invoke-static { p0, p1 }, ${names.clip}
                move-result-object p0
                return-object p0
            """,
        )
        val sized = code[sizeAt] as FiveRegisterInstruction
        val filled = code[fill] as FiveRegisterInstruction
        val styleRegister = (code.first { it.opcode == Opcode.IGET && it.field() == sizeField } as TwoRegisterInstruction).registerB
        button.replaceInstruction(sizeAt, "invoke-static { v${sized.registerC}, v${sized.registerD} }, ${buttonClass.type}->m3eSize(${modifier}F)$modifier")
        // These are replaced, because the code jumps to them.
        button.replaceInstruction(
            fill,
            "invoke-static { v${filled.registerC}, v${filled.registerD}, v${filled.registerE}, v${filled.registerF}, v$styleRegister }, " +
                "${buttonClass.type}->m3eBackground(${modifier}J${names.shape}$style)$modifier",
        )
        val clipAt = code.take(fill).indexOfFirst { it.call()?.toString() == names.clip }.takeIf { it >= 0 } ?: fail("shape of video buttons")
        val clipped = code[clipAt] as FiveRegisterInstruction
        button.replaceInstruction(
            clipAt,
            "invoke-static { v${clipped.registerC}, v${clipped.registerD}, v$styleRegister }, ${buttonClass.type}->m3eClip($modifier${names.shape}$style)$modifier",
        )

        // skip(modifier, forward, on click, style, enabled, composer, changed, default)
        fun Method.isSkip() = returnType == "V" && AccessFlags.STATIC.isSet(accessFlags) && parameters().let {
            it.size == 8 && it[0] == modifier && it[1] == "Z" && it[3] == style && it[4] == "Z" && it.takeLast(2) == listOf("I", "I")
        }
        mutableClassDefBy(find("skip button") { type -> type.methods.any { it.isSkip() } }.type).methods.first { it.isSkip() }.addInstructions(
            0,
            """
                invoke-static/range { p1 .. p1 }, $VIDEO->side(Z)V
                invoke-static/range { p3 .. p3 }, $VIDEO->sideStyle($OBJECT)V
            """,
        )

        // play(modifier, playing, style, on click, enabled, composer, changed) fades between two icons.
        fun Method.isPlay() = "play_pause_switcher" in strings() && parameters().let { it.size == 7 && it[0] == modifier && it[1] == "Z" && it[2] == style }
        val playClass = mutableClassDefBy(find("play button of videos") { type -> type.methods.any { it.isPlay() } }.type)
        val play = playClass.methods.first { it.isPlay() }
        // It fades as a whole, which is dark for a moment. So there is the same color behind it.
        playClass.addStatic(
            "m3eBehind", modifier, listOf(modifier), 5,
            """
                invoke-static { }, $VIDEO->round()$OBJECT
                move-result-object v0
                check-cast v0, ${composeButtons.corner}
                new-instance v3, ${names.roundedShape}
                invoke-direct { v3, v0, v0, v0, v0 }, ${composeButtons.newShape}
                const-wide/16 v0, 0x0
                const/high16 v2, 0x42a00000
                invoke-static { v0, v1, v2 }, $VIDEO->background(JF)J
                move-result-wide v0
                invoke-static { p0, v0, v1, v3 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        val touchable = play.code().indexOfFirst { it.call()?.returnType == modifier }.takeIf { it >= 0 } ?: fail("touches of the play button")
        val result = (play.code()[touchable + 1] as OneRegisterInstruction).registerA
        play.addInstructions(
            touchable + 2,
            "invoke-static/range { v$result .. v$result }, ${playClass.type}->m3eBehind($modifier)$modifier\nmove-result-object v$result",
        )
        play.addInstructions(0, "invoke-static/range { p1 .. p1 }, $SEEK->playing(Z)V")

        // What is where. The three buttons are in a chain.
        fun ClassDef.isPlaces() = methods.any { it.name == "<init>" && it.parameters() == List(5) { "Ljava/lang/String;" } + List(4) { "F" } } &&
            methods.any { it.name == "invoke" && "parent" in it.strings() }
        val placesClass = mutableClassDefBy(find("places of video buttons") { it.isPlaces() }.type)
        val places = placesClass.methods.first { it.name == "invoke" && "parent" in it.strings() }
        val placed = places.code()
        val chainAt = placed.indexOfFirst { it.call()?.types()?.let { types -> types.size == 2 && types[0].startsWith("[L") } == true }
        if (chainAt < 0) fail("chain of video buttons")
        val chain = placed[chainAt].call()!!.types()[1]
        val kindAt = (chainAt downTo 0).first { placed[it].opcode == Opcode.SGET_OBJECT && placed[it].field()!!.type == chain }
        val kind = (placed[kindAt] as OneRegisterInstruction).registerA
        // The app only has the kinds that it needs.
        placesClass.addStatic(
            "m3ePacked", chain, emptyList(), 2,
            """
                new-instance v0, $chain
                const-string v1, "packed"
                invoke-direct { v0, v1 }, $chain-><init>(Ljava/lang/String;)V
                return-object v0
            """,
        )
        places.addInstructions(kindAt + 1, "invoke-static { }, ${placesClass.type}->m3ePacked()$chain\nmove-result-object v$kind")

        // slider(value, on change, modifier, enabled, ...)
        fun Instruction.isSlider() = opcode == Opcode.INVOKE_STATIC_RANGE && call()!!.let {
            it.returnType == "V" && it.types().let { types -> types.size > 10 && types[0] == "F" && types[2] == modifier && types[3] == "Z" }
        }
        fun Method.isBar() = name == "invoke" && code().let { c -> c.any { it.call()?.definingClass == MODEL && it.call()?.name == "getTotalDurationMillis" } && c.any { it.isSlider() } }
        val barClass = mutableClassDefBy(find("seek bar of videos") { type -> type.methods.any { it.isBar() } }.type)
        val bar = barClass.methods.first { it.isBar() }
        val sliderAt = bar.code().indexOfFirst { it.isSlider() }
        val first = (bar.code()[sliderAt] as RegisterRangeInstruction).startRegister
        val change = bar.code()[sliderAt].call()!!.types()[1]
        mutableClassDefBy(SEEK).interfaces.add(drawFunction)
        barClass.addStatic(
            "m3eSeek", modifier, listOf("F", change, modifier), 4,
            """
                invoke-static { p0 }, $SEEK->of(F)$OBJECT
                move-result-object v0
                check-cast v0, $drawFunction
                invoke-static { p2, v0 }, $drawInstead
                move-result-object v0
                return-object v0
            """,
        )
        bar.addInstructions(
            sliderAt,
            """
                invoke-static/range { v$first .. v${first + 2} }, ${barClass.type}->m3eSeek(F$change$modifier)$modifier
                move-result-object v${first + 2}
            """,
        )
    }
}
