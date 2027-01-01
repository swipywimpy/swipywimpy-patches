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
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val ARTIST = "Lapp/m3e/extension/ArtistPage;"
private const val STRING = "Ljava/lang/String;"
private const val DATE = "Ljava/time/LocalDateTime;"
private const val LIST = "Ljava/util/List;"

/** The page of an artist: lists as cards, connected buttons, and no glass edges in the header. */
internal val artistPatch: Patch = bytecodePatch {
    dependsOn(gridRowsPatch, composeButtonsPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ artistPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun find(what: String, matches: (ClassDef) -> Boolean) = classDefByOrNull(matches) ?: fail(what)

        /** Replaces a decimal number that must be there exactly [times] times. */
        fun MutableMethod.number(what: String, from: Float, to: Float, times: Int = 1) {
            val all = code()
            val found = all.indices.filter { (all[it] as? NarrowLiteralInstruction)?.narrowLiteral == from.toRawBits() && all[it].opcode.name.startsWith("const") }
            if (found.size != times) fail("$what of artist pages")
            found.forEach { replaceInstruction(it, "const v${(all[it] as OneRegisterInstruction).registerA}, 0x${to.toRawBits().toString(16)}") }
        }

        val names = ComposeNames(this)
        val modifier = names.modifier
        val shape = names.shape
        val background = names.findStatic("background", modifier, listOf(modifier, "J", shape))
        val round = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))
        val padding = names.padding(4)

        // Every item of the page goes through one function.
        fun Method.isItem() = parameters().let { it.size == 11 && it[0] == modifier && it[1] == "I" && it[2] == LIST && it[4] == "Z" } &&
            strings().containsAll(listOf("ESSENTIALS", "MORE_TO_HEAR"))
        val items = mutableClassDefBy(find("items of artist pages") { type -> type.methods.any { it.isItem() } }.type)
        val item = items.methods.first { it.isItem() }
        val layout = item.parameters()[3]
        val composer = item.parameters()[9]
        items.addStatic(
            "m3eRow", modifier, item.parameters().take(10), 18,
            """
                sget-object v0, $layout->Stacked:$layout
                if-ne p3, v0, :cover
                invoke-static { p2, p1 }, $ARTIST->isRow(${LIST}I)Z
                move-result v0
                if-eqz v0, :other
                move-object/from16 v0, p9
                ${readCurrentSong(composer)}
                invoke-static { p2, p1, v2, v3 }, $ARTIST->row(${LIST}I${STRING}Z)J
                move-result-wide v4
                invoke-static { p1 }, $ARTIST->top(I)F
                move-result v0
                invoke-static { p2, p1 }, $ARTIST->bottom(${LIST}I)F
                move-result v1
                const/4 v2, 0x0
                invoke-static { v0, v0, v1, v1, v2 }, $round
                move-result-object v0
                invoke-static { p2, p1 }, $ARTIST->outside(${LIST}I)F
                move-result v1
                const/high16 v2, 0x3f800000
                const/high16 v3, 0x41200000
                invoke-static { p0, v1, v2, v3, v2 }, $padding
                move-result-object p0
                invoke-static { p0, v0 }, ${names.clip}
                move-result-object p0
                invoke-static { p0, v4, v5, v0 }, $background
                move-result-object p0
                invoke-static { p2, p1 }, $ARTIST->inside(${LIST}I)F
                move-result v1
                invoke-static { p2, p1 }, $ARTIST->height(${LIST}I)F
                move-result v3
                const/4 v2, 0x0
                invoke-static { p0, v1, v3, v2, v3 }, $padding
                move-result-object p0
                invoke-static { p2, p1 }, $ARTIST->pull(${LIST}I)F
                move-result v1
                invoke-static { p0, v1, v2 }, ${names.offset}
                move-result-object p0
                return-object p0
                :cover
                invoke-static { p2, p1 }, Lapp/m3e/extension/GridRows;->coverShift(${LIST}I)F
                move-result v1
                const/4 v2, 0x0
                cmpl-float v0, v1, v2
                if-eqz v0, :other
                invoke-static { p0, v1, v2 }, ${names.offset}
                move-result-object p0
                :other
                return-object p0
            """,
        )
        // The last number tells which of the others are known to never change. That is no longer true for the modifier.
        item.addInstructions(
            0,
            """
                invoke-static/range { p1 .. p10 }, ${items.type}->m3eRow(${item.parameters().take(10).joinToString("")})$modifier
                move-result-object v0
                move-object/from16 v1, p1
                if-eq v0, v1, :same
                move-object/from16 p1, v0
                const/16 p5, 0x0
                move/from16 v0, p11
                and-int/lit8 v0, v0, -0xf
                move/from16 p11, v0
                :same
                nop
            """,
        )

        // The rows below an album, which also begin where their heading does.
        fun Method.isAlbumItem() = parameters() == item.parameters() && returnType == "V" && "other-versions" in strings()
        shiftCovers(names, find("items of album pages") { type -> type.methods.any { it.isAlbumItem() } }.type)

        // The date of a concert: a tile with a month in Apple's red above the day.
        val rowFunction = item.code().firstNotNullOfOrNull { i ->
            i.call()?.takeIf { it.name == item.name && it.types() == item.parameters() }?.definingClass
        } ?: fail("concerts of artist pages")
        // All concerts of an artist, behind the heading, are drawn by that function directly. That page has the normal
        // colors of the app, and the same space on both sides. So has the page of a concert, but with colors from a picture.
        val rows = mutableClassDefBy(rowFunction)
        mutableClassDefBy("Lcom/apple/android/music/concerts/ConcertDetailsFragment;").methods.first { it.name == "<init>" }.apply {
            val at = code().indexOfFirst { it.opcode == Opcode.IPUT_OBJECT && it.field()!!.type == rows.type }
            if (at < 0) fail("page of a concert")
            addInstructions(at + 1, "invoke-static { v${(code()[at] as TwoRegisterInstruction).registerA} }, $ARTIST->tint(Ljava/lang/Object;)V")
        }
        val row = rows.methods.first { it.name == item.name && it.parameters() == item.parameters() }
        rows.addStatic(
            "m3eConcert", modifier, listOf("Ljava/lang/Object;") + item.parameters().take(4), 11,
            """
                sget-object v0, $layout->Stacked:$layout
                if-ne p4, v0, :other
                invoke-static { p0, p3, p2 }, $ARTIST->isConcertOfRoom(Ljava/lang/Object;${LIST}I)Z
                move-result v0
                if-eqz v0, :other
                invoke-static { p2 }, $ARTIST->top(I)F
                move-result v0
                invoke-static { p3, p2 }, $ARTIST->bottom(${LIST}I)F
                move-result v1
                const/4 v2, 0x0
                invoke-static { v0, v0, v1, v1, v2 }, $round
                move-result-object v0
                const/high16 v1, 0x3f800000
                invoke-static { p1, v2, v1, v2, v1 }, $padding
                move-result-object p1
                invoke-static { p1, v0 }, ${names.clip}
                move-result-object p1
                invoke-static { p0 }, $ARTIST->room(Ljava/lang/Object;)J
                move-result-wide v3
                invoke-static { p1, v3, v4, v0 }, $background
                move-result-object p1
                const/high16 v1, 0x41400000
                const/high16 v3, 0x40c00000
                invoke-static { p1, v1, v3, v2, v3 }, $padding
                move-result-object p1
                :other
                return-object p1
            """,
        )
        row.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p4 }, ${rows.type}->m3eConcert(Ljava/lang/Object;${item.parameters().take(4).joinToString("")})$modifier
                move-result-object v0
                move-object/from16 v1, p1
                if-eq v0, v1, :same
                move-object/from16 p1, v0
                const/16 p5, 0x0
                move/from16 v0, p11
                and-int/lit8 v0, v0, -0xf
                move/from16 p11, v0
                :same
                nop
            """,
        )
        val concerts = find("concerts of artist pages") { it.type == rowFunction }.methods.first { it.name == item.name && it.parameters() == item.parameters() }
            .code().mapNotNull { it.call() }.firstOrNull { it.types().take(2) == listOf(modifier, DATE) } ?: fail("concerts of artist pages")
        val dateCall = find("row of a concert") { it.type == concerts.definingClass }.methods.first { it.name == concerts.name && it.parameters() == concerts.types() }
            .code().mapNotNull { it.call() }.firstOrNull { it.types().take(2) == listOf(modifier, DATE) } ?: fail("date of a concert")
        val style = dateCall.types()[2]
        val size = find("size of a date") { it.type == style }.methods.first { it.name == "<init>" }.code().first { it.opcode == Opcode.IPUT }.field()!!
        fun Method.colors() = code().let { c -> c.indices.filter { c[it].opcode == Opcode.IGET_WIDE && classDefByOrNull { t -> t.type == c[it].field()!!.definingClass }?.fields?.count { f -> f.type == "J" }.let { n -> n != null && n > 30 } } }
        fun made(by: String, what: String) = find(what) { type ->
            type.type != by && type.methods.any { m -> m.name == "invoke" && m.colors().isNotEmpty() } &&
                find(what) { it.type == by }.methods.any { m -> m.code().any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == type.type } }
        }
        val tile = mutableClassDefBy(made(dateCall.definingClass, "tile of a date").type)
        tile.methods.first { it.name == "invoke" }.apply {
            // The second color is the one of the tile, after that of its edge.
            val at = colors().getOrNull(1) ?: fail("color of a date")
            val color = (code()[at] as TwoRegisterInstruction).registerA
            val styleRegister = (code().first { it.opcode == Opcode.IGET && it.field().toString() == size.toString() } as TwoRegisterInstruction).registerB
            addInstructions(
                at + 1,
                """
                    iget v${color + 2}, v$styleRegister, $size
                    invoke-static/range { v$color .. v${color + 2} }, $ARTIST->date(JF)J
                    move-result-wide v$color
                """,
            )
            // The one after the color holds the page, and the next one is only used later.
            val edge = (code()[colors()[0]] as TwoRegisterInstruction).registerA
            addInstructions(
                colors()[0] + 1,
                """
                    iget v${edge + 3}, v$styleRegister, $size
                    invoke-static { v$edge, v${edge + 1}, v${edge + 3} }, $ARTIST->dateEdge(JF)J
                    move-result-wide v$edge
                """,
            )
        }
        mutableClassDefBy(made(tile.type, "text of a date").type).methods.first { it.name == "invoke" }.apply {
            val found = colors()
            if (found.size != 2) fail("color of a month")
            // The month gets the color of the day.
            val month = code()[found[0]] as TwoRegisterInstruction
            replaceInstruction(found[0], "iget-wide v${month.registerA}, v${month.registerB}, ${code()[found[1]].field()}")
        }

        // The buttons of the header. All three are drawn by one function.
        fun Method.isRow() = parameters().let { it.size == 11 && it[0] == modifier && it[2] == "Z" && it[3] == "J" && it[4] == it[5] && it[5] == it[6] && it[9] == composer }
        val header = mutableClassDefBy(find("buttons of artist pages") { type -> type.methods.any { it.isRow() } }.type)
        val buttons = header.methods.first { it.isRow() }
        val buttonCall = buttons.code().mapNotNull { it.call() }.groupBy { it.toString() }.values.firstOrNull { it.size == 3 && it[0].types().size == 12 }?.first()
            ?: fail("button of artist pages")
        if (buttonCall.types().let { it[2] != "I" || it[5] != "J" || it[6] != "J" || it[7] != "Z" }) fail("button of artist pages")
        buttons.number("size of small buttons", 48f, 56f, 2)
        // The space between them, and the function for it.
        val width = buttons.code().mapNotNull { it.call() }.groupBy { it.toString() }.values
            .firstOrNull { it.size == 2 && it[0].returnType == modifier && it[0].types() == listOf(modifier, "F") }?.first() ?: fail("space between buttons of artist pages")
        buttons.number("space between buttons", 24f, 4f)

        val button = header.methods.first { it.name == buttonCall.name && it.parameters() == buttonCall.types() }
        button.number("edge of buttons", 0.04f, 0f)
        button.number("glass of buttons", 0.08f, 0f)
        // Not on glass.
        val glassAt = button.code().let { all ->
            all.indices.singleOrNull { all[it].opcode == Opcode.INVOKE_STATIC && all[it].call()!!.let { c -> c.returnType == "Z" && c.types() == listOf(composer) } }
        } ?: fail("glass of artist pages")
        val then = button.code().mapNotNull { it.call() }.firstOrNull { it.definingClass == modifier && it.types() == listOf(modifier) && it.returnType == modifier } ?: fail("modifier")
        val empty = button.code().firstNotNullOfOrNull { i -> i.field()?.takeIf { i.opcode == Opcode.SGET_OBJECT && it.type != modifier && classDefByOrNull { t -> t.type == it.type }?.interfaces?.contains(modifier) == true } }
            ?: fail("empty modifier")
        // On its way to the surface, which makes it a square, a small button gets its width.
        header.addStatic(
            "m3eWide", modifier, listOf(modifier), 3,
            """
                invoke-static { }, $ARTIST->isMain()Z
                move-result v0
                if-nez v0, :main
                sget-object v0, $empty
                const/high16 v1, 0x42900000
                invoke-static { v0, v1 }, $width
                move-result-object v0
                invoke-interface { v0, p0 }, $then
                move-result-object p0
                :main
                return-object p0
            """,
        )
        val all = button.code()
        val surfaceAt = all.indices.lastOrNull { all[it].opcode == Opcode.INVOKE_STATIC_RANGE && all[it].call()!!.types().let { t -> t.size > 10 && t[0] == modifier && t[1] == modifier && t[2] == "F" } }
            ?: fail("surface of buttons of artist pages")
        fun List<Instruction>.start() = indices.singleOrNull { this[it].call()?.name?.startsWith("m3eStart") == true } ?: fail("shape of buttons of artist pages")
        fun List<Instruction>.number() = this[start()].call()!!.name.removePrefix("m3eStart").toInt()
        val rounded = names.roundedShape
        val corner = composeButtons.corner
        header.addStatic(
            "m3eSide", "V", listOf("I"), 6,
            """
                invoke-static { p0 }, $ARTIST->side(I)I
                move-result v4
                if-eqz v4, :alone
                const/4 v0, 0x0
                invoke-static { v0 }, $ARTIST->corner(Z)Ljava/lang/Object;
                move-result-object v1
                check-cast v1, $corner
                const/4 v0, 0x1
                invoke-static { v0 }, $ARTIST->corner(Z)Ljava/lang/Object;
                move-result-object v2
                check-cast v2, $corner
                const/4 v0, 0x1
                new-instance v3, $rounded
                if-ne v4, v0, :last
                invoke-direct { v3, v1, v2, v2, v1 }, ${composeButtons.newShape}
                goto :set
                :last
                invoke-direct { v3, v2, v1, v1, v2 }, ${composeButtons.newShape}
                :set
                invoke-static { p0, v3 }, Lapp/m3e/extension/RoundButtons;->setShape(ILjava/lang/Object;)V
                :alone
                return-void
            """,
        )
        // From the end, so that positions stay right.
        val surface = (all[surfaceAt] as RegisterRangeInstruction).startRegister
        button.addInstructions(
            surfaceAt,
            """
                invoke-static/range { v$surface .. v$surface }, ${header.type}->m3eWide($modifier)$modifier
                move-result-object v$surface
            """,
        )
        button.replaceInstruction(glassAt + 1, "const/16 v${(all[glassAt + 1] as OneRegisterInstruction).registerA}, 0x0")
        header.addStatic(
            "m3eMark", "V", emptyList(), 1,
            "const/16 v0, ${all.number()}\ninvoke-static { v0 }, $ARTIST->mark(I)V\ninvoke-static { v0 }, ${header.type}->m3eSide(I)V\nreturn-void",
        )
        button.addInstructions(all.start() + 1, "invoke-static { }, ${header.type}->m3eMark()V")
        // Another function draws the surface, and has a shape of its own.
        val surfaceCall = all[surfaceAt].call()!!
        val surfaceFunction = mutableClassDefBy(surfaceCall.definingClass).methods.first { it.name == surfaceCall.name && it.parameters() == surfaceCall.types() }
        val surfaceCode = surfaceFunction.code()
        header.addStatic(
            "m3eSurface", "V", emptyList(), 1,
            "const/16 v0, ${surfaceCode.number()}\ninvoke-static { v0 }, ${header.type}->m3eSide(I)V\nreturn-void",
        )
        surfaceFunction.addInstructions(surfaceCode.start() + 1, "invoke-static { }, ${header.type}->m3eSurface()V")
        button.addInstructions(
            0,
            """
                invoke-static/range { p5 .. p9 }, $ARTIST->tonal(JJZ)J
                move-result-wide p7
                move/from16 v0, p2
                move/from16 v1, p9
                invoke-static { v0, v1 }, $ARTIST->button(IZ)V
            """,
        )

        // Glass has a bright edge, which is an inner shadow. It is made once for the header, and once for the new release.
        fun shadows(type: String) = mutableClassDefBy(type).methods.first { it.name == "<clinit>" }.let {
            it.number("edge of glass", 0.4f, 0f)
            it.number("shadow of buttons", 0.1f, 0f)
        }
        val edge = button.code().first { i -> i.opcode == Opcode.SGET_OBJECT && i.field()!!.let { f -> classDefByOrNull { it.type == f.type }?.methods?.any { it.name == "<init>" && it.parameters() == listOf("F", "J", "F", "J", "F") } == true } }.field()!!
        shadows(edge.definingClass)
        fun Method.makesRelease() = name == "invoke" && code().let { c ->
            c.any { i -> i.field()?.let { it.type == edge.type && it.definingClass != edge.definingClass } == true } &&
                c.any { (it as? NarrowLiteralInstruction)?.narrowLiteral == 0.05f.toRawBits() }
        }
        val release = mutableClassDefBy(find("new release") { type -> type.methods.any { it.makesRelease() } }.type).methods.first { it.makesRelease() }
        val sizes = release.code().firstNotNullOf { i -> i.field()?.takeIf { it.type == edge.type } }.definingClass
        shadows(sizes)
        mutableClassDefBy(sizes).methods.first { it.name == "<clinit>" }.number("line around the new release", 0.08f, 0f)
        release.number("color of the new release", 0.05f, 0.07f)

        // The label for concerts gets the size of a small button, and no line around it.
        val badge = find("label of artist pages") { type -> type.methods.any { m -> m.strings().any { it.startsWith("ArtistHeaderBadgeStyle(") } } }.type
        mutableClassDefBy(badge).methods.first { it.name == "<init>" }.apply {
            number("color of the label", 0.12f, 0.2f)
            number("line around the label", 0.16f, 0f)
        }
        fun Method.isBadge() = returnType == "V" && AccessFlags.STATIC.isSet(accessFlags) && parameters().let { it.size == 6 && it[0] == modifier && it[1] == STRING } &&
            code().any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == badge }
        mutableClassDefBy(find("label of artist pages") { type -> type.methods.any { it.isBadge() } }.type).methods.first { it.isBadge() }.apply {
            number("corners of the label", 14f, 16f, 2)
            number("height of the label", 28f, 32f)
        }
    }
}
