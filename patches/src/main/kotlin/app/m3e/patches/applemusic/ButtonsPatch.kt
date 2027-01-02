package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.iface.Method
import app.morphe.patcher.patch.ResourcePatchContext
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import org.w3c.dom.Element

private const val FILLED = "@color/m3e_primary"
private const val ON_FILLED = "@color/m3e_on_primary"
private const val TONAL = "@color/m3e_secondary_container"
private const val ON_TONAL = "@color/m3e_on_secondary_container"
private const val DISABLED = "@color/m3e_disabled_container"

/** Files with buttons whose height is fixed. They become medium buttons, which are 56 dp high. */
private val MEDIUM_BUTTONS = listOf(
    "activity_approve_access", "activity_notifications_upsell", "button_a_multiroom",
    "collab_upsell_insert_approve_collaborator", "ep_button_a_inverse", "ep_button_a_inverse_subtext", "error_page",
    "fragment_amplify_code_loading_with_code_input", "fragment_amplify_dialog_error", "fragment_signin",
    "fragment_signin_sdk_loggedin", "gift_card_redeem_dialog_fragment", "library_error_page", "mandatory_dialog",
)
/** The same for small buttons, which are 40 dp high. */
private val SMALL_BUTTONS = listOf("ep_view_listen_now_set_up_social_profile_block", "view_search_lyrics_feature")

/** The app's button backgrounds. All are rounded rectangles, some with other colors for some states. */
private val BUTTONS = listOf(
    "button_a_background", "button_a_background_lyrics_search", "button_a_inverse_background",
    "button_a_inverse_profile_background", "button_b_background", "button_b_background_uber_header_dark",
    "button_b_background_uber_header_light", "button_b_background_white", "button_onboard_background",
    "buttonc_bg_selector", "follow_button_shape", "follow_button_shape_default", "follow_button_shape_following",
    "follow_button_shape_requested", "large_follow_button_shape", "selector_button", "selector_signin_continue_button",
    "social_profile_accept_button_background", "social_profile_decline_button_background", "static_button_shape_red",
    "stroke_subscribe_button_background", "subscribe_button_background",
)

/** Writes a background that is drawn by the extension. */
private fun ResourcePatchContext.writeButton(name: String, fill: String, content: String?, stroke: String? = null, more: Array<Pair<String, String>> = emptyArray()) {
    val attributes = listOf("color" to fill, "colorForeground" to content, "strokeColor" to stroke) + more
    get("res/drawable/$name.xml", false).writeText(
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
            "<drawable xmlns:android=\"http://schemas.android.com/apk/res/android\" class=\"app.m3e.extension.ButtonShape\"" +
            attributes.filter { it.second != null }.joinToString("") { (key, value) -> "\n    android:$key=\"$value\"" } + " />\n",
    )
}

/** The plain buttons of Material. Dialogs and menus have them as well, also if the other buttons are turned off. */
internal val buttonShapesPatch: Patch = resourcePatch {
    dependsOn(colorRolesPatch)

    executeIfNeeded({ buttonShapesPatch }) {
        writeButton("m3e_button_filled", FILLED, ON_FILLED)
        writeButton("m3e_button_tonal", TONAL, ON_TONAL)
        writeButton("m3e_button_text", "@android:color/transparent", FILLED)
    }
}

private val buttonLayoutPatch: Patch = resourcePatch {
    dependsOn(buttonShapesPatch)

    executeIfNeeded({ buttonLayoutPatch }) {
        document("res/values/colors.xml").use {
            it.putValues(
                "color",
                mapOf(
                    // The round buttons at the top of pages.
                    "apple_material_background_thick_light" to "@android:color/system_accent2_100",
                    "apple_material_background_thick_dark" to "@android:color/system_accent2_700",
                ),
            )
        }
        document("res/values/dimens.xml").use {
            it.setValues("dimen", mapOf("minimum_button_height" to "56.0dp", "buttona_height" to "56.0dp", "button_a_height" to "56.0dp"))
        }

        /** Writes a color that depends on the state, or returns the color itself if there is only one. */
        fun colorList(name: String, colors: List<Pair<Map<String, String>, String>>): String {
            if (colors.size == 1 && colors[0].first.isEmpty()) return colors[0].second
            val items = colors.joinToString("\n") { (states, color) ->
                "    <item ${states.map { (state, value) -> "$state=\"$value\" " }.joinToString("")}android:color=\"$color\" />"
            }
            get("res/color/$name.xml", false).apply { parentFile.mkdirs() }.writeText(
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
                    "<selector xmlns:android=\"http://schemas.android.com/apk/res/android\">\n$items\n</selector>\n",
            )
            return "@color/$name"
        }

        BUTTONS.forEach { name ->
            val fills = mutableListOf<Pair<Map<String, String>, String>>()
            val strokes = mutableListOf<Pair<Map<String, String>, String>>()
            document("res/drawable/$name.xml").use { drawable ->
                val shapes = drawable.elements("shape")
                if (shapes.isEmpty()) throw PatchException("The button \"$name\" has changed, this app version is not supported")
                shapes.forEach { shape ->
                    val item = shape.parentNode as? Element
                    val states = item?.attributes?.let { all -> List(all.length) { all.item(it) } }.orEmpty()
                        .filter { it.nodeName.startsWith("android:state_") }.associate { it.nodeName to it.nodeValue }
                    // The new shape shows a press by itself.
                    if (states["android:state_pressed"] == "true") return@forEach
                    fun color(tag: String) =
                        (shape.getElementsByTagName(tag).item(0) as? Element)?.getAttribute("android:color")
                    var fill = color("solid") ?: "@android:color/transparent"
                    fill = when (fill) {
                        "@color/color_primary", "@color/key_color", "@color/system_green" -> FILLED
                        "@color/color_primary_disabled" -> DISABLED
                        "@color/tertiary_fill_color" -> if (states["android:state_enabled"] == "false") DISABLED else TONAL
                        else -> fill
                    }
                    if (name == "button_a_inverse_background") fill = TONAL
                    fills += states to fill
                    val stroke = color("stroke") ?: "@android:color/transparent"
                    // The outlined ones for people you follow already.
                    strokes += states to if (name.startsWith("follow_") && color("stroke") != null) "@color/m3e_outline" else stroke
                }
            }
            val fill = colorList("m3e_fill_$name", fills)
            val stroke = if (strokes.all { it.second == "@android:color/transparent" }) null
            else colorList("m3e_stroke_$name", strokes)
            val content = when {
                fills.any { it.second == FILLED } -> ON_FILLED
                fills.any { it.second == TONAL } -> ON_TONAL
                else -> null
            }
            writeButton(
                name, fill, content, stroke,
                if (name == "button_b_background") arrayOf("colorPrimary" to FILLED, "colorForegroundInverse" to ON_FILLED) else emptyArray(),
            )
        }

        // Small round buttons that were not buttons for the app, but plain circles.
        writeButton("artwork_background_circle", TONAL, ON_TONAL)
        writeButton("bg_page_header_download_state_action_button", TONAL, ON_TONAL)
        writeButton("bg_page_header_add_action_button", TONAL, ON_TONAL)

        // These faded or turned white while pressed, which no longer fits the background.
        fun texts(name: String, vararg colors: Pair<String?, String>) = get("res/drawable/$name.xml").writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<selector xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
                colors.joinToString("") { (state, color) ->
                    "    <item ${state?.let { "android:state_$it " }.orEmpty()}android:color=\"$color\" />\n"
                } + "</selector>\n",
        )
        texts("button_a_text_color", "enabled=\"false\"" to "@color/m3e_disabled_content", null to ON_FILLED)
        texts("button_a_inverse_text_color", "enabled=\"false\"" to "@color/m3e_disabled_content", null to ON_TONAL)
        texts("selector_stroke_buttons", "enabled=\"false\"" to "@color/m3e_disabled_content", null to FILLED)
        document("res/color/social_profile_follow_button_text_color.xml").use { text ->
            text.elements("item").forEach {
                it.set("android:color" to if (it.getAttribute("android:state_checked") == "true") ON_TONAL else ON_FILLED)
            }
        }
        document("res/color/button_b_text_color.xml").use { text ->
            text.elements("item").forEach { it.set("android:color" to ON_TONAL) }
        }

        // Label sizes of Material buttons: 16 on medium ones, and 14 on smaller ones. All have a medium weight.
        document("res/values/styles.xml").use { styles ->
            fun style(name: String, vararg items: Pair<String, String>) {
                val style = styles.elements("style").first { it.getAttribute("name") == name }
                items.forEach { (item, value) ->
                    val nodes = style.getElementsByTagName("item")
                    val element = (0 until nodes.length).map { nodes.item(it) as Element }.firstOrNull { it.getAttribute("name") == item }
                        ?: styles.createElement("item").also {
                            it.setAttribute("name", item)
                            style.appendChild(it)
                        }
                    element.textContent = value
                }
            }
            val medium = "android:fontFamily" to "@font/medium"
            fun size(value: Int) = "android:textSize" to "$value.0sp"
            val text = arrayOf("android:background" to "@drawable/m3e_button_text", "android:minHeight" to "40.0dp",
                "android:paddingStart" to "12.0dp", "android:paddingEnd" to "12.0dp", "android:gravity" to "center")
            style("ButtonAStyle", size(16), medium)
            style("ButtonACalloutEmph", size(16), medium)
            style("ButtonAInverseStyleSocialUpsell", "android:background" to "@drawable/m3e_button_text", "android:textColor" to FILLED)
            style("ButtonB", size(16), medium)
            style("ButtonCStyle", size(14), medium, "android:textColor" to ON_FILLED)
            style("SocialFollowButton", size(14), medium, "android:paddingStart" to "12.0dp", "android:paddingEnd" to "12.0dp")
            style("DiagosticsDialogButtons", size(14), medium, *text)
            style("DialogButton", size(14), medium, *text)
            style("SubscriptionTextButton", size(14), medium, *text)
            style("ConcertTooltipStyle", "android:textColor" to ON_FILLED)
            style("SocialProfileRequestCount", "android:textColor" to ON_FILLED)
        }

        fun layout(name: String, change: org.w3c.dom.Document.() -> Unit) = document("res/layout/$name.xml").use { it.change() }
        fun org.w3c.dom.Document.labels() = elements().filter { it.tagName.endsWith(".CustomTextButton") && it.getAttribute("style").startsWith("@style/ButtonA") }
        val fixed = Regex("\\d+(\\.\\d+)?dp")
        MEDIUM_BUTTONS.forEach { name ->
            layout(name) { labels().filter { it.getAttribute("android:layout_height").matches(fixed) }.forEach { it.set("android:layout_height" to "56.0dp") } }
        }
        layout("activity_notifications_upsell") {
            view("notifications_upsell_customize_settings_button").set("android:background" to "@drawable/m3e_button_text")
        }
        layout("library_artist_details_with_no_content") { view("create_station_button").set("android:layout_height" to "56.0dp") }
        SMALL_BUTTONS.forEach { name ->
            layout(name) { labels().forEach { it.set("android:layout_height" to "40.0dp", "android:textSize" to "14.0sp") } }
        }
        listOf("ep_list_item_collab_invitee", "ep_swiping_grid_l_friend", "profile_list_item", "social_swiping_grid_item").forEach { name ->
            layout(name) {
                elements().filter { it.getAttribute("style") == "@style/SocialFollowButton" }.forEach { it.set("android:layout_height" to "32.0dp") }
            }
        }
        // The two answers to a request: one is the main button, and both are as big as small icon buttons.
        layout("ep_list_item_collab_invitee") {
            listOf(Triple("accept_btn", "filled", ON_FILLED), Triple("decline_btn", "tonal", ON_TONAL)).forEach { (id, kind, content) ->
                view(id).set(
                    "android:background" to "@drawable/m3e_button_$kind", "android:backgroundTint" to null,
                    "android:layout_width" to "40.0dp", "android:layout_height" to "40.0dp",
                    "android:scaleType" to "center", "android:tint" to content,
                )
            }
        }
        layout("ep_header_page_h_param_basic_types") {
            view("header_play_button").set("android:layout_width" to "40.0dp", "android:layout_height" to "40.0dp")
        }
        document("res/values/dimens.xml").use {
            it.setValues("dimen", mapOf("artist_latest_album_download_button_size" to "32.0dp", "artist_latest_album_add_button_size" to "28.0dp"))
        }
        listOf("view_page_header_action_button", "swiping_view_page_header_action_button").forEach { name ->
            layout(name) {
                elements().filter { it.getAttribute("app:tint") == "@color/color_primary" }.forEach { it.set("app:tint" to ON_TONAL) }
                elements().filter { it.getAttribute("style") == "@style/HeadlinePinkButton" }.forEach { it.set("android:textColor" to ON_TONAL) }
                // These came from the old background.
                elements().filter { it.getAttribute("android:background").startsWith("@drawable/bg_page_header_") }
                    .forEach { it.set("android:paddingHorizontal" to "4.0dp", "android:paddingVertical" to "2.0dp") }
            }
        }

        // The label of a medium button is 8 dp after the icon.
        listOf("button_b", "button_b_knockout", "library_button_b").forEach { name ->
            layout(name) { view("button_label").set("android:paddingStart" to "8.0dp") }
        }
        // Rows of buttons that make room for the pressed one. All of them are connected groups.
        listOf("button_group_play_shuffle_buttons", "button_group_play_shuffle_action_buttons").forEach { name ->
            layout(name) {
                elements("include").forEach { button ->
                    val connected = name == "button_group_play_shuffle_action_buttons"
                    listOf("android:layout_marginStart", "android:layout_marginEnd").filter(button::hasAttribute)
                        .forEach { button.set(it to if (connected) "2.0dp" else "1.5dp") }
                    if (connected && button.getAttribute("android:id") != "@id/button_play") button.set("android:layout_width" to "72.0dp")
                }
                documentElement.replaceTag("app.m3e.extension.ButtonGroup")
            }
        }
        // There is already space below the search field above them.
        layout("button_group_play_shuffle") { elements("FrameLayout").single().set("android:paddingTop" to "0.0dp") }
        // Shuffle, repeat and autoplay in the queue.
        layout("layout_player_buttons") {
            documentElement.set("android:layout_height" to "40.0dp")
            elements("include").forEach {
                it.set("android:layout_height" to "fill_parent")
                // One pill, like the buttons below the player.
                if (it.hasAttribute("android:layout_marginEnd")) it.set("android:layout_marginEnd" to "3.0dp")
            }
            documentElement.replaceTag("app.m3e.extension.ButtonGroup")
        }
        layout("layout_player_button") {
            view("image_container").apply {
                set("android:layout_height" to "fill_parent")
                appendChild(
                    ownerDocument.createElement("app.m3e.extension.ToggleStyler").also {
                        it.set("android:layout_width" to "0.0dp", "android:layout_height" to "0.0dp")
                    },
                )
            }
            view("button_off").set("app:layout_constraintVertical_bias" to "0.5")
        }

        // The play button of artists is an icon with a circle around it. This one goes up to the edges instead.
        val play = get("res/drawable/artist_headerbutton_play.xml").readText()
        val outline = Regex("android:pathData=\"M36,0C[^Z]*Z")
        if (!outline.containsMatchIn(play)) throw PatchException("The play icon of artists was not found, this app version is not supported")
        get("res/drawable/m3e_artist_play.xml", false).writeText(
            play.replace(Regex("\\s+android:fillType=\"\\w+\""), "")
                .replace(outline, "android:fillType=\"evenOdd\" android:pathData=\"M0,0L72,0L72,72L0,72Z"),
        )

        // The check mark of round confirm buttons came with a circle, which is now the button itself.
        document("res/drawable/ic_checkmark_circle_fill.xml").use { icon ->
            val (circle, mark) = icon.elements("path")
            circle.set("android:fillColor" to "@android:color/transparent")
            mark.set("android:fillColor" to ON_FILLED)
        }

        // Radio buttons of 20 dp with a dot of 10.
        fun radio(name: String, color: String, dot: String) = get("res/drawable/$name.xml").writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<layer-list xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
                "    <item><shape android:shape=\"oval\"><stroke android:width=\"2.0dp\" android:color=\"$color\" />" +
                "<size android:width=\"20.0dp\" android:height=\"20.0dp\" /></shape></item>\n$dot</layer-list>\n",
        )
        radio("radio_unchecked", "@color/m3e_on_surface_variant", "")
        radio(
            "radio_checked", FILLED,
            "    <item android:left=\"5.0dp\" android:top=\"5.0dp\" android:right=\"5.0dp\" android:bottom=\"5.0dp\">" +
                "<shape android:shape=\"oval\"><solid android:color=\"$FILLED\" /></shape></item>\n",
        )

        listOf("button_b", "button_c").forEach { name ->
            document("res/layout/$name.xml").use {
                it.view("${name}_container").appendChild(
                    it.createElement("app.m3e.extension.ButtonStyler").also { styler ->
                        styler.set("android:layout_width" to "0.0dp", "android:layout_height" to "0.0dp")
                    },
                )
            }
        }

        // The close button of the concert card was in the round corner. It is as far from the top as from the side now,
        // and ends where the button below does.
        document("res/layout/ep_concerts_tooltip_layout.xml").use {
            it.documentElement.set("app:cardCornerRadius" to "@dimen/corner_radius_m")
            it.documentElement.insertBefore(
                it.createElement("app.m3e.extension.InsetCard").also { card ->
                    card.set("android:layout_width" to "0.0dp", "android:layout_height" to "0.0dp")
                },
                it.documentElement.firstChild,
            )
            it.view("concert_tooltip_close").apply {
                listOf("android:paddingHorizontal", "android:paddingVertical").forEach(::removeAttribute)
                set(
                    "android:layout_width" to "44.0dp",
                    "android:layout_height" to "44.0dp",
                    "android:scaleType" to "center",
                )
            }
        }

        // On Home, the menu is before the profile picture. The app keeps an invisible stand-in for its button there.
        document("res/layout/ep_listen_now_page_header_c2_profile.xml").use {
            val title = it.view("header_page_c_top_main_title")
            val picture = it.view("user_profile_badge")
            val stand = it.view("platter_more")
            title.set(
                "app:layout_constraintEnd_toStartOf" to "@id/platter_more",
                // In line with the titles of the other tabs.
                "android:layout_marginStart" to "${TITLE_INSET}dp",
            )
            picture.removeAttribute("app:layout_constraintEnd_toStartOf")
            picture.set(
                "app:layout_constraintEnd_toEndOf" to "parent",
                "app:layout_constraintStart_toEndOf" to "@id/platter_more",
                "android:layout_marginEnd" to "${TITLE_INSET}dp",
            )
            stand.removeAttribute("app:layout_constraintEnd_toEndOf")
            stand.set(
                "app:layout_constraintEnd_toStartOf" to "@id/user_profile_badge",
                "app:layout_constraintStart_toEndOf" to "@id/header_page_c_top_main_title",
            )
            it.documentElement.appendChild(
                it.createElement("app.m3e.extension.HomeMenu").also { menu ->
                    menu.set(
                        "android:layout_width" to "0.0dp",
                        "android:layout_height" to "0.0dp",
                        "app:layout_constraintBottom_toBottomOf" to "@id/platter_more",
                        "app:layout_constraintEnd_toEndOf" to "@id/platter_more",
                        "app:layout_constraintStart_toStartOf" to "@id/platter_more",
                        "app:layout_constraintTop_toTopOf" to "@id/platter_more",
                    )
                },
            )
        }

        // Material buttons use sentence case.
        document("res/values/styles.xml").use { styles ->
            listOf("DialogButton", "DiagosticsDialogButtons").forEach { name ->
                val items = styles.elements("style").first { it.getAttribute("name") == name }.getElementsByTagName("item")
                (0 until items.length).map { items.item(it) as Element }
                    .first { it.getAttribute("name") == "android:textAllCaps" }.textContent = "false"
            }
        }
    }
}

internal val buttonsPatch: Patch = bytecodePatch {
    dependsOn(buttonLayoutPatch, composeButtonsPatch, dialogsPatch, artistPatch, profilePatch, concertPatch, concertHubPatch, searchTabsPatch, videoPlayerPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ buttonsPatch }) {
        // The label of a button to follow someone gets its color by code, depending on the status.
        val status = "Lcom/apple/android/music/model/SocialProfileStatus;"
        fun Method.isLabelColor() = returnType == "I" && parameterTypes.map { it.toString() } == listOf(status, "Landroid/content/Context;")
        val owner = classDefByOrNull { type -> type.methods.any { it.isLabelColor() } }
            ?: throw PatchException("The color of the follow button was not found, this app version is not supported")
        mutableClassDefBy(owner.type).methods.first { it.isLabelColor() }.addInstructions(
            0,
            """
                invoke-static { p0 }, Lapp/m3e/extension/ButtonColors;->follow(Ljava/lang/Enum;)I
                move-result p0
                return p0
            """,
        )

        // Screens made with Jetpack Compose take their colors from a class that holds nothing but a long list of them.
        fun ClassDef.colors() = staticFields.filter { it.type == "J" }
        val table = classDefByOrNull { type ->
            type.colors().size > 60 && type.colors().size == type.fields.count() && type.methods.all { it.name == "<clinit>" }
        } ?: throw PatchException("The color table was not found, this app version is not supported")

        val setup = mutableClassDefBy(table.type).methods.first { it.name == "<clinit>" }
        val end = setup.implementation!!.instructions.indexOfLast { it.opcode == Opcode.RETURN_VOID }
        setup.addInstructions(
            end,
            table.colors().joinToString("\n") { field ->
                """
                    sget-wide v0, $field
                    invoke-static { v0, v1 }, Lapp/m3e/extension/ComposeColors;->replace(J)J
                    move-result-wide v0
                    sput-wide v0, $field
                """
            },
        )
    }
}
