package app.m3e.patches.applemusic

import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.resourcePatch

private fun system(name: String) = "@android:color/system_$name"

internal val themePatch: Patch = resourcePatch {
    dependsOn(pageColorsPatch)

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
