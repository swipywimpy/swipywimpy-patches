package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val ARTIST = "Lapp/m3e/extension/ArtistPage;"
private const val OBJECT = "Ljava/lang/Object;"
private const val LIST = "Ljava/util/List;"

/** The pages for concerts nearby, and the sheet to choose a city. */
internal val concertHubPatch: Patch = bytecodePatch {
    dependsOn(concertCardsPatch, colorRolesPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ concertHubPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        val shape = names.shape
        val background = names.findStatic("background", modifier, listOf(modifier, "J", shape))
        val round = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))
        val padding = names.padding(4)
        fun withString(text: String): MutableMethod {
            val type = classDefByOrNull { type -> type.methods.any { text in it.strings() } } ?: fail("concerts nearby")
            return mutableClassDefBy(type.type).methods.first { text in it.strings() }
        }
        fun MethodReference.isSame(method: Method) = definingClass == method.definingClass && name == method.name && concertTypes() == method.parameters()

        // Every item of these pages goes through one function.
        val lockup = withString("concert_hub_list_lockup")
        fun Method.isItem() = parameters().let { it.size == 11 && it[0] == modifier && it[1] == "I" && it[2] == LIST && it[4] == "Z" } &&
            concertCode().any { it.concertCall()?.isSame(lockup) == true }
        val items = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isItem() } } ?: fail("concerts nearby")).type)
        val item = items.methods.first { it.isItem() }
        val layout = item.parameters()[3]
        items.addStatic(
            "m3eConcert", modifier, listOf(OBJECT) + item.parameters().take(6), 13,
            """
                sget-object v0, $layout->Stacked:$layout
                if-ne p4, v0, :cover
                invoke-static { p6 }, $CONCERT->isGrid(Ljava/lang/String;)Z
                move-result v0
                if-nez v0, :other
                invoke-static { p0, p3, p2 }, $ARTIST->isConcertOfRoom(${OBJECT}${LIST}I)Z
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
                invoke-static { p0 }, $ARTIST->room($OBJECT)J
                move-result-wide v3
                invoke-static { p1, v3, v4, v0 }, $background
                move-result-object p1
                const/high16 v1, 0x41400000
                invoke-static { p1, v1, v2, v2, v2 }, $padding
                move-result-object p1
                return-object p1
                :cover
                sget-object v0, $layout->Swiping:$layout
                if-ne p4, v0, :other
                invoke-static { p3, p2 }, Lapp/m3e/extension/GridRows;->coverShift(${LIST}I)F
                move-result v0
                const/4 v1, 0x0
                cmpl-float v2, v0, v1
                if-eqz v2, :other
                invoke-static { p1, v0, v1 }, ${names.offset}
                move-result-object p1
                :other
                return-object p1
            """,
        )
        item.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p6 }, ${items.type}->m3eConcert(${OBJECT}${item.parameters().take(6).joinToString("")})$modifier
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

        // Cities that were found: a card for each, instead of lines between them.
        val row = withString("concert_hub_location_row")
        val rows = mutableClassDefBy(row.definingClass)
        val list = mutableClassDefBy((classDefByOrNull { type ->
            type.methods.any { m -> m.name == "invoke" && m.parameters().size == 4 && m.concertCode().any { it.concertCall()?.isSame(row) == true } }
        } ?: fail("list of cities")).type).methods.first { m -> m.name == "invoke" && m.concertCode().any { it.concertCall()?.isSame(row) == true } }
        list.apply {
            val at = concertCode().indexOfFirst { it.concertCall()?.isSame(row) == true }
            val first = (concertCode()[at] as RegisterRangeInstruction).startRegister
            val last = concertCode().take(at).last { it.opcode == Opcode.IF_GE } as TwoRegisterInstruction
            addInstructions(
                at,
                """
                    invoke-static { v$first, v${last.registerA}, v${last.registerB} }, $CONCERT->city(${OBJECT}II)V
                    const/4 v${first + 3}, 0x0
                """,
            )
        }
        rows.addStatic(
            "m3eCity", modifier, listOf(modifier, OBJECT), 8,
            """
                invoke-static { p1 }, $CONCERT->isCity($OBJECT)Z
                move-result v0
                if-eqz v0, :other
                invoke-static { p1 }, $CONCERT->cityTop($OBJECT)F
                move-result v0
                invoke-static { p1 }, $CONCERT->cityBottom($OBJECT)F
                move-result v1
                const/4 v2, 0x0
                invoke-static { v0, v0, v1, v1, v2 }, $round
                move-result-object v0
                const/high16 v1, 0x3f800000
                invoke-static { p0, v2, v1, v2, v1 }, $padding
                move-result-object p0
                invoke-static { p0, v0 }, ${names.clip}
                move-result-object p0
                invoke-static { }, $CONCERT->onSheet()J
                move-result-wide v2
                invoke-static { p0, v2, v3, v0 }, $background
                move-result-object p0
                :other
                return-object p0
            """,
        )
        rows.addStatic(
            "m3eInside", modifier, listOf(modifier, OBJECT), 5,
            """
                invoke-static { p1 }, $CONCERT->isCity($OBJECT)Z
                move-result v0
                if-eqz v0, :other
                const/high16 v0, 0x41800000
                const/4 v1, 0x0
                invoke-static { p0, v0, v1, v1, v1 }, $padding
                move-result-object p0
                :other
                return-object p0
            """,
        )
        row.apply {
            val all = concertCode()
            val tagAt = all.indexOfFirst { "concert_hub_location_row" == ((it as? ReferenceInstruction)?.reference as? com.android.tools.smali.dexlib2.iface.reference.StringReference)?.string } + 1
            val widthAt = (tagAt downTo 0).firstOrNull { all[it].concertCall()?.let { c -> c.returnType == modifier && c.concertTypes() == listOf(modifier, "F") } == true } ?: fail("row of a city")
            val result = (all[tagAt + 1] as OneRegisterInstruction).registerA
            // The register of the name, and the one of the width, are not in use yet or anymore.
            val spare = (all[tagAt - 1] as OneRegisterInstruction).registerA
            addInstructions(
                tagAt + 2,
                """
                    move-object/from16 v$spare, p0
                    invoke-static { v$result, v$spare }, ${rows.type}->m3eInside($modifier$OBJECT)$modifier
                    move-result-object v$result
                """,
            )
            val width = all[widthAt] as FiveRegisterInstruction
            addInstructions(
                widthAt - 1,
                """
                    move-object/from16 v${width.registerD}, p0
                    invoke-static { v${width.registerC}, v${width.registerD} }, ${rows.type}->m3eCity($modifier$OBJECT)$modifier
                    move-result-object v${width.registerC}
                """,
            )
        }

        // The word for clearing recent places is in Apple's red. It is the second color there, after that of the heading.
        withString("concert_hub_location_section").apply {
            val colors = concertCode().indices.filter { i ->
                concertCode()[i].opcode == Opcode.IGET_WIDE && ((concertCode()[i] as ReferenceInstruction).reference as FieldReference).definingClass.let { t -> (classDefByOrNull { it.type == t }?.fields?.count { it.type == "J" } ?: 0) > 30 }
            }
            val at = colors.getOrNull(1) ?: fail("color for clearing")
            val register = (concertCode()[at] as TwoRegisterInstruction).registerA
            addInstructions(at + 1, "invoke-static { }, $CONCERT->primary()J\nmove-result-wide v$register")
        }

        // The search field: a pill with one color, instead of a gray box with a line around it.
        val screen = classDefByOrNull { type -> type.methods.any { "concert_hub_location_screen" in it.strings() } }!!
        val fields = mutableClassDefBy(screen.type)
        val field = fields.methods.firstOrNull { it.parameters().let { p -> p.size == 5 && p[0] == "Ljava/lang/String;" && p[1].contains("ConcertHubLocationPickerFragment") } } ?: fail("search field for cities")
        val borderAt = field.concertCode().indexOfFirst { i -> i.concertCall()?.let { it.returnType == modifier && it.concertTypes() == listOf("F", "J", modifier, shape) } == true }
        if (borderAt < 0) fail("line around the search field")
        fields.addStatic(
            "m3eField", modifier, listOf("F", "J", modifier, shape), 9,
            """
                const/high16 v0, 0x41e00000
                const/4 v2, 0x0
                invoke-static { v0, v0, v0, v0, v2 }, $round
                move-result-object v0
                invoke-static { p3, v0 }, ${names.clip}
                move-result-object p3
                invoke-static { }, $CONCERT->onSheet()J
                move-result-wide v2
                invoke-static { p3, v2, v3, v0 }, $background
                move-result-object p3
                return-object p3
            """,
        )
        val border = field.concertCode()[borderAt] as FiveRegisterInstruction
        field.replaceInstruction(
            borderAt,
            "invoke-static { v${border.registerC}, v${border.registerD}, v${border.registerE}, v${border.registerF}, v${border.registerG} }, ${fields.type}->m3eField(FJ$modifier$shape)$modifier",
        )

        // The buttons for city, dates and genres are a connected group, like the months on the Replay page.
        fun MethodReference.isChip() = returnType == "V" && concertTypes().let { it.size == 13 && it[0] == "Z" && it[3] == modifier && it[4] == "Z" && it[6] == shape }
        items.addStatic(
            "m3eFilter", shape, listOf("Z", "I"), 7,
            """
                invoke-static { p1, p0 }, $CONCERT->filterShape(IZ)$OBJECT
                move-result-object v0
                if-nez v0, :known
                invoke-static { p1, p0 }, $CONCERT->filterStart(IZ)F
                move-result v1
                invoke-static { p1, p0 }, $CONCERT->filterEnd(IZ)F
                move-result v2
                const/4 v3, 0x0
                invoke-static { v1, v2, v2, v1, v3 }, $round
                move-result-object v0
                invoke-static { p1, p0, v0 }, $CONCERT->setFilterShape(IZ$OBJECT)V
                :known
                check-cast v0, $shape
                return-object v0
            """,
        )
        listOf("location", "date", "genre").forEachIndexed { place, name ->
            items.addStatic(
                "m3eFilter$place", shape, listOf("Z"), 2,
                "const/4 v0, $place\ninvoke-static { p0, v0 }, ${items.type}->m3eFilter(ZI)$shape\nmove-result-object v0\nreturn-object v0",
            )
            withString("concert_hub_${name}_filter_chip").apply {
                val at = concertCode().indexOfFirst { it.concertCall()?.isChip() == true }
                if (at < 0) fail("button for the $name of concerts")
                val first = (concertCode()[at] as RegisterRangeInstruction).startRegister
                addInstructions(at, "invoke-static/range { v$first .. v$first }, ${items.type}->m3eFilter$place(Z)$shape\nmove-result-object v${first + 6}")
            }
        }
        // 2dp between them instead of 8. They begin 8dp lower, and the title is 15dp higher, so both are where they are on that page.
        items.addStatic(
            "m3eLower", modifier, listOf(modifier), 3,
            """
                const/4 v0, 0x0
                const/high16 v1, 0x41000000
                invoke-static { p0, v0, v1, v0, v0 }, $padding
                move-result-object p0
                return-object p0
            """,
        )
        val filters = withString("concert_hub_filter_row")
        filters.apply {
            val code = concertCode()
            val sidesAt = code.indexOfFirst { i -> i.concertCall()?.let { it.returnType == modifier && it.concertTypes() == listOf(modifier, "F", "F", "F", "F", "I") } == true } + 1
            val gapAt = code.withIndex().indexOfFirst { (at, it) -> at > sidesAt && it is NarrowLiteralInstruction && it.narrowLiteral == 8f.toRawBits() }
            if (sidesAt == 0 || gapAt < 0) fail("row of buttons for concerts")
            replaceInstruction(gapAt, "const/high16 v${(code[gapAt] as OneRegisterInstruction).registerA}, 0x40000000")
            val sides = (code[sidesAt] as OneRegisterInstruction).registerA
            addInstructions(sidesAt + 1, "invoke-static/range { v$sides .. v$sides }, ${items.type}->m3eLower($modifier)$modifier\nmove-result-object v$sides")
        }
        // The list of the page begins with the title and then these buttons. The title is a constant of a class of its own.
        fun made(method: Method) = method.concertCode().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }
        fun type(name: String) = classDefByOrNull { it.type == name } ?: fail("class $name")
        val rowItem = classDefByOrNull { type -> type.methods.any { m -> m.name == "invoke" && m.parameters().size == 3 && m.concertCode().any { it.concertCall()?.isSame(filters) == true } } }
            ?: fail("row of buttons for concerts")
        val contents = classDefByOrNull { type -> type.methods.any { m -> m.name == "invoke" && rowItem.type in made(m) } }
            ?.methods?.first { m -> m.name == "invoke" && rowItem.type in made(m) } ?: fail("page with concerts")
        val constant = contents.concertCode().first { it.opcode == Opcode.SGET_OBJECT }.let { (it as ReferenceInstruction).reference as FieldReference }
        val creator = type(constant.definingClass).methods.first { it.name == "<clinit>" }
        val title = mutableClassDefBy(made(creator).first()).methods.first { it.name == "invoke" && it.parameters().size == 3 }
        title.apply {
            val code = concertCode()
            val sidesAt = code.indexOfFirst { i -> i.concertCall()?.let { it.returnType == modifier && it.concertTypes() == listOf(modifier, "F", "F", "I") } == true } + 1
            if (sidesAt == 0) fail("title of the page with concerts")
            val sides = (code[sidesAt] as OneRegisterInstruction).registerA
            items.addStatic(
                "m3eTitle", modifier, listOf(modifier), 3,
                "const/4 v0, 0x0\nconst/high16 v1, ${(-15f).toRawBits()}\ninvoke-static { p0, v0, v1 }, ${names.offset}\nmove-result-object p0\nreturn-object p0",
            )
            addInstructions(sidesAt + 1, "invoke-static/range { v$sides .. v$sides }, ${items.type}->m3eTitle($modifier)$modifier\nmove-result-object v$sides")
        }
    }
}
