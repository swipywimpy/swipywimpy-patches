package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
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

private const val EXTENSION = "Lapp/m3e/extension/Replay;"
private const val PACKAGE = "Lcom/apple/android/music/replayinapp/"
private const val ENTITY = "Lcom/apple/android/music/mediaapi/models/MediaEntity;"
private const val STRING = "Ljava/lang/String;"

/** The Replay page with its months, cards and ranked lists, and the pages that show one of these lists in full. */
internal val replayPatch: Patch = bytecodePatch {
    dependsOn(screenPatch, gridRowsPatch, pinsCardPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ replayPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier

        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun List<String>.size() = sumOf { if (it == "J" || it == "D") 2.toInt() else 1 }
        fun Instruction.registers() = when (this) {
            is RegisterRangeInstruction -> "invoke-static/range { v$startRegister .. v${startRegister + registerCount - 1} }"
            is FiveRegisterInstruction -> "invoke-static { " +
                listOf(registerC, registerD, registerE, registerF, registerG).take(registerCount).joinToString { "v$it" } + " }"
            else -> fail("call on Replay")
        }
        /** Calls another function with the same parameters instead. */
        fun MutableMethod.redirect(at: Int, owner: String, name: String) {
            val call = code()[at]
            replaceInstruction(at, "${call.registers()}, $owner->$name(${call.call()!!.types().joinToString("")})${call.call()!!.returnType}")
        }

        val corner = names.findStatic("corner", names.roundedShape, listOf("F"))
        val corners = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))
        val background = names.findStatic("background", modifier, listOf(modifier, "J", names.shape))
        val empty = classDefByOrNull { type ->
            type.interfaces == listOf(modifier) && type.staticFields.singleOrNull()?.type == type.type && type.instanceFields.none()
        } ?: fail("empty modifier")
        val then = classDefBy(modifier).methods.single { it.parameters() == listOf(modifier) && it.returnType == modifier }.name

        // Text on the two colored cards stays as white (or black) as Apple made it. The tone of other texts is harder to read there.
        fun Method.isMarker() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "Ljava/lang/String;" && parameters().size == 2 && code().any { it.call()?.name == "toHexString" }
        val marker = classDefByOrNull { type -> type.type.startsWith("Lcom/apple/android/music/replayinapp/") && type.methods.any { it.isMarker() } } ?: fail("words on the cards of Replay")
        val mark = mutableClassDefBy(marker.type).methods.first { it.isMarker() }
        val markCall = mark.toString()
        val cardTypes = mutableSetOf<String>()
        fun Method.isOnCard() = code().any { it.call()?.toString() == markCall }
        classDefForEach { type -> if (type.methods.any { it.isOnCard() }) cardTypes += type.type }
        fun MutableMethod.keepWhite(at: Int) = (code()[at] as TwoRegisterInstruction).registerA.let { register ->
            addInstructions(at + 1, "invoke-static/range { v$register .. v${register + 1} }, Lapp/m3e/extension/ComposeColors;->plain(J)J\nmove-result-wide v$register")
        }
        mark.keepWhite(mark.code().indexOfFirst { it.opcode == Opcode.IGET_WIDE })
        cardTypes.forEach { type ->
            mutableClassDefBy(type).methods.filter { it.isOnCard() }.forEach { text ->
                // The color is read right before it is made see-through.
                val faded = text.code().indices.firstOrNull { text.code()[it].call()?.let { call -> call.returnType == "J" && call.types() == listOf("J", "F") } == true } ?: fail("color on the cards of Replay")
                text.keepWhite((faded downTo 0).first { text.code()[it].opcode == Opcode.IGET_WIDE })
            }
        }

        // What draws the items: item(modifier, index, list, layout, hasDivider, ...).
        fun Method.isItem() = parameters().let {
            it.size == 11 && it[0] == modifier && it[1] == "I" && it[2] == "Ljava/util/List;" && it[4] == "Z" && it[10] == "I"
        }
        val factory = classDefBy("${PACKAGE}ReplayInAppFragment;").fields.firstNotNullOfOrNull { field ->
            classDefByOrNull { it.type == field.type }?.takeIf { type -> type.methods.any { it.isItem() && it.code().isNotEmpty() } }
        } ?: fail("items of Replay")
        val owner = mutableClassDefBy(factory.type)
        val item = owner.methods.first { it.isItem() }

        // A row on a card, whose content moves by the last parameter: songs have 20dp before their covers instead of 12dp, and the
        // buttons at their end are as much too far out. The registers of the original parameters are kept, but for the modifier.
        fun card(call: MethodReference, color: String, pull: String): String {
            val types = call.types()
            val composer = types.indexOfLast { it.startsWith("L") }
            val before = types.take(composer).size()
            return """
                move-object/from16 v0, p$before
                $color
                move-result-wide v4
                invoke-static { }, $EXTENSION->top()F
                move-result v0
                invoke-static { }, $EXTENSION->bottom()F
                move-result v1
                const/4 v2, 0x0
                invoke-static { v0, v0, v1, v1, v2 }, $corners
                move-result-object v0
                sget-object v1, ${empty.type}->${empty.staticFields.single().name}:${empty.type}
                invoke-static { }, $EXTENSION->rowShift()F
                move-result v6
                invoke-static { v1, v6, v2 }, ${names.offset}
                move-result-object v1
                invoke-static { }, $EXTENSION->rowStart()F
                move-result v2
                invoke-static { }, $EXTENSION->rowEnd()F
                move-result v6
                const/high16 v3, 0x3f800000
                invoke-static { v1, v2, v3, v6, v3 }, ${names.padding(4)}
                move-result-object v1
                invoke-static { v1, v0 }, ${names.clip}
                move-result-object v1
                invoke-static { v1, v4, v5, v0 }, $background
                move-result-object v1
                move-object/from16 v3, p0
                invoke-interface { v1, v3 }, $modifier->$then($modifier)$modifier
                move-result-object v1
                const/high16 v2, $pull
                const/4 v6, 0x0
                invoke-static { v1, v2, v6 }, ${names.offset}
                move-result-object v1
                move-object/from16 p0, v1
                move/from16 v0, p${before + 1}
                and-int/lit8 v0, v0, -0xf
                move/from16 p${before + 1}, v0
                invoke-static/range { p0 .. p${types.size() - 1} }, $call
                return-void
            """
        }

        val drawing = item.code().withIndex().filter { (_, it) ->
            it.opcode == Opcode.INVOKE_STATIC_RANGE && it.call()!!.let { call -> call.returnType == "V" && call.types().first() == modifier }
        }
        var songs = 0
        var artists = 0
        val made = mutableMapOf<String, String>()
        drawing.forEach { (at, instruction) ->
            val call = instruction.call()!!
            val types = call.types()
            val name = made.getOrPut(call.toString()) {
                val name = "m3eItem${made.size}"
                val code = when {
                    // The row of songs also takes the album, a badge and what plays now.
                    types.size == 22 && types[6] == "Ljava/lang/Integer;" -> {
                        songs++
                        card(call, "${readCurrentSong(types.last { it.startsWith("L") })}\ninvoke-static { v2, v3 }, $EXTENSION->rowColor(${STRING}Z)J", "0xc1000000")
                    }
                    // row(modifier, title, minutes, place, ...). Cards have one more text before the place.
                    types[3] == "Ljava/lang/Integer;" && types[7] == names.roundedShape -> {
                        artists++
                        card(call, "const/4 v2, 0x0\nconst/4 v3, 0x0\ninvoke-static { v2, v3 }, $EXTENSION->rowColor(${STRING}Z)J", "0x0")
                    }
                    else -> {
                        val state = types.take(types.indexOfLast { it.startsWith("L") } + 1).size()
                        // The playlist of all time is as wide as the page. It has pictures and videos in several sizes.
                        val move = if ("Ljava/util/Map;" in types) "{ v0, v1, v2, v1, v2 }, ${names.padding(4)}" else "{ v0, v1, v2 }, ${names.offset}"
                        """
                            invoke-static { }, $EXTENSION->shift()F
                            move-result v1
                            const/4 v2, 0x0
                            move-object/from16 v0, p0
                            invoke-static $move
                            move-result-object v0
                            move-object/from16 p0, v0
                            move/from16 v0, p$state
                            and-int/lit8 v0, v0, -0xf
                            move/from16 p$state, v0
                            invoke-static/range { p0 .. p${types.size() - 1} }, $call
                            return-void
                        """
                    }
                }
                owner.addStatic(name, "V", types, types.size() + 7, code)
                if (types.size == 22) {
                    // The app gives the number of plays, the last text, the modifier of the whole row. That would draw a second card.
                    val row = mutableClassDefBy(call.definingClass).methods.first { it.name == call.name && it.parameters() == types }
                    val dot = row.code().indexOfFirst { (it as? ReferenceInstruction)?.reference.toString() == " • " }
                    val texts = row.code().indices.filter { it > dot && row.code()[it].opcode == Opcode.INVOKE_STATIC_RANGE }
                    if (dot == -1 || texts.size < 2 || row.code()[texts[0]].call().toString() != row.code()[texts[1]].call().toString()) fail("number of plays")
                    row.addInstructions(
                        texts[1],
                        "sget-object v${(row.code()[texts[1]] as RegisterRangeInstruction).startRegister + 1}, " +
                            "${empty.type}->${empty.staticFields.single().name}:${empty.type}",
                    )
                }
                name
            }
            item.redirect(at, factory.type, name)
        }
        if (songs != 1 || artists != 1) fail("rows of Replay")
        item.addInstructions(
            0,
            """
                invoke-static/range { p2 .. p5 }, $EXTENSION->setItem(ILjava/util/List;Ljava/lang/Object;Z)Z
                move-result p5
            """,
        )

        // The months.
        fun Method.isTab() = name == "invoke" && code().any { it.call()?.name == "getDisplayName" }
        val tabs = classDefByOrNull { type -> type.type.startsWith(PACKAGE) && type.methods.any { it.isTab() } } ?: fail("months")
        val tab = mutableClassDefBy(tabs.type).methods.first { it.isTab() }
        val list = tabs.fields.first { it.type == "Ljava/util/List;" }
        tab.code().let { code ->
            val clickAt = code.indexOfFirst {
                it.opcode == Opcode.INVOKE_STATIC_RANGE && it.call()!!.let { call -> call.returnType == modifier && call.types().size == 7 }
            }
            if (clickAt == -1) fail("touch area of months")
            val click = code[clickAt].call()!!
            val chosenAt = code.indexOfFirst { it.opcode == Opcode.INVOKE_STATIC && it.call()!!.returnType == "Z" }
            val chosen = (code[chosenAt + 1] as OneRegisterInstruction).registerA
            val listAt = code.indexOfFirst { it.opcode == Opcode.IGET_OBJECT && it.field()!!.name == list.name && it.field()!!.type == list.type }
            val self = (code[listAt] as TwoRegisterInstruction).registerB
            val index = (code[listAt + 1] as FiveRegisterInstruction).registerD
            val free = (code[clickAt + 1] as OneRegisterInstruction).registerA
            val texts = code.indices.filter { code[it].opcode == Opcode.IGET_WIDE }
            val space = code.indexOfFirst { it is NarrowLiteralInstruction && it.narrowLiteral == 40f.toRawBits() }
            if (texts.size != 2 || space == -1) fail("colors of months")

            mutableClassDefBy(tabs.type).addStatic(
                "m3eTab", modifier, click.types(), click.types().size() + 5,
                """
                    invoke-static { }, $EXTENSION->tabStart()F
                    move-result v0
                    invoke-static { }, $EXTENSION->tabEnd()F
                    move-result v1
                    const/4 v2, 0x0
                    invoke-static { v0, v1, v1, v0, v2 }, $corners
                    move-result-object v0
                    invoke-static { p0, v0 }, ${names.clip}
                    move-result-object p0
                    invoke-static { }, $EXTENSION->tabColor()J
                    move-result-wide v2
                    invoke-static { p0, v2, v3, v0 }, $background
                    move-result-object p0
                    invoke-static/range { p0 .. p${click.types().size() - 1} }, $click
                    move-result-object v0
                    const/high16 v1, 0x41800000
                    const/high16 v2, 0x41200000
                    invoke-static { v0, v1, v2 }, ${names.padding(2)}
                    move-result-object v0
                    return-object v0
                """,
            )
            // From the end, so that positions stay right.
            tab.replaceInstruction(space, "const/high16 v${(code[space] as OneRegisterInstruction).registerA}, 0x40000000")
            texts.zip(listOf("selectedText", "onTonal")).reversed().forEach { (at, color) ->
                tab.replaceInstruction(at, "invoke-static { }, $EXTENSION->$color()J")
                tab.addInstructions(at + 1, "move-result-wide v${(code[at] as TwoRegisterInstruction).registerA}")
            }
            tab.redirect(clickAt, tabs.type, "m3eTab")
            tab.addInstructions(
                clickAt,
                """
                    iget-object v$free, v$self, ${tabs.type}->${list.name}:${list.type}
                    invoke-static { v$chosen, v$index, v$free }, $EXTENSION->setTab(ZILjava/util/List;)V
                """,
            )
        }

        // Everything else moves to where the headings begin, by more space at the sides.
        val more = TITLE_INSET.toRawBits()
        fun widen(method: MutableMethod, what: String, matches: (MethodReference) -> Boolean, sides: List<Int>) {
            val at = method.code().indexOfFirst { it.call()?.let(matches) == true }
            if (at == -1) fail("space of $what")
            val call = method.code()[at].call()!!
            val name = "m3eWide"
            mutableClassDefBy(method.definingClass).let { type ->
                if (type.methods.none { it.name == name }) type.addStatic(
                    name, call.returnType, call.types(), call.types().size() + 1,
                    "const v0, $more\n" + sides.joinToString("\n") { "add-float/2addr p$it, v0" } + """

                        invoke-static/range { p0 .. p${call.types().size() - 1} }, $call
                        move-result-object v0
                        return-object v0
                    """,
                )
            }
            method.redirect(at, method.definingClass, name)
        }
        /** The shape of a card, which gets the corners of the covers on Home. */
        fun reshape(method: MutableMethod, what: String) {
            val at = method.code().indexOfLast { it.opcode == Opcode.IGET_OBJECT && it.field()!!.type == names.roundedShape }
            if (at == -1) fail("shape of $what")
            val register = (method.code()[at] as TwoRegisterInstruction).registerA
            method.addInstructions(
                at + 1,
                """
                    const v$register, 0x41800000
                    invoke-static/range { v$register .. v$register }, $corner
                    move-result-object v$register
                """,
            )
        }

        val tabsRow = tabs.type.substringBeforeLast('$') + ";"
        widen(
            mutableClassDefBy(tabsRow).methods.first { method -> method.code().any { it.call()?.types() == listOf("F", "F", "I") } },
            "months", { it.types() == listOf("F", "F", "I") }, listOf(0),
        )

        // The time in a month: time(modifier, month, minutes, composer, state).
        fun Method.isTime() = returnType == "V" && "%,d" in strings() && parameters().let { it.size == 5 && it[0] == modifier && it[2] == "I" && it[4] == "I" }
        val time = classDefByOrNull { type -> type.methods.any { it.isTime() } } ?: fail("time in a month")
        widen(
            mutableClassDefBy(time.type).methods.first { it.isTime() },
            "time in a month", { it.returnType == modifier && it.types() == listOf(modifier, "F", "F", "F", "F") }, listOf(1),
        )

        // The title with the button for the year: title(page, year, ...), and the button itself: button(year, onClick, ...).
        fun ClassDef.title() = methods.firstOrNull { it.parameters().size == 6 && it.parameters()[1] == ENTITY && it.returnType == "V" }
        fun ClassDef.year() = methods.firstOrNull { it.parameters().size == 4 && it.parameters()[0] == ENTITY && it.returnType == "V" }
        val header = classDefByOrNull { it.type.startsWith(PACKAGE) && it.title() != null && it.year() != null } ?: fail("title of Replay")
        val mutableHeader = mutableClassDefBy(header.type)
        widen(
            mutableHeader.methods.first { it.name == header.title()!!.name && it.parameters() == header.title()!!.parameters() },
            "title", { it.returnType == modifier && it.types() == listOf(modifier, "F", "F", "F", "F", "I") }, listOf(1, 3),
        )
        mutableHeader.methods.first { it.name == header.year()!!.name && it.parameters() == header.year()!!.parameters() }.let { year ->
            val at = year.code().indexOfFirst { it.call()?.let { call -> call.returnType == modifier && call.types() == listOf(modifier, names.shape) } == true }
            if (at == -1) fail("button for the year")
            mutableHeader.addStatic(
                "m3eYear", modifier, listOf(modifier, names.shape), 5,
                """
                    invoke-static { p0, p1 }, ${year.code()[at].call()}
                    move-result-object p0
                    invoke-static { }, $EXTENSION->tonal()J
                    move-result-wide v0
                    invoke-static { p0, v0, v1, p1 }, $background
                    move-result-object p0
                    return-object p0
                """,
            )
            year.redirect(at, header.type, "m3eYear")
        }

        // The card that starts the highlight reel: card(modifier, picture, text, year, ..., play, composer, state).
        fun Method.isReel() = returnType == "V" && parameters().let { it.size == 8 && it[0] == modifier && it.subList(1, 5).all { type -> type == STRING } && it[7] == "I" } &&
            code().any { it.field()?.name == "SPECIFIC_RECTANGLE" }
        val reel = classDefByOrNull { type -> type.methods.any { it.isReel() } } ?: fail("highlight reel")
        mutableClassDefBy(reel.type).methods.first { it.isReel() }.let {
            reshape(it, "highlight reel")
            widen(it, "highlight reel", { call -> call.returnType == modifier && call.types() == listOf(modifier, "F", "F", "F", "F") }, listOf(1, 3))
            // Its button is drawn in a function of its own: button(modifier, text, icon, content, container, onClick, ...).
            val inside = it.code().filter { code -> code.opcode == Opcode.NEW_INSTANCE }
                .map { code -> (code as ReferenceInstruction).reference.toString() }
            val button = inside.firstNotNullOfOrNull { type ->
                classDefByOrNull { it.type == type }?.methods?.firstOrNull { method -> method.name == "invoke" && method.code().any { it.call()?.isButton(modifier) == true } }
                    ?.let { method -> mutableClassDefBy(type).methods.first { it.name == "invoke" && it.parameters() == method.parameters() } }
            } ?: fail("button of the highlight reel")
            val at = button.code().indexOfFirst { code -> code.call()?.isButton(modifier) == true }
            val call = button.code()[at].call()!!
            mutableClassDefBy(button.definingClass).addStatic(
                "m3eButton", "V", call.types(), call.types().size() + 2,
                """
                    invoke-static { }, $EXTENSION->underWhite()J
                    move-result-wide v0
                    move-wide/from16 p5, v0
                    invoke-static/range { p0 .. p${call.types().size() - 1} }, $call
                    return-void
                """,
            )
            button.redirect(at, button.definingClass, "m3eButton")
            // The height of a small button in Material 3, with corners that make it fully round.
            mutableClassDefBy(call.definingClass).methods.first { it.name == call.name && it.parameters() == call.types() }.let { small ->
                listOf(34f to 40f, 18f to 20f).forEach { (old, new) ->
                    val size = small.code().indexOfFirst { it is NarrowLiteralInstruction && it.narrowLiteral == old.toRawBits() }
                    if (size == -1) fail("size of the button of the highlight reel")
                    small.replaceInstruction(size, "const/high16 v${(small.code()[size] as OneRegisterInstruction).registerA}, 0x${new.toRawBits().toString(16)}")
                }
            }
        }

        // The card with the genres: card(changed, default, composer, onShare, title, colors, genres).
        fun Method.isGenres() = returnType == "V" && parameters().let { it.size == 7 && it[0] == "I" && it[1] == "I" && it[5] == "Ljava/util/ArrayList;" && it[6] == "Ljava/util/List;" } &&
            code().any { it.opcode == Opcode.IGET_OBJECT && it.field()!!.type == names.roundedShape }
        val genres = classDefByOrNull { type -> type.methods.any { it.isGenres() } } ?: fail("card of top genres")
        mutableClassDefBy(genres.type).methods.first { it.isGenres() }.let {
            reshape(it, "top genres")
            widen(it, "top genres", { call -> call.returnType == modifier && call.types() == listOf(modifier, "F", "F", "I") }, listOf(1))
        }
    }
}

private fun MethodReference.isButton(modifier: String) = returnType == "V" &&
    parameterTypes.map(CharSequence::toString).let { it.size == 9 && it[0] == modifier && it[1] == STRING && it[2] == "I" && it[3] == "J" && it[4] == "J" }
