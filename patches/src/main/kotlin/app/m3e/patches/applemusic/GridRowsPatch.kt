package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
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
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val EXTENSION = "Lapp/m3e/extension/GridRows;"

/** Set by [gridRowsPatch]: reads the id (v2) of the current song and if it plays (v3) with the composer in v0. */
internal lateinit var readCurrentSong: (composer: String) -> String

private class RowCall(val index: Int, val rowRegister: Int, val lastRegister: Int, val item: MethodReference)

/** Songs in carousels, like on the New page. The code that fills a column knows the place of each row in it. */
internal val gridRowsPatch: Patch = bytecodePatch {
    dependsOn(screenPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ gridRowsPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier

        /**
         * Finds calls that draw one item of a list, item(modifier, index, list, layout, hasDivider, ...), in a loop that
         * compares the index with the last one after each call.
         */
        fun Method.rowCalls(): List<RowCall> {
            val code = implementation?.instructions?.toList() ?: return emptyList()
            return code.withIndex().mapNotNull { (at, call) ->
                if (call.opcode != Opcode.INVOKE_INTERFACE_RANGE) return@mapNotNull null
                val item = (call as ReferenceInstruction).reference as MethodReference
                val types = item.parameterTypes.map(CharSequence::toString)
                if (types.size != 11 || types[0] != modifier || types[1] != "I" || types[2] != "Ljava/util/List;" ||
                    types[4] != "Z" || types[10] != "I"
                ) return@mapNotNull null
                // The others are "Stacked": grids of tiles, and songs on artist pages. Those pages take their colors from a
                // picture and have light text on it, which would be hard to read on these rows.
                val layout = (at downTo 0).firstNotNullOfOrNull { before ->
                    val field = (code[before] as? ReferenceInstruction)?.reference as? FieldReference
                    field?.name?.takeIf { code[before].opcode == Opcode.SGET_OBJECT && field.type == types[3] }
                }
                if (layout != "Swiping") return@mapNotNull null
                val row = (call as RegisterRangeInstruction).startRegister + 2
                val end = (at until minOf(at + 45, code.size - 1)).firstOrNull {
                    code[it].opcode == Opcode.IF_EQ && (code[it] as TwoRegisterInstruction).registerA == row &&
                        code[it + 1].opcode == Opcode.ADD_INT_LIT8
                } ?: return@mapNotNull null
                RowCall(at, row, (code[end] as TwoRegisterInstruction).registerB, item)
            }
        }

        // The row compares its id with a shared value (id, playing, ...), to show moving bars on the cover.
        lateinit var current: FieldReference
        lateinit var currentRead: MethodReference
        lateinit var currentType: String
        lateinit var currentId: FieldReference
        lateinit var currentPlaying: FieldReference
        var height = -1
        val row = classDefByOrNull { type ->
            type.methods.any { method ->
                if (method.parameters().let { it.size != 22 || it[0] != modifier || it[6] != "Ljava/lang/Integer;" }) return@any false
                val code = method.implementation?.instructions?.toList() ?: return@any false
                val id = code.indices.firstOrNull { at ->
                    code[at].opcode == Opcode.IGET_OBJECT && (code[at] as ReferenceInstruction).reference.let { field ->
                        field is FieldReference && field.type == "Ljava/lang/String;" && code.drop(at).take(8).any {
                            it.opcode == Opcode.IGET_BOOLEAN &&
                                ((it as ReferenceInstruction).reference as FieldReference).definingClass == field.definingClass
                        }
                    }
                } ?: return@any false
                currentId = (code[id] as ReferenceInstruction).reference as FieldReference
                currentType = currentId.definingClass
                currentPlaying = (code.drop(id).first { it.opcode == Opcode.IGET_BOOLEAN } as ReferenceInstruction).reference as FieldReference
                val cast = code.indices.last {
                    it < id && code[it].opcode == Opcode.CHECK_CAST &&
                        ((code[it] as ReferenceInstruction).reference as TypeReference).type == currentType
                }
                val read = (cast downTo 0).first { code[it].opcode == Opcode.INVOKE_VIRTUAL }
                currentRead = (code[read] as ReferenceInstruction).reference as MethodReference
                current = (code[(read downTo 0).first { code[it].opcode == Opcode.SGET_OBJECT }] as ReferenceInstruction)
                    .reference as FieldReference
                // The minimum height of the row, 56dp.
                height = code.indexOfFirst { it is NarrowLiteralInstruction && it.narrowLiteral == 56f.toRawBits() }
                height != -1
            }
        } ?: fail("playing state")

        mutableClassDefBy(row.type).methods.first { it.parameters().size == 22 && it.parameters()[0] == modifier }.let {
            val register = (it.implementation!!.instructions.toList()[height] as OneRegisterInstruction).registerA
            it.replaceInstruction(height, "const/high16 v$register, 0x42800000")
        }

        // The corners of covers, from small to large. Small ones are 5dp, but 10dp in the app's other lists since the theme patch.
        val corners = classDefByOrNull { type -> type.fields.count { it.type == names.roundedShape } == 11 && type.fields.count() == 11 }
            ?: fail("corners of covers")
        fun Method.makesCorners() = name == "<clinit>" && implementation?.instructions?.toList().orEmpty().any {
            it.opcode == Opcode.NEW_INSTANCE && ((it as ReferenceInstruction).reference as TypeReference).type == corners.type
        }
        val sizes = classDefByOrNull { type -> type.methods.any { it.makesCorners() } } ?: fail("sizes of corners")
        mutableClassDefBy(sizes.type).methods.first { it.makesCorners() }.let { method ->
            val code = method.implementation!!.instructions.toList()
            val small = code.indices.singleOrNull { (code[it] as? NarrowLiteralInstruction)?.narrowLiteral == 5f.toRawBits() }
                ?: fail("size of small corners")
            method.replaceInstruction(small, "const/high16 v${(code[small] as OneRegisterInstruction).registerA}, 0x41200000")
        }

        // The covers of radio shows and videos, which have smaller corners than those of songs although they are larger.
        val table = classDefByOrNull { it.type == corners.type }!!.methods.first { it.name == "<init>" && it.parameterTypes.size == 11 }
            .implementation!!.instructions.filter { it.opcode == Opcode.IPUT_OBJECT }.sortedBy { (it as TwoRegisterInstruction).registerA }
            .map { (it as ReferenceInstruction).reference.toString() }
        fun Method.isShow() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 14 && it[0] == modifier && it.subList(1, 4).all { type -> type == "Ljava/lang/String;" } && it[5] == "F" && it[7] == "I"
        } && implementation!!.instructions.any { (it as? ReferenceInstruction)?.reference?.toString() == table[6] }
        val show = classDefByOrNull { type -> type.methods.any { it.isShow() } } ?: fail("rows of radio shows")
        mutableClassDefBy(show.type).methods.first { it.isShow() }.let { method ->
            val at = method.implementation!!.instructions.indexOfFirst { (it as? ReferenceInstruction)?.reference?.toString() == table[6] }
            val read = method.implementation!!.instructions.toList()[at] as TwoRegisterInstruction
            method.replaceInstruction(at, "iget-object v${read.registerA}, v${read.registerB}, ${table[7]}")
        }

        // The covers of what was added to the library recently, with the corners of the covers on the other pages: 16dp.
        fun Method.reads(field: String) = implementation?.instructions?.any { (it as? ReferenceInstruction)?.reference?.toString() == field } == true
        fun Method.isRecent() = returnType == "V" && parameters().let {
            it.firstOrNull() == "Lcom/apple/android/music/mediaapi/models/MediaEntity;" && it.getOrNull(1) == "I" && it.getOrNull(2)?.endsWith("/LibraryViewModel;") == true
        } && reads(table[6])
        val recent = classDefByOrNull { type -> type.methods.any { it.isRecent() } } ?: fail("covers in the library")
        val inside = recent.methods.first { it.isRecent() }.implementation!!.instructions.filter { it.opcode == Opcode.NEW_INSTANCE }
            .map { ((it as ReferenceInstruction).reference as TypeReference).type }.distinct()
            .filter { name -> classDefByOrNull { it.type == name }?.methods?.any { it.name == "invoke" && it.reads(table[6]) } == true }
        val corner = names.findStatic("corner", names.roundedShape, listOf("F"))
        (listOf(recent.type) + inside).forEach { name ->
            mutableClassDefBy(name).methods.filter { it.reads(table[6]) && (it.isRecent() || it.name == "invoke") }.forEach { method ->
                val code = method.implementation!!.instructions.toList()
                code.indices.filter { (code[it] as? ReferenceInstruction)?.reference?.toString() == table[6] }.reversed().forEach { at ->
                    val shape = (code[at] as TwoRegisterInstruction).registerA
                    method.addInstructions(
                        at + 1,
                        "const v$shape, 0x41800000\ninvoke-static/range { v$shape .. v$shape }, $corner\nmove-result-object v$shape",
                    )
                }
            }
        }

        // The large cards of artists on Replay: card(modifier, title, minutes, picture, place, ...).
        fun Method.isRanked() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 17 && it[0] == modifier && it.subList(1, 4).all { type -> type == "Ljava/lang/String;" } && it[4] == "Ljava/lang/Integer;"
        } && implementation != null
        val ranked = classDefByOrNull { type -> type.methods.any { it.isRanked() } } ?: fail("cards of artists on Replay")
        mutableClassDefBy(ranked.type).methods.first { it.isRanked() }.let { method ->
            val code = method.implementation!!.instructions.toList()
            val reads = code.indices.filter {
                code[it].opcode == Opcode.IGET_OBJECT && ((code[it] as ReferenceInstruction).reference as FieldReference).definingClass == corners.type
            }
            if (reads.isEmpty()) fail("corners of artists on Replay")
            reads.reversed().forEach { at ->
                val shape = (code[at] as TwoRegisterInstruction).registerA
                method.addInstructions(at + 1, "const v$shape, 0x41800000\ninvoke-static/range { v$shape .. v$shape }, $corner\nmove-result-object v$shape")
            }
        }

        // And the awards, card(modifier, shape, ...), and the playlist of a year, card(modifier, title, text, pictures, videos, ...).
        fun Method.isAward() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && implementation != null && parameters().let {
            it.size == 9 && it[0] == modifier && it[1] == names.shape && it.subList(2, 5).all { type -> type == "Ljava/lang/String;" }
        }
        fun Method.isYear() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && implementation != null && parameters().let {
            it.size == 9 && it[0] == modifier && it.subList(1, 5) == listOf("Ljava/lang/String;", "Ljava/lang/String;", "Ljava/util/Map;", "Ljava/util/Map;")
        }
        listOf<Pair<String, Method.() -> Boolean>>("awards" to { isAward() }, "playlist of a year" to { isYear() }).forEach { (what, matches) ->
            val card = classDefByOrNull { type -> type.methods.any { it.matches() } } ?: fail(what)
            mutableClassDefBy(card.type).methods.first { it.matches() }.let { method ->
                val code = method.implementation!!.instructions.toList()
                val reads = code.indices.filter {
                    code[it].opcode == Opcode.IGET_OBJECT && ((code[it] as ReferenceInstruction).reference as FieldReference).definingClass == corners.type
                }
                if (reads.isEmpty()) fail("corners of $what")
                reads.reversed().forEach { at ->
                    val shape = (code[at] as TwoRegisterInstruction).registerA
                    method.addInstructions(at + 1, "const v$shape, 0x41800000\ninvoke-static/range { v$shape .. v$shape }, $corner\nmove-result-object v$shape")
                }
            }
        }

        // Rows of radio episodes: the space below them is outside of the row, so a card would end at the cover.
        fun Method.isEpisode() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 19 && it[0] == modifier && it.subList(1, 5).all { type -> type == "Ljava/lang/String;" } && it[7] == names.roundedShape
        }
        val episode = classDefByOrNull { type -> type.methods.any { it.isEpisode() } } ?: fail("rows of radio episodes")
        mutableClassDefBy(episode.type).methods.first { it.isEpisode() }.let { method ->
            val code = method.implementation!!.instructions.toList()
            fun number(value: Float) = code.indices.filter { (code[it] as? NarrowLiteralInstruction)?.narrowLiteral == value.toRawBits() }
            val below = number(8f).last()
            method.replaceInstruction(below, "const/16 v${(code[below] as OneRegisterInstruction).registerA}, 0x0")
            val corner = number(4f).first()
            method.replaceInstruction(corner, "const/high16 v${(code[corner] as OneRegisterInstruction).registerA}, 0x41400000")
            val wide = code.indexOfFirst {
                ((it as? ReferenceInstruction)?.reference as? MethodReference)
                    ?.let { call -> call.returnType == modifier && call.parameterTypes.map(CharSequence::toString) == listOf(modifier, "F") } == true
            }
            val result = (code[wide + 1] as OneRegisterInstruction).registerA
            method.addInstructions(
                wide + 2,
                "invoke-static { v$result }, ${episode.type}->m3eBelow($modifier)$modifier\nmove-result-object v$result",
            )
            method.addInstructions(
                0,
                """
                    const/high16 v0, 0x41400000
                    const/4 v1, 0x0
                    invoke-static { v0, v0, v0, v0, v1 }, ${names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))}
                    move-result-object v0
                    move-object/from16 p7, v0
                """,
            )
        }
        mutableClassDefBy(episode.type).addStatic(
            "m3eBelow", modifier, listOf(modifier), 4,
            """
                const/4 v0, 0x0
                const/high16 v1, 0x41000000
                invoke-static { p0, v0, v0, v0, v1 }, ${names.padding(4)}
                move-result-object p0
                return-object p0
            """,
        )

        // The space before and after all items of a row. Only its contents know where the items are within their places.
        fun Method.calls() = implementation?.instructions?.toList().orEmpty().map { (it as? ReferenceInstruction)?.reference as? MethodReference }
        fun MethodReference.isSpace() = returnType.startsWith("L") && parameterTypes.map(CharSequence::toString) == listOf("F", "F", "F", "F", "I")
        val itemList = "Ljava/util/List;"
        val pager = classDefByOrNull { type ->
            type.fields.count { it.type == "F" } == 3 && type.fields.count { it.type == itemList } == 1 && type.fields.count() == 12 &&
                type.methods.any { m -> m.name == "invoke" && m.calls().any { it?.isSpace() == true } }
        } ?: fail("contents of a row")
        mutableClassDefBy(pager.type).methods.first { m -> m.name == "invoke" && m.calls().any { it?.isSpace() == true } }.let { method ->
            val code = method.implementation!!.instructions.toList()
            val at = method.calls().indexOfFirst { it?.isSpace() == true }
            val end = (code[at] as FiveRegisterInstruction).registerE
            val list = code.withIndex().first { (place, it) ->
                place > at && it.opcode == Opcode.IGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).type == itemList
            }.value as TwoRegisterInstruction
            // The number of rows is the only one that is no decimal. Its register gets it again later, and is free until then.
            val rows = code.withIndex().first { (place, it) ->
                place > at && it.opcode == Opcode.IGET && ((it as ReferenceInstruction).reference as FieldReference).type == "I"
            }.value as TwoRegisterInstruction
            // The same register gets the list right after this.
            method.addInstructions(
                at,
                """
                    iget-object v${list.registerA}, v${list.registerB}, ${(list as ReferenceInstruction).reference}
                    iget v${rows.registerA}, v${rows.registerB}, ${(rows as ReferenceInstruction).reference}
                    invoke-static { v$end, v${list.registerA}, v${rows.registerA}, v${(code[at] as FiveRegisterInstruction).registerC} }, $EXTENSION->rowEnd(FLjava/util/List;IF)F
                    move-result v$end
                """,
            )
        }

        readCurrentSong = { composer -> """
            sget-object v1, $current
            invoke-interface { v0, v1 }, $composer->${currentRead.name}(${currentRead.parameterTypes.joinToString("")})${currentRead.returnType}
            move-result-object v1
            check-cast v1, $currentType
            iget-object v2, v1, $currentId
            iget-boolean v3, v1, $currentPlaying
        """ }

        val columns = mutableListOf<String>()
        classDefByOrNull { type ->
            // Artist pages have another one of these outside of a lambda.
            if (type.methods.any { it.name == "invoke" && it.rowCalls().isNotEmpty() }) columns += type.type
            false
        }
        if (columns.isEmpty()) fail("column")

        val padding = names.padding(4)
        val background = names.findStatic("background", modifier, listOf(modifier, "J", names.shape))
        val round = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))

        var itemName = ""
        columns.forEach { type ->
            val column = mutableClassDefBy(type)
            var item: MethodReference? = null
            column.methods.toList().forEach { method ->
                // From the end, so that positions stay right.
                method.rowCalls().reversed().forEach { call ->
                    item = call.item
                    itemName = call.item.name
                    val code = method.implementation!!.instructions.toList()
                    val space = (call.index until minOf(call.index + 20, code.size)).firstOrNull {
                        code[it].opcode == Opcode.IGET && (code[it] as ReferenceInstruction).reference.toString().endsWith(":F")
                    }
                    if (space != null) {
                        val gap = (code[space] as TwoRegisterInstruction).registerA
                        // The list that was given to the row is copied right after the call.
                        val list = (call.index until space).firstNotNullOfOrNull {
                            (code[it] as? TwoRegisterInstruction)?.takeIf { move -> move.registerB == call.rowRegister + 1 }?.registerA
                        } ?: (call.rowRegister + 1)
                        method.addInstructions(
                            space + 1,
                            "invoke-static { v$gap, v$list, v${call.rowRegister} }, $EXTENSION->gap(FLjava/util/List;I)F\nmove-result v$gap",
                        )
                    }
                    val first = call.rowRegister - 2
                    val parameters = call.item.parameterTypes.joinToString("")
                    method.replaceInstruction(
                        call.index,
                        "invoke-static/range { v$first .. v${first + 11} }, $type->m3eRow(${call.item.definingClass}$parameters)V",
                    )
                    method.addInstructions(call.index, "invoke-static { v${call.lastRegister} }, $EXTENSION->setLast(I)V")
                }
            }
            val parameters = listOf(item!!.definingClass) + item!!.parameterTypes.map(CharSequence::toString)
            val composer = parameters[10]
            column.methods.add(
                ImmutableMethod(
                    type,
                    "m3eRow",
                    parameters.map { ImmutableMethodParameter(it, null, null) },
                    "V",
                    AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                    null,
                    null,
                    ImmutableMethodImplementation(18, emptyList(), null, null),
                ).toMutable().apply {
                    // p1 is the modifier, p2 the index, p3 the list, p5 if there is a divider, and p11 tells which of
                    // these are known to never change. That is no longer true for the modifier.
                    addInstructions(
                        0,
                        """
                            invoke-static { p3, p2 }, $EXTENSION->isRow(Ljava/util/List;I)Z
                            move-result v0
                            if-nez v0, :row
                            invoke-static { p3 }, $EXTENSION->isWide(Ljava/util/List;)Z
                            move-result v0
                            if-eqz v0, :draw
                            const/high16 v1, 0x41a00000
                            const/4 v2, 0x0
                            invoke-static { p1, v1, v2, v2, v2 }, $padding
                            move-result-object p1
                            and-int/lit8 p11, p11, -0xf
                            goto :draw
                            :row
                            move-object/from16 v0, p10
                            sget-object v1, $current
                            invoke-interface { v0, v1 }, $composer->${currentRead.name}(${currentRead.parameterTypes.joinToString("")})${currentRead.returnType}
                            move-result-object v1
                            check-cast v1, $currentType
                            iget-object v2, v1, $currentId
                            iget-boolean v3, v1, $currentPlaying
                            invoke-static { p3, p2, v2, v3 }, $EXTENSION->color(Ljava/util/List;ILjava/lang/String;Z)J
                            move-result-wide v4
                            invoke-static { p5 }, $EXTENSION->topCorner(Z)F
                            move-result v0
                            invoke-static { p2 }, $EXTENSION->bottomCorner(I)F
                            move-result v1
                            invoke-static { v0, v1, p3, p2 }, $EXTENSION->remember(FFLjava/util/List;I)V
                            const/4 v2, 0x0
                            invoke-static { v0, v0, v1, v1, v2 }, $round
                            move-result-object v0
                            invoke-static { p3, p2 }, $EXTENSION->shift(Ljava/util/List;I)F
                            move-result v1
                            const/4 v2, 0x0
                            invoke-static { p1, v1, v2 }, ${names.offset}
                            move-result-object p1
                            invoke-static { p3, p2 }, $EXTENSION->end(Ljava/util/List;I)F
                            move-result v3
                            const v1, 0x41200000
                            const v2, 0x3f800000
                            invoke-static { p1, v1, v2, v3, v2 }, $padding
                            move-result-object p1
                            invoke-static { p1, v0 }, ${names.clip}
                            move-result-object p1
                            invoke-static { p1, v4, v5, v0 }, $background
                            move-result-object p1
                            invoke-static { p3, p2 }, $EXTENSION->inside(Ljava/util/List;I)F
                            move-result v1
                            const/4 v2, 0x0
                            invoke-static { p1, v1, v2, v2, v2 }, $padding
                            move-result-object p1
                            invoke-static { p3, p2 }, $EXTENSION->pull(Ljava/util/List;I)F
                            move-result v1
                            invoke-static { p1, v1, v2 }, ${names.offset}
                            move-result-object p1
                            const/4 p5, 0x0
                            and-int/lit8 p11, p11, -0xf
                            :draw
                            invoke-interface/range { p0 .. p11 }, ${item!!.definingClass}->${item!!.name}(${item!!.parameterTypes.joinToString("")})V
                            return-void
                        """,
                    )
                },
            )
        }

        // The pages of categories in Search have a function for their rows that ignores the modifier, and uses an empty one.
        val drawn = (classDefByOrNull { it.type == columns.first() }!!.methods.first { it.name == "m3eRow" }.parameters()).drop(1)
        val empty = modifier.dropLast(1) + "$"
        fun Method.isIgnoring() = !AccessFlags.STATIC.isSet(accessFlags) && parameters() == drawn && name != itemName &&
            implementation?.instructions?.any { it.opcode == Opcode.SGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).type.startsWith(empty) } == true
        val category = classDefByOrNull { type -> type.methods.any { it.isIgnoring() } } ?: fail("rows of categories")
        val owner = mutableClassDefBy(category.type)
        owner.methods.first { it.isIgnoring() }.let { method ->
            val at = method.implementation!!.instructions.indexOfFirst {
                it.opcode == Opcode.SGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).type.startsWith(empty)
            }
            val read = method.implementation!!.instructions.toList()[at]
            val types = drawn.take(9)
            owner.addStatic(
                "m3eModifier", modifier, types, 10,
                """
                    invoke-static { p2 }, $EXTENSION->isWide(Ljava/util/List;)Z
                    move-result v0
                    if-nez v0, :given
                    if-eqz p8, :tile
                    invoke-static { p2, p1 }, $EXTENSION->isRow(Ljava/util/List;I)Z
                    move-result v0
                    if-eqz v0, :tile
                    :given
                    return-object p0
                    :tile
                    sget-object v0, ${(read as ReferenceInstruction).reference}
                    return-object v0
                """,
            )
            method.replaceInstruction(at, "invoke-static/range { p1 .. p9 }, ${category.type}->m3eModifier(${types.joinToString("")})$modifier")
            method.addInstructions(at + 1, "move-result-object v${(read as OneRegisterInstruction).registerA}")
        }
    }
}
