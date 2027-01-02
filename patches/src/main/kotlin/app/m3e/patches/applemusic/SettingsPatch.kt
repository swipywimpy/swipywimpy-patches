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

private const val LOOK = "Lapp/m3e/extension/SettingsLook;"
private const val CHECK = "Lapp/m3e/extension/SwitchCheck;"
private const val GROUP = "Lcom/apple/android/music/settings2/model/b\$a;"
private const val SUBSCRIPTION = "Lcom/apple/android/music/settings2/fragment/AccountSettingsSubscriptionFragment;"
private const val CHOICE_PAGE = "Lcom/apple/android/music/settings2/fragment/ListPreferenceFragment;"

/**
 * The app has Google's Material components, but gives them other colors, sizes and shapes. This gives them their own
 * back, and builds what is missing: segmented lists, large titles and section headers.
 */
internal val settingsPatch: Patch = bytecodePatch {
    dependsOn(rowLayoutPatch, colorRolesPatch, pinsCardPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ settingsPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        val background = names.findStatic("background", modifier, listOf(modifier, "J", names.shape))
        val corners = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))
        val corner = names.findStatic("corner", names.roundedShape, listOf("F"))

        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() =
            (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Method.calls() = code().mapNotNull { it.call() }
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun Method.at(what: String, from: Int = 0, matches: (MethodReference) -> Boolean): Int {
            val code = code()
            return (from until code.size).firstOrNull { code[it].call()?.let(matches) == true } ?: fail(what)
        }
        fun Method.result(at: Int) = (code()[at + 1] as OneRegisterInstruction).registerA
        fun find(what: String, matches: (ClassDef) -> Boolean) = classDefByOrNull(matches) ?: fail(what)
        fun withString(what: String, text: String) =
            find(what) { type -> !type.type.startsWith("Lcom/") && type.methods.any { text in it.strings() } }
        fun edit(type: ClassDef, matches: (Method) -> Boolean) = mutableClassDefBy(type.type).methods.first(matches)

        /** Replaces colors that a call gets, by their place among its parameters. */
        fun MutableMethod.recolor(at: Int, vararg roles: Pair<Int, String>) {
            val instruction = code()[at]
            val types = instruction.call()!!.types()
            val static = instruction.opcode == Opcode.INVOKE_STATIC_RANGE
            val start = (instruction as RegisterRangeInstruction).startRegister + if (static) 0 else 1
            addInstructions(
                at,
                roles.joinToString("\n") { (index, role) ->
                    val register = start + types.take(index).sumOf { if (it == "J" || it == "D") 2 else 1.toInt() }
                    "invoke-static { }, $LOOK->$role()J\nmove-result-wide v$register"
                },
            )
        }

        // Section headers: in the accent color, in the case they were written in.
        val header = withString("section header", "preference_category_")
        val headerDraw = edit(header) { "preference_category_" in it.strings() }
        val textAt = headerDraw.at("text") { it.returnType == "V" && it.types().size == 21 && it.types()[1] == modifier }
        val text = headerDraw.code()[textAt].call()!!
        val weight = text.types()[5]
        val textStyle = text.types()[16]
        val composer = text.types()[17]
        val styleAt = headerDraw.at("text style") { it.returnType == textStyle }
        val headerCode = headerDraw.code()
        val style = headerCode[styleAt].call()!!
        val styleField = (styleAt downTo 0).map { headerCode[it] }.first { it.opcode == Opcode.IGET_OBJECT }
            .let { (it as ReferenceInstruction).reference as FieldReference }
        val readAt = (styleAt downTo 0).first {
            headerCode[it].opcode == Opcode.INVOKE_INTERFACE && headerCode[it].call()!!.returnType == "Ljava/lang/Object;"
        }
        val read = headerCode[readAt].call()!!
        val styles = (readAt downTo 0).map { headerCode[it] }.first { it.opcode == Opcode.SGET_OBJECT }
            .let { (it as ReferenceInstruction).reference as FieldReference }

        // The page that all of these are on, and its small title, which has the bold style that is used here.
        val rows = find("list rows") { type ->
            type.fields.any { it.type == GROUP } && type.methods.any { m -> m.calls().any { it.toString() == names.clip } }
        }
        val page = find("page") { type -> type.methods.any { m -> m.calls().any { it.definingClass == rows.type && it.name == "<init>" } } }
        val titleType = page.methods.flatMap { it.calls() }
            .firstOrNull { it.name == "<init>" && it.types() == listOf("Ljava/lang/String;", "Ljava/util/List;") }?.definingClass ?: fail("title")
        fun MethodReference.isTitle() = types() == listOf("Ljava/lang/String;", "I", composer, "I", "I")
        val drawTitle = mutableClassDefBy(titleType).methods.first { m -> m.calls().any { it.isTitle() } }
        val smallTitle = drawTitle.calls().first { it.isTitle() }
        val boldField = find("small title") { it.type == smallTitle.definingClass }.methods.first { it.name == smallTitle.name && it.parameters() == smallTitle.types() }
            .code().filter { it.opcode == Opcode.IGET_OBJECT }.map { (it as ReferenceInstruction).reference as FieldReference }
            .firstOrNull { it.definingClass == styleField.definingClass && it.type == styleField.type } ?: fail("bold style")

        // Draws text with a size, a weight and a line height. The last number has a bit for each
        // parameter that is left out, and one more after the color, for a parameter that the app does not have.
        mutableClassDefBy(header.type).addStatic(
            "m3eText", "V", listOf("Ljava/lang/String;", modifier, "J", "J", "J", "I", composer), 35,
            """
                sget-object v0, $styles
                move-object/from16 v1, p9
                invoke-interface { v1, v0 }, $composer->${read.name}(${read.types().joinToString("")})Ljava/lang/Object;
                move-result-object v0
                check-cast v0, ${styleField.definingClass}
                iget-object v0, v0, $boldField
                invoke-virtual { v0, v1 }, ${style.definingClass}->${style.name}($composer)$textStyle
                move-result-object v20
                move-object/from16 v21, p9
                new-instance v7, $weight
                move/from16 v0, p8
                invoke-direct { v7, v0 }, $weight-><init>(I)V
                move-object/from16 v0, p0
                move-object/from16 v1, p1
                move-wide/from16 v2, p2
                move-wide/from16 v4, p4
                const/4 v6, 0x0
                const/4 v8, 0x0
                const-wide/16 v9, 0x0
                const/4 v11, 0x0
                const/4 v12, 0x0
                move-wide/from16 v13, p6
                const/4 v15, 0x0
                const/16 v16, 0x0
                const/16 v17, 0x0
                const/16 v18, 0x0
                const/16 v19, 0x0
                const/16 v22, 0x0
                const/16 v23, 0x0
                const v24, 0x1f7a8
                invoke-static/range { v0 .. v24 }, $text
                return-void
            """,
        )
        val drawText = "${header.type}->m3eText(Ljava/lang/String;${modifier}JJJI$composer)V"
        fun MutableMethod.emphasizeHeader() {
            val textAt = at("text") { it.toString() == text.toString() }
            val first = (code()[textAt] as RegisterRangeInstruction).startRegister
            // Text, modifier, color (2), size (2), line height (2), weight, composer: the ones after the modifier are free.
            replaceInstruction(textAt, "invoke-static/range { v$first .. v${first + 9} }, $drawText")
            addInstructions(
                textAt,
                """
                    move-object/from16 v${first + 9}, v${first + 21}
                    invoke-static { }, $LOOK->primary()J
                    move-result-wide v${first + 2}
                    const-wide v${first + 4}, 0x141600000L
                    const-wide v${first + 6}, 0x141a00000L
                    const/16 v${first + 8}, 0x258
                """,
            )
            // The first one only makes a tag for tests.
            val upper = code().indices.last {
                code()[it].call()?.let { c -> c.name == "toUpperCase" && c.definingClass == "Ljava/lang/String;" } == true
            }
            val original = (code()[upper] as FiveRegisterInstruction).registerC
            val shown = result(upper)
            replaceInstruction(upper + 1, "move-object/from16 v$shown, v$original")
            replaceInstruction(upper, "nop")
        }
        headerDraw.emphasizeHeader()

        // Lists: a rounded shape for each row with gaps in between, instead of divider lines.
        val segmentCode = """
            invoke-static { p1 }, $LOOK->topCorner(I)F
            move-result v0
            invoke-static { p1, p2 }, $LOOK->bottomCorner(ILjava/util/List;)F
            move-result v1
            const/4 v2, 0x0
            invoke-static { v0, v0, v1, v1, v2 }, $corners
            move-result-object v0
            const/4 v1, 0x0
            const v2, 0x3f800000
            invoke-static { p0, v1, v2 }, ${names.padding(2)}
            move-result-object p0
            invoke-static { p0, v0 }, ${names.clip}
            move-result-object p0
        """
        mutableClassDefBy(rows.type).addStatic(
            "m3eSegment", modifier, listOf(modifier, "I", "Ljava/util/List;"), 7, "$segmentCode\nreturn-object p0",
        )
        val segment = "${rows.type}->m3eSegment(${modifier}ILjava/util/List;)$modifier"
        val drawRow = edit(rows) { m -> m.calls().any { it.toString() == names.clip } }
        val clipAt = drawRow.at("row shape") { it.toString() == names.clip }
        val item = drawRow.code()[drawRow.at("row") { it.definingClass == "Ljava/util/List;" && it.name == "get" }] as FiveRegisterInstruction
        val rowAt = drawRow.at("row contents", clipAt) { it.returnType == "V" && it.types().getOrNull(3) == modifier }
        val last = (rowAt until rowAt + 4).first { drawRow.code()[it].opcode == Opcode.IF_NEZ }
        // As if every row was the last one, which has no divider.
        drawRow.addInstructions(last, "const/4 v${(drawRow.code()[last] as OneRegisterInstruction).registerA}, 0x1")
        val fillAt = drawRow.at("row color", clipAt) { it.toString() == background }
        drawRow.addInstructions(
            fillAt,
            """
                invoke-static { }, $LOOK->segment()J
                move-result-wide v${(drawRow.code()[fillAt] as FiveRegisterInstruction).registerD}
            """,
        )
        drawRow.replaceInstruction(
            clipAt,
            "invoke-static { v${(drawRow.code()[clipAt] as FiveRegisterInstruction).registerC}, v${item.registerD}, v${item.registerC} }, $segment",
        )

        // The title: large and at the start, below the back button.
        val title = mutableClassDefBy(titleType)
        val empty = headerCode.first { it.opcode == Opcode.SGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).type.startsWith(modifier.dropLast(1)) }
            .let { (it as ReferenceInstruction).reference as FieldReference }
        fun addTitle(name: String, top: Float) = title.addStatic(
            name, "V", listOf("Ljava/lang/String;", composer), 14,
            """
                sget-object v1, $empty
                const v0, 0x40800000
                const v2, ${top.toRawBits()}
                const/4 v3, 0x0
                const v4, 0x41400000
                invoke-static { v1, v0, v2, v3, v4 }, ${names.padding(4)}
                move-result-object v1
                move-object v0, p0
                invoke-static { }, $LOOK->onSurface()J
                move-result-wide v2
                const-wide v4, 0x142100000L
                const-wide v6, 0x142300000L
                const/16 v8, 0x258
                move-object v9, p1
                invoke-static/range { v0 .. v9 }, $drawText
                return-void
            """,
        )
        addTitle("m3eTitle", 68f)
        // For pages that already leave space for the back button.
        addTitle("m3eLowTitle", 4f)
        fun MutableMethod.enlargeTitle() {
            val at = at("title") { it.isTitle() }
            val start = (code()[at] as RegisterRangeInstruction).startRegister
            replaceInstruction(at, "invoke-static/range { v${start + 1} .. v${start + 2} }, $titleType->m3eTitle(Ljava/lang/String;$composer)V")
            // This register held a number that only the small title needs.
            addInstructions(at, "move-object/from16 v${start + 2}, v${start + 3}")
        }
        drawTitle.enlargeTitle()
        // Two pages have a title of their own.
        val settings = "Lcom/apple/android/music/settings2/fragment"
        mutableClassDefBy("$settings/DiagnosticsFragment;").methods.first { m -> m.calls().any { it.isTitle() } }.apply {
            enlargeTitle()
            // The text of this page starts where its title does, 4dp further in.
            title.addStatic(
                "m3eTextSide", modifier, emptyList(), 5,
                """
                    sget-object v0, $empty
                    const v1, 0x40800000
                    const/4 v2, 0x0
                    move v3, v1
                    move v4, v2
                    invoke-static { v0, v1, v2, v3, v4 }, ${names.padding(4)}
                    move-result-object v0
                    return-object v0
                """,
            )
            val text = at("text of a page") { it.returnType == "V" && it.types().let { all -> all.size == 18 && all[1] == modifier && all[2] == "J" && all.takeLast(3) == listOf("I", "I", "I") } }
            val first = (code()[text] as RegisterRangeInstruction).startRegister
            val mask = (text downTo 0).first { code()[it].let { line -> line is NarrowLiteralInstruction && (line as OneRegisterInstruction).registerA == first + 21 } }
            addInstructions(text, "invoke-static { }, $titleType->m3eTextSide()$modifier\nmove-result-object v${first + 1}\nconst v${first + 21}, ${(code()[mask] as NarrowLiteralInstruction).narrowLiteral and 2.inv()}")
        }
        fun created(type: ClassDef) = type.methods.flatMap { it.calls() }.filter { it.name == "<init>" && it.definingClass != type.type }
            .map { it.definingClass }.distinct().mapNotNull { name -> classDefByOrNull { it.type == name } }
        created(find("quality page") { it.type == "$settings/AudioQualityOptionsSettingsFragment;" }).flatMap(::created)
            .firstOrNull { type -> type.methods.any { m -> m.calls().any { it.isTitle() } } }
            ?.let { type -> mutableClassDefBy(type.type).methods.first { m -> m.calls().any { it.isTitle() } }.enlargeTitle() }
            ?: fail("quality title")


        // The page of a subscription, which is not a list of settings but looks like one.
        fun created(method: Method) = method.code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }
        fun Method.fields(opcode: Opcode) = code().filter { it.opcode == opcode }.map { (it as ReferenceInstruction).reference as FieldReference }
        fun invokes(type: String) = classDefByOrNull { it.type == type }?.methods?.filter { it.name == "invoke" }.orEmpty()
        val drawSubscription = find("subscription page") { it.type == SUBSCRIPTION }.methods.first { it.name == "PageContent" }
        val parts = created(drawSubscription).firstNotNullOfOrNull { type -> invokes(type).firstOrNull { m -> m.fields(Opcode.SGET_OBJECT).isNotEmpty() && created(m).size > 3 } }
            ?: fail("parts of the subscription page")
        // Its title is kept in a field of another class.
        val titleField = parts.fields(Opcode.SGET_OBJECT).first()
        val setup = find("titles") { it.type == titleField.definingClass }.methods.first { it.name == "<clinit>" }.code()
        val titlePut = setup.indexOfFirst { it.opcode == Opcode.SPUT_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).name == titleField.name }
        val titlePart = setup.take(titlePut).filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }.last { it != titleField.type }
        mutableClassDefBy(titlePart).methods.first { m -> m.name == "invoke" && m.calls().any { it.isTitle() } }.enlargeTitle()

        val subscription = mutableClassDefBy(SUBSCRIPTION.dropLast(1) + "Kt;")
        subscription.methods.first { "preference_category_" in it.strings() }.emphasizeHeader()
        fun Method.widthAt(what: String) = at(what) { it.returnType == modifier && it.types() == listOf(modifier, "F") }

        // offer(offer, has a choice, on click, composer, changed)
        val offer = subscription.methods.first { it.parameters().let { p -> p.size == 5 && p[1] == "Z" && p[3] == composer && p[4] == "I" } }
        val offerType = offer.parameters().first()
        val chosen = find("offer") { it.type == offerType }.fields.single { it.type == "Z" }
        subscription.addStatic(
            "m3eOffer", modifier, listOf(modifier, offerType), 7,
            """
                iget-boolean v4, p1, $offerType->${chosen.name}:Z
                const/4 v0, 0x1
                invoke-static { p1, v4, v0 }, $LOOK->offerCorner(Ljava/lang/Object;ZZ)F
                move-result v1
                const/4 v0, 0x0
                invoke-static { p1, v4, v0 }, $LOOK->offerCorner(Ljava/lang/Object;ZZ)F
                move-result v2
                invoke-static { v1, v1, v2, v2, v0 }, $corners
                move-result-object v3
                const/4 v1, 0x0
                const/high16 v2, 0x3f800000
                invoke-static { p0, v1, v2 }, ${names.padding(2)}
                move-result-object p0
                invoke-static { p0, v3 }, ${names.clip}
                move-result-object p0
                invoke-static { v4 }, $LOOK->offerColor(Z)J
                move-result-wide v0
                invoke-static { p0, v0, v1, v3 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        offer.recolor(offer.at("offer colors") { it.name == "<init>" && it.types() == listOf("J", "J", "J", "J") }, 0 to "primary", 1 to "onSurfaceVariant")
        val offerWidth = offer.widthAt("width of an offer")
        val offerRow = offer.result(offerWidth)
        // The offer was copied to a low register at the start.
        val offerCopy = (offer.code()[0] as TwoRegisterInstruction).registerA
        offer.addInstructions(
            offerWidth + 2,
            "invoke-static { v$offerRow, v$offerCopy }, ${subscription.type}->m3eOffer($modifier$offerType)$modifier\nmove-result-object v$offerRow",
        )

        // card(contents, composer, changed)
        val card = subscription.methods.first { m -> m.parameters().let { p -> p.size == 3 && p[1] == composer } && m.calls().any { it.toString() == background } }
        val cardFill = card.at("color of a card") { it.toString() == background }
        val contentsRegister = card.implementation!!.registerCount - 3
        card.addInstructions(
            cardFill,
            """
                invoke-static/range { v$contentsRegister .. v$contentsRegister }, $LOOK->card(Ljava/lang/Object;)J
                move-result-wide v${(card.code()[cardFill] as FiveRegisterInstruction).registerD}
            """,
        )
        val cardClip = card.at("shape of a card") { it.toString() == names.clip }
        fun MutableMethod.round(at: Int, radius: Float) {
            val shape = (code()[at] as FiveRegisterInstruction).registerD
            addInstructions(at, "const/high16 v$shape, ${radius.toRawBits()}\ninvoke-static { v$shape }, $corner\nmove-result-object v$shape")
        }
        card.round(cardClip, 20f)

        // The list of offers: each tells its place, and the lines between them go.
        val offerCall = "${offer.definingClass}->${offer.name}(${offer.parameters().joinToString("")})V"
        fun lineCall(call: MethodReference) = call.definingClass == subscription.type && call.types() == listOf(composer, "I") && call.returnType == "V"
        val offersType = find("list of offers") { type -> type.methods.any { m -> m.calls().any { it.toString() == offerCall } && m.name == "invoke" && m.calls().any { it.definingClass == "Ljava/util/Iterator;" } } }.type
        val offers = mutableClassDefBy(offersType).methods.first { m -> m.name == "invoke" && m.calls().any { it.toString() == offerCall } }
        val line = offers.at("line between offers") { lineCall(it) }
        offers.replaceInstruction(line, "nop")
        val offerAt = offers.at("offer") { it.toString() == offerCall }
        val countAt = offers.at("number of offers") { it.definingClass == "Ljava/util/List;" && it.name == "size" }
        val offerList = (offers.code()[countAt] as FiveRegisterInstruction).registerC
        // The number of the next one is counted right after an offer was read.
        val nextOffer = offers.at("next offer") { it.definingClass == "Ljava/util/Iterator;" && it.name == "next" }
        val offerIndex = (nextOffer until countAt).map { offers.code()[it] }.first { it.opcode == Opcode.ADD_INT_LIT8 }.let { (it as TwoRegisterInstruction).registerB }
        offers.addInstructions(
            offerAt,
            "invoke-static { v${(offers.code()[offerAt] as FiveRegisterInstruction).registerC}, v$offerIndex, v$offerList }, $LOOK->offer(Ljava/lang/Object;ILjava/util/List;)V",
        )
        val cardCall = "${card.definingClass}->${card.name}(${card.parameters().joinToString("")})V"
        created(parts).mapNotNull { type -> classDefByOrNull { it.type == type } }.filter { type -> type.methods.any { created(it).contains(offersType) } }
            .ifEmpty { fail("card of offers") }.forEach { type ->
                mutableClassDefBy(type.type).methods.filter { created(it).contains(offersType) }.forEach { method ->
                    val at = method.at("card") { it.toString() == cardCall }
                    method.addInstructions(at, "invoke-static { v${(method.code()[at] as FiveRegisterInstruction).registerC} }, $LOOK->split(Ljava/lang/Object;)V")
                }
            }

        // cancel(text, on click, composer, changed): plain text becomes a button, in a quieter color than the chosen offer.
        val cancel = subscription.methods.first { it.parameters().let { p -> p.size == 4 && p[0] == "Ljava/lang/String;" && p[2] == composer } }
        cancel.recolor(cancel.at("text of the button") { it.toString() == text.toString() }, 2 to "primary")
        val cancelClip = cancel.at("shape of the button") { it.toString() == names.clip }
        val cancelRow = cancel.result(cancelClip)
        subscription.addStatic(
            "m3eButton", modifier, listOf(modifier, names.shape), 4,
            """
                invoke-static { }, $LOOK->segment()J
                move-result-wide v0
                invoke-static { p0, v0, v1, p1 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        val cancelShape = (cancel.code()[cancelClip] as FiveRegisterInstruction).registerD
        cancel.addInstructions(
            cancelClip + 2,
            "invoke-static { v$cancelRow, v$cancelShape }, ${subscription.type}->m3eButton($modifier${names.shape})$modifier\nmove-result-object v$cancelRow",
        )
        cancel.round(cancelClip, 100f)

        // Switches. All of the app's own ones get their colors from the same place.
        val switchDraw = withString("switch", "preference_switch").methods.first { "preference_switch" in it.strings() }
        val switch = switchDraw.calls().first { it.types().take(3) == listOf("Z", drawFunction, modifier) }
        val switchColors = switchDraw.calls().first { it.types() == List(5) { "J" } + listOf(composer, "I") }
        val makeColors = edit(find("switch colors") { it.type == switchColors.definingClass }) { it.name == switchColors.name }
        makeColors.recolor(
            makeColors.at("switch colors") { it.name == "<init>" && it.types().size == 16 },
            0 to "onPrimary", 1 to "primary", 4 to "outline", 5 to "surfaceHighest", 6 to "outline",
        )
        mutableClassDefBy(CHECK).interfaces.add(drawFunction)
        val switchClass = mutableClassDefBy(switch.definingClass)
        val thumb = switchClass.methods.first { it.parameters().take(4) == listOf(modifier, "Z", "Z", switch.types()[4]) }
        switchClass.addStatic(
            "m3eCheck", modifier, listOf(modifier, "Z"), 3,
            """
                new-instance v0, $CHECK
                invoke-direct { v0, p1 }, $CHECK-><init>(Z)V
                invoke-static { p0, v0 }, $drawBehind
                move-result-object p0
                return-object p0
            """,
        )
        // The first background is the track, the second one is the thumb.
        val thumbAt = thumb.at("switch thumb", thumb.at("switch track") { it.toString() == background } + 1) { it.toString() == background }
        val thumbResult = thumb.result(thumbAt)
        val checkedRegister = thumb.implementation!!.registerCount - thumb.parameters().size + 1
        // This register is set again right after.
        val free = (thumb.code()[thumbAt + 2] as OneRegisterInstruction).registerA
        thumb.addInstructions(
            thumbAt + 2,
            """
                move/from16 v$free, v$checkedRegister
                invoke-static { v$thumbResult, v$free }, ${switch.definingClass}->m3eCheck(${modifier}Z)$modifier
                move-result-object v$thumbResult
            """,
        )

        // Choices, in lists of settings and on pages of their own.
        val radio = withString("choice", "preference_radio_button")
        val drawRadio = edit(radio) { "preference_radio_button" in it.strings() }
        fun MethodReference.isRadioColors() = name == "<init>" && types() == listOf("J", "J", "J", "J")
        drawRadio.recolor(drawRadio.at("choice colors") { it.isRadioColors() }, 0 to "primary", 1 to "onSurfaceVariant")

        val choiceTypes = listOf("Ljava/util/List;", "Ljava/io/Serializable;", drawFunction, composer, "I")
        val choices = find("list of choices") { type -> type.methods.any { it.parameters() == choiceTypes && it.returnType == "V" } }
        val drawChoices = edit(choices) { it.parameters() == choiceTypes }
        mutableClassDefBy(choices.type).addStatic(
            "m3eChoice", modifier, listOf(modifier, "I", "Ljava/util/List;"), 8,
            """
                add-int/lit8 p1, p1, -0x1
                invoke-static { p0, p1, p2 }, $segment
                move-result-object p0
                invoke-static { p1 }, $LOOK->topCorner(I)F
                move-result v0
                invoke-static { p1, p2 }, $LOOK->bottomCorner(ILjava/util/List;)F
                move-result v1
                const/4 v2, 0x0
                invoke-static { v0, v0, v1, v1, v2 }, $corners
                move-result-object v0
                invoke-static { }, $LOOK->segment()J
                move-result-wide v2
                invoke-static { p0, v2, v3, v0 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        mutableClassDefBy(choices.type).addStatic(
            "m3eInside", modifier, listOf(modifier), 3,
            """
                const v0, 0x41a00000
                const/4 v1, 0x0
                invoke-static { p0, v0, v1 }, ${names.padding(2)}
                move-result-object p0
                return-object p0
            """,
        )
        val choiceColors = drawChoices.at("choice colors") { it.isRadioColors() }
        // The padding around each circle depends on its place, which puts the first and last ones off center.
        val circle = drawChoices.at("choice circle", choiceColors) { it.returnType == modifier && it.types() == listOf(modifier, "F", "F", "F", "F", "I") }
        val circleStart = (drawChoices.code()[circle] as RegisterRangeInstruction).startRegister
        drawChoices.addInstructions(circle, "const/16 v${circleStart + 2}, 0x0\nconst/16 v${circleStart + 4}, 0x0")
        drawChoices.recolor(choiceColors, 0 to "primary", 1 to "onSurfaceVariant")
        val next = drawChoices.at("choice") { it.definingClass == "Ljava/util/Iterator;" && it.name == "next" }
        val number = (next until next + 4).map { drawChoices.code()[it] }.first { it.opcode == Opcode.ADD_INT_LIT8 }
            .let { (it as TwoRegisterInstruction).registerA }
        val touch = drawChoices.at("choice touch area", next) { it.returnType == modifier && it.types().size == 6 }
        val touched = drawChoices.result(touch)
        drawChoices.addInstructions(
            touch + 2,
            """
                invoke-static/range { v$touched .. v$touched }, ${choices.type}->m3eInside($modifier)$modifier
                move-result-object v$touched
            """,
        )
        val width = drawChoices.at("choice width", next) { it.returnType == modifier && it.types() == listOf(modifier, "F") }
        val widthCall = drawChoices.code()[width] as FiveRegisterInstruction
        val widthResult = drawChoices.result(width)
        // The list, like all parameters, is copied to a low register at the start.
        val listParameter = drawChoices.implementation!!.registerCount - choiceTypes.size
        val list = drawChoices.code().take(4).firstNotNullOf {
            (it as? TwoRegisterInstruction)?.takeIf { move -> move.registerB == listParameter }?.registerA
        }
        drawChoices.replaceInstruction(width, "invoke-static { v$widthResult, v${widthCall.registerD} }, ${widthCall.call()}")
        drawChoices.addInstructions(
            width,
            """
                move/from16 v$widthResult, v$number
                invoke-static { v${widthCall.registerC}, v$widthResult, v$list }, ${choices.type}->m3eChoice(${modifier}ILjava/util/List;)$modifier
                move-result-object v$widthResult
            """,
        )
        val side = drawChoices.at("choice sides") { it.returnType == modifier && it.types() == listOf(modifier, "F", "F", "I") }
        drawChoices.addInstructions(side, "const/4 v${(drawChoices.code()[side] as FiveRegisterInstruction).registerD}, 0x0")
        // The cards that these lists are on would show in the gaps.
        val choiceCall = "${choices.type}->${drawChoices.name}(${choiceTypes.joinToString("")})V"
        val cards = mutableListOf<String>()
        classDefByOrNull { type ->
            if (type.methods.any { m -> m.calls().let { calls -> calls.any { it.toString() == choiceCall } && calls.any { it.toString() == background } } }) cards += type.type
            false
        }
        cards.forEach { type ->
            mutableClassDefBy(type).methods.filter { m -> m.calls().any { it.toString() == choiceCall } }.forEach { method ->
                val at = method.at("card") { it.toString() == background }
                method.addInstructions(at, "const-wide/16 v${(method.code()[at] as FiveRegisterInstruction).registerD}, 0x0")
            }
        }
        // These pages have a title that is not shown.
        val choicePage = mutableClassDefBy(find("page of choices") { type -> type.type in cards && type.fields.any { it.type == CHOICE_PAGE } }.type)
        val pageField = choicePage.fields.first { it.type == CHOICE_PAGE }
        choicePage.addStatic(
            "m3eTitle", "V", listOf(choicePage.type, composer), 3,
            """
                iget-object v0, p0, ${choicePage.type}->${pageField.name}:$CHOICE_PAGE
                invoke-static { v0 }, $LOOK->title(Ljava/lang/Object;)Ljava/lang/String;
                move-result-object v0
                if-eqz v0, :none
                invoke-static { v0, p1 }, $titleType->m3eLowTitle(Ljava/lang/String;$composer)V
                :none
                return-void
            """,
        )
        val drawPage = choicePage.methods.first { m -> m.calls().any { it.toString() == choiceCall } }
        val pageCode = drawPage.code()
        val choicesCall = pageCode[drawPage.at("choices") { it.toString() == choiceCall }] as FiveRegisterInstruction
        val self = pageCode.first { it.opcode == Opcode.IGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).name == pageField.name && (it.reference as FieldReference).definingClass == choicePage.type }
            .let { (it as TwoRegisterInstruction).registerB }
        val shownAt = drawPage.at("page of choices") { it.returnType == "Z" && it.types() == listOf("I", "Z") }
        val begin = (shownAt until pageCode.size).first { pageCode[it].opcode == Opcode.IF_EQZ } + 1
        drawPage.addInstructions(begin, "invoke-static { v$self, v${choicesCall.registerF} }, ${choicePage.type}->m3eTitle(${choicePage.type}$composer)V")

        // The slider: a thick track with a gap around a bar as its handle.
        val slider = withString("slider", "preference_slider")
        val drawSlider = edit(slider) { "preference_slider" in it.strings() }
        fun MethodReference.isSliderColors() = types() == List(10) { "J" } + listOf(composer, "I")
        val sliderRoles = arrayOf(0 to "primary", 1 to "primary", 3 to "secondaryContainer")
        drawSlider.recolor(drawSlider.at("slider colors") { it.isSliderColors() }, *sliderRoles)
        val sliderParts = drawSlider.calls().filter { it.name == "<init>" && it.types().size == 1 }.map { it.definingClass }
        fun part(what: String, matches: (MethodReference) -> Boolean) = sliderParts.firstOrNull { type ->
            classDefByOrNull { it.type == type }?.methods?.any { m -> m.name == "invoke" && m.calls().any(matches) } == true
        }?.let { type -> mutableClassDefBy(type).methods.first { it.name == "invoke" && it.calls().any(matches) } } ?: fail(what)
        val handle = part("slider handle") { it.returnType == "J" && it.types() == listOf("F", "F") }
        val handleSize = handle.at("slider handle") { it.returnType == "J" && it.types() == listOf("F", "F") }
        val size = handle.code()[handleSize] as FiveRegisterInstruction
        // The register that held the scale before this is free.
        val scale = handle.code().take(handleSize).last { (it as? NarrowLiteralInstruction)?.narrowLiteral == 1f.toRawBits() }
            .let { (it as OneRegisterInstruction).registerA }
        handle.replaceInstruction(handleSize, "invoke-static { v${size.registerC}, v$scale }, ${size.call()}")
        handle.addInstructions(handleSize, "const v${size.registerC}, 0x40800000\nconst v$scale, 0x42300000")
        val track = part("slider track") { it.isSliderColors() }
        val trackAt = track.at("slider track") { it.returnType == "V" && it.types().takeLast(5).take(2) == listOf("F", "F") }
        val trackStart = (track.code()[trackAt] as RegisterRangeInstruction).startRegister
        // The gap comes after the scope, modifier, enabled, colors and two functions, and the object itself.
        track.addInstructions(trackAt, "const v${trackStart + 7}, 0x40c00000")
        track.recolor(track.at("track colors") { it.isSliderColors() }, *sliderRoles)
        val trackHeight = track.code().indexOfFirst { (it as? NarrowLiteralInstruction)?.narrowLiteral == 3f.toRawBits() }
        track.replaceInstruction(trackHeight, "const/high16 v${(track.code()[trackHeight] as OneRegisterInstruction).registerA}, 0x41800000")

        // Dialogs.
        fun MethodReference.isDialog() = returnType == "V" && types().let { types ->
            types.indexOf(names.shape).let { it == 6 && types.subList(7, 11) == List(4) { "J" } && types[2] == modifier }
        }
        val dialogs = find("dialog") { type ->
            type.methods.any { m -> AccessFlags.STATIC.isSet(m.accessFlags) && m.parameters().size == 9 && m.calls().any { it.isDialog() } }
        }
        val dialog = edit(dialogs) { m -> m.parameters().size == 9 && m.calls().any { it.isDialog() } }
        val dialogAt = dialog.at("dialog") { it.isDialog() }
        val shapeRegister = (dialog.code()[dialogAt] as RegisterRangeInstruction).startRegister + 6
        dialog.recolor(dialogAt, 7 to "dialog")
        dialog.addInstructions(
            dialogAt,
            """
                const v$shapeRegister, 0x41e00000
                invoke-static/range { v$shapeRegister .. v$shapeRegister }, $corner
                move-result-object v$shapeRegister
            """,
        )
    }
}
