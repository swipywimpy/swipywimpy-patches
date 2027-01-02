package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.w3c.dom.Document
import org.w3c.dom.Element

internal val rowLayoutPatch: Patch = resourcePatch {
    executeIfNeeded({ rowLayoutPatch }) {
        /** Gives a row its backdrop, and hides its divider line. The insets are around the backdrop.
         * The app colors some of the lines by code, so they are made transparent as a whole. */
        fun Document.group(row: Element, start: Int = 20, end: Int = 20, divider: String = "divider") {
            row.set("android:background" to null, "android:foreground" to null)
            row.insertBefore(
                createElement("app.m3e.extension.RowBackground").also {
                    it.set(
                        "android:layout_width" to "0.0dp",
                        "android:layout_height" to "0.0dp",
                        "android:paddingStart" to "$start.0dp",
                        "android:paddingEnd" to "$end.0dp",
                    )
                },
                row.firstChild,
            )
            if (divider.isNotEmpty()) view(divider).set("android:alpha" to "0.0")
        }

        fun Element.pad(start: Int, end: Int) =
            set("android:paddingStart" to "$start.0dp", "android:paddingEnd" to "$end.0dp")

        // Songs and other plain lists. The app changes the padding of the row itself to 4dp, so the rest is inside.
        document("res/layout/small_list_d_item.xml").use {
            val row = it.view("small_list_d_item")
            row.pad(4, 20)
            row.getElementsByTagName("RelativeLayout").item(0).let { content -> (content as Element).pad(12, 0) }
            it.group(row)
        }
        // Playlists.
        document("res/layout/collection_page_list_item_with_artwork.xml").use {
            val row = it.view("collection_list_item")
            row.pad(16, 20)
            row.set("android:minHeight" to "66.0dp")
            // The place in a chart, in the middle between the cover and the title. With three digits it almost touched the cover.
            it.view("chart_playlist_track_position").set("android:translationX" to "3.0dp")
            it.group(row)
        }
        // Albums.
        document("res/layout/collection_page_list_item.xml").use {
            val row = it.view("collection_list_item")
            row.pad(16, 20)
            row.set("android:layout_height" to "58.0dp")
            it.group(row)
        }
        // The list of playlists. The star of favorites is in the space before the cover.
        listOf("large_list_item", "large_list_b_item").forEach { name -> document("res/layout/$name.xml").use {
            it.documentElement.pad(16, 20)
            it.view("list_profile_icon_layout").set(
                "android:layout_width" to "56.0dp", "android:layout_height" to "56.0dp",
                "android:layout_marginTop" to "9.0dp", "android:layout_marginBottom" to "9.0dp",
                "app:roundedCornerRadius" to "12.0dp",
            )
            it.view("top_divider_optional").set("android:alpha" to "0.0")
            it.group(it.documentElement)
        } }
        // The list of artists.
        document("res/layout/large_list_c2_item.xml").use {
            it.documentElement.pad(0, 20)
            // The app takes away the padding of the row itself.
            it.elements("ImageView").first().set("android:layout_marginStart" to "16.0dp")
            it.elements().first { view -> view.getAttribute("app:circularImage") == "true" }
                .set("android:layout_marginTop" to "8.0dp", "android:layout_marginBottom" to "8.0dp")
            it.group(it.documentElement)
        }
        fun Document.insertHelper(name: String, parent: Element) = parent.insertBefore(
            createElement("app.m3e.extension.$name").also {
                it.set("android:layout_width" to "0.0dp", "android:layout_height" to "0.0dp")
            },
            parent.firstChild,
        )
        // The grid of albums, and the cards with covers on Home.
        listOf("grid_a_c", "ep_swiping_grid_a_standard").forEach { name ->
            document("res/layout/$name.xml").use { it.insertHelper("CoverCard", it.documentElement) }
        }
        // People you may know, at the end of Home.
        document("res/layout/ep_swiping_grid_l_friend.xml").use {
            it.documentElement.set(
                "app:cardBackgroundColor" to "@color/m3e_row", "app:cardCornerRadius" to "@dimen/corner_radius_m", "app:strokeWidth" to "0.0dp",
            )
            it.insertHelper("ShiftedItem", it.documentElement)
        }
        // The large picture cards on Home. Cards in a Material 3 carousel have no outline.
        listOf("ep_power_swoosh_container_a", "ep_power_swoosh_container_b").forEach { name ->
            document("res/layout/$name.xml").use {
                it.documentElement.set("app:strokeWidth" to "0.0dp")
                it.insertHelper("CarouselCard", it.view("card_content"))
                // This kind has a square cover inside of the card, and the helper fills the card behind it.
                if (name.endsWith("_a")) {
                    it.elements("app.m3e.extension.CarouselCard").single().set(
                        "app:layout_constraintTop_toTopOf" to "parent", "app:layout_constraintBottom_toBottomOf" to "parent",
                        "app:layout_constraintStart_toStartOf" to "parent", "app:layout_constraintEnd_toEndOf" to "parent",
                    )
                    it.view("image_and_motion_container").set("app:strokeWidth" to "0.0dp")
                }
            }
        }
        // Carousels with columns of songs. There are two versions of these.
        document("res/layout/ep_swiping_chart_list_a2.xml").use {
            it.documentElement.pad(8, 0)
            listOf("top_guideline" to "begin", "bottom_guideline" to "end").forEach { (guide, side) ->
                it.view(guide).set("app:layout_constraintGuide_$side" to "8.0dp")
            }
            it.group(it.documentElement, 8, 0)
        }
        // The ones with numbers, such as in Charts, look like the songs on Replay: the cover 12dp from the sides of its card,
        // then 40dp with the number in the middle, which is as high as the title.
        document("res/layout/swiping_chart_item_a2.xml").use {
            it.documentElement.pad(6, 0)
            (it.view("list_profile_icon").parentNode as Element)
                .set("android:layout_marginTop" to "9.0dp", "android:layout_marginBottom" to "9.0dp")
            it.documentElement.set("android:baselineAligned" to "false")
            (it.view("song_index").parentNode as Element)
                .set("android:layout_marginStart" to "0.0dp", "android:layout_gravity" to "center_vertical")
            it.view("song_index").set(
                "android:layout_centerVertical" to null, "android:layout_alignBaseline" to "@id/title_area",
                "android:minWidth" to "40.0dp", "android:gravity" to "center_horizontal", "style" to "@style/BodyBold",
            )
            it.view("title_area").set(
                "android:layout_centerVertical" to "true", "android:baselineAlignedChildIndex" to "0", "android:paddingStart" to "0.0dp",
                "android:layout_marginTop" to "0.0dp", "android:layout_marginBottom" to "0.0dp",
            )
            it.elements().first { view -> view.getAttribute("style") == "@style/SmallListATitleStyle" }.set("android:textSize" to "16.0sp")
            it.view("swiping_chart_item_a2_subtitle").set("android:textSize" to "13.0sp", "android:paddingTop" to "0.0dp")
            it.view("menu_action_button").set("app:tint" to "@color/system_gray")
            it.group(it.documentElement, 10, 0)
        }
        // Pages that open from Search, with the space at the sides that titles have elsewhere.
        val side = "${20 + TITLE_INSET.toInt()}.0dp"
        listOf("ep_header_b_common", "header_page_b_common", "ep_paragraph_b_layout_multiroom", "paragraph_b_layout").forEach { name ->
            document("res/layout/$name.xml").use {
                it.documentElement.set("android:paddingStart" to side, "android:paddingEnd" to side)
                if ("paragraph" in name) it.view("divider").set("android:alpha" to "0.0")
            }
        }
        document("res/layout/ep_header_page_c_a.xml").use {
            (it.view("header_page_c_top_main_title").parentNode as Element).set("android:layout_marginStart" to side)
        }
        document("res/layout/header_section_a.xml").use {
            listOf("header_main_title_textview", "header_playlist_title_textview").forEach { text ->
                it.view(text).set("android:paddingStart" to "${TITLE_INSET}dp")
            }
            it.view("divider").set("android:alpha" to "0.0")
        }
        // These are items of a list, which changes how transparent its items are when it adds them.
        listOf("ep_divider_line", "ep_view_divider").forEach { name ->
            document("res/layout/$name.xml").use { it.documentElement.set("android:background" to "@android:color/transparent") }
        }
        listOf("ep_collection_page_header", "ep_collection_page_uber_header").forEach { name ->
            document("res/layout/$name.xml").use {
                it.view("divider").set("android:alpha" to "0.0")
                // The title above is centered, but the description begins 16dp from the edge, further out than the songs below.
                it.view("collection_header_desc").set("android:layout_marginStart" to "6.0dp", "android:layout_marginEnd" to "6.0dp")
                it.view("search_mode_playback_buttons").set("android:layout_marginStart" to "4.0dp", "android:layout_marginEnd" to "4.0dp")
            }
        }
        // The search field above a playlist is as wide as the buttons and the songs. So are the buttons below it during a search.
        document("res/layout/collection_search_layout.xml").use {
            val holder = it.documentElement
            it.renameNode(holder, null, "app.m3e.extension.ListSearch")
            it.documentElement.set("android:paddingStart" to "20.0dp", "android:paddingEnd" to "20.0dp")
        }
        // Lists of stations, such as those of a genre on Radio. The page leaves 16dp at the sides, and the rows 16dp below themselves.
        document("res/layout/large_list_d_room.xml").use {
            val row = it.documentElement
            row.getElementsByTagName("include").item(0).let { content -> content as Element }.set(
                "android:layout_width" to "fill_parent", "android:layout_height" to "wrap_content",
                "android:layout_marginTop" to "8.0dp", "android:layout_marginBottom" to "8.0dp",
                "android:layout_marginStart" to "16.0dp", "android:layout_marginEnd" to "4.0dp",
            )
            it.group(row, 4, 4, "")
        }
        document("res/layout/large_list_d_multiroom.xml").use {
            it.view("divider").set("android:alpha" to "0.0")
            (it.documentElement.getElementsByTagName("LinearLayout").item(0) as Element).set("android:paddingStart" to "4.0dp")
        }
        // The rows below the songs.
        document("res/layout/playlist_fragment_main_view.xml").use {
            val page = it.view("playlist_fragment_container")
            page.appendChild(
                it.createElement("app.m3e.extension.SectionCards").also { helper ->
                    helper.set("android:layout_width" to "0.0dp", "android:layout_height" to "0.0dp")
                },
            )
        }
        // The last item of a playlist that can be changed, as another row of its songs. The app gives it 16dp at the sides.
        document("res/layout/ep_new_playlist_add_music.xml").use {
            val row = it.documentElement
            row.set("android:minHeight" to "66.0dp")
            it.view("list_left_icon").set("android:layout_marginStart" to "16.0dp")
            it.view("list_title").set("android:paddingStart" to "14.0dp", "android:paddingEnd" to "20.0dp")
            it.group(row, divider = "")
        }
        // Its icon, which the app gives the color of the texts: a tile like the covers above, without an outline.
        get("res/drawable/playlist_track_add.xml", false).writeText(
            """
                <vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="48dp" android:height="48dp"
                    android:viewportWidth="48" android:viewportHeight="48">
                    <path android:fillColor="#000" android:fillAlpha="0.16" android:pathData="M10,0H38A10,10 0 0 1 48,10V38A10,10 0 0 1 38,48H10A10,10 0 0 1 0,38V10A10,10 0 0 1 10,0Z" />
                    <path android:strokeColor="#000" android:strokeWidth="2.4" android:strokeLineCap="round" android:pathData="M24,17V31M17,24H31" />
                </vector>
            """.trimIndent(),
        )
        // The songs that the app suggests, in one card as wide as the other ones.
        document("res/layout/ep_suggested_songs_picker_swoosh_header.xml").use {
            it.documentElement.set(
                "android:padding" to null, "android:layout_marginStart" to "20.0dp", "android:layout_marginEnd" to "20.0dp",
                "android:paddingStart" to "12.0dp", "android:paddingEnd" to "2.0dp", "android:paddingTop" to "12.0dp", "android:paddingBottom" to "8.0dp",
            )
            it.view("suggested_refresh").set("android:padding" to "12.0dp", "android:paddingStart" to null)
        }
        document("res/layout/ep_recommended_song.xml").use {
            it.documentElement.set(
                "android:layout_marginStart" to "20.0dp", "android:layout_marginEnd" to "20.0dp",
                "android:paddingHorizontal" to "12.0dp",
            )
            it.view("image_text_horizontal_space").set("android:layout_width" to "14.0dp")
        }
        document("res/layout/ep_suggested_songs_bottom_background.xml").use {
            it.documentElement.set(
                "android:rotation" to null, "android:layout_height" to "12.0dp",
                "android:layout_marginStart" to "20.0dp", "android:layout_marginEnd" to "20.0dp",
            )
        }
        // The number of songs and the time, below the songs.
        listOf("ep_playlist_page_footer", "ep_album_page_footer").forEach { name ->
            document("res/layout/$name.xml").use { it.documentElement.set("android:paddingStart" to "22.0dp", "android:paddingEnd" to "22.0dp") }
        }
        listOf("header_section_e", "header_section_e2", "header_section_e3").forEach { name ->
            document("res/layout/$name.xml").use {
                it.view("header_section_divider").set("android:alpha" to "0.0")
            }
        }
    }
}

internal val listsPatch: Patch = bytecodePatch {
    dependsOn(swipePatch, rowLayoutPatch, gridRowsPatch, libraryRowsPatch, pinsCardPatch, coverCardsPatch, linkRowsPatch, titlesPatch, starPatch, listEdgePatch, albumPagePatch, replayPatch, glowPatch, homeRowsPatch, roomGridPatch, searchPatch, queuePatch)
    extendWith("extensions/extension.mpe")

    // Album pages are made with Jetpack Compose, so their rows are changed in the function that draws them. Names are
    // obfuscated there, so everything is found by what it looks like.
    executeIfNeeded({ listsPatch }) {
        // The page of a playlist got darker below the songs, down to its end. The rows there are in cards instead.
        val footer = mutableClassDefBy("Lcom/apple/android/music/collection/mediaapi/controller/PlaylistPageController;")
            .methods.first { it.name == "addFooterModel" }
        val footerCode = footer.implementation!!.instructions.toList()
        val darker = footerCode.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "setContainerBottomGradientOverlayColor"
        }
        if (darker < 0) fail("end of playlists")
        footer.addInstructions(darker, "const/4 v${(footerCode[darker] as FiveRegisterInstruction).registerD}, 0x0")

        val names = ComposeNames(this)
        val rowClass = names.rowClass
        val modifier = names.modifier
        val clip = names.clip
        val padding = names.padding(2)
        val round = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))
        val album = "Lapp/m3e/extension/AlbumPage;"

        val mutableRow = mutableClassDefBy(rowClass.type)
        val method = mutableRow.methods.first { ROW_TAG in it.strings() }
        val code = method.implementation!!.instructions.toList()
        val tag = code.indexOfFirst { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == ROW_TAG }
        val tagged = (tag until code.size).first { code[it].opcode == Opcode.MOVE_RESULT_OBJECT }
        val divider = (tagged until code.size).firstOrNull { code[it].opcode == Opcode.IGET_WIDE } ?: fail("divider")
        val dividerField = (code[divider] as ReferenceInstruction).reference as FieldReference
        val colors = (code[divider] as TwoRegisterInstruction).registerB
        // TrackRowSignals(mode, isPlaying, selectionState) is the third parameter.
        val signals = method.parameters()[2]
        val playing = code.take(tag).lastOrNull {
            it.opcode == Opcode.IGET_BOOLEAN && ((it as ReferenceInstruction).reference as FieldReference).definingClass == signals
        } as? TwoRegisterInstruction ?: fail("playing state")

        fun addHelper(name: String, returns: String, parameters: List<String>, registers: Int, code: String) =
            mutableRow.methods.add(
                ImmutableMethod(
                    rowClass.type,
                    name,
                    parameters.map { ImmutableMethodParameter(it, null, null) },
                    returns,
                    AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                    null,
                    null,
                    ImmutableMethodImplementation(registers, emptyList(), null, null),
                ).toMutable().apply { addInstructions(0, code) },
            )
        // 20dp at the sides, 1dp above and below. The corners depend on the place in the group.
        addHelper(
            "m3eShape", modifier, listOf(modifier), 4,
            """
                const v0, 0x41a00000
                const v1, 0x3f800000
                invoke-static { p0, v0, v1 }, $padding
                move-result-object p0
                invoke-static { }, $album->top()F
                move-result v0
                invoke-static { }, $album->bottom()F
                move-result v1
                const/4 v2, 0x0
                invoke-static { v0, v0, v1, v1, v2 }, $round
                move-result-object v0
                invoke-static { p0, v0 }, $clip
                move-result-object p0
                return-object p0
            """,
        )
        val colorsType = dividerField.definingClass
        addHelper(
            "m3eColor", "J", listOf("J", colorsType, signals), 7,
            """
                iget-wide v0, p2, $dividerField
                iget-boolean v2, p3, ${(playing as ReferenceInstruction).reference}
                invoke-static { p0, p1, v0, v1, v2 }, Lapp/m3e/extension/RowColors;->mix(JJZ)J
                move-result-wide v0
                return-wide v0
            """,
        )
        // The color of the row is read right before that of its divider. From the end, so that positions stay right.
        val color = (code[divider - 1] as? OneRegisterInstruction)
            ?.takeIf { it.opcode == Opcode.MOVE_RESULT_WIDE }?.registerA ?: fail("color")
        val line = (code[divider] as TwoRegisterInstruction).registerA
        method.replaceInstruction(divider, "move-wide/from16 v$line, v$color")
        // A color of 0 is transparent, which hides the divider.
        method.addInstructions(
            divider + 1,
            """
                invoke-static { v$line, v${line + 1}, v$colors, v${playing.registerB} }, ${rowClass.type}->m3eColor(J$colorsType$signals)J
                move-result-wide v$color
                const-wide/16 v$line, 0x0
            """,
        )
        val result = (code[tagged] as OneRegisterInstruction).registerA
        method.addInstructions(
            tagged + 1,
            """
                invoke-static/range { p4 .. p4 }, $album->row(Ljava/lang/Object;)V
                invoke-static { v$result }, ${rowClass.type}->m3eShape($modifier)$modifier
                move-result-object v$result
            """,
        )

        // Classical albums have rows of their own, with the same parameters.
        val classical = mutableClassDefBy((classDefByOrNull { type ->
            type.type != rowClass.type && type.methods.any { m -> m.parameters() == method.parameters() && m.concertCode().any { it.opcode == Opcode.IGET_WIDE && (it as ReferenceInstruction).reference == dividerField } }
        } ?: fail("classical albums")).type).methods.first { it.parameters() == method.parameters() }
        val rows = classical.concertCode()
        val lineAt = rows.indexOfFirst { it.opcode == Opcode.IGET_WIDE && (it as ReferenceInstruction).reference == dividerField }
        val background = (rows.take(lineAt).last { it.opcode == Opcode.MOVE_RESULT_WIDE } as OneRegisterInstruction).registerA
        val its = rows[lineAt] as TwoRegisterInstruction
        val free = (rows[lineAt + 1] as? OneRegisterInstruction)?.takeIf { rows[lineAt + 1].opcode == Opcode.CONST_HIGH16 }?.registerA ?: fail("space in classical albums")
        classical.addInstructions(
            lineAt + 1,
            """
                move-wide/from16 v${its.registerA}, v$background
                move-object/from16 v$free, p2
                invoke-static { v${its.registerA}, v${its.registerA + 1}, v${its.registerB}, v$free }, ${rowClass.type}->m3eColor(J$colorsType$signals)J
                move-result-wide v${its.registerA}
                move-wide/from16 v$background, v${its.registerA}
                const-wide/16 v${its.registerA}, 0x0
            """,
        )
        val touchAt = rows.take(lineAt).indexOfLast { i -> i.concertCall()?.let { it.definingClass == rowClass.type && it.returnType == modifier && it.concertTypes().firstOrNull() == modifier } == true }
        if (touchAt < 0) fail("touches in classical albums")
        val start = (rows[touchAt] as RegisterRangeInstruction).startRegister
        classical.addInstructions(
            touchAt,
            """
                invoke-static/range { p4 .. p4 }, $album->row(Ljava/lang/Object;)V
                invoke-static/range { v$start .. v$start }, ${rowClass.type}->m3eShape($modifier)$modifier
                move-result-object v$start
            """,
        )

        // Where a song is among those of its disc or work is only known where the list is drawn.
        val song = method.parameters()[4]
        fun Method.isList() = name == "invoke" && concertCode().let { all ->
            strings().contains("Paging") && all.any { i -> i.concertCall()?.let { c -> c.returnType == "V" && c.concertTypes().let { it.size == 16 && it[0] == modifier && it[1] == song && it[7] == "I" } } == true }
        }
        mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isList() } } ?: fail("list of an album")).type).methods.first { it.isList() }.apply {
            val all = concertCode()
            val call = all.indexOfFirst { i -> i.concertCall()?.concertTypes()?.let { it.size == 16 && it[0] == modifier && it[1] == song && it[7] == "I" } == true }
            // iget (holder), getValue, move-result, check-cast (list), size
            val sizeAt = all.take(call).indexOfLast { i -> i.opcode == Opcode.INVOKE_VIRTUAL && i.concertCall()!!.let { it.returnType == "I" && it.concertTypes().isEmpty() && it.definingClass != "Ljava/lang/Integer;" } }
            if (all[sizeAt - 1].opcode != Opcode.CHECK_CAST || all[sizeAt - 4].opcode != Opcode.IGET_OBJECT) fail("songs of an album")
            val holder = all[sizeAt - 4] as TwoRegisterInstruction
            val songAt = all.take(call).indexOfLast { it.opcode == Opcode.IGET_OBJECT && ((it as ReferenceInstruction).reference as FieldReference).type == song }
            val register = (all[songAt] as TwoRegisterInstruction).registerA
            val index = (all[call] as RegisterRangeInstruction).startRegister + 7
            addInstructions(songAt + 1, "invoke-static { v$register }, $album->song(Ljava/lang/Object;)V")
            addInstructions(
                songAt,
                """
                    iget-object v$register, v${holder.registerB}, ${(all[sizeAt - 4] as ReferenceInstruction).reference}
                    invoke-virtual { v$register }, ${all[sizeAt - 3].concertCall()}
                    move-result-object v$register
                    invoke-static { v$register, v$index }, $album->place(Ljava/lang/Object;I)V
                """,
            )
        }
    }
}
