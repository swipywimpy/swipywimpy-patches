package app.m3e.patches.applemusic

import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch

private fun system(name: String) = "@android:color/system_$name"

/**
 * The grays of Apple, and its red and green. All of them have the same value with every wallpaper. Each gray gets the tone of the
 * system that is the nearest, except that text uses the color that Material has for it.
 */
private val grayColorsPatch: Patch = resourcePatch {
    dependsOn(colorRolesPatch)

    executeIfNeeded({ grayColorsPatch }) {
        fun gray(tone: Int) = system("neutral2_$tone")
        // What lets something shine through keeps how much.
        fun see(name: String, tone: Int, alpha: Double) = "@color/m3e_$name".also {
            get("res/color/m3e_$name.xml", false).apply { parentFile.mkdirs() }.writeText(faded(gray(tone), alpha.toString()))
        }
        val own = mapOf(
            "system_red" to "@color/m3e_error", "system_green" to "@color/m3e_primary", "transfer_progress_bar" to "@color/m3e_primary",
            "credits_section_background_color" to "@color/m3e_sheet_row", "detail_page_header_image_stroke_color" to "#00000000",
            "share_lyrics_line_background" to "@color/m3e_sheet_card", "share_lyrics_line_background_inactive" to "@color/m3e_sheet_card",
            "share_lyrics_line_text_inactive" to "@color/m3e_disabled_content", "label_color_alpha_70" to "@color/m3e_on_surface",
            // Cards of Material that are on a page have no shadow.
            "share_lyrics_line_activated_shadow" to "#00000000", "share_lyrics_line_selected_shadow" to "#00000000",
            "gray_divider" to "@color/m3e_disabled_content",
        )
        val light = own + mapOf(
            "system_gray" to gray(700), "gray_text" to gray(700), "gray_4d" to gray(700), "gray_6" to gray(600), "gray_7b" to gray(500), "system_gray_2" to gray(300),
            "system_light_gray_2" to gray(200), "gray_cc" to gray(200), "gray_de" to gray(200), "translucent_separator_color" to gray(200),
            "system_light_gray" to gray(100), "custom_gray" to gray(100), "gray_background" to gray(100), "tertiary_fill_color_opaque" to gray(100),
            "system_ultra_light_gray" to gray(50),
            "primary_fill_color" to see("fill_1", 500, 0.2), "secondary_fill_color" to see("fill_2", 500, 0.16),
            "tertiary_fill_color" to see("fill_3", 500, 0.12), "quaternary_fill_color" to see("fill_4", 500, 0.08),
            "tertiary_label_color_light" to see("hint_light", 900, 0.38), "quaternary_label_color_light" to see("faint_light", 900, 0.2),
            "tertiary_label_color_dark" to see("hint_dark", 100, 0.38), "quaternary_label_color_dark" to see("faint_dark", 100, 0.2),
        )
        val dark = own + mapOf(
            "system_gray" to gray(200), "gray_text" to gray(200), "gray_4d" to gray(200), "gray_6" to gray(300), "gray_7b" to gray(400), "system_gray_2" to gray(600),
            "system_light_gray_2" to gray(700), "gray_cc" to gray(700), "gray_de" to gray(700), "translucent_separator_color" to gray(700),
            "system_light_gray" to gray(800), "custom_gray" to gray(800), "gray_background" to gray(800), "tertiary_fill_color_opaque" to gray(700),
            "system_ultra_light_gray" to gray(800), "tertiary_background_color" to gray(800),
            "primary_fill_color" to see("fill_1_night", 500, 0.36), "secondary_fill_color" to see("fill_2_night", 500, 0.32),
            "tertiary_fill_color" to see("fill_3_night", 500, 0.24), "quaternary_fill_color" to see("fill_4_night", 500, 0.18),
        )
        document("res/values/colors.xml").use { it.setValues("color", light) }
        document("res/values-night/colors.xml").use { it.putValues("color", dark) }
        // Languages in which letters overlap have a solid gray for second lines of text, the same one in light and dark mode.
        val solid = listOf("ar", "bn", "gu", "hi", "kn", "ml", "mr", "or", "pa", "ta", "te", "ur").filter { get("res/values-$it/colors.xml").exists() }
        solid.forEach { language -> document("res/values-$language/colors.xml").use { it.setValues("color", mapOf("secondary_label_color" to "@color/m3e_on_surface_variant")) } }

        // Pictures with a gray of their own. The ones for a missing cover come in two versions, and a page picks one by itself.
        fun repaint(name: String, vararg colors: Pair<String, String>, folder: String = "drawable") = document("res/$folder/$name.xml").use { picture ->
            val paths = picture.elements("path")
            colors.forEach { (old, new) -> paths.filter { it.getAttribute("android:fillColor") == old }.ifEmpty { throw PatchException("The color $old of $name was not found") }.forEach { it.set("android:fillColor" to new) } }
        }
        listOf("artist", "folder", "gear", "movie", "music", "musicvideo", "people", "playlist", "smartplaylist").forEach {
            repaint("ic_missingartwork_${it}3_4_light", "#e9e9eb" to gray(100), "#3c3c43" to gray(900))
            repaint("ic_missingartwork_${it}3_4_dark", "#262629" to gray(700), "#ebebf5" to gray(100))
        }
        listOf("ic_actionitem_downloaded", "ic_actionitem_queued_download", "ic_navbar_platter_add").forEach { repaint(it, "#aeaeb2" to "@color/m3e_on_surface_variant") }
        repaint("apple_logo", "#929292" to "@color/m3e_on_surface_variant")
        repaint("playlist_editing_anthem_suggested_refresh", "#ebebf5" to "@color/m3e_secondary_container", "#ffffff" to "@color/m3e_on_secondary_container")
        document("res/drawable/playlist_editing_anthem_suggested_refresh.xml").use { it.elements("path").forEach { path -> path.removeAttribute("android:fillAlpha") } }
        // What is known about the sound of a song, its words, and a person without a picture: the tile that other lists have.
        listOf("dolby", "lossless", "monogram_person").forEach {
            repaint("songcredits_$it", "@drawable/\$songcredits_${it}__0" to "@color/m3e_secondary_container", "#ffffff" to "@color/m3e_on_secondary_container")
        }
        mapOf("drawable" to "#ffffff", "drawable-night" to "#2a2a2a").forEach { (folder, tile) ->
            repaint("songcredits_lyrics_stroke", tile to "@color/m3e_secondary_container", "@color/label_color" to "@color/m3e_on_secondary_container", folder = folder)
            document("res/$folder/songcredits_lyrics_stroke.xml").use { it.elements("path").forEach { path -> path.set("android:strokeColor" to "#00000000") } }
        }
        listOf("apple_offers", "search_error", "search_error_library").forEach { page ->
            document("res/layout/$page.xml").use { layout -> layout.elements().filter { it.getAttribute("android:textColor") == "#656565" }.forEach { it.set("android:textColor" to "@color/m3e_on_surface_variant") } }
        }
    }
}

internal val themePatch: Patch = resourcePatch {
    dependsOn(pageColorsPatch, grayColorsPatch)

    executeIfNeeded({ themePatch }) {
        document("res/values/colors.xml").use { colors ->
            colors.setValues(
                "color",
                mapOf(
                    "key_color_light" to system("accent1_600"),
                    "key_color_dark" to system("accent1_200"),
                    "background_color" to system("neutral1_10"),
                    "background_color_layer1" to system("neutral1_50"),
                    "secondary_background_color" to system("neutral1_50"),
                    "tertiary_background_color" to system("neutral1_10"),
                    "separator_color" to system("neutral2_200"),
                    "label_color_light" to system("neutral1_900"),
                    "label_color_dark" to system("neutral1_50"),
                    "secondary_label_color_light" to system("neutral2_700"),
                    "secondary_label_color_dark" to system("neutral2_200"),
                    "placeholder_background_color_light" to system("neutral2_100"),
                    "placeholder_background_color_dark" to system("neutral2_700"),
                    "apple_material_background_light" to system("accent2_100"),
                    "apple_material_background_dark" to system("accent2_700"),
                    "apple_material_stroke_light" to "#00000000",
                    "apple_material_stroke_dark" to "#00000000",
                    // The thin line around pictures was made for smaller corners, which cut it off.
                    "rounded_image_stroke_color" to "#00000000",
                    "bottom_navigation_active_indicator" to system("accent1_100"),
                ),
            )
        }
        document("res/values-night/colors.xml").use { colors ->
            colors.setValues(
                "color",
                mapOf(
                    "background_color" to system("neutral1_900"),
                    "background_color_layer1" to system("neutral1_800"),
                    "secondary_background_color" to system("neutral1_800"),
                    "separator_color" to system("neutral2_700"),
                    "rounded_image_stroke_color" to "#00000000",
                    "bottom_navigation_active_indicator" to system("accent1_700"),
                ),
            )
        }
        document("res/values/dimens.xml").use { dimens ->
            dimens.setValues(
                "dimen",
                mapOf(
                    "corner_radius_xs" to "6.0dp",
                    "corner_radius_s" to "10.0dp",
                    "corner_radius_m" to "16.0dp",
                    "corner_radius_l" to "24.0dp",
                    "corner_radius_xl" to "28.0dp",
                    "corner_radius_xxl" to "32.0dp",
                    "foryou_mixes_corner_radius" to "20.0dp",
                    "library_pin_item_corner" to "24.0dp",
                    "library_pin_item_radius" to "20.0dp",
                    "action_sheet_dialog_corner_radius" to "28.0dp",
                    "system_dialog_corner_radius" to "28.0dp",
                ),
            )
        }
        document("res/values/styles.xml").use { styles ->
            fun style(name: String, vararg items: Pair<String, String>) {
                val style = styles.elements("style").first { it.getAttribute("name") == name }
                items.forEach { (item, value) ->
                    val nodes = style.getElementsByTagName("item")
                    val element = (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element }
                        .firstOrNull { it.getAttribute("name") == item }
                        ?: styles.createElement("item").also {
                            it.setAttribute("name", item)
                            style.appendChild(it)
                        }
                    element.textContent = value
                }
            }
            style("Title1Emphasized", "fontFamily" to "@font/black", "android:textSize" to "32.0sp")
            style("Title2Emphasized", "fontFamily" to "@font/black", "android:textSize" to "22.0sp")
            style("MusicTitle2", "android:fontFamily" to "@font/black", "android:textSize" to "22.0sp")
        }
    }
}
