package app.m3e.patches.applemusic

import app.morphe.patcher.patch.resourcePatch

private fun faded(color: String, alpha: String) = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
    "<selector xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
    "    <item android:alpha=\"$alpha\" android:color=\"$color\" />\n</selector>\n"

/**
 * The Material color roles, with the tones that Google's library takes from the system palette. Every part and the patch for
 * Nich87 use them, and they change nothing by themselves, so they are always added.
 */
internal val colorRolesPatch = resourcePatch {
    execute {
        fun colors(file: String, vararg colors: Pair<String, String>) = document(file).use { document ->
            document.putValues("color", colors.associate { (name, color) -> "m3e_$name" to "@android:color/system_$color" })
        }
        colors(
            "res/values/colors.xml",
            "primary" to "accent1_600", "on_primary" to "accent1_0", "secondary" to "accent2_600",
            "secondary_container" to "accent2_100", "on_secondary_container" to "accent2_900",
            "on_surface" to "neutral2_900", "on_surface_variant" to "neutral2_700",
            "outline" to "neutral2_500", "outline_variant" to "neutral2_200",
            "surface_highest" to "neutral2_100", "dialog" to "neutral2_50",
            "row" to "neutral2_50", "row_playing" to "accent1_100", "icon_tile" to "accent2_100", "tab_active" to "accent1_800",
        )
        colors(
            "res/values-night/colors.xml",
            "primary" to "accent1_200", "on_primary" to "accent1_800", "secondary" to "accent2_200",
            "secondary_container" to "accent2_700", "on_secondary_container" to "accent2_100",
            "on_surface" to "neutral2_100", "on_surface_variant" to "neutral2_200",
            "outline" to "neutral2_400", "outline_variant" to "neutral2_700",
            "surface_highest" to "neutral2_700", "dialog" to "neutral2_800",
            "row_playing" to "accent1_800", "icon_tile" to "accent2_700", "tab_active" to "accent1_100",
        )
        // The system palette has nothing between the page and the tab bar, so the tab bar's color is thinned out.
        document("res/values-night/colors.xml").use { it.putValues("color", mapOf("m3e_row" to "@color/m3e_row_night")) }
        get("res/color/m3e_disabled_container.xml", false).apply { parentFile.mkdirs() }
            .writeText(faded("@color/m3e_on_surface", "0.1"))
        get("res/color/m3e_row_night.xml", false).writeText(faded("@android:color/system_neutral2_800", "0.6"))
        get("res/color/m3e_disabled_content.xml", false).writeText(faded("@color/m3e_on_surface_variant", "0.38"))

        // Switches that are not made with Jetpack Compose. The settings pages of Nich87 have them too.
        val android = "xmlns:android=\"http://schemas.android.com/apk/res/android\""
        fun track(fill: String, line: String) = "<shape android:shape=\"rectangle\"><size android:width=\"52.0dp\" android:height=\"32.0dp\" />" +
            "<solid android:color=\"$fill\" /><stroke android:width=\"2.0dp\" android:color=\"$line\" /><corners android:radius=\"16.0dp\" /></shape>"
        get("res/drawable/m3e_switch_track.xml", false).writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<selector $android>\n" +
                "<item android:state_checked=\"true\">${track("@color/m3e_primary", "@color/m3e_primary")}</item>\n" +
                "<item>${track("@color/m3e_surface_highest", "@color/m3e_outline")}</item>\n</selector>\n",
        )
        get("res/drawable/m3e_switch_thumb.xml", false).writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<drawable $android class=\"app.m3e.extension.SwitchThumb\" />\n",
        )
    }
}
