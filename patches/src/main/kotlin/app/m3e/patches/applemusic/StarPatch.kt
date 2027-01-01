package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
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
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val EXTENSION = "Lapp/m3e/extension/TitleStar;"
private const val STAR_ID = "favorite_star_id"

/** Can be seen in the light and in the dark theme. */
private const val STAR_GRAY = "ff8e8e93"

/** Rows with a star before their cover, and the style of the title in those where it has no id. */
private val STAR_ROWS = mapOf(
    "collection_page_list_item_with_artwork" to null,
    "collection_page_list_item" to null,
    "small_list_d_item" to null,
    "ep_swiping_chart_list_a2" to null,
    "swiping_chart_item_a2" to "SmallListATitleStyle",
    "large_list_item" to "MediumListTitleStyle",
    "large_list_c2_item" to "SmallListATitleStyle",
    "large_list_b_item" to "MediumListTitleStyle",
    "medium_list_item" to null,
    "large_list_e_item" to "Body",
    "medium_list_c3_item" to "Body",
    "search_list_a" to null,
    "ep_select_playlist_list_item" to null,
    "ep_room_artist_list_item" to null,
    "ep_swiping_grid_e7" to null,
)

private val starLayoutPatch: Patch = resourcePatch {
    executeIfNeeded({ starLayoutPatch }) {
        document("res/values/colors.xml").use { colors ->
            (colors.elements("color").firstOrNull { it.getAttribute("name") == "favorite_star_color" } ?: fail("color of stars")).textContent = "#$STAR_GRAY"
        }
        // The lists of the library end right below their search field, where they fade out now.
        listOf("show_library_detail_page", "content_layout_library_section").forEach { name ->
            document("res/layout/$name.xml").use {
                (it.elements().firstOrNull { view -> view.getAttribute("android:id") == "@id/library_details_list" } ?: fail("list in $name"))
                    .set("android:requiresFadingEdge" to "vertical", "android:fadingEdgeLength" to "32.0dp")
            }
        }
        STAR_ROWS.forEach { (name, style) ->
            document("res/layout/$name.xml").use {
                if (style != null) {
                    (it.elements().firstOrNull { view -> view.getAttribute("style") == "@style/$style" } ?: fail("title in $name"))
                        .set("android:id" to "@id/title")
                }
                // The one in the list of artists has no id.
                (it.elements("ImageView").firstOrNull { view -> view.getAttribute("android:src") == "@drawable/list_item_favorite_icon" })
                    ?.takeIf { view -> view.getAttribute("android:id").isEmpty() }?.set("android:id" to "@id/list_favorite_icon_status")
                val helper = it.createElement("app.m3e.extension.TitleStar")
                helper.set("android:layout_width" to "0.0dp", "android:layout_height" to "0.0dp")
                it.documentElement.insertBefore(helper, it.documentElement.firstChild)
            }
        }
    }
}

/** Shows the star of favorites behind the name of a song instead of before its cover. */
internal val starPatch: Patch = bytecodePatch {
    dependsOn(starLayoutPatch)
    extendWith("extensions/extension.mpe")

    // The titles that are made with Jetpack Compose can already have a star at their end, but rows do not use that.
    executeIfNeeded({ starPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference

        // The colors of everything that is made with Jetpack Compose: a data class with one color after the other.
        fun Method.names() = strings().filter { it.endsWith("=") }
        val palette = classDefByOrNull { type -> type.methods.any { it.name == "toString" && ", favoriteStarColor=" in it.strings() } } ?: fail("color of stars")
        // Only the star button of an artist uses this yellow.
        val order = palette.methods.first { it.name == "toString" }.names()
        val places = listOf(", favoriteStarColor=", ", systemYellow=").map { name -> order.indexOf(name).also { if (it == -1) fail("color$name") } }
        mutableClassDefBy(palette.type).methods.first { it.name == "<init>" && it.parameters().all { type -> type == "J" } }.let { method ->
            val made = method.code()
            val colors = made.filter { it.opcode == Opcode.IPUT_WIDE }
            method.addInstructions(
                made.indexOfLast { it.opcode == Opcode.RETURN_VOID },
                places.joinToString("\n", "const-wide v1, 0x${STAR_GRAY}00000000L\n") { place ->
                    "iput-wide v1, v${(colors[place] as TwoRegisterInstruction).registerB}, ${(colors[place] as ReferenceInstruction).reference}"
                },
            )
        }

        val names = ComposeNames(this)
        val titleClass = classDefByOrNull { type -> type.methods.any { STAR_ID in it.strings() && it.parameters().size == 14 } }
            ?: fail("title with a star")
        val title = titleClass.methods.first { STAR_ID in it.strings() && it.parameters().size == 14 }
        val types = title.parameters()
        // (modifier, text, style, lines, lines, color, color, color, star, explicit, ..., which ones to leave out)
        if (types.subList(3, 10) != listOf("I", "I", "J", "J", "J", "Z", "Z") || types.last() != "I") fail("star of titles")
        fun Instruction.isTitle() = opcode == Opcode.INVOKE_STATIC_RANGE &&
            call()?.let { it.definingClass == titleClass.type && it.name == title.name && it.parameterTypes.size == 14 } == true
        fun width(type: String) = if (type == "J" || type == "D") 2 else 1
        val starAt = types.take(8).sumOf(::width)
        val maskAt = types.dropLast(1).sumOf(::width)

        // The star would touch the name. The two arguments are too far from each other for one call.
        fun spaced(first: Int) = """
            invoke-static/range { v${first + starAt} .. v${first + starAt} }, $EXTENSION->setFavorite(Z)V
            invoke-static/range { v${first + 1} .. v${first + 1} }, $EXTENSION->spaced(Ljava/lang/String;)Ljava/lang/String;
            move-result-object v${first + 1}
        """.trimIndent()

        // The star itself is drawn by a lambda that is created right before its name is used.
        val code = title.code()
        val named = code.indexOfFirst { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == STAR_ID }
        val picture = code.take(named).reversed().filter { it.opcode == Opcode.NEW_INSTANCE }.firstNotNullOfOrNull { created ->
            val type = ((created as ReferenceInstruction).reference as TypeReference).type
            classDefByOrNull { it.type == type }?.methods?.firstOrNull { it.name == "invoke" }?.code()
                ?.firstNotNullOfOrNull { (it as? NarrowLiteralInstruction)?.narrowLiteral?.takeIf { id -> id ushr 24 == 0x7f } }
        } ?: fail("picture of the star")

        val rows = mutableListOf<Pair<String, String>>()
        classDefByOrNull { type ->
            type.methods.forEach { method ->
                val all = method.code()
                if (all.any { (it as? NarrowLiteralInstruction)?.narrowLiteral == picture } && all.any { it.isTitle() }) {
                    rows += type.type to method.name + method.parameters()
                }
            }
            false
        }
        if (rows.isEmpty()) fail("star")

        rows.forEach { (type, key) ->
            val rowClass = mutableClassDefBy(type)
            val row = rowClass.methods.first { it.name + it.parameters() == key }
            val all = row.code()
            val star = all.indexOfFirst { (it as? NarrowLiteralInstruction)?.narrowLiteral == picture }
            // icon(picture, description, modifier, color, ...)
            val icon = (star until all.size).firstOrNull { at ->
                all[at].opcode == Opcode.INVOKE_STATIC_RANGE &&
                    all[at].call()?.parameterTypes?.map(CharSequence::toString)?.let { it.size > 4 && it[3] == "J" && it[1] == "Ljava/lang/String;" } == true
            } ?: fail("star in $type")
            val call = all.indexOfFirst { it.isTitle() }
            if (call < icon) fail("title after the star in $type")

            // Whether there is a star is a parameter, or part of one.
            val firstParameter = row.implementation!!.registerCount - row.parameters().sumOf(::width)
            val parameters = buildMap {
                var register = firstParameter
                row.parameters().forEach { put(register, it); register += width(it) }
            }
            val favorite = (star downTo 0).firstNotNullOfOrNull { at ->
                if (all[at].opcode != Opcode.IF_EQZ) return@firstNotNullOfOrNull null
                val register = (all[at] as OneRegisterInstruction).registerA
                if (parameters[register] == "Z") return@firstNotNullOfOrNull "move/from16 v%d, v$register"
                val field = all[at - 1].takeIf { it.opcode == Opcode.IGET_BOOLEAN }?.let { (it as ReferenceInstruction).reference as FieldReference }
                val owner = parameters.entries.firstOrNull { it.value == field?.definingClass }?.key ?: return@firstNotNullOfOrNull null
                rowClass.addStatic(
                    "m3eFavorite", "Z", listOf(field!!.definingClass), 2,
                    """
                        iget-boolean v0, p0, $field
                        return v0
                    """,
                )
                "invoke-static/range { v$owner .. v$owner }, $type->m3eFavorite(${field.definingClass})Z\nmove-result v%d"
            } ?: fail("state of the star in $type")

            // From the end, so that positions stay right.
            val first = (all[call] as RegisterRangeInstruction).startRegister
            val mask = (call downTo 0).first {
                val set = all[it]
                set is OneRegisterInstruction && set is NarrowLiteralInstruction && set.registerA == first + maskAt
            }
            row.addInstructions(call, favorite.format(first + starAt) + "\n" + spaced(first))
            row.replaceInstruction(
                mask, "const/16 v${first + maskAt}, ${(all[mask] as NarrowLiteralInstruction).narrowLiteral and (1 shl 8).inv()}",
            )
            // Keeps its place, but gets no color.
            row.addInstructions(icon, "const-wide/16 v${(all[icon] as RegisterRangeInstruction).startRegister + 3}, 0x0")
        }

        // Other rows show either this star or a mark for popular songs: mark(popular, favorite).
        val markClass = classDefByOrNull { type ->
            type.methods.any { it.name == "<clinit>" && it.strings().containsAll(listOf("PopularityIcon", "FavoriteIcon")) }
        }?.type ?: fail("mark")
        val mark = names.findStatic("mark", markClass, listOf("Z", "Z"))
        fun Instruction.isMark() = opcode == Opcode.INVOKE_STATIC && call()?.toString() == mark
        // text(text, modifier, color, ..., lines, lines, layout, style, composer, ...)
        val composer = types[11]
        val style = types[2]
        fun Instruction.isText() = opcode == Opcode.INVOKE_STATIC_RANGE && call()?.parameterTypes?.map(CharSequence::toString)?.let {
            it.size > 15 && it.take(3) == listOf("Ljava/lang/String;", names.modifier, "J") && it.takeLast(5) == listOf(style, composer, "I", "I", "I")
        } == true

        val marked = mutableListOf<Pair<String, String>>()
        classDefByOrNull { type ->
            type.methods.forEach { method ->
                val all = method.code()
                if (method.parameters().take(3) == listOf(names.modifier, "Ljava/lang/String;", "Ljava/lang/String;") && all.any { it.isMark() }) {
                    marked += type.type to method.name + method.parameters()
                }
            }
            false
        }
        if (marked.isEmpty()) fail("rows with marks")

        marked.forEach { (type, key) ->
            val rowClass = mutableClassDefBy(type)
            val row = rowClass.methods.first { it.name + it.parameters() == key }
            val all = row.code()
            val firstParameter = row.implementation!!.registerCount - row.parameters().sumOf(::width)
            val parameters = buildMap {
                var register = firstParameter
                row.parameters().forEach { put(register, it); register += width(it) }
            }
            // The state is copied from its parameter at the start.
            val at = all.indexOfFirst { it.isMark() }
            val state = (all[at] as FiveRegisterInstruction).registerD
            val copy = all.take(at).lastOrNull { it is OneRegisterInstruction && it.registerA == state && it.opcode.setsRegister() }
            val favorite = (copy as? TwoRegisterInstruction)?.registerB?.takeIf { parameters[it] == "Z" } ?: fail("state of the mark in $type")

            val titled = all.indexOfFirst { it.isTitle() }
            if (titled != -1) {
                val first = (all[titled] as RegisterRangeInstruction).startRegister
                val mask = (titled downTo 0).first {
                    val set = all[it]
                    set is OneRegisterInstruction && set is NarrowLiteralInstruction && set.registerA == first + maskAt
                }
                row.addInstructions(titled, "move/from16 v${first + starAt}, v$favorite\n" + spaced(first))
                row.replaceInstruction(
                    mask, "const/16 v${first + maskAt}, ${(all[mask] as NarrowLiteralInstruction).narrowLiteral and (1 shl 8).inv()}",
                )
            } else {
                // The title is a plain text here: the one that gets the second parameter. The others are a number and the artist.
                val text = all.indices.firstOrNull { index ->
                    all[index].isText() && (index - 1 downTo at).firstNotNullOfOrNull {
                        (all[it] as? TwoRegisterInstruction)?.takeIf { move ->
                            move.opcode.name.startsWith("move-object") && move.registerA == (all[index] as RegisterRangeInstruction).startRegister
                        }
                    }?.registerB == firstParameter + 1
                } ?: fail("title in $type")
                val v = (all[text] as RegisterRangeInstruction).startRegister
                val before = all[text].call()!!.parameterTypes.map(CharSequence::toString).let { it.take(it.size - 5) }.sumOf(::width)
                // All of these registers only hold the arguments of the call. The composer is still needed after it.
                row.replaceInstruction(text, "invoke-static/range { v$v .. v${v + maskAt} }, ${titleClass.type}->${title.name}(${types.joinToString("")})V")
                row.addInstructions(
                    text,
                    """
                        move-wide/from16 v${v + 5}, v${v + 2}
                        move-object/from16 v${v + 7}, v$v
                        move-object/from16 v$v, v${v + 1}
                        move-object/from16 v${v + 1}, v${v + 7}
                        move-object/from16 v${v + 2}, v${v + before}
                        const/16 v${v + 3}, 0x0
                        const/16 v${v + 4}, 0x0
                        const-wide/16 v${v + 7}, 0x0
                        const-wide/16 v${v + 9}, 0x0
                        move/from16 v${v + 11}, v$favorite
                        const/16 v${v + 12}, 0x0
                        const/16 v${v + 13}, 0x0
                        move-object/from16 v${v + 14}, v${v + before + 1}
                        const/16 v${v + 15}, 0x0
                        const/16 v${v + 16}, 0x4d8
                        ${spaced(v)}
                    """,
                )
            }
            rowClass.addStatic(
                "m3eMark", markClass, listOf("Z", "Z"), 2,
                """
                    const/4 p1, 0x0
                    invoke-static { p0, p1 }, $mark
                    move-result-object p0
                    return-object p0
                """,
            )
            row.replaceInstruction(
                at, "invoke-static { v${(all[at] as FiveRegisterInstruction).registerC}, v$state }, $type->m3eMark(ZZ)$markClass",
            )
        }
    }
}
