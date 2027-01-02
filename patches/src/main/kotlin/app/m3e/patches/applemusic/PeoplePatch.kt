package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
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
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CARD = "Lapp/m3e/extension/RowCard;"
private const val MARK = "Lapp/m3e/extension/ChoiceMark;"
private const val PHOTO = "Lapp/m3e/extension/PhotoShade;"
private const val TEXT = "Ljava/lang/String;"

/** The pages about people: one's own profile and how to set it up, followers, and friends to follow. Apple made these with lines and circles. */
internal val peoplePatch: Patch = bytecodePatch {
    dependsOn(pageColorsPatch, pinsCardPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ peoplePatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun Instruction.literal() = (this as? NarrowLiteralInstruction)?.narrowLiteral
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun MethodReference.takes(vararg all: String) = types() == all.toList()
        fun Method.isStatic() = AccessFlags.STATIC.isSet(accessFlags)
        fun string(name: String) = resourceId(ResourceType.STRING, name).toInt()
        fun Method.uses(vararg strings: String) = strings.map(::string).let { ids -> code().mapNotNull { it.literal() }.containsAll(ids) }
        fun find(what: String, matches: Method.() -> Boolean): MutableMethod =
            mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.matches() } } ?: fail(what)).type).methods.first { it.matches() }
        fun <T> Iterable<T>.only(what: String, matches: (T) -> Boolean) = firstOrNull(matches) ?: fail(what)
        fun method(call: MethodReference) = mutableClassDefBy(call.definingClass).methods.first { it.name == call.name && it.parameters() == call.types() }

        val names = ComposeNames(this)
        val modifier = names.modifier
        val apple = classDefByOrNull { type -> type.methods.any { method -> method.strings().any { it.startsWith("AppleColors(systemBlack=") } } }?.type ?: fail("colors of people")
        fun color(register: Int, name: String) =
            "const-string v$register, \"$name\"\ninvoke-static/range { v$register .. v$register }, Lapp/m3e/extension/M3E;->composeColor(Ljava/lang/String;)J\nmove-result-wide v$register"

        /** Calls something else with the same values. */
        fun MutableMethod.swap(at: Int, other: String) {
            val registers = when (val call = code()[at]) {
                is RegisterRangeInstruction -> "/range { v${call.startRegister} .. v${call.startRegister + call.registerCount - 1} }"
                is FiveRegisterInstruction -> listOf(call.registerC, call.registerD, call.registerE, call.registerF, call.registerG).take(call.registerCount).joinToString(prefix = " { ", postfix = " }") { "v$it" }
                else -> fail("call")
            }
            replaceInstruction(at, "invoke-static$registers, $other")
        }

        val card = mutableClassDefBy(CARD)
        val mark = mutableClassDefBy(MARK)
        val photo = mutableClassDefBy(PHOTO)
        listOf(card, mark, photo).forEach { it.interfaces.add(drawFunction) }
        fun draw(create: String, with: String, register: String = "p0") =
            "invoke-static $create\nmove-result-object v0\ncheck-cast v0, $drawFunction\ninvoke-static { $register, v0 }, $with\nmove-result-object v0\nreturn-object v0"
        card.addStatic("card", modifier, listOf(modifier), 2, draw("{ }, $CARD->create()Ljava/lang/Object;", drawInstead))

        // Pages where someone chooses one or more things: a circle with a check mark in it, which Apple uses for both.
        val tick = classDefByOrNull { type -> type.methods.any { it.isStatic() && "Filled.Check" in it.strings() } }?.let { type -> "${type.type}->${type.methods.first { "Filled.Check" in it.strings() }.let { "${it.name}()${it.returnType}" }}" } ?: fail("check mark")
        val choices = mutableListOf<Pair<String, String>>()
        classDefForEach { type -> type.methods.filter { method -> method.isStatic() && method.code().any { it.call()?.toString() == tick } }.forEach { choices += type.type to it.name } }
        if (choices.size != 4) fail("choices of people (${choices.size})")
        val fill = listOf(modifier, "J", names.shape)
        val line = listOf("F", "J", modifier, names.shape)
        // A list of playlists, of which someone can choose many, has each of them as its first value. The other ones have a title.
        listOf("box", "circle").forEach { kind ->
            mark.addStatic("${kind}On", modifier, fill, 2 + 4, "const/4 v0, 0x1\n" + draw("{ v0 }, $MARK->$kind(Z)Ljava/lang/Object;", drawBehind))
            mark.addStatic("${kind}Off", modifier, line, 1 + 5, "const/4 v0, 0x0\n" + draw("{ v0 }, $MARK->$kind(Z)Ljava/lang/Object;", drawBehind, "p3"))
        }
        val rows = choices.map { (type, name) -> mutableClassDefBy(type).methods.first { it.name == name && it.code().any { line -> line.call()?.toString() == tick } } }
        rows.forEach { row ->
            val kind = if (row.parameters().first() == TEXT) "circle" else "box"
            val empty = row.code().indexOfFirst { it.call()?.types() == line }
            val full = row.code().take(maxOf(empty, 0)).indexOfLast { it.call()?.types() == fill }
            if (full == -1) fail("circles of choices")
            row.swap(empty, "$MARK->${kind}Off(${line.joinToString("")})$modifier")
            row.swap(full, "$MARK->${kind}On(${fill.joinToString("")})$modifier")
            // The check mark belongs to what is drawn now.
            val icon = row.code().indexOfFirst { it.call()?.toString() == tick }
            val show = (icon until row.code().size).only("tint of a choice") { at -> row.code()[at].call()?.let { it.returnType == "V" && it.types().let { all -> all.size == 7 && all[2] == modifier && all[3] == "J" } } == true }
            row.addInstructions(show, "const-wide/16 v${(row.code()[show] as RegisterRangeInstruction).startRegister + 3}, 0x0")
        }

        // Every function of such a page takes what Compose needs to make it, followed by a number, at its end.
        val composer = rows.first().parameters().let { it[it.size - 2] }
        val space = names.padding(2)
        fun MutableMethod.numbers() = "p${parameters().size - 1}".let { "invoke-static/range { $it .. $it }" }
        /** Puts a card behind everything that is in a row. Its look is set when the row begins. */
        fun MutableMethod.card(begin: String) {
            val wide = code().indexOfFirst { it.call()?.let { call -> call.returnType == modifier && call.takes(modifier, "F") } == true }
            if (wide == -1) fail("width of a row about people")
            val all = (code()[wide + 1] as OneRegisterInstruction).registerA
            addInstructions(wide + 2, "invoke-static/range { v$all .. v$all }, $CARD->card($modifier)$modifier\nmove-result-object v$all")
            addInstructions(0, begin)
        }
        /** Exchanges a size from the resources of the app, everywhere or only where it is read first. */
        fun MutableMethod.size(name: String, dp: Float, all: Boolean = true) {
            val id = resourceId(ResourceType.DIMEN, name).toInt()
            val reads = code().withIndex().filter { (at, it) ->
                it.call()?.let { call -> call.returnType == "F" && call.takes(composer, "I") } == true &&
                    code().take(at).lastOrNull { before -> before.literal() != null && (before as? OneRegisterInstruction)?.registerA == (it as FiveRegisterInstruction).registerD }?.literal() == id
            }
            if (reads.isEmpty()) fail("size $name about people")
            (if (all) reads.reversed() else reads.take(1)).forEach { (at, _) -> addInstructions(at + 2, "const/high16 v${(code()[at + 1] as OneRegisterInstruction).registerA}, ${dp.toRawBits()}") }
        }
        /** Exchanges the space around what is in a row. */
        var spaces = 0
        fun MutableMethod.space(vararg sides: String, which: Int = 0, smali: String) {
            val at = code().withIndex().filter { (_, it) -> it.call()?.let { call -> call.returnType == modifier && call.takes(modifier, *sides) } == true }.getOrNull(which)?.index ?: fail("space about people")
            val types = listOf(modifier) + sides
            card.addStatic("space${++spaces}", modifier, types, 5 + types.size, "$smali\nmove-result-object p0\nreturn-object p0")
            swap(at, "$CARD->space$spaces(${types.joinToString("")})$modifier")
        }
        fun around(wide: Float, high: Float) = "const/high16 v0, ${wide.toRawBits()}\nconst/high16 v1, ${high.toRawBits()}\ninvoke-static { p0, v0, v1 }, $space"
        /** The thin lines between rows. */
        fun Instruction.isLine() = opcode == Opcode.INVOKE_STATIC_RANGE && call()?.let { it.returnType == "V" && it.takes(modifier, "F", "J", composer, "I", "I") } == true
        fun MutableMethod.hideLines() = code().withIndex().filter { (_, it) -> it.isLine() }.also { if (it.isEmpty()) fail("lines about people") }.reversed().forEach { (at, it) ->
            val types = it.call()!!.types()
            if (card.methods.none { method -> method.name == "noLine" }) {
                card.addStatic("noLine", "V", types, 7, "const-wide/16 p2, 0x0\nand-int/lit8 p6, p6, -0x5\ninvoke-static/range { p0 .. p6 }, ${it.call()}\nreturn-void")
            }
            swap(at, "$CARD->noLine(${types.joinToString("")})V")
        }
        /** Headings in the main color, and not only in capital letters. */
        fun MutableMethod.heading() {
            val capitals = code().indexOfFirst { it.call()?.let { call -> call.definingClass == TEXT && call.name == "toUpperCase" } == true }
            if (capitals == -1) fail("headings about people")
            val paint = (capitals until code().size).only("color of a heading") { code()[it].let { line -> line.opcode == Opcode.IGET_WIDE && line.field()?.definingClass == apple } }
            addInstructions(paint + 1, color((code()[paint] as TwoRegisterInstruction).registerA, "m3e_primary"))
            replaceInstruction(capitals, "invoke-virtual { v${(code()[capitals] as FiveRegisterInstruction).registerC} }, $TEXT->toString()$TEXT")
        }
        /** Says where a row is in its list, in each place that makes one. */
        var places = 0
        fun MutableMethod.place(row: Method, vararg where: String) {
            val calls = code().withIndex().filter { (_, it) -> it.call()?.let { call -> call.definingClass == row.definingClass && call.name == row.name && call.types() == row.parameters() } == true }
            if (calls.size != where.size) fail("rows about people")
            calls.forEachIndexed { index, (at, it) ->
                val types = row.parameters()
                card.addStatic(
                    "row${++places}", "V", types, 1 + types.size,
                    "invoke-static { }, $CARD->${where[index]}()I\nmove-result v0\nor-int p${types.size - 1}, p${types.size - 1}, v0\ninvoke-static/range { p0 .. p${types.size - 1} }, ${it.call()}\nreturn-void",
                )
                swap(at, "$CARD->row$places(${types.joinToString("")})V")
            }
        }
        val list = "invoke-static/range { p0 .. p2 }, $CARD->list(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V"
        fun Method.makes(row: Method) = code().any { it.call()?.let { call -> call.definingClass == row.definingClass && call.name == row.name && call.types() == row.parameters() } == true }

        // The page to change one's own profile: who can follow, which playlists others see, and whether they see what is playing.
        val everyone = find("who can follow") { name == "invoke" && uses("social_profile_privacy_everyone", "social_profile_privacy_everyone_subtitle") }
        val who = rows.only("row of who can follow") { everyone.makes(it) }
        everyone.place(who, "first")
        find("who can follow") { name == "invoke" && uses("social_profile_privacy_selected_people", "social_profile_privacy_selected_people_subtitle") }.place(who, "last")
        who.size("margin_24", 36f)
        who.card("${who.numbers()}, $CARD->onSheet(I)V")
        val edit = mutableClassDefBy(who.definingClass)
        val shared = rows.only("row of a shared playlist") { it.definingClass == edit.type && it.name != who.name }
        shared.size("margin_24", 36f)
        find("shared playlist") { name == "invoke" && "pl_" in strings() && makes(shared) }.let { item ->
            val index = classDefBy(item.definingClass).fields.first { it.type == "I" }
            card.addStatic("moved", modifier, fill, 2 + 4, draw("{ p1, p2 }, $CARD->create(J)Ljava/lang/Object;", drawInstead))
            item.swap(item.code().indexOfLast { it.call()?.types() == fill }, "$CARD->moved(${fill.joinToString("")})$modifier")
            item.addInstructions(0, "move-object/from16 v0, p0\niget v0, v0, $index\ninvoke-static { v0 }, $CARD->at(I)V")
            find("shared playlists") { name == "invoke" && parameters().size == 4 && code().any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == item.definingClass } }.addInstructions(0, list)
        }
        edit.methods.only("lines of a profile") { it.isStatic() && it.parameters() == listOf(composer, "I") }.hideLines()
        edit.methods.only("headings of a profile") { it.isStatic() && it.parameters() == listOf(TEXT, composer, "I") }.let { heading ->
            heading.size("margin_24", 36f)
            heading.heading()
        }
        edit.methods.only("what someone listens to") { it.isStatic() && it.uses("social_profile_edit_privacy_setting_msg_1") }.let { playing ->
            playing.size("margin_24", 36f)
            // The text below the card begins where the one in it does.
            playing.space("F", "F", "F", "F", "I", smali = listOf(36f, 8f, 36f, 12f).withIndex().joinToString("\n") { (at, dp) -> "const/high16 v$at, ${dp.toRawBits()}" } + "\ninvoke-static { p0, v0, v1, v2, v3 }, ${names.padding(4)}")
            playing.card("const/4 v0, 0x0\ninvoke-static { v0 }, $CARD->onSheet(I)V")
        }

        // The cross on that page. It stands on a sheet, and the glass of these buttons shows what is below the sheet.
        val cross = resourceId(ResourceType.DRAWABLE, "navbar_close").toInt()
        edit.methods.only("header of a profile") { m -> m.isStatic() && m.code().any { it.literal() == cross } }.let { header ->
            fun Instruction.isButton() = opcode == Opcode.INVOKE_VIRTUAL_RANGE && call()?.types()?.let { all -> all.size == 9 && all[0] == modifier && all[2] == TEXT && all[6] == composer } == true
            val buttons = header.code().withIndex().filter { (_, it) -> it.isButton() }
            if (buttons.isEmpty()) fail("buttons of a profile")
            val plain = "Lapp/m3e/extension/PlainButtons;"
            buttons.reversed().forEach { (at, it) ->
                val flags = (it as RegisterRangeInstruction).startRegister + 8
                header.addInstructions(at, "invoke-static/range { v$flags .. v$flags }, $plain->solid(I)I\nmove-result v$flags")
            }
            val button = method(buttons.first().value.call()!!)
            val at = button.code().indexOfFirst { it.opcode == Opcode.INVOKE_VIRTUAL_RANGE && it.call()?.let { call -> call.definingClass == button.definingClass && call.types().let { all -> all.size == 8 && all[0] == modifier && all[5] == composer } } == true }
            if (at == -1) fail("round buttons")
            val flags = (button.code()[at] as RegisterRangeInstruction).startRegister + 7
            val round = method(button.code()[at].call()!!)
            button.addInstructions(at, "invoke-static/range { v$flags .. v$flags }, $plain->inside(I)I\nmove-result v$flags")
            button.addInstructions(0, "invoke-static/range { p8 .. p8 }, $plain->outside(I)V")
            round.addInstructions(0, "invoke-static/range { p7 .. p7 }, $plain->look(I)V")
        }

        // One's own picture, and the text fields for the names.
        val form = find("picture of a profile") { isStatic() && uses("add_photo", "profile_picture") }
        form.let { picture ->
            val white = picture.code().withIndex().filter { (_, it) -> it.opcode == Opcode.SGET_WIDE }
            val circle = picture.code().withIndex().filter { (_, it) -> it.call()?.let { call -> call.returnType == "J" && call.takes(composer, "I") } == true }
            val image = picture.code().withIndex().filter { (_, it) -> it.call()?.let { call -> call.returnType == modifier && call.takes(modifier, "F") } == true }.getOrNull(1) ?: fail("picture of a profile")
            if (white.isEmpty() || circle.size != 2) fail("colors of a picture")
            photo.addStatic(
                "shade", modifier, listOf(modifier, "F"), 3,
                "invoke-static { p0, p1 }, ${image.value.call()}\nmove-result-object p0\n" + draw("{ }, $PHOTO->create()Ljava/lang/Object;", drawInstead),
            )
            // Compose was told that these colors never change.
            picture.code().withIndex().filter { (_, it) -> it.opcode == Opcode.CONST_16 && it.literal() in listOf(3080, 384) }.also { if (it.size != 2) fail("colors on a picture") }
                .forEach { (at, it) -> picture.replaceInstruction(at, "const/16 v${(it as OneRegisterInstruction).registerA}, ${it.literal()!! and 0xF}") }
            (white + circle + image).sortedByDescending { it.index }.forEach { (at, it) ->
                when (it.opcode) {
                    Opcode.SGET_WIDE -> (it as OneRegisterInstruction).registerA.let { paint -> picture.addInstructions(at + 1, "invoke-static/range { p0 .. p0 }, $PHOTO->text(Ljava/lang/Object;)J\nmove-result-wide v$paint") }
                    else -> if (at == image.index) picture.swap(at, "$PHOTO->shade(${modifier}F)$modifier")
                    else picture.addInstructions(at + 2, color((picture.code()[at + 1] as OneRegisterInstruction).registerA, "m3e_secondary_container"))
                }
            }
        }
        find("names of a profile") { name == "invoke" && code().any { it.call()?.let { call -> call.definingClass == form.definingClass && call.types().let { all -> all.size > 8 && all.take(2) == listOf(TEXT, TEXT) } } == true } && code().any { it.literal() == resourceId(ResourceType.DIMEN, "margin_24").toInt() } }.size("margin_24", 20f)
        /** The colors of a text field: those of its text, of what is behind it and of the line below it, for each of its states. */
        fun Instruction.isField() = opcode == Opcode.INVOKE_STATIC_RANGE && call()?.types()?.let { all -> all.take(8) == List(8) { "J" } && all.count { it == "J" } > 25 } == true
        fun MutableMethod.fields() {
            val at = code().indexOfFirst { it.isField() }
            val types = code()[at].call()!!.types()
            val first = (code()[at] as RegisterRangeInstruction).startRegister
            val places = types.indices.map { place -> first + types.take(place).sumOf { (if (it == "J") 2 else 1).toInt() } }
            addInstructions(at, listOf(3, 4).joinToString("\n") { color(places[it], "m3e_surface_highest") } + "\n" + color(places[9], "m3e_primary") + "\n" + color(places[10], "m3e_on_surface_variant"))
        }
        /** The space around what is in a text field. */
        fun MutableMethod.inside(high: Float) {
            val at = code().indexOfFirst { it.opcode == Opcode.INVOKE_DIRECT && it.call()?.let { call -> call.name == "<init>" && call.takes("F", "F", "F", "F") } == true }
            if (at == -1) fail("space in a text field")
            val made = code()[at].call()!!
            val name = "field${high.toInt()}"
            if (card.methods.none { it.name == name }) {
                card.addStatic(
                    name, made.definingClass, emptyList(), 3,
                    "new-instance v0, ${made.definingClass}\nconst/high16 v1, ${16f.toRawBits()}\nconst/high16 v2, ${high.toRawBits()}\ninvoke-direct { v0, v1, v2, v1, v2 }, $made\nreturn-object v0",
                )
            }
            addInstructions(at + 1, "invoke-static { }, $CARD->$name()${made.definingClass}\nmove-result-object v${(code()[at] as FiveRegisterInstruction).registerC}")
        }
        mutableClassDefBy(form.definingClass).methods.only("text fields of a profile") { m -> m.code().any { it.isField() } }.let { field ->
            val colors = field.code().first { it.isField() }.call()!!.returnType
            field.fields()
            val look = field.code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }.only("look of a text field") { type -> classDefByOrNull(type)?.fields?.any { it.type == colors } == true }
            mutableClassDefBy(look).methods.only("inside of a text field") { it.name == "invoke" && it.code().size > 10 }.inside(8f)
        }
        find("options of a profile") { name == "invoke" && code().any { it.isField() } }.let { field ->
            field.fields()
            // This one has no label above its text.
            field.inside(16f)
        }

        // The steps to set up a profile. Two of them ask the same things as the page above.
        find("privacy of a new profile") { isStatic() && uses("amf_profile_privacysetup_title") }.let { page ->
            val option = rows.only("options of a new profile") { it.definingClass == page.definingClass }
            val friends = page.code().mapNotNull { it.call() }.filter { it.definingClass == page.definingClass && it.types().lastOrNull() == "I" && it.name != option.name && it.name != page.name }.map(::method)
            page.place(option, "first", "last")
            page.hideLines()
            page.heading()
            // What is in the cards begins a bit further from the side than the page does.
            page.space("F", "F", "F", "F", "I", which = 2, smali = listOf(12f, 24f, 12f, 8f).withIndex().joinToString("\n") { (at, dp) -> "const/high16 v$at, ${dp.toRawBits()}" } + "\ninvoke-static { p0, v0, v1, v2, v3 }, ${names.padding(4)}")
            option.card("${option.numbers()}, $CARD->inColumn(I)V")
            option.space("F", "F", "I", smali = around(12f, 16f))
            // Their titles are not heavier than the other ones.
            fun Method.styles() = code().withIndex().filter { (_, it) -> it.opcode == Opcode.IGET_OBJECT && it.field()?.let { field -> classDefByOrNull(field.definingClass)?.fields?.count { other -> other.type == field.type }.let { n -> (n ?: 0) > 15 } } == true }
            val plain = option.styles().firstOrNull()?.value?.field() ?: fail("text of an option")
            val heavy = friends.firstOrNull()?.styles()?.firstOrNull()?.value?.field() ?: fail("title of friends")
            friends.forEach { row ->
                row.styles().filter { it.value.field()!!.name == heavy.name }.forEach { (at, it) -> (it as TwoRegisterInstruction).let { row.replaceInstruction(at, "iget-object v${it.registerA}, v${it.registerB}, $plain") } }
            }
            listOf("first", "last").zip(friends).forEach { (place, row) ->
                row.card("invoke-static { }, $CARD->$place()I\nmove-result v0\ninvoke-static { v0 }, $CARD->inColumn(I)V")
                row.space("F", "F", "I", smali = around(12f, 12f))
            }
        }
        rows.only("row of a new profile") { it.definingClass != edit.type && it.parameters().first() != TEXT }.let { playlist ->
            playlist.size("margin_24", 36f)
            playlist.hideLines()
            playlist.card("${playlist.numbers()}, $CARD->onSheet(I)V")
            find("playlists of a new profile") { name == "invoke" && parameters().size == 4 && makes(playlist) }.let { all ->
                all.place(playlist, "place")
                all.addInstructions(0, list)
            }
        }
        find("friends to follow") { isStatic() && parameters().let { it.size == 6 && it.subList(1, 3) == listOf("Z", "Z") && it[4] == composer } && code().any { it.isLine() } && code().any { it.literal() == resourceId(ResourceType.DIMEN, "margin_24").toInt() } }.let { friend ->
            friend.size("margin_24", 36f)
            friend.size("default_padding", 8f, all = false)
            friend.hideLines()
            friend.card("invoke-static/range { p1 .. p2 }, $CARD->sides(ZZ)V")
            mutableClassDefBy(friend.definingClass).methods.only("heading of friends") { m -> m.isStatic() && m.code().any { it.call()?.name == "toUpperCase" } }.let { heading ->
                heading.size("margin_24", 36f)
                heading.heading()
            }
        }

        // What can be done with one's own picture. The app shows this in a sheet.
        find("options for a picture") { code().count { it.opcode == Opcode.INVOKE_VIRTUAL_RANGE && it.call()?.definingClass == definingClass } == 4 && uses("select_image_dialog_name", "select_image_dialog_remove") }.let { sheet ->
            val calls = sheet.code().withIndex().filter { (_, it) -> it.opcode == Opcode.INVOKE_VIRTUAL_RANGE && it.call()?.definingClass == sheet.definingClass }
            val option = method(calls.first().value.call()!!)
            val types = listOf(option.definingClass) + option.parameters()
            val flags = types.size - 2
            calls.zip(listOf("first", "middle", "middle", "last")).forEach { (call, place) ->
                if (card.methods.none { it.name == "option_$place" }) card.addStatic(
                    "option_$place", "V", types, 1 + types.size,
                    "invoke-static { }, $CARD->$place()I\nmove-result v0\nor-int p$flags, p$flags, v0\ninvoke-virtual/range { p0 .. p${types.size - 1} }, ${call.value.call()}\nreturn-void",
                )
                sheet.swap(call.index, "$CARD->option_$place(${types.joinToString("")})V")
            }
            // The space between them, and around all of them.
            val apart = sheet.code().indexOfFirst { it.opcode == Opcode.INVOKE_DIRECT && it.call()?.types()?.take(2) == listOf("F", "Z") }
            val dp = (sheet.code()[apart] as FiveRegisterInstruction).registerD
            val between = sheet.code().take(maxOf(apart, 0)).indexOfLast { it.literal() != null && (it as? OneRegisterInstruction)?.registerA == dp }
            if (between == -1) fail("space between options")
            sheet.replaceInstruction(between, "const/4 v$dp, 0x0")
            sheet.space("F", "F", "I", smali = "const/4 v0, 0x0\nconst/high16 v1, ${20f.toRawBits()}\ninvoke-static { p0, v0, v1 }, $space")
            option.space("F", "F", smali = around(36f, 16f))
            option.card("invoke-static/range { p$flags .. p$flags }, $CARD->onSheet(I)V")
        }

        // Followers, and the people someone follows.
        find("followers") { isStatic() && parameters().let { it.size == 7 && it[1] == "Z" && it[2] == it[3] && it[3] == it[4] && it[5] == composer } && code().any { it.isLine() } }.let { person ->
            person.space("F", "F", smali = "const/high16 v0, ${32f.toRawBits()}\ninvoke-static { p0, v0, p2 }, $space")
            person.hideLines()
            person.card("${person.numbers()}, $CARD->onPage(I)V")
            find("list of followers") { name == "invoke" && parameters().size == 4 && makes(person) }.let { all ->
                all.place(person, "place")
                all.addInstructions(0, list)
            }
        }
    }
}
