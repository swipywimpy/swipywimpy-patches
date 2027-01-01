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
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val ALBUM = "Lapp/m3e/extension/AlbumPage;"
private const val CARD = "Lapp/m3e/extension/CardShape;"
private const val STRING = "Ljava/lang/String;"

/** What is below and beside the songs of an album: the link to all songs, the sections at the end, and the stars of favorites. */
internal val albumPagePatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ albumPagePatch }) {
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun find(what: String, matches: (ClassDef) -> Boolean) = classDefByOrNull(matches) ?: fail(what)
        val names = ComposeNames(this)
        val modifier = names.modifier
        val shape = names.shape
        val clip = names.clip
        val padding = names.padding(2)
        val background = names.findStatic("background", modifier, listOf(modifier, "J", shape))
        val round = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))
        val colors = find("colors of songs") { type -> type.methods.any { m -> m.strings().any { it.startsWith("TrackCellColors(") } } }.type

        // The link to the whole album, if only some of its songs are in the library: link(modifier, colors, click, composer, changed).
        fun Method.isLink() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" &&
            parameters().let { it.size == 5 && it[0] == modifier && it[1] == colors && it[4] == "I" } &&
            concertCode().count { it.opcode == Opcode.IGET_WIDE && it.field()?.definingClass == colors } == 1
        val linkClass = mutableClassDefBy(find("link to an album") { type -> type.methods.any { it.isLink() } }.type)
        val link = linkClass.methods.first { it.isLink() }
        val composer = link.parameters()[3]
        val code = link.concertCode()
        val divider = code.indexOfFirst { it.opcode == Opcode.IGET_WIDE && it.field()?.definingClass == colors }
        val dividerField = code[divider].field()!!
        val textAt = (divider + 1 until code.size).first { code[it].opcode == Opcode.IGET_WIDE }
        val texts = code.take(textAt).last { it.opcode == Opcode.IGET_OBJECT && it.field()?.definingClass == colors }.field()!!
        // The margin of the page is read from what is provided to all pages: sget, invoke, move-result, check-cast, iget.
        val marginAt = code.indexOfFirst { it.opcode == Opcode.IGET && it.field()?.type == "F" }
        if (code[marginAt - 4].opcode != Opcode.SGET_OBJECT || code[marginAt - 1].opcode != Opcode.CHECK_CAST) fail("margin of an album")
        val read = code[marginAt - 3].concertCall()!!
        linkClass.addStatic(
            "m3eLink", modifier, listOf(modifier, colors, composer), 9,
            """
                sget-object v0, ${code[marginAt - 4].field()}
                check-cast p2, ${read.definingClass}
                invoke-virtual { p2, v0 }, $read
                move-result-object v0
                check-cast v0, ${code[marginAt].field()!!.definingClass}
                iget v0, v0, ${code[marginAt].field()}
                const/high16 v1, 0x41400000
                invoke-static { p0, v0, v1 }, $padding
                move-result-object p0
                const/high16 v0, 0x41e00000
                const/4 v1, 0x0
                invoke-static { v0, v0, v0, v0, v1 }, $round
                move-result-object v5
                invoke-static { p0, v5 }, $clip
                move-result-object p0
                iget-object v0, p1, $texts
                iget-wide v0, v0, ${code[textAt].field()}
                invoke-static { v0, v1 }, $ALBUM->button(J)J
                move-result-wide v0
                invoke-static { p0, v0, v1, v5 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        // Around the text: wide, clickable, space. Only as wide as its text now, and with the space of a medium button.
        fun Instruction.returnsModifier(vararg types: String) = concertCall()?.let { it.returnType == modifier && it.concertTypes() == types.toList() } == true
        val space = (textAt until code.size).first { code[it].returnsModifier(modifier, "F", "F") }
        val wide = (textAt until space).first { code[it].returnsModifier(modifier, "F") }
        val composerAt = (code[marginAt - 3] as FiveRegisterInstruction).registerC
        val colorsAt = (code[divider] as TwoRegisterInstruction).registerB
        (code[space] as FiveRegisterInstruction).let {
            link.addInstructions(space, "const/high16 v${it.registerD}, 0x41c00000\nconst/high16 v${it.registerE}, 0x41800000")
        }
        link.replaceInstruction(
            wide, "invoke-static { v${(code[wide] as FiveRegisterInstruction).registerC}, v$colorsAt, v$composerAt }, ${linkClass.type}->m3eLink($modifier$colors$composer)$modifier",
        )
        link.addInstructions(divider + 1, "const-wide/16 v${(code[divider] as TwoRegisterInstruction).registerA}, 0x0")

        // A card that begins further in than its section.
        val shapeMethod = find("shape") { it.type == shape }.methods.single { it.parameters().firstOrNull() == "J" }
        val outline = shapeMethod.returnType
        val rect = find("round rectangle") { type -> type.methods.any { m -> "RoundRect(rect=" in m.strings() } }.type
        val rounded = find("round outline") { type -> type.superclass == outline && type.methods.any { it.name == "<init>" && it.parameters() == listOf(rect) } }.type
        mutableClassDefBy(CARD).apply {
            interfaces.add(shape)
            addStatic(
                "make", outline, listOf(CARD, "J"), 18,
                """
                    move-object/from16 v0, p0
                    move-wide/from16 v13, p1
                    invoke-virtual { v0 }, $CARD->side()F
                    move-result v1
                    const/4 v2, 0x0
                    invoke-virtual { v0, v13, v14 }, $CARD->right(J)F
                    move-result v3
                    invoke-virtual { v0, v13, v14 }, $CARD->bottom(J)F
                    move-result v4
                    invoke-virtual { v0 }, $CARD->corner()J
                    move-result-wide v5
                    move-wide v7, v5
                    move-wide v9, v5
                    move-wide v11, v5
                    new-instance v0, $rect
                    invoke-direct/range { v0 .. v12 }, $rect-><init>(FFFFJJJJ)V
                    new-instance v1, $rounded
                    invoke-direct { v1, v0 }, $rounded-><init>($rect)V
                    return-object v1
                """,
            )
            methods.add(
                ImmutableMethod(
                    type, shapeMethod.name, shapeMethod.parameters().map { ImmutableMethodParameter(it, null, null) }, outline,
                    AccessFlags.PUBLIC.value, null, null, ImmutableMethodImplementation(shapeMethod.parameters().size + 3, emptyList(), null, null),
                ).toMutable().apply { addInstructions(0, "invoke-static { p0, p1, p2 }, $CARD->make(${CARD}J)$outline\nmove-result-object v0\nreturn-object v0") },
            )
        }

        // The music videos, other albums and so on. Each of them is drawn by this, a little darker than the page.
        val darker = 0.04f.toRawBits()
        fun Method.isSection() = name == "invoke" && "#" in strings() && concertCode().any { (it as? NarrowLiteralInstruction)?.narrowLiteral == darker } &&
            concertCode().any { it.returnsModifier(modifier, "J", shape) }
        val sectionClass = mutableClassDefBy(find("sections of an album") { type -> type.methods.any { it.isSection() } }.type)
        val section = sectionClass.methods.first { it.isSection() }
        val all = section.concertCode()
        val theme = all.firstNotNullOfOrNull { i ->
            i.concertCall()?.takeIf { call ->
                call.concertTypes() == listOf(composer) && classDefByOrNull { it.type == call.returnType }?.fields?.any { it.type == colors } == true
            }
        } ?: fail("colors of an album")
        val own = classDefByOrNull { it.type == theme.returnType }!!.fields.first { it.type == colors }
        sectionClass.addStatic(
            "m3eCard", modifier, listOf(modifier, "J", composer), 9,
            """
                const/high16 v0, 0x41200000
                const/4 v1, 0x0
                invoke-static { p0, v0, v1 }, $padding
                move-result-object p0
                invoke-static { p3 }, $theme
                move-result-object v0
                iget-object v0, v0, $own
                iget-wide v2, v0, $dividerField
                const/4 v4, 0x0
                invoke-static { p1, p2, v2, v3, v4 }, Lapp/m3e/extension/RowColors;->mix(JJZ)J
                move-result-wide p1
                invoke-static { }, $CARD->get()$CARD
                move-result-object v4
                invoke-static { p0, v4 }, $clip
                move-result-object p0
                invoke-static { p0, p1, p2, v4 }, $background
                move-result-object p0
                const/4 v0, 0x0
                const/high16 v1, 0x41400000
                invoke-static { p0, v0, v0, v0, v1 }, ${names.padding(4)}
                move-result-object p0
                return-object p0
            """,
        )
        val themeAt = all.indexOfFirst { it.concertCall()?.toString() == theme.toString() }
        val sectionComposer = (all[themeAt] as FiveRegisterInstruction).registerC
        val backgroundAt = all.indexOfFirst { it.returnsModifier(modifier, "J", shape) }
        val pageColor = all[backgroundAt] as FiveRegisterInstruction
        val paddedAt = (backgroundAt + 1 until all.size).first { all[it].concertCall()?.let { c -> c.returnType == modifier && c.concertTypes().size == 2 } == true }
        val padded = (all[paddedAt + 1] as OneRegisterInstruction).registerA
        section.addInstructions(
            paddedAt + 2,
            """
                invoke-static { v$padded, v${pageColor.registerD}, v${pageColor.registerE}, v$sectionComposer }, ${sectionClass.type}->m3eCard(${modifier}J$composer)$modifier
                move-result-object v$padded
            """,
        )
        val darkerAt = all.indexOfFirst { (it as? NarrowLiteralInstruction)?.narrowLiteral == darker }
        section.replaceInstruction(darkerAt, "const v${(all[darkerAt] as OneRegisterInstruction).registerA}, 0x0")

        // The titles of what is in them have one line, like the names of their artists.
        val tiles = classDefBy("Lcom/apple/android/music/collection2/fragment/AlbumPageFragment;").methods.first { it.name == "getLockupFactory" }
            .concertCode().firstNotNullOf { it.field() }.type
        val tile = mutableClassDefBy(tiles).methods.first { m -> m.concertCode().any { it.concertCall()?.name == "getImageAspectRatio" } }
        val drawn = tile.concertCode()
        val ways = drawn.indices.filter { at ->
            drawn[at].opcode == Opcode.INVOKE_STATIC_RANGE && drawn[at].concertCall()!!.let { c -> c.returnType == "V" && c.concertTypes().let { it[0] == modifier && it.size in listOf(16, 23) } }
        }
        if (ways.size != 2) fail("titles of the sections of an album (${ways.size})")
        ways.reversed().forEach { at ->
            val call = drawn[at] as RegisterRangeInstruction
            val types = drawn[at].concertCall()!!.concertTypes()
            val lines = if (types.size == 23) 16 else 12
            if (types[lines] != "I" || types.any { it == "J" || it == "D" }) fail("lines of titles of an album")
            tile.addInstructions(at, "const/16 v${call.startRegister + lines}, 0x1")
            // The shorter function has its own number of lines unless this says that one is given.
            if (types.size == 16) {
                val given = call.startRegister + 15
                val givenAt = (at downTo 0).first { (drawn[it] as? OneRegisterInstruction)?.registerA == given && drawn[it] is NarrowLiteralInstruction }
                tile.replaceInstruction(givenAt, "const/16 v$given, ${(drawn[givenAt] as NarrowLiteralInstruction).narrowLiteral and (1 shl lines).inv()}")
            }
        }

        // A favorite has its star behind the name. What is known about a song comes with its row, and its name is made into a title later.
        val state = find("state of a song") { type ->
            type.methods.any { m -> m.strings().let { s -> s.any { it.startsWith("Resolved(libraryMembership=") } && s.any { "isFavorite=" in it } } }
        }
        val describe = state.methods.first { it.name == "toString" }
        val labels = describe.strings().filter { "=" in it }.map { it.substringAfterLast(", ").substringAfter("(").removeSuffix("=") }
        val flags = describe.concertCode().filter { it.opcode == Opcode.IGET_BOOLEAN }.map { it.field()!! }
        if (labels != listOf("libraryMembership", "liveProgress", "isDownloaderStopped", "isFavorite", "isAvailable", "isOffline") || flags.size != 4) fail("favorite of an album")
        val stateType = state.superclass.takeIf { it != "Ljava/lang/Object;" } ?: state.interfaces.first()

        val titleType = find("title of a song") { type -> type.methods.any { m -> m.strings().any { it.startsWith("TrackTextStyle(") } } }.type
        val makers = mutableListOf<String>()
        classDefByOrNull { type ->
            if (type.methods.any { m ->
                    m.name == "invoke" && m.concertCode().let { c ->
                        c.count { it.concertCall()?.let { call -> call.definingClass == titleType && call.name == "<init>" } == true } == 2
                    }
                }) makers += type.type
            false
        }
        if (makers.size != 2) fail("titles of songs (${makers.size})")
        val rows = mutableListOf<Pair<String, String>>()
        classDefByOrNull { type ->
            type.methods.forEach { m ->
                if (m.concertCode().any { it.concertCall()?.let { call -> call.definingClass in makers && call.name == "<init>" } == true }) rows += type.type to m.name + m.parameters()
            }
            false
        }
        if (rows.size != 2) fail("songs of albums (${rows.size})")
        rows.forEach { (type, key) ->
            val rowClass = mutableClassDefBy(type)
            val row = rowClass.methods.first { it.name + it.parameters() == key }
            val own = row.parameters().indexOf(stateType)
            if (own < 0 || row.parameters().take(own).any { it == "J" || it == "D" }) fail("state of a song of an album")
            val made = row.concertCode().indexOfFirst { it.concertCall()?.let { call -> call.definingClass in makers && call.name == "<init>" } == true }
            val instruction = row.concertCode()[made]
            val maker = if (instruction is RegisterRangeInstruction) instruction.startRegister else (instruction as FiveRegisterInstruction).registerC
            rowClass.addStatic(
                "m3eState", "V", listOf(stateType), 2,
                """
                    instance-of v0, p0, ${state.type}
                    if-eqz v0, :done
                    check-cast p0, ${state.type}
                    iget-boolean v0, p0, ${flags[1]}
                    :done
                    invoke-static { v0 }, $ALBUM->favorite(Z)V
                    return-void
                """,
            )
            // Both can be too far from each other for one call.
            row.addInstructions(
                made + 1,
                """
                    invoke-static/range { p$own .. p$own }, $type->m3eState($stateType)V
                    invoke-static/range { v$maker .. v$maker }, $ALBUM->keep(Ljava/lang/Object;)V
                """,
            )
        }
        makers.forEach { type ->
            val method = mutableClassDefBy(type).methods.first { it.name == "invoke" && it.concertCode().any { i -> i.concertCall()?.definingClass == titleType } }
            val made = method.concertCode().indexOfFirst { it.concertCall()?.let { call -> call.definingClass == titleType && call.name == "<init>" } == true }
            val call = method.concertCode()[made]
            if (call.concertCall()!!.concertTypes().last() != STRING) fail("name of a song")
            val name = (call as RegisterRangeInstruction).let { it.startRegister + it.registerCount - 1 }
            method.addInstructions(
                made,
                """
                    invoke-static/range { p0 .. p0 }, $ALBUM->title(Ljava/lang/Object;)V
                    invoke-static/range { v$name .. v$name }, $ALBUM->mark($STRING)$STRING
                    move-result-object v$name
                """,
            )
        }

        // The title can already have a star at its end, but rows do not use that: title(modifier, text, style, lines, lines, color, color, color, star, ...).
        fun Instruction.isTitle() = opcode == Opcode.INVOKE_STATIC_RANGE && concertCall()?.concertTypes()?.let {
            it.size == 14 && it[0] == modifier && it[1] == STRING && it.subList(3, 10) == listOf("I", "I", "J", "J", "J", "Z", "Z")
        } == true
        fun Method.drawsTitle() = AccessFlags.STATIC.isSet(accessFlags) && parameters().take(2) == listOf(modifier, titleType) && concertCode().any { it.isTitle() }
        val drawer = mutableClassDefBy(find("title of an album's song") { type -> type.methods.any { it.drawsTitle() } }.type).methods.first { it.drawsTitle() }
        val drawing = drawer.concertCode()
        val titleAt = drawing.indexOfFirst { it.isTitle() }
        val first = (drawing[titleAt] as RegisterRangeInstruction).startRegister
        // Three of the arguments before it take two registers.
        val star = first + 11
        val mask = (drawing[titleAt] as RegisterRangeInstruction).let { it.startRegister + it.registerCount - 1 }
        val maskAt = (titleAt downTo 0).first { (drawing[it] as? OneRegisterInstruction)?.registerA == mask && drawing[it] is NarrowLiteralInstruction }
        drawer.addInstructions(
            titleAt,
            """
                invoke-static/range { v${first + 1} .. v${first + 1} }, $ALBUM->isMarked($STRING)Z
                move-result v$star
                invoke-static/range { v${first + 1} .. v${first + 1} }, $ALBUM->unmark($STRING)$STRING
                move-result-object v${first + 1}
                invoke-static/range { v${first + 5} .. v${first + 6} }, $ALBUM->star(J)J
                move-result-wide v${first + 7}
            """,
        )
        val without = (drawing[maskAt] as NarrowLiteralInstruction).narrowLiteral
        if (without and (1 shl 5) != 0) fail("color of a title of an album")
        drawer.replaceInstruction(maskAt, "const/16 v$mask, ${without and (1 shl 8 or (1 shl 6)).inv()}")

        // The star is right behind the dots of a title that is cut off, without the space that other titles have.
        val title = drawing[titleAt].concertCall()!!
        val cut = classDefBy(title.definingClass).methods.first { it.name == title.name && it.parameters() == title.concertTypes() }.concertCode()
            .filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }.distinct()
            .firstOrNull { name -> classDefByOrNull { it.type == name }?.methods?.any { it.name == "invoke" && "…" in it.strings() } == true } ?: fail("titles that are cut off")
        mutableClassDefBy(cut).methods.first { it.name == "invoke" && "…" in it.strings() }.let { method ->
            val made = method.concertCode()
            val dots = made.indexOfFirst { (it as? ReferenceInstruction)?.reference.toString() == "…" }
            val join = (dots until made.size).first { made[it].concertCall()?.name == "concat" }
            // The name, the name with what follows it, and only what follows it.
            val follows = made.indices.filter { made[it].opcode == Opcode.IGET_OBJECT && made[it].field()!!.definingClass == cut && made[it].field()!!.type == STRING }
            if (follows.size != 3) fail("parts of a title that is cut off")
            method.replaceInstruction(join, "invoke-static { v${(made[join] as FiveRegisterInstruction).registerC} }, $ALBUM->cut($STRING)$STRING")
            method.addInstructions(follows[2] + 1, "invoke-static { v${(made[follows[2]] as TwoRegisterInstruction).registerA} }, $ALBUM->follows($STRING)V")
        }

        // And none before the number, where a mark for popular songs can be instead.
        val markClass = find("mark") { type -> type.methods.any { it.name == "<clinit>" && it.strings().containsAll(listOf("PopularityIcon", "FavoriteIcon")) } }.type
        val mark = names.findStatic("mark", markClass, listOf("Z", "Z"))
        fun Method.isMarked() = parameters().let { stateType in it && it[0] == modifier } && concertCode().any { it.concertCall()?.toString() == mark }
        val marked = mutableListOf<String>()
        classDefByOrNull { type -> if (type.methods.any { it.isMarked() }) marked += type.type; false }
        if (marked.size != 2) fail("marks of albums (${marked.size})")
        marked.forEach { type ->
            val owner = mutableClassDefBy(type)
            owner.addStatic("m3eOnlyPopular", markClass, listOf("Z", "Z"), 2, "const/4 p1, 0x0\ninvoke-static { p0, p1 }, $mark\nmove-result-object p0\nreturn-object p0")
            owner.methods.filter { it.isMarked() && it.name != "m3eOnlyPopular" }.forEach { method ->
                val at = method.concertCode().indexOfFirst { it.concertCall()?.toString() == mark }
                val call = method.concertCode()[at] as FiveRegisterInstruction
                method.replaceInstruction(at, "invoke-static { v${call.registerC}, v${call.registerD} }, $type->m3eOnlyPopular(ZZ)$markClass")
            }
        }
    }
}
