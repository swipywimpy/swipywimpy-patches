package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** The layouts use a class of the extension, so it always has to be there. */
private val switchThumbPatch = bytecodePatch { extendWith("extensions/extension.mpe") }

/** Bottom sheets with the large corners and the drag handle of Material 3, and the pages that had colors of their own. */
internal val pageLayoutPatch: Patch = resourcePatch {
    dependsOn(colorRolesPatch, switchThumbPatch)

    executeIfNeeded({ pageLayoutPatch }) {
        listOf("res/values/colors.xml", "res/values-night/colors.xml").forEach { file ->
            document(file).use { it.setValues("color", mapOf("credits_page_background_color" to "@color/background_color")) }
        }

        // The content begins below the corners and the handle, so it never has to be cut off by them.
        get("res/drawable/m3e_sheet.xml", false).writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item>
                    <shape android:shape="rectangle">
                        <solid android:color="@color/background_color_layer1" />
                        <corners android:topLeftRadius="28.0dp" android:topRightRadius="28.0dp" />
                    </shape>
                </item>
                <item android:width="32.0dp" android:height="4.0dp" android:top="14.0dp" android:gravity="top|center_horizontal">
                    <shape android:shape="rectangle">
                        <solid android:color="@color/m3e_on_surface_variant" />
                        <corners android:radius="2.0dp" />
                    </shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
        listOf("action_sheet", "fragment_share_action_sheet", "actionsheet_dialog_recyclerview_fragment", "sleep_timer_dialog_fragment").forEach { name ->
            document("res/layout/$name.xml").use {
                it.view("action_sheet_list").set(
                    "android:background" to "@drawable/m3e_sheet", "android:paddingTop" to "32.0dp", "android:clipToPadding" to "true",
                )
            }
        }
        // These two have a color behind the sheet, which would show at its corners.
        listOf("actionsheet_dialog_recyclerview_fragment", "sleep_timer_dialog_fragment").forEach { name ->
            document("res/layout/$name.xml").use {
                it.view("action_sheet_coordinator").set("android:background" to "@android:color/transparent")
            }
        }
        // Switches that are not made with Jetpack Compose. Their thumb is a class of the extension.
        val android = "xmlns:android=\"http://schemas.android.com/apk/res/android\""
        listOf(
            "ep_small_switch", "activity_account_discoverability", "fragment_shareoption_sheet", "item_preference_switch",
            "onboarding_list_e", "preference_widget_switch_compat", "switch_preference_layout",
        ).forEach { name ->
            document("res/layout/$name.xml").use {
                it.elements("androidx.appcompat.widget.SwitchCompat").forEach { switch ->
                    switch.set(
                        "android:thumb" to "@drawable/m3e_switch_thumb", "app:thumbTint" to "@null",
                        "app:track" to "@drawable/m3e_switch_track", "app:trackTint" to "@null", "app:switchMinWidth" to "52.0dp",
                    )
                    it.documentElement.setAttribute("xmlns:app", "http://schemas.android.com/apk/res-auto")
                }
            }
        }
        // The cover of a playlist without a picture, with the button to take one.
        document("res/drawable/playlist_photo_take_drawable.xml").use {
            val (cover, button) = it.elements("solid")
            cover.set("android:color" to "@color/m3e_surface_highest")
            button.set("android:color" to "@color/m3e_primary")
        }
        document("res/drawable/playlistcollaboration_camera_coverart.xml").use {
            it.elements("path").forEach { path -> path.set("android:fillColor" to "@color/m3e_on_primary") }
        }
        document("res/layout/tab_header_item.xml").use {
            it.documentElement.set("android:textAllCaps" to "false", "android:minHeight" to "48.0dp", "android:paddingTop" to "0.0dp", "android:paddingBottom" to "0.0dp")
        }
        // Tabs: the line is only below the name, and it is round at the top.
        get("res/drawable/m3e_tab_line.xml", false).writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<shape $android android:shape=\"rectangle\"><size android:height=\"3.0dp\" />" +
                "<solid android:color=\"#ffffffff\" /><corners android:topLeftRadius=\"3.0dp\" android:topRightRadius=\"3.0dp\" /></shape>\n",
        )
        listOf("content_layout_search2_results", "fragment_search_view_pager", "fragment_reactions_viewpager", "fragment_library_tabbed").forEach { name ->
            document("res/layout/$name.xml").use {
                it.elements("com.google.android.material.tabs.TabLayout").forEach { tabs ->
                    tabs.set(
                        "app:tabIndicator" to "@drawable/m3e_tab_line", "app:tabIndicatorFullWidth" to "false", "app:tabIndicatorHeight" to "3.0dp",
                        "app:tabIndicatorColor" to "@color/m3e_primary", "app:tabSelectedTextColor" to "@color/m3e_primary",
                        "app:tabTextColor" to "@color/m3e_on_surface_variant",
                    )
                }
            }
        }
        // The loading indicator of Material 3 Expressive.
        get("res/drawable/m3e_loading.xml", false).writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<drawable $android class=\"app.m3e.extension.LoadingShape\" />\n",
        )
        // Messages at the bottom, and the cards above lists that say what is going on.
        document("res/values/colors.xml").use { it.setValues("color", mapOf("snack_bar_color" to "@android:color/system_neutral1_800", "action_banner_background_color" to "@color/m3e_row")) }
        document("res/values-night/colors.xml").use { it.setValues("color", mapOf("snack_bar_color" to "@android:color/system_neutral1_700", "action_banner_background_color" to "@color/m3e_row")) }
        listOf("ep_offline_banner", "ep_action_banner", "ep_progress_banner").forEach { name ->
            document("res/layout/$name.xml").use { it.view("banner_card").set("app:cardCornerRadius" to "20.0dp") }
        }
        // The search fields of the library, with the color of the one on the Search screen.
        document("res/drawable/search_view_bg.xml").use {
            it.elements("solid").first().set("android:color" to "@color/m3e_secondary_container")
            it.elements("corners").first().set("android:radius" to "24.0dp")
        }
        document("res/values/styles.xml").use { styles ->
            fun style(name: String, vararg items: Pair<String, String>) {
                val style = styles.elements("style").first { it.getAttribute("name") == name }
                val nodes = style.getElementsByTagName("item")
                val existing = List(nodes.length) { nodes.item(it) as org.w3c.dom.Element }
                items.forEach { (item, value) ->
                    (existing.firstOrNull { it.getAttribute("name") == item }
                        ?: styles.createElement("item").also { it.setAttribute("name", item); style.appendChild(it) }).textContent = value
                }
            }
            listOf("FuseLoader", "AppLoader", "FullPlayerLoader", "PlayButtonLoader").forEach { style(it, "android:indeterminateDrawable" to "@drawable/m3e_loading") }
            style("FuseLoader", "android:indeterminateTint" to "@color/m3e_primary")
            // What the app does not color itself, such as the cursor, check boxes and choices.
            style("AppTheme", "colorAccent" to "@color/m3e_primary", "colorControlActivated" to "@color/m3e_primary", "colorControlNormal" to "@color/m3e_on_surface_variant")
            val tab = styles.elements("style").first { it.getAttribute("name") == "SlidingTabTitle" }
            tab.appendChild(styles.createElement("item").also { it.setAttribute("name", "android:textAllCaps"); it.textContent = "false" })
        }
        // The line below their title has the same light gray in dark mode.
        document("res/layout/ep_list_item_actionsheet_title.xml").use {
            it.elements("View").first { view -> view.getAttribute("android:background") == "@color/gray_cc" }
                .set("android:background" to "@color/separator_color")
        }
        document("res/layout/header_section_a_recently_searched.xml").use {
            it.view("header_see_all_textview").set("android:textColor" to "@color/m3e_primary")
        }
    }
}

/** The app's own tabs, above the TV shows and movies in the library. */
internal val tabLinePatch: Patch = bytecodePatch {
    dependsOn(pageLayoutPatch)

    executeIfNeeded({ tabLinePatch }) {
        val strip = mutableClassDefBy("Lcom/apple/android/music/common/views/d;")
        val draw = strip.methods.firstOrNull { it.name == "onDraw" } ?: fail("tabs")
        val code = draw.implementation!!.instructions.toList()
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        val child = code.indexOfFirst { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "getChildAt" }
        val chosen = code.take(child).last { it.opcode == Opcode.IGET && it.field()?.type == "I" }.field()!!
        val offset = code.drop(child).first { it.opcode == Opcode.IGET && it.field()?.type == "F" }.field()!!
        draw.addInstructions(
            0,
            """
                move-object/from16 v0, p0
                move-object/from16 v1, p1
                iget v2, v0, $chosen
                iget v3, v0, $offset
                invoke-static { v0, v1, v2, v3 }, Lapp/m3e/extension/TabLine;->draw(Landroid/view/ViewGroup;Landroid/graphics/Canvas;IF)V
                return-void
            """,
        )
    }
}

/** The line between the header of an album and its songs, which have a backdrop each. */
internal val trackLinesPatch: Patch = bytecodePatch {
    executeIfNeeded({ trackLinesPatch }) {
        val modifier = ComposeNames(this).modifier
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        // line(modifier, thickness, color, composer, changed, default)
        fun Instruction.isLine() = call()?.let { it.returnType == "V" && it.types().let { types ->
            types.size == 6 && types.take(3) == listOf(modifier, "F", "J") && types.takeLast(2) == listOf("I", "I")
        } } == true
        // line(page, modifier, composer, changed, default) is in the class with the layouts of the page, which all use it.
        val found = mutableListOf<Pair<String, Method>>()
        classDefByOrNull { type ->
            type.methods.filter { m ->
                m.returnType == "V" && m.parameters().let { it.size == 5 && it[1] == modifier && it.takeLast(2) == listOf("I", "I") } &&
                    m.code().count { it.isLine() } == 1 && type.methods.count { user ->
                        user.name != m.name && user.parameters().contains(m.parameters().first()) &&
                            user.code().any { it.call()?.let { call -> call.name == m.name && call.definingClass == type.type } == true }
                    } >= 3
            }.forEach { found += type.type to it }
            false
        }
        if (found.size != 1) fail("line above songs (${found.size})")
        val (type, line) = found.single()
        val method = mutableClassDefBy(type).methods.first { it.name == line.name && it.parameters() == line.parameters() }
        val at = method.code().indexOfFirst { it.isLine() }
        method.addInstructions(at, "const-wide/16 v${(method.code()[at] as RegisterRangeInstruction).startRegister + 2}, 0x0")
    }
}

/** The sheets with choices, such as those to sort playlists. They are Google's own, but without the handle and with small corners. */
internal val sheetPatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ sheetPatch }) {
        val dialog = "Landroidx/fragment/app/DialogFragment;"
        val start = mutableClassDefBy(dialog).methods.firstOrNull { it.name == "onStart" && it.parameterTypes.isEmpty() } ?: fail("start of sheets")
        if (start.implementation!!.registerCount < 2) fail("space in the start of sheets")
        start.addInstructions(
            0,
            "invoke-virtual { p0 }, $dialog->getDialog()Landroid/app/Dialog;\nmove-result-object v0\n" +
                "invoke-static { v0 }, Lapp/m3e/extension/SheetBar;->extend(Landroid/app/Dialog;)V",
        )

        val names = ComposeNames(this)
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        // (on dismiss, modifier, state, width, gestures, shape, three colors, elevation or handle, ...).
        fun MethodReference.isSheet() = returnType == "V" && parameterTypes.map(CharSequence::toString).let {
            it.size > 12 && it[1] == names.modifier && it[3] == "F" && it[4] == "Z" && it[5] == names.shape &&
                it.subList(6, 9) == listOf("J", "J", "J") && it.takeLast(3) == listOf("I", "I", "I")
        }
        val corner = 12f.toRawBits()
        fun Method.isWrapper() = parameters().firstOrNull() == names.modifier && code().let { code ->
            code.any { it.call()?.isSheet() == true } && code.count { (it as? NarrowLiteralInstruction)?.narrowLiteral == corner } == 1
        }
        val type = classDefByOrNull { it.methods.any { method -> method.isWrapper() } } ?: fail("sheet")
        val wrapper = mutableClassDefBy(type.type).methods.first { it.isWrapper() }
        val code = wrapper.code()
        val at = code.indexOfFirst { it.call()?.isSheet() == true }
        val sheet = code[at].call()!!

        // The handle that Google's function takes when none is given.
        fun Instruction.lambda() = takeIf { it.opcode == Opcode.SGET_OBJECT }?.let { (it as ReferenceInstruction).reference as FieldReference }
        val empty = code.take(at).indexOfLast { it.lambda() != null }
        val kind = code[empty].lambda()!!.type
        val handle = classDefByOrNull { it.type == sheet.definingClass }!!.methods
            .first { it.name == sheet.name && it.parameters() == sheet.parameterTypes.map(CharSequence::toString) }
            .code().mapNotNull { it.lambda() }.singleOrNull { it.type == kind } ?: fail("handle of sheets")
        wrapper.replaceInstruction(empty, "sget-object v${(code[empty] as OneRegisterInstruction).registerA}, $handle")
        val size = code.indexOfFirst { (it as? NarrowLiteralInstruction)?.narrowLiteral == corner }
        wrapper.replaceInstruction(size, "const/high16 v${(code[size] as OneRegisterInstruction).registerA}, ${28f.toRawBits()}")
    }
}

private const val COLORS = "Lapp/m3e/extension/ComposeColors;"

/** Screens made with Jetpack Compose have black or white pages, whatever the theme says. */
internal val pageColorsPatch: Patch = bytecodePatch {
    dependsOn(pageLayoutPatch, screenPatch, sheetPatch, trackLinesPatch, tabLinePatch, loadingPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ pageColorsPatch }) {
        val start = "AppleColors(systemBlack="
        val colors = classDefByOrNull { type -> type.methods.any { start in it.strings() } } ?: fail("page colors")
        // The description names all colors, in the same order as the constructor takes them.
        val names = colors.methods.first { start in it.strings() }.strings()
            .map { it.substringAfter('(').trim(',', ' ', '=') }.filter { it.isNotEmpty() && it != ")" }.toMutableList()
        // The first one is kept in a register, so it is not always at the start of the code.
        names.remove("systemBlack")
        names.add(0, "systemBlack")
        val create = mutableClassDefBy(colors.type).methods.firstOrNull { method ->
            method.name == "<init>" && method.parameters().let { it.size > 40 && it.all { type -> type == "J" } }
        } ?: fail("page colors")
        if (create.parameters().size != names.size) fail("names of the page colors")

        /** Lets a function change a color. It can get the one before that as well. */
        fun set(name: String, function: String, before: String? = null) {
            val at = names.indexOf(name).takeIf { it >= 0 } ?: fail("color $name")
            if (before != null && names.getOrNull(at - 1) != before) fail("color $before")
            val register = 1 + 2 * at
            create.addInstructions(
                create.implementation!!.instructions.indexOfFirst { it.opcode == Opcode.INVOKE_DIRECT } + 1,
                """
                    invoke-static/range { p${if (before == null) register else register - 2} .. p${register + 1} }, $COLORS->$function(${if (before == null) "" else "J"}J)J
                    move-result-wide p$register
                """,
            )
        }
        set("systemBackground", "page")
        set("systemGroupedBackground", "page")
        listOf("secondarySystemBackground", "secondarySystemGroupedBackground", "tertiarySystemGroupedBackground").forEach { set(it, "layer") }
        // The cards on the pages of a concert and of the people who made a song.
        set("tertiarySystemBackground", "row")
        // The thin line around pictures was made for smaller corners, which cut it off. The other ones are around things that
        // Apple made to look like glass, and Material has none there.
        listOf("imageBorderStroke", "appleMaterialStroke", "calendarBadgeStrokeColor").forEach { set(it, "none") }
        listOf("separator", "opaqueSeparator", "systemDivider").forEach { set(it, "line") }
        listOf("fill", "secondaryFill", "tertiaryFill", "quaternaryFill").forEach { set(it, "tint") }
        set("label", "text")
        set("secondaryLabel", "secondText", before = "label")
        set("tertiaryLabel", "hint")
        listOf("systemGray", "systemGray2", "systemGray3", "systemGray4", "systemGray5", "systemGray6").forEach { set(it, "gray") }
        set("searchLandingUpsellCardBgColor", "layer")
    }
}
