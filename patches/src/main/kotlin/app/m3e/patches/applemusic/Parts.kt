package app.m3e.patches.applemusic

import app.morphe.patcher.patch.BytecodePatchBuilder
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.Option
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.ResourcePatchBuilder
import app.morphe.patcher.patch.ResourcePatchContext
import app.morphe.patcher.patch.booleanOption

/** A part of the redesign that can be turned off, with the patch that does it. */
internal class Part(key: String, title: String, description: String, private val patch: () -> Patch) {
    val option: Option<Boolean> = booleanOption(key, true, null, title, description)
    val isOn get() = option.value != false

    fun needs(other: Patch): Boolean {
        val seen = mutableSetOf<Patch>()
        fun reaches(from: Patch): Boolean = from === other || seen.add(from) && from.dependencies.any(::reaches)
        return reaches(patch())
    }
}

internal val parts = listOf(
    Part("theme", "Theme and colors", "Material You colors from your wallpaper, rounder shapes, loading indicator and sheets.") { themePatch },
    Part("font", "Google Sans Flex", "Replaces the fonts of Apple with the font of Material 3 Expressive.") { fontPatch },
    Part("player", "Player and navigation", "Floating navigation bar, mini player and full screen player. Stays on while the top bar is on.") { playerPatch },
    Part("topBar", "Top bar", "Connected and blurred buttons at the top of pages, and a blur that grows under them while you scroll.") { topBarPatch },
    Part("lists", "Lists, cards and pages", "Songs, albums, playlists and links as Material cards, on every tab.") { listsPatch },
    Part("buttons", "Buttons and dialogs", "Material buttons that change their shape when you press them, dialogs, and the artist and concert pages.") { buttonsPatch },
    Part("settings", "Settings", "Settings as groups of Material cards with icons and switches.") { settingsPatch },
    Part("controls", "Menus, messages and controls", "Menus, sheets with choices, tips, messages, switches, sliders, text fields and progress bars.") { controlsPatch },
    Part("widgets", "Widgets", "Widgets of the home screen with the colors of your wallpaper, Material shapes and connected buttons.") { widgetPatch },
    Part("hidePicture", "Hide profile picture on Home", "Removes the picture next to the menu. Your account is still in that menu.") { homePicturePatch },
)

/** Whether a part that is on is, or depends on, this patch. */
private fun isNeeded(patch: Patch) = parts.any { it.isOn && it.needs(patch) }

/** Like execute, but does nothing if every part that needs this patch is turned off. */
internal fun BytecodePatchBuilder.executeIfNeeded(patch: () -> Patch, block: BytecodePatchContext.() -> Unit) =
    execute { if (isNeeded(patch())) block() }

internal fun ResourcePatchBuilder.executeIfNeeded(patch: () -> Patch, block: ResourcePatchContext.() -> Unit) =
    execute { if (isNeeded(patch())) block() }
