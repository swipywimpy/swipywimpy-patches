package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val ROWS = "Lapp/m3e/extension/SearchRows;"
private const val HINT = "Lcom/apple/android/music/mediaapi/models/Search2Hint;"

/** Results, recent searches and suggestions on the Search screen, as groups of rows instead of lines between them. */
internal val searchPatch: Patch = bytecodePatch {
    dependsOn(screenPatch, pinsCardPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ searchPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun type(name: String) = classDefByOrNull { it.type == name } ?: fail("class $name")

        // row(modifier, index, list, kind of list, has divider, ...).
        fun Instruction.isRow() = opcode == Opcode.INVOKE_INTERFACE_RANGE && call()!!.let { call ->
            call.returnType == "V" && call.types().let {
                it.size == 11 && it[0] == modifier && it[1] == "I" && it[2] == "Ljava/util/List;" && it[4] == "Z" && it[10] == "I"
            }
        }
        // Only the lists on the Search screen also log what was seen. Rows on other screens have cards of their own.
        fun Method.isList() = name == "invoke" && code().let { code ->
            code.count { it.isRow() } == 1 && code.any { it.call()?.name == "getMetricImpressionLogger" } &&
                code.any { it.opcode == Opcode.SGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).name == "Stacked" }
        }
        // suggestion(modifier, search term, term in its language, shown term, has divider, on click, composer, changed)
        fun MethodReference.isSuggestion() = returnType == "V" && types().let {
            it.size == 8 && it[0] == modifier && it.subList(1, 4).all { type -> type == "Ljava/lang/String;" } && it[4] == "Z" && it[7] == "I"
        }
        fun Method.isSuggestions() = name == "invoke" && code().let { code ->
            code.any { it.call()?.definingClass == HINT } && code.any { it.call()?.isSuggestion() == true }
        }
        // The pages behind "see all", which show the list that they are made with.
        fun Method.isPage() = name == "invoke" && parameterTypes.size == 4 && !isList() && code().let { code ->
            code.count { it.isRow() } == 1 && code.any { it.opcode == Opcode.IGET_BOOLEAN } &&
                code.any { it.opcode == Opcode.SGET_OBJECT && (it as ReferenceInstruction).reference.let { field -> field is FieldReference && field.name == "Stacked" } }
        }
        val pages = mutableListOf<String>()
        val lists = mutableListOf<String>()
        val suggestions = mutableListOf<String>()
        classDefByOrNull { type ->
            if (type.methods.any { it.isList() }) lists += type.type
            if (type.methods.any { it.isPage() }) pages += type.type
            if (type.methods.any { it.isSuggestions() }) suggestions += type.type
            false
        }
        if (lists.size != 3) fail("lists on the Search screen (${lists.size})")
        if (pages.size != 1) fail("lists on pages of their own (${pages.size})")
        if (suggestions.size != 1) fail("suggestions (${suggestions.size})")

        val rows = mutableClassDefBy(ROWS)

        // The categories, with the same space between rows as between columns: 12dp. Other screens use the same grid.
        fun Method.isScreen() = name == "invoke" && "shadow-search-bar" in strings()
        val screen = classDefByOrNull { type -> type.methods.any { it.isScreen() } }?.methods?.first { it.isScreen() } ?: fail("categories")
        fun Method.isGrid() = strings().any { it.startsWith("numOfColumns must be") }
        val gridClass = classDefByOrNull { type -> type.methods.any { it.isGrid() } } ?: fail("grid of categories")
        val grid = screen.code().indexOfFirst { it.call()?.definingClass == gridClass.type }
        if (grid == -1) fail("grid on the Search screen")
        val gridCall = screen.code()[grid].call()!!
        val clickType = gridCall.types().withIndex().first { (at, it) -> at > 4 && it.startsWith("L") }
        val clickRegister = (screen.code()[grid] as RegisterRangeInstruction).startRegister + clickType.index
        val click = screen.code().take(grid).last { it.opcode == Opcode.NEW_INSTANCE && (it as OneRegisterInstruction).registerA == clickRegister }
            .let { (it as ReferenceInstruction).reference.toString() }
        val metrics = classDefByOrNull { type -> type.methods.any { it.name == "toString" && it.strings().any { text -> text.startsWith("GridSize(gridSpec=") } } }
            ?: fail("sizes of grids")
        val gridRow = gridClass.methods.first { it.isGrid() }.code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }
            .single { name -> type(name).let { it.instanceFields.any { field -> field.type == clickType.value } && it.instanceFields.any { field -> field.type == "Ljava/util/List;" } } }
        val clickField = type(gridRow).instanceFields.single { it.type == clickType.value }
        rows.addStatic(
            "m3eGap", "F", listOf("F", "Ljava/lang/Object;"), 3,
            """
                check-cast p1, $gridRow
                iget-object v0, p1, $gridRow->${clickField.name}:${clickField.type}
                instance-of v0, v0, $click
                if-eqz v0, :same
                const/high16 p0, 0x41400000
                :same
                return p0
            """,
        )
        mutableClassDefBy(gridRow).methods.first { it.name == "invoke" && it.parameterTypes.size == 4 }.let { method ->
            val at = method.code().indexOfFirst {
                it.opcode == Opcode.IGET && ((it as ReferenceInstruction).reference as FieldReference).definingClass == metrics.type
            }
            if (at == -1) fail("space between categories")
            val gap = (method.code()[at] as TwoRegisterInstruction).registerA
            // The register of the row itself is far up, but it was copied to this one at the start.
            val self = (method.code().first { it.opcode == Opcode.IGET && ((it as ReferenceInstruction).reference as FieldReference).definingClass == gridRow } as TwoRegisterInstruction).registerB
            method.addInstructions(at + 1, "invoke-static { v$gap, v$self }, $ROWS->m3eGap(FLjava/lang/Object;)F\nmove-result v$gap")
        }
        // The space between the search field and the categories, 12dp as well. The field has nearly 2dp below it already.
        fun Method.heights() = code().indices.filter { code()[it].opcode == Opcode.IGET && ((code()[it] as ReferenceInstruction).reference as FieldReference).type == "F" }
        val made = screen.code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }.distinct()
        fun part(what: String, test: (Method) -> Boolean) = made.firstNotNullOfOrNull { name ->
            type(name).methods.firstOrNull { it.name == "invoke" && it.heights().size == 1 && test(it) }
        }?.let { found -> mutableClassDefBy(found.definingClass).methods.first { it.name == "invoke" && it.parameters() == found.parameters() } } ?: fail(what)
        fun MutableMethod.height(value: Float) {
            val at = heights().single()
            replaceInstruction(at, "const v${(code()[at] as TwoRegisterInstruction).registerA}, ${value.toRawBits()}")
        }
        part("space for the search field") { it.parameterTypes.size == 4 }.height(10.2f)
        // An offer can come before the categories. The space after it was there even if the offer was not, so now it is part of it.
        fun MethodReference.isOffer() = returnType == "V" && types().let {
            it.size == 6 && it[0] == "Lcom/apple/android/music/mediaapi/models/MediaEntity;" && it[1].startsWith("Lcom/apple/android/music/search3/") && it[5] == "I"
        }
        val offered = part("offer on the Search screen") { method -> method.code().any { it.call()?.isOffer() == true } }
        val offer = offered.code().firstNotNullOf { i -> i.call()?.takeIf { it.isOffer() } }
        offered.height(0f)
        rows.addStatic(
            "m3eOffer", modifier, listOf(modifier), 3,
            """
                const/4 v0, 0x0
                const/high16 v1, 0x41800000
                invoke-static { p0, v0, v0, v0, v1 }, ${names.padding(4)}
                move-result-object p0
                return-object p0
            """,
        )
        mutableClassDefBy(offer.definingClass).methods.first { it.name == offer.name && it.parameters() == offer.types() }.let { method ->
            val width = method.code().indexOfFirst { i -> i.call()?.let { it.returnType == modifier && it.types() == listOf(modifier, "F") } == true }
            if (width == -1) fail("offer on the Search screen")
            val register = (method.code()[width + 1] as OneRegisterInstruction).registerA
            method.addInstructions(width + 2, "invoke-static/range { v$register .. v$register }, $ROWS->m3eOffer($modifier)$modifier\nmove-result-object v$register")
        }
        rows.interfaces.add(drawFunction)
        // The app keeps 20dp at the sides of the contents. That is where the card starts, so they move in by 10dp.
        fun card(above: String, make: String) = """
            $above
            const/4 v1, 0x0
            invoke-static { p0, v1, v0, v1, v1 }, ${names.padding(4)}
            move-result-object p0
            $make
            move-result-object v0
            check-cast v0, $drawFunction
            invoke-static { p0, v0 }, $drawInstead
            move-result-object p0
            const/high16 v0, 0x41200000
            const/4 v1, 0x0
            invoke-static { p0, v0, v1 }, ${names.padding(2)}
            move-result-object p0
            return-object p0
        """
        rows.addStatic(
            "m3eRow", modifier, listOf(modifier, "I", "Ljava/util/List;"), 5,
            card(
                "invoke-static { p1 }, $ROWS->above(I)F\nmove-result v0",
                "invoke-static { p1, p2 }, $ROWS->row(ILjava/util/List;)Ljava/lang/Object;",
            ),
        )
        rows.addStatic(
            "m3eSuggestion", modifier, listOf(modifier, "Ljava/lang/String;"), 4,
            card(
                "invoke-static { p1 }, $ROWS->aboveSuggestion(Ljava/lang/String;)F\nmove-result v0",
                "invoke-static { p1 }, $ROWS->suggestion(Ljava/lang/String;)Ljava/lang/Object;",
            ),
        )

        rows.addStatic(
            "m3ePageRow", modifier, listOf(modifier, "I", "Ljava/util/List;"), 4,
            """
                invoke-static { p1, p2 }, $ROWS->isCard(ILjava/util/List;)Z
                move-result v0
                if-eqz v0, :plain
                invoke-static { p0, p1, p2 }, $ROWS->m3eRow(${modifier}ILjava/util/List;)$modifier
                move-result-object p0
                :plain
                return-object p0
            """,
        )
        pages.forEach { name ->
            val page = mutableClassDefBy(name).methods.first { it.isPage() }
            val at = page.code().indexOfFirst { it.isRow() }
            val first = (page.code()[at] as RegisterRangeInstruction).startRegister
            page.addInstructions(
                at,
                """
                    invoke-static/range { v${first + 1} .. v${first + 3} }, $ROWS->m3ePageRow(${modifier}ILjava/util/List;)$modifier
                    move-result-object v${first + 1}
                    invoke-static/range { v${first + 2} .. v${first + 5} }, $ROWS->hasLine(ILjava/util/List;Ljava/lang/Object;Z)Z
                    move-result v${first + 5}
                    and-int/lit8 v${first + 11}, v${first + 11}, -0xf
                """,
            )
        }

        lists.forEach { name ->
            val list = mutableClassDefBy(name).methods.first { it.isList() }
            val at = list.code().indexOfFirst { it.isRow() }
            val first = (list.code()[at] as RegisterRangeInstruction).startRegister
            // The last parameter says which others are the same as before. The modifier no longer always is.
            list.addInstructions(
                at,
                """
                    invoke-static/range { v${first + 1} .. v${first + 3} }, $ROWS->m3eRow(${modifier}ILjava/util/List;)$modifier
                    move-result-object v${first + 1}
                    const/16 v${first + 5}, 0x0
                    and-int/lit8 v${first + 11}, v${first + 11}, -0xf
                """,
            )
        }

        val suggesting = mutableClassDefBy(suggestions.single()).methods.first { it.isSuggestions() }
        var code = suggesting.code()
        val at = code.indexOfFirst { it.call()?.isSuggestion() == true }
        val row = code[at].call()!!
        val first = (code[at] as RegisterRangeInstruction).startRegister
        val get = code.indexOfFirst { it.call()?.let { call -> call.definingClass == "Ljava/util/List;" && call.name == "get" } == true }
        val (list, index) = (code[get] as FiveRegisterInstruction).let { it.registerC to it.registerD }
        val shown = code.indexOfFirst { it.call()?.name == "getDisplayTerm" } + 1
        val text = (code[shown] as OneRegisterInstruction).registerA
        suggesting.addInstructions(at, "const/16 v${first + 4}, 0x0")
        suggesting.addInstructions(shown + 1, "invoke-static { v$text }, $ROWS->nameSuggestion(Ljava/lang/String;)V")
        suggesting.addInstructions(get, "invoke-static { v$index, v$list }, $ROWS->nextSuggestion(ILjava/util/List;)V")

        // It fills the width, and then adds the space at the sides.
        val method = mutableClassDefBy(row.definingClass).methods.first { it.name == row.name && it.parameters() == row.types() }
        code = method.code()
        val wide = code.indexOfFirst { it.call()?.let { call -> call.returnType == modifier && call.types() == listOf(modifier, "F") } == true } + 1
        val result = (code[wide] as? OneRegisterInstruction)?.takeIf { it.opcode == Opcode.MOVE_RESULT_OBJECT }?.registerA ?: fail("width")
        val term = method.implementation!!.registerCount - 5
        method.addInstructions(
            wide + 1,
            """
                move-object/from16 v${code.freeAfter(wide)}, v$term
                invoke-static { v$result, v${code.freeAfter(wide)} }, $ROWS->m3eSuggestion(${modifier}Ljava/lang/String;)$modifier
                move-result-object v$result
            """,
        )

        // The groups are listed one after another, with ready-made items between them that only draw a line.
        val builder = classDefByOrNull { type ->
            type.methods.any { m -> m.name == "invoke" && m.code().any { it.opcode == Opcode.NEW_INSTANCE && it.reference() == suggestions.single() } }
        } ?: fail("groups of the search")
        val groups = mutableClassDefBy(builder.type).methods.first { m -> m.name == "invoke" && m.code().any { it.reference() == suggestions.single() } }
        code = groups.code()
        val lines = code.indices.drop(1).filter { place ->
            val item = code[place].call() ?: return@filter false
            val function = (code.take(place).lastOrNull { it.opcode == Opcode.SGET_OBJECT || it.opcode == Opcode.NEW_INSTANCE })
                ?.takeIf { it.opcode == Opcode.SGET_OBJECT } ?: return@filter false
            val type = ((function as ReferenceInstruction).reference as FieldReference)
            // The other items are made on the spot, but wrapped in the same kind of function.
            item.returnType == "V" && item.types().let { it.size == 4 && it[1] == "Ljava/lang/String;" && it[3] == "I" } &&
                code.any { it.opcode == Opcode.NEW_INSTANCE && it.reference() == type.type }
        }
        if (lines.isEmpty()) fail("lines between groups of the search")
        lines.asReversed().forEach { groups.replaceInstruction(it, "nop") }
        // The header of the recent searches: a title, a button to clear them and a line. The colors are read in this order.
        fun Method.colors() = code().let { all ->
            all.indices.drop(1).filter { all[it].opcode == Opcode.IGET_WIDE && all[it - 1].opcode == Opcode.CHECK_CAST }
        }
        fun Method.created() = code().filter { it.opcode == Opcode.NEW_INSTANCE }.mapNotNull { it.reference() }
        val composer = row.types()[6]
        val makers = mutableListOf<Method>()
        classDefByOrNull { type ->
            makers += type.methods.filter { m -> m.name == "invoke" && m.created().any { it in lists } }
            false
        }
        val header = makers.asSequence().flatMap { it.created() }.distinct().mapNotNull { name -> classDefByOrNull { it.type == name } }
            .flatMap { type -> type.methods.filter { it.name == "invoke" }.flatMap { it.code() } }.mapNotNull { it.call() }
            .filter { it.returnType == "V" && it.types().let { types -> types.size == 3 && types[1] == composer && types[2] == "I" } }
            .firstOrNull { call -> type(call.definingClass).methods.any { it.name == call.name && it.parameters() == call.types() && it.colors().size == 3 } }
            ?: fail("header of recent searches")
        // Recent searches are a single group, which ended right at the bar at the bottom.
        val recent = makers.filter { maker ->
            maker.created().any { name -> classDefByOrNull { it.type == name }?.methods?.any { m -> m.name == "invoke" && m.code().any { it.call()?.toString() == header.toString() } } == true }
        }.flatMap { maker -> maker.created().filter { it in lists } }.distinct().singleOrNull() ?: fail("list of recent searches")
        rows.addStatic(
            "m3eEnd", modifier, listOf(modifier, "I", "Ljava/util/List;"), 5,
            """
                invoke-static { p1, p2 }, $ROWS->below(ILjava/util/List;)F
                move-result v1
                const/4 v0, 0x0
                invoke-static { p0, v0, v0, v0, v1 }, ${names.padding(4)}
                move-result-object p0
                return-object p0
            """,
        )
        mutableClassDefBy(recent).methods.first { it.isList() }.let { method ->
            val at = method.code().indexOfFirst { it.call()?.name == "m3eRow" }
            val start = (method.code()[at] as RegisterRangeInstruction).startRegister
            method.addInstructions(
                at, "invoke-static/range { v$start .. v${start + 2} }, $ROWS->m3eEnd(${modifier}ILjava/util/List;)$modifier\nmove-result-object v$start",
            )
        }
        val head = mutableClassDefBy(header.definingClass).methods.first { it.name == header.name && it.parameters() == header.types() }
        code = head.code()
        val colors = head.colors()
        fun register(place: Int) = (code[place] as TwoRegisterInstruction).registerA
        head.replaceInstruction(colors[2], "const-wide/16 v${register(colors[2])}, 0x0")
        head.addInstructions(
            colors[1] + 1,
            "invoke-static { }, Lapp/m3e/extension/ComposeColors;->accent()J\nmove-result-wide v${register(colors[1])}",
        )
    }
}

private fun Instruction.reference() = (this as? ReferenceInstruction)?.reference?.toString()

/** A register that the next instruction with a fixed object overwrites, so its value is not needed. */
private fun List<Instruction>.freeAfter(at: Int) = drop(at + 1).first {
    it.opcode == Opcode.SGET_OBJECT && (it as OneRegisterInstruction).registerA < 16
}.let { (it as OneRegisterInstruction).registerA }
