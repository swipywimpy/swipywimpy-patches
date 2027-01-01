package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val EXTENSION = "Lapp/m3e/extension/CoverCards;"
private const val GENRE_PAGE = "Lcom/apple/android/music/profiles/CuratorLabelFragment;"
private const val NEW_PAGE = "Lcom/apple/android/music/newtab/NewTabFragment;"

/** The covers on the New and Radio pages, which start below the headings and have a rounded touch area. */
internal val coverCardsPatch: Patch = bytecodePatch {
    dependsOn(screenPatch, pinsCardPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ coverCardsPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier

        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        // Every page has a class that draws the items of its lists: item(modifier, index, list, layout, hasDivider, ...).
        fun Method.isItem() = parameters().let {
            it.size == 11 && it[0] == modifier && it[1] == "I" && it[2] == "Ljava/util/List;" && it[4] == "Z" && it[10] == "I"
        }
        fun ClassDef.item() = methods.firstOrNull { it.isItem() && !AccessFlags.ABSTRACT.isSet(it.accessFlags) }
        fun Method.draws() = code().mapNotNull { it.call() }.filter { it.returnType == "V" && it.types().firstOrNull() == modifier }

        val newPage = classDefBy(NEW_PAGE).methods.filter { it.name == "<init>" }.flatMap { it.code() }
            .filter { it.opcode == Opcode.NEW_INSTANCE }.map { ((it as ReferenceInstruction).reference as TypeReference).type }
            .firstNotNullOfOrNull { type -> classDefByOrNull { it.type == type }?.takeIf { it.item() != null } } ?: fail("New page")
        val base = newPage.superclass!!
        // Radio is the one that shows when a program is on.
        fun MethodReference.isProgram() = types().count { it == "Ljava/util/Date;" } == 2
        val radioPage = classDefByOrNull { type -> type.superclass == base && type.item()?.draws()?.any { it.isProgram() } == true }
            ?: fail("Radio page")

        // Pages that open from Search, such as a genre.
        val genrePage = classDefBy(GENRE_PAGE).fields.firstNotNullOfOrNull { field ->
            classDefByOrNull { it.type == field.type }?.takeIf { it.superclass == base && it.item() != null }
        } ?: fail("genre page")

        fun MethodReference.isCover() = "Landroid/graphics/Bitmap;" in types() && types().size > 15
        val cover = classDefBy(base).item()?.draws()?.firstOrNull { it.isCover() } ?: fail("cover")
        val types = cover.types()
        val composer = types.indices.first { types[it].startsWith("L") && types.drop(it + 1).all { type -> type == "I" } }

        // The number of a track in a chart comes first, and the title after it.
        val title = types.indexOf("Ljava/lang/Integer;") + 1

        val round = names.findStatic("corner", names.roundedShape, listOf("F"))
        val empty = classDefByOrNull { type ->
            type.interfaces == listOf(modifier) && type.staticFields.singleOrNull()?.type == type.type &&
                type.methods.any { it.parameters() == listOf(modifier) && it.returnType == modifier } && type.instanceFields.none()
        } ?: fail("empty modifier")
        val then = classDefBy(modifier).methods.single { it.parameters() == listOf(modifier) && it.returnType == modifier }.name

        // The app makes the items clickable, but without any feedback. The Material ripple is only used elsewhere.
        fun MethodReference.isClickable() = returnType == modifier && types().let { it.size == 9 && it[0] == modifier && it[3] == "Z" && it[8] == "I" }
        val clickable = classDefBy(base).item()!!.code().firstNotNullOfOrNull { it.call()?.takeIf { call -> call.isClickable() } } ?: fail("touch area")
        val (source, ripple) = clickable.types().let { it[1] to it[2] }
        val makeRipple = names.findStatic("ripple", ripple, listOf("F", "I", "J", "Z"))
        val feedback = classDefBy(clickable.definingClass).methods.first { it.name == clickable.name && it.parameters() == clickable.types() }
            .code().firstNotNullOfOrNull { it.call()?.takeIf { call -> call.returnType == modifier && call.types().let { t -> t.size == 3 && t[1] == source } } }
            ?: fail("touch feedback")

        mutableClassDefBy("Lapp/m3e/extension/StationsCard;").interfaces.add(drawFunction)
        val owner = mutableClassDefBy(base)
        owner.addStatic(
            "m3eTouch", modifier, clickable.types(), 9,
            """
                invoke-static { p1 }, $EXTENSION->setTouches(Ljava/lang/Object;)V
                invoke-static/range { p0 .. p8 }, $clickable
                move-result-object p0
                return-object p0
            """,
        )
        // The covers begin where the headings do. The corners of the touch area are those of the cover, 16dp. The touch feedback of the original
        // modifier has to be inside of the shape. Its state, in the number after the composer, is no longer known.
        owner.addStatic(
            "m3eCover", "V", types, types.size + 7,
            """
                invoke-static/range { p$title .. p$title }, $EXTENSION->isCard(Ljava/lang/String;)Z
                move-result v0
                if-eqz v0, :tile
                const v0, 0x41800000
                invoke-static { v0 }, $round
                move-result-object v0
                sget-object v1, ${empty.type}->${empty.staticFields.single().name}:${empty.type}
                const v2, ${TITLE_INSET.toRawBits()}
                const/4 v3, 0x0
                invoke-static { v1, v2, v3 }, ${names.offset}
                move-result-object v1
                invoke-static { v1, v0 }, ${names.clip}
                move-result-object v1
                move-object/from16 v2, p0
                invoke-interface { v1, v2 }, $modifier->$then($modifier)$modifier
                move-result-object v1
                invoke-static { }, $EXTENSION->getTouches()Ljava/lang/Object;
                move-result-object v0
                if-eqz v0, :space
                check-cast v0, $source
                const/4 v2, 0x0
                const/4 v3, 0x7
                const-wide/16 v4, 0x0
                const/4 v6, 0x0
                invoke-static/range { v2 .. v6 }, $makeRipple
                move-result-object v2
                invoke-static { v1, v0, v2 }, $feedback
                move-result-object v1
                :space
                const/4 v2, 0x0
                const v3, 0x41200000
                invoke-static { v1, v2, v2, v2, v3 }, ${names.padding(4)}
                move-result-object v1
                :space_done
                move-object/from16 p0, v1
                move/from16 v0, p${composer + 1}
                and-int/lit8 v0, v0, -0xf
                move/from16 p${composer + 1}, v0
                goto :draw
                :tile
                invoke-static/range { p$title .. p$title }, $EXTENSION->isTile(Ljava/lang/String;)Z
                move-result v0
                if-eqz v0, :draw
                invoke-static { }, $EXTENSION->tileShift()F
                move-result v2
                invoke-static { }, $EXTENSION->tileShiftDown()F
                move-result v3
                move-object/from16 v1, p0
                invoke-static { v1, v2, v3 }, ${names.offset}
                move-result-object v1
                const/4 v3, 0x0
                invoke-static { }, $EXTENSION->tileCard()Ljava/lang/Object;
                move-result-object v2
                if-eqz v2, :card_done
                check-cast v2, $drawFunction
                invoke-static { v1, v2 }, $drawBehind
                move-result-object v1
                :card_done
                invoke-static { }, $EXTENSION->tileEnd()F
                move-result v2
                invoke-static { }, $EXTENSION->tileBottom()F
                move-result v4
                invoke-static { v1, v3, v3, v2, v4 }, ${names.padding(4)}
                move-result-object v1
                goto :space_done
                :draw
                invoke-static/range { p0 .. p${types.size - 1} }, $cover
                return-void
            """,
        )
        owner.addStatic(
            "m3eItem", "V", listOf("Ljava/lang/Object;", modifier, "I", "Ljava/util/List;"), 5,
            """
                instance-of v0, p0, ${radioPage.type}
                invoke-static { p2, p3, v0 }, $EXTENSION->setIndex(ILjava/util/List;Z)V
                return-void
            """,
        )
        owner.addStatic(
            "m3ePage", "V", listOf("Ljava/lang/Object;"), 2,
            """
                instance-of v0, p0, ${newPage.type}
                if-nez v0, :set
                instance-of v0, p0, ${radioPage.type}
                if-nez v0, :set
                instance-of v0, p0, ${genrePage.type}
                :set
                invoke-static { p0, v0 }, $EXTENSION->setOwner(Ljava/lang/Object;Z)V
                return-void
            """,
        )
        // Lists with different kinds of contents are drawn by a class that all pages have in common.
        val anyPage = classDefBy(classDefBy(NEW_PAGE).superclass!!)
        val mixedField = anyPage.fields.firstOrNull { it.name == "mixedContentLockupFactory" } ?: fail("mixed contents")
        lateinit var mixed: String
        mutableClassDefBy(anyPage.type).methods.first { it.name == "<init>" }.let { setup ->
            val code = setup.code()
            val at = code.indexOfFirst { it.opcode == Opcode.IPUT_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).name == mixedField.name }
            mixed = ((code.take(at).last { it.opcode == Opcode.NEW_INSTANCE } as ReferenceInstruction).reference as TypeReference).type
            val put = code[at] as TwoRegisterInstruction
            setup.addInstructions(at + 1, "invoke-static { v${put.registerB}, v${put.registerA} }, $EXTENSION->addPage(Ljava/lang/Object;Ljava/lang/Object;)V")
        }

        val large = listOf(
            newPage.item()!!.draws().first { !it.isCover() && it.definingClass != base },
            radioPage.item()!!.draws().first { it.isProgram() },
        )

        // The contents of a program: its picture, and a box below it with the text. That becomes a pill inside of the picture.
        val program = classDefBy(large[1].definingClass).methods.first { it.name == large[1].name && it.parameters() == large[1].types() }.code()
            .filter { it.opcode == Opcode.NEW_INSTANCE }.map { ((it as ReferenceInstruction).reference as TypeReference).type }
            .single { type -> classDefByOrNull { it.type == type }?.methods?.any { it.name == "invoke" && " \u2022 " in it.strings() } == true }
        val programClass = mutableClassDefBy(program)
        val contents = programClass.methods.first { it.name == "invoke" && " \u2022 " in it.strings() }
        val inside = contents.code()
        // size(modifier, least height, most height, left out)
        val boxAt = inside.indexOfFirst { it.call()?.let { call -> call.returnType == modifier && call.types() == listOf(modifier, "F", "F", "I") } == true }
        if (boxAt == -1) fail("box with the text of a program")
        val sizeCall = inside[boxAt].call()!!
        fun MethodReference.isElement() = name == "<init>" && types().let { it.size == 6 && it.take(5) == listOf("F", "F", "F", "F", "Z") }
        val sizing = classDefBy(sizeCall.definingClass).methods.firstOrNull { it.parameters() == listOf(modifier, "F") && it.code().any { code -> code.call()?.isElement() == true } }
            ?.code() ?: fail("size of a program")
        val element = sizing.firstNotNullOf { it.call()?.takeIf { call -> call.isElement() } }
        val inspector = sizing.first { it.opcode == Opcode.SGET_OBJECT }.let { (it as ReferenceInstruction).reference as FieldReference }
        // The last two texts are its name and what it is about.
        val (programName, about) = inside.filter { it.opcode == Opcode.IGET_OBJECT }.map { (it as ReferenceInstruction).reference as FieldReference }
            .filter { it.definingClass == program && it.type == "Ljava/lang/String;" }.takeLast(2)
        programClass.addStatic(
            "m3ePill", modifier, listOf(modifier, program), 10,
            """
                sget-object v6, $inspector
                new-instance v0, ${element.definingClass}
                const v1, 0x7fc00000
                const/4 v2, 0x0
                move v3, v1
                const/4 v4, 0x0
                const/4 v5, 0x1
                invoke-direct/range { v0 .. v6 }, $element
                invoke-interface { p0, v0 }, $modifier->$then($modifier)$modifier
                move-result-object p0
                iget-object v0, p1, $programName
                iget-object v2, p1, $about
                invoke-static { v0, v2 }, Lapp/m3e/extension/ProgramCard;->height(Ljava/lang/String;Ljava/lang/String;)F
                move-result v2
                new-instance v0, ${element.definingClass}
                move v4, v2
                const/4 v5, 0x0
                invoke-direct/range { v0 .. v6 }, $element
                invoke-interface { p0, v0 }, $modifier->$then($modifier)$modifier
                move-result-object p0
                invoke-static { v2 }, Lapp/m3e/extension/ProgramCard;->up(F)F
                move-result v1
                const/4 v0, 0x0
                invoke-static { p0, v0, v1 }, ${names.offset}
                move-result-object p0
                const/high16 v1, 0x41400000
                invoke-static { p0, v1, v0, v1, v0 }, ${names.padding(4)}
                move-result-object p0
                const/high16 v0, 0x42c80000
                invoke-static { v0 }, $round
                move-result-object v0
                invoke-static { p0, v0 }, ${names.clip}
                move-result-object p0
                return-object p0
            """,
        )
        // Changes the number that a register gets before an instruction.
        fun number(register: Int, before: Int, old: Int, new: Int) {
            val at = (before downTo 0).first { (inside[it] as? OneRegisterInstruction)?.registerA == register && inside[it] is NarrowLiteralInstruction }
            if ((inside[at] as NarrowLiteralInstruction).narrowLiteral != old) fail("number in a program")
            contents.replaceInstruction(at, if (inside[at].opcode == Opcode.CONST_HIGH16) "const/high16 v$register, $new" else "const/16 v$register, $new")
        }
        // Less space around the text, and more at the round ends: padding(modifier, start, top, end, bottom, left out), and (modifier, sides, ...).
        val around = (boxAt until inside.size).first { inside[it].call()?.let { call -> call.returnType == modifier && call.types() == listOf(modifier, "F", "F", "F", "F", "I") } == true }
        val firstSide = (inside[around] as RegisterRangeInstruction).startRegister
        number(firstSide + 2, around, 14f.toRawBits(), 10f.toRawBits())
        number(firstSide + 4, around, 15f.toRawBits(), 10f.toRawBits())
        val sides = (around + 1 until inside.size).first { inside[it].call()?.let { call -> call.returnType == modifier && call.types() == listOf(modifier, "F", "F", "I") } == true }
        number((inside[sides] as FiveRegisterInstruction).registerD, sides, 16f.toRawBits(), 24f.toRawBits())
        // What it is about has one line instead of two.
        val last = inside.indices.last { inside[it].call()?.let { call -> call.returnType == "V" && call.types().size > 15 && call.types()[0] == "Ljava/lang/String;" } == true }
        val firstText = (inside[last] as RegisterRangeInstruction).startRegister
        val textTypes = inside[last].call()!!.types()
        // text(..., overflow, wraps, most lines, least lines, ...)
        val lines = textTypes.indices.single { textTypes.drop(it).take(4) == listOf("I", "Z", "I", "I") }
        val linesAt = firstText + textTypes.take(lines + 2).sumOf { if (it == "J" || it == "D") 2.toInt() else 1 }
        number(linesAt, last, 2, 1)
        number(linesAt + 1, last, 2, 1)
        val box = inside[boxAt] as FiveRegisterInstruction
        // The only register that still has the object itself is the first one it was copied to.
        val self = (inside[0] as TwoRegisterInstruction).registerA
        contents.replaceInstruction(boxAt, "invoke-static { v${box.registerC}, v$self }, $program->m3ePill($modifier$program)$modifier")

        // The titles of the large cards at the top of a page were just cut off. All others end with "…".
        fun MethodReference.isWritten() = returnType == "V" && types().let { it.size > 15 && it[0] == "Ljava/lang/String;" && it[1] == modifier }
        fun Method.isTopCard() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 13 && it[0] == modifier && it.subList(1, 6).all { type -> type == "Ljava/lang/String;" } && it[7] == "Ljava/lang/String;" && it[6] == it[8]
        } && code().count { it.call()?.isWritten() == true } == 3
        val top = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isTopCard() } } ?: fail("cards at the top")).type).methods.first { it.isTopCard() }
        val topCode = top.code()
        val titleAt = topCode.indices.filter { topCode[it].call()?.isWritten() == true }[1]
        val titleStart = (topCode[titleAt] as RegisterRangeInstruction).startRegister
        val written = topCode[titleAt].call()!!.types()
        fun place(index: Int) = titleStart + written.take(index).sumOf { if (it == "J" || it == "D") 2.toInt() else 1 }
        val ending = written.indices.single { written.drop(it).take(4) == listOf("I", "Z", "I", "I") }
        // The last number tells which of the others are left out.
        val leftOut = place(written.size - 1)
        val maskAt = (titleAt downTo 0).first { (topCode[it] as? OneRegisterInstruction)?.registerA == leftOut && topCode[it] is NarrowLiteralInstruction }
        // Its bits can be further along than the parameters, as an unused parameter was removed. The most lines are given, two after the ending.
        val mask = (topCode[maskAt] as NarrowLiteralInstruction).narrowLiteral
        val bit = (ending + 2..ending + 4).firstOrNull { mask and (1 shl it) == 0 }?.minus(2) ?: fail("lines of a title")
        top.replaceInstruction(maskAt, "const v$leftOut, ${mask and (1 shl bit).inv()}")
        top.addInstructions(titleAt, "const/16 v${place(ending)}, 0x2")

        val genreItem = classDefBy(genrePage.type).methods.filter { it.isItem() }
        // The round pictures of artists: picture(modifier, name, ..., color, shape, ...).
        val roundPicture = classDefBy(base).methods.filter { it.isItem() }.flatMap { it.draws() }.distinctBy { it.toString() }.singleOrNull { card ->
            card.types().let { it.size == 16 && it[0] == modifier && it.subList(1, 4).all { type -> type == "Ljava/lang/String;" } && it[5] == "Z" && it[7] == "I" && it[8] == "Z" }
        } ?: fail("pictures of artists")
        val shifted = large + roundPicture + (genreItem.flatMap { it.draws() }.firstOrNull { card ->
            // The only thing that the other pages do not have.
            card.definingClass != genrePage.type && card.definingClass != base &&
                classDefBy(base).item()!!.draws().none { it.definingClass == card.definingClass }
        } ?: fail("card of genres"))
        // They begin where the headings do as well.
        shifted.forEachIndexed { number, card ->
            val all = card.types()
            val size = all.sumOf { if (it == "J" || it == "D") 2.toInt() else 1 }
            val state = size - all.takeLastWhile { it == "I" }.size
            owner.addStatic(
                "m3eLarge$number", "V", all, size + 3,
                """
                    move-object/from16 v0, p0
                    const v1, ${TITLE_INSET.toRawBits()}
                    const/4 v2, 0x0
                    invoke-static { v0, v1, v2 }, ${names.offset}
                    move-result-object v0
                    move-object/from16 p0, v0
                    move/from16 v0, p$state
                    and-int/lit8 v0, v0, -0xf
                    move/from16 p$state, v0
                    invoke-static/range { p0 .. p${size - 1} }, $card
                    return-void
                """,
            )
        }

        val drawing = listOf(base, newPage.type, radioPage.type, genrePage.type, mixed).flatMap { type ->
            mutableClassDefBy(type).methods.filter { method ->
                !AccessFlags.STATIC.isSet(method.accessFlags) && (method.isItem() || type == mixed) && method.code().any { it.call()?.let { call -> call.isCover() || shifted.any { card -> card.definingClass == call.definingClass } } == true }
            }
        }
        drawing.forEach { item ->
            item.code().withIndex().filter { (_, it) -> it.call()?.isCover() == true }.forEach { (at, call) ->
                val first = (call as RegisterRangeInstruction).startRegister
                item.replaceInstruction(
                    at, "invoke-static/range { v$first .. v${first + types.size - 1} }, $base->m3eCover(${types.joinToString("")})V",
                )
            }
            item.code().withIndex().filter { (_, it) -> it.call()?.isClickable() == true }.forEach { (at, call) ->
                val first = (call as RegisterRangeInstruction).startRegister
                item.replaceInstruction(
                    at, "invoke-static/range { v$first .. v${first + 8} }, $base->m3eTouch(${clickable.types().joinToString("")})$modifier",
                )
            }
            shifted.forEachIndexed { number, card ->
                item.code().withIndex().filter { (_, it) -> it.call()?.let { call -> call.definingClass == card.definingClass && call.name == card.name && call.types() == card.types() } == true }.forEach { (at, call) ->
                    val first = (call as RegisterRangeInstruction).startRegister
                    item.replaceInstruction(
                        at, "invoke-static/range { v$first .. v${first + card.types().sumOf { if (it == "J" || it == "D") 2.toInt() else 1 } - 1} }, $base->m3eLarge$number(${card.types().joinToString("")})V",
                    )
                }
            }
            if (item.isItem()) item.addInstructions(0, "invoke-static/range { p0 .. p3 }, $base->m3eItem(Ljava/lang/Object;${modifier}ILjava/util/List;)V")
            item.addInstructions(0, "invoke-static/range { p0 .. p0 }, $base->m3ePage(Ljava/lang/Object;)V")
        }

        // The cover has the corners of its touch area. With smaller ones, the touch area only cut off the upper two.
        val corners = "app/m3e/extension/CoverCards"
        owner.addStatic(
            "m3eCorners", names.roundedShape, listOf(names.roundedShape), 3,
            """
                invoke-static { }, L$corners;->hasTitle()Z
                move-result v0
                if-eqz v0, :same
                const v0, 0x41800000
                invoke-static { v0 }, $round
                move-result-object p0
                :same
                return-object p0
            """,
        )
        mutableClassDefBy(cover.definingClass).methods.first { it.name == cover.name && it.parameters() == types }.let { method ->
            val at = method.code().indices.singleOrNull {
                method.code()[it].opcode == Opcode.IGET_OBJECT && ((method.code()[it] as ReferenceInstruction).reference as FieldReference).type == names.roundedShape
            } ?: fail("shape of covers")
            val shape = (method.code()[at] as TwoRegisterInstruction).registerA
            method.addInstructions(
                at + 1,
                "invoke-static/range { v$shape .. v$shape }, $base->m3eCorners(${names.roundedShape})${names.roundedShape}\nmove-result-object v$shape",
            )
            method.addInstructions(0, "invoke-static/range { p$title .. p$title }, $EXTENSION->setTitle(Ljava/lang/String;)V")
        }

        // Behind every picture is a card in the color of its placeholder. It was seen as a thin line around the corners. The
        // picture shows the same color itself until it is loaded.
        fun Method.isPicture() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 17 && it[0] == modifier && it[1] == "Ljava/lang/String;" && it[2] == "Landroid/graphics/Bitmap;" && it[3] == "F" && it[4] == names.shape
        }
        val picture = classDefByOrNull { type -> type.methods.any { it.isPicture() } } ?: fail("pictures")
        mutableClassDefBy(picture.type).methods.first { it.isPicture() }.let { method ->
            val at = method.code().indices.singleOrNull {
                method.code()[it].call()?.types()?.let { t -> t.size == 5 && t[0] == "J" && t[1] == "J" && t[3] == "I" && t[4] == "I" } == true
            } ?: fail("color behind pictures")
            method.addInstructions(at, "const-wide/16 v${(method.code()[at] as RegisterRangeInstruction).startRegister}, 0x0")
        }

        // Some covers of playlists have a light line in the first and last row of the picture itself. Pictures are a bit larger than
        // their frame, which cuts it off.
        fun Method.isScale() = AccessFlags.STATIC.isSet(accessFlags) && returnType == modifier && parameters() == listOf(modifier, "F", "F") &&
            code().let { code -> code.count { it.opcode == Opcode.CMPG_FLOAT } == 2 && code.count { it.opcode == Opcode.RETURN_OBJECT } == 2 && code.count { it.call() != null } == 1 }
        val scales = mutableListOf<String>()
        classDefByOrNull { type -> type.methods.filter { it.isScale() }.forEach { scales += "${type.type}->${it.name}(${modifier}FF)$modifier" }; false }
        if (scales.size != 1) fail("scale of pictures ($scales)")
        owner.addStatic(
            "m3ePicture", modifier, listOf(modifier), 2,
            """
                const v0, ${1.012f.toRawBits()}
                invoke-static { p0, v0, v0 }, ${scales.single()}
                move-result-object p0
                return-object p0
            """,
        )
        fun Method.isRecent() = returnType == "V" && parameters().let {
            it.firstOrNull() == "Lcom/apple/android/music/mediaapi/models/MediaEntity;" && it.getOrNull(1) == "I" && it.getOrNull(2)?.endsWith("/LibraryViewModel;") == true
        }
        fun MethodReference.isLoader() = returnType == "V" && types().let { it.size > 15 && it[0] == modifier && it[1] == "Ljava/lang/Float;" && "Landroid/graphics/drawable/ColorDrawable;" in it }
        val recent = classDefByOrNull { type -> type.methods.any { it.isRecent() } } ?: fail("covers in the library")
        listOf(picture.methods.first { it.isPicture() }, recent.methods.first { it.isRecent() }).forEach { method ->
            val inside = method.code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { ((it as ReferenceInstruction).reference as TypeReference).type }.distinct()
                .filter { name -> classDefByOrNull { it.type == name }?.methods?.any { it.name == "invoke" && it.code().any { code -> code.call()?.isLoader() == true } } == true }
            if (inside.size != 1) fail("loading of pictures ($inside)")
            mutableClassDefBy(inside.single()).methods.first { it.name == "invoke" && it.code().any { code -> code.call()?.isLoader() == true } }.let { load ->
                load.code().withIndex().filter { (_, it) -> it.call()?.isLoader() == true }.reversed().forEach { (at, call) ->
                    val first = (call as RegisterRangeInstruction).startRegister
                    load.addInstructions(at, "invoke-static/range { v$first .. v$first }, $base->m3ePicture($modifier)$modifier\nmove-result-object v$first")
                }
            }
        }

        // The large cards at the top, with the same "large" shape of Material 3 as the covers.
        (shifted - roundPicture).forEach { card ->
            val method = mutableClassDefBy(card.definingClass).methods.first { it.name == card.name && it.parameters() == card.types() }
            val at = method.code().indexOfLast {
                it.opcode == Opcode.IGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).type == names.roundedShape
            }
            if (at == -1) fail("shape of large cards")
            val register = (method.code()[at] as TwoRegisterInstruction).registerA
            method.addInstructions(
                at + 1,
                """
                    const v$register, 0x41800000
                    invoke-static/range { v$register .. v$register }, $round
                    move-result-object v$register
                """,
            )
        }
    }
}
