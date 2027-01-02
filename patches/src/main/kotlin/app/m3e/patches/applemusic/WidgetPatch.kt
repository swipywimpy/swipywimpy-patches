package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.ResourcePatchContext
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction23x
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"
private const val WIDGETS = "Lapp/m3e/extension/Widgets;"

private const val SPACE = "xmlns:android=\"http://schemas.android.com/apk/res/android\""
private fun xml(body: String) = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n$body\n"

/** The nine-sided cookie of Material 3 Expressive, 32 wide. */
private const val COOKIE = "M16,0C16.93,0 17.84,0.54 18.61,1.19C19.39,1.84 20.05,2.49 20.82,2.77C21.59,3.05 22.51,2.97 23.52,2.97C24.53,2.98 25.57,3.14 26.28,3.74C27,4.34 27.34,5.34 27.52,6.33C27.7,7.33 27.78,8.25 28.19,8.96C28.6,9.67 29.36,10.21 30.13,10.86C30.9,11.51 31.6,12.3 31.76,13.22C31.92,14.14 31.54,15.13 31.04,16C30.54,16.87 30.01,17.64 29.87,18.44C29.72,19.25 29.96,20.15 30.13,21.14C30.31,22.14 30.32,23.19 29.86,24C29.39,24.81 28.47,25.32 27.52,25.67C26.57,26.01 25.68,26.26 25.05,26.79C24.42,27.31 24.03,28.15 23.52,29.03C23.01,29.9 22.35,30.72 21.47,31.04C20.6,31.35 19.56,31.15 18.61,30.81C17.66,30.47 16.82,30.08 16,30.08C15.18,30.08 14.34,30.47 13.39,30.81C12.44,31.15 11.4,31.35 10.53,31.04C9.65,30.72 8.99,29.9 8.48,29.03C7.97,28.15 7.58,27.31 6.95,26.79C6.32,26.26 5.43,26.01 4.48,25.67C3.53,25.32 2.61,24.81 2.14,24C1.68,23.19 1.69,22.14 1.87,21.14C2.04,20.15 2.28,19.25 2.13,18.44C1.99,17.64 1.46,16.87 0.96,16C0.46,15.13 0.08,14.14 0.24,13.22C0.4,12.3 1.1,11.51 1.87,10.86C2.64,10.21 3.4,9.67 3.81,8.96C4.22,8.25 4.3,7.33 4.48,6.33C4.66,5.34 5,4.34 5.72,3.74C6.43,3.14 7.47,2.98 8.48,2.97C9.49,2.97 10.41,3.05 11.18,2.77C11.95,2.49 12.61,1.84 13.39,1.19C14.16,0.54 15.07,0 16,0Z"

/** The corners of each shape: top start, top end, bottom end and bottom start. */
private val CORNERS = mapOf(
    "start" to listOf(20, 6, 6, 20), "end" to listOf(6, 20, 20, 6), "play" to List(4) { 20 }, "pause" to List(4) { 12 },
    "first" to listOf(20, 20, 5, 5), "middle" to List(4) { 5 }, "last" to listOf(5, 5, 20, 20), "only" to List(4) { 20 },
)

/** Pictures and colors of the widgets. The launcher draws them, so they can only use what Android itself has. */
private val widgetLooksPatch: Patch = resourcePatch {
    dependsOn(colorRolesPatch)

    executeIfNeeded({ widgetLooksPatch }) {
        fun drawable(name: String, body: String, folder: String = "drawable") =
            get("res/$folder/m3e_widget_$name.xml", false).apply { parentFile.mkdirs() }.writeText(xml(body))
        document("res/values/colors.xml").use {
            it.putValues("color", mapOf("m3e_widget_row" to "@android:color/system_accent2_10", "m3e_widget_background" to "@android:color/system_accent2_50"))
        }
        document("res/values-night/colors.xml").use {
            it.putValues("color", mapOf("m3e_widget_row" to "@color/m3e_widget_row_night", "m3e_widget_background" to "@android:color/system_accent2_800"))
        }
        fun faded(name: String, color: String, alpha: String) = get("res/color/$name.xml", false).writeText(
            xml("<selector $SPACE>\n    <item android:alpha=\"$alpha\" android:color=\"$color\" />\n</selector>"),
        )
        faded("m3e_widget_row_night", "@android:color/system_accent2_700", "0.5")
        faded("m3e_widget_press", "@color/m3e_on_surface", "0.12")

        fun shape(corners: List<Int>, color: String) = "<shape $SPACE android:shape=\"rectangle\">\n    <solid android:color=\"$color\" />\n" +
            "    <corners android:topLeftRadius=\"${corners[0]}.0dp\" android:topRightRadius=\"${corners[1]}.0dp\" " +
            "android:bottomRightRadius=\"${corners[2]}.0dp\" android:bottomLeftRadius=\"${corners[3]}.0dp\" />\n</shape>"
        CORNERS.forEach { (name, all) ->
            val color = when (name) {
                "start", "end" -> "@color/m3e_secondary_container"
                "play", "pause" -> "@color/m3e_primary"
                else -> "@color/m3e_widget_row"
            }
            // A shape only knows left and right. Where text is read from right to left, the first button is on the right.
            val sides = mapOf("drawable" to all) + if (all[0] == all[1]) emptyMap() else mapOf("drawable-ldrtl" to listOf(all[1], all[0], all[3], all[2]))
            sides.forEach { (folder, corners) ->
                drawable(name, shape(corners, color), folder)
                drawable("${name}_plain", shape(corners, if (name in listOf("first", "middle", "last", "only")) "@color/white_alpha_8" else "@color/white_alpha_20"), folder)
                drawable(
                    "${name}_press",
                    "<ripple $SPACE android:color=\"@color/m3e_widget_press\">\n    <item android:id=\"@android:id/mask\">\n" +
                        shape(corners, "@android:color/white").replace(" $SPACE", "") + "\n    </item>\n</ripple>",
                    folder,
                )
            }
        }
        drawable("none", "<shape $SPACE android:shape=\"rectangle\">\n    <solid android:color=\"@android:color/transparent\" />\n</shape>")
        drawable("pill", shape(List(4) { 28 }, "@color/m3e_secondary_container"))

        fun vector(size: Int, field: Int, body: String) = "<vector $SPACE android:width=\"$size.0dp\" android:height=\"$size.0dp\" " +
            "android:viewportWidth=\"$field.0\" android:viewportHeight=\"$field.0\">\n$body\n</vector>"
        fun fill(color: String, path: String) = "    <path android:fillColor=\"$color\" android:pathData=\"$path\" />"
        fun line(color: String, path: String) = "    <path android:fillColor=\"$color\" android:strokeColor=\"$color\" android:strokeWidth=\"2.5\" " +
            "android:strokeLineCap=\"round\" android:strokeLineJoin=\"round\" android:pathData=\"$path\" />"
        /** The icons of the app in other colors. */
        fun paths(name: String): String = document("res/drawable/$name.xml").use { it.elements("path").first().getAttribute("android:pathData") }
        val play = paths("ic_nowplaying_mp_play_widget")
        val pause = paths("ic_nowplaying_mp_pause_widget")
        drawable("icon_play", vector(32, 32, fill("@color/m3e_on_primary", play)))
        drawable("icon_pause", vector(32, 32, fill("@color/m3e_on_primary", pause)))
        drawable("icon_stop", vector(32, 32, fill("@color/m3e_on_primary", paths("ic_nowplaying_mp_stop_widget"))))
        drawable("icon_back", vector(24, 32, fill("@color/m3e_on_secondary_container", paths("ic_nowplaying_mp_rewind30_widget"))))
        drawable("icon_ahead", vector(24, 32, fill("@color/m3e_on_secondary_container", paths("ic_nowplaying_mp_fforward30_widget"))))
        fun previous(color: String) = vector(24, 24, line(color, "M17.5,7V17L10,12Z") + "\n" + line(color, "M6,7V17"))
        fun next(color: String) = vector(24, 24, line(color, "M6.5,7V17L14,12Z") + "\n" + line(color, "M18,7V17"))
        drawable("icon_previous", previous("@color/m3e_on_secondary_container"))
        drawable("icon_previous_plain", previous("@color/white"))
        drawable("icon_previous_off", previous("@color/m3e_disabled_content"))
        drawable("icon_previous_off_plain", previous("@color/white_alpha_30"))
        drawable("icon_next", next("@color/m3e_on_secondary_container"))
        drawable("icon_next_plain", next("@color/white"))
        drawable("icon_next_off", next("@color/m3e_disabled_content"))
        drawable("icon_next_off_plain", next("@color/white_alpha_30"))

        // A small button with an icon in it: round, and less round while it plays.
        val round = "M16,0A16,16 0 1 1 16,32A16,16 0 1 1 16,0Z"
        val square = "M10,0H22A10,10 0 0 1 32,10V22A10,10 0 0 1 22,32H10A10,10 0 0 1 0,22V10A10,10 0 0 1 10,0Z"
        fun inside(path: String, color: String, offset: String, scale: String) = "\n    <group android:translateX=\"$offset\" " +
            "android:translateY=\"$offset\" android:scaleX=\"$scale\" android:scaleY=\"$scale\">\n    ${fill(color, path)}\n    </group>"
        fun button(shape: String, color: String, path: String, icon: String) = vector(32, 32, fill(color, shape) + inside(path, icon, "6", "0.625"))
        drawable("row_play", button(round, "@color/m3e_secondary_container", play, "@color/m3e_on_secondary_container"))
        drawable("row_pause", button(square, "@color/m3e_primary", pause, "@color/m3e_on_primary"))
        drawable("row_play_plain", button(round, "@color/white_alpha_20", play, "@color/white"))
        drawable("row_pause_plain", button(square, "@color/white_alpha_20", pause, "@color/white"))
        drawable("pill_play", vector(28, 32, fill("@color/m3e_on_secondary_container", play)))
        drawable("pill_pause", vector(28, 32, fill("@color/m3e_on_secondary_container", pause)))

        // The sign of the app on a cookie.
        val note = paths("ic_widgets_appicon_note")
        fun app(color: String, icon: String) = vector(32, 32, fill(color, COOKIE) + inside(note, icon, "7.4", "0.0205"))
        drawable("app", app("@color/m3e_secondary_container", "@color/m3e_on_secondary_container"))
        drawable("app_plain", app("@color/white_alpha_20", "@color/white"))

        // Widgets have the corners that the phone chose for them.
        document("res/values/dimens.xml").use {
            it.setValues("dimen", mapOf("widget_rp_frame_corner_radius" to "@android:dimen/system_app_widget_background_radius"))
        }
        // No thin line around covers.
        listOf("values", "values-night").forEach { values ->
            document("res/$values/colors.xml").use { it.setValues("color", mapOf("appwidget_image_outline_color" to "@android:color/transparent")) }
        }

        // What is there before the first update, and after an error.
        val frame = xml(
            "<shape $SPACE android:shape=\"rectangle\">\n    <solid android:color=\"@color/m3e_widget_background\" />\n" +
                "    <corners android:radius=\"@dimen/widget_rp_frame_corner_radius\" />\n</shape>",
        )
        listOf("drawable", "drawable-v31", "drawable-night-v31").forEach { get("res/$it/appwidget_view_default_background.xml").writeText(frame) }
        listOf("glance_error_layout_background", "glance_loading_layout_background").forEach { get("res/drawable/$it.xml").writeText(frame) }
        listOf("appwidget_common_cold_start", "appwidget_player_cold_start").forEach { layout ->
            document("res/layout/$layout.xml").use {
                it.view("appwidget_glyph").set(
                    "style" to null, "android:src" to "@drawable/m3e_widget_app", "android:layout_width" to "28.0dp", "android:layout_height" to "28.0dp",
                    "android:layout_marginTop" to "11.0dp", "android:layout_marginEnd" to "11.0dp",
                )
            }
        }
        document("res/layout/glance_error_layout.xml").use {
            it.view("error_text_view").set("android:textColor" to "@color/m3e_on_surface_variant", "android:textSize" to "14.0sp")
        }
        drawable("empty", shape(List(4) { 6 }, "@color/m3e_widget_row"))
        drawable("empty_cover", shape(List(4) { 12 }, "@color/m3e_widget_row"))
        listOf("appwidget_empty_list_item", "appwidget_empty_grid_item").forEach { layout ->
            document("res/layout/$layout.xml").use {
                it.elements().forEach { view ->
                    if (view.getAttribute("android:background") == "@drawable/appwidget_empty_text_shape") view.set("android:background" to "@drawable/m3e_widget_empty")
                    if (view.getAttribute("android:background") == "@drawable/appwidget_imageview_background") {
                        view.set("android:background" to "@drawable/m3e_widget_empty_cover", "android:elevation" to null)
                    }
                    if (view.getAttribute("android:src") == "@drawable/appwidget_imageview_placeholder") view.set("android:src" to "@drawable/m3e_widget_empty_cover")
                }
            }
        }
        writePickerPreviews()

        // What a tap on a pinned item does.
        drawable("badge", "<shape $SPACE android:shape=\"oval\">\n    <solid android:color=\"@color/m3e_secondary_container\" />\n</shape>")
        document("res/layout/appwidget_pins_action_icon.xml").use {
            it.view("appwidget_pill").set("android:background" to "@drawable/m3e_widget_badge", "android:layout_width" to "24.0dp", "android:layout_height" to "24.0dp")
            it.view("appwidget_pins_action_icon").set(
                "android:tint" to "@color/m3e_on_secondary_container", "android:padding" to "4.0dp",
                "android:layout_width" to "24.0dp", "android:layout_height" to "24.0dp",
            )
        }
    }
}

/** What the launcher shows in its list of widgets: small layouts with the colors of the wallpaper, in place of pictures. */
private fun ResourcePatchContext.writePickerPreviews() {
    fun size(width: String, height: String) = "android:layout_width=\"$width\" android:layout_height=\"$height\""
    fun box(attributes: String, vararg children: String) = "<LinearLayout $attributes>\n${children.joinToString("\n")}\n</LinearLayout>"
    fun image(attributes: String) = "<ImageView android:importantForAccessibility=\"no\" $attributes />"
    val frame = "$SPACE android:id=\"@android:id/background\" android:background=\"@drawable/appwidget_view_default_background\" " +
        "android:clipToOutline=\"true\" android:theme=\"@android:style/Theme.DeviceDefault.DayNight\" ${size("match_parent", "match_parent")}"
    fun text(name: String, more: String) = "<TextView android:text=\"@string/$name\" android:textColor=\"@color/m3e_on_surface\" android:textSize=\"16.0sp\" " +
        "android:textFontWeight=\"500\" android:maxLines=\"1\" android:ellipsize=\"end\" $more />"
    fun sign(more: String = "") = image("android:src=\"@drawable/m3e_widget_app\" ${size("28.0dp", "28.0dp")} $more")

    // Covers in the three colors of the wallpaper.
    val covers = listOf("primary" to "accent1", "secondary" to "accent2", "tertiary" to "accent3").map { (name, color) ->
        listOf("values" to "200", "values-night" to "700").forEach { (values, tone) ->
            document("res/$values/colors.xml").use { it.putValues("color", mapOf("m3e_widget_cover_$name" to "@android:color/system_${color}_$tone")) }
        }
        get("res/drawable/m3e_widget_cover_$name.xml", false).writeText(
            xml(
                "<shape $SPACE android:shape=\"rectangle\">\n    <solid android:color=\"@color/m3e_widget_cover_$name\" />\n" +
                    "    <corners android:radius=\"12.0dp\" />\n</shape>",
            ),
        )
        "@drawable/m3e_widget_cover_$name"
    }
    get("res/color/m3e_widget_line.xml", false).writeText(
        xml("<selector $SPACE>\n    <item android:alpha=\"0.22\" android:color=\"@color/m3e_on_surface\" />\n</selector>"),
    )
    get("res/drawable/m3e_widget_line.xml", false).writeText(
        xml("<shape $SPACE android:shape=\"rectangle\">\n    <solid android:color=\"@color/m3e_widget_line\" />\n    <corners android:radius=\"5.0dp\" />\n</shape>"),
    )
    fun cover(i: Int, sizes: String, padding: Int) = image(
        "android:background=\"${covers[i % 3]}\" android:src=\"@drawable/ic_widgets_appicon_note\" android:tint=\"@color/m3e_on_secondary_container\" " +
            "android:alpha=\"0.9\" android:scaleType=\"fitCenter\" android:padding=\"$padding.0dp\" $sizes",
    )
    fun line(width: Int, more: String = "") = image("android:src=\"@drawable/m3e_widget_line\" android:scaleType=\"fitXY\" ${size("$width.0dp", "10.0dp")} $more")
    fun header(name: String) = box(
        "android:orientation=\"horizontal\" android:gravity=\"center_vertical\" android:paddingStart=\"16.0dp\" android:paddingEnd=\"11.0dp\" " +
            "android:paddingTop=\"11.0dp\" android:paddingBottom=\"6.0dp\" ${size("match_parent", "wrap_content")}",
        text(name, "android:layout_weight=\"1.0\" ${size("0.0dp", "wrap_content")}"), sign(),
    )
    fun button(shape: String, icon: String, more: String = "") = image(
        "android:background=\"@drawable/m3e_widget_$shape\" android:src=\"@drawable/m3e_widget_icon_$icon\" android:scaleType=\"center\" " +
            "android:layout_weight=\"1.0\" ${size("0.0dp", "40.0dp")} $more",
    )

    val player = box(
        "android:orientation=\"horizontal\" android:gravity=\"center_vertical\" android:padding=\"12.0dp\" $frame",
        cover(0, size("80.0dp", "80.0dp"), 24),
        box(
            "android:orientation=\"vertical\" android:layout_marginStart=\"8.0dp\" android:layout_weight=\"1.0\" ${size("0.0dp", "80.0dp")}",
            box(
                "android:orientation=\"horizontal\" android:gravity=\"center_vertical\" android:layout_weight=\"1.0\" ${size("match_parent", "0.0dp")}",
                text("appwidget_name_now_playing", "android:layout_weight=\"1.0\" ${size("0.0dp", "wrap_content")}"), sign(),
            ),
            box(
                "android:orientation=\"horizontal\" ${size("match_parent", "wrap_content")}",
                button("start", "previous"), button("play", "play", "android:layout_marginStart=\"2.0dp\" android:layout_marginEnd=\"2.0dp\""), button("end", "next"),
            ),
        ),
    )
    fun list(name: String, numbers: Boolean) = box(
        "android:orientation=\"vertical\" $frame", header(name),
        *Array(5) { i ->
            box(
                "android:orientation=\"horizontal\" android:gravity=\"center_vertical\" android:background=\"@drawable/m3e_widget_${if (i == 0) "first" else if (i == 4) "last" else "middle"}\" " +
                    "android:paddingStart=\"10.0dp\" android:paddingEnd=\"10.0dp\" android:layout_marginStart=\"8.0dp\" android:layout_marginEnd=\"8.0dp\" " +
                    "android:layout_marginBottom=\"2.0dp\" ${size("match_parent", "64.0dp")}",
                *listOfNotNull(
                    if (!numbers) null else "<TextView android:text=\"${i + 1}\" android:textColor=\"@color/m3e_on_surface\" android:textSize=\"16.0sp\" android:textFontWeight=\"500\" " +
                        "android:gravity=\"center\" android:layout_marginEnd=\"6.0dp\" ${size("18.0dp", "wrap_content")} />",
                    cover(i, size("48.0dp", "48.0dp"), 14),
                    box(
                        "android:orientation=\"vertical\" android:layout_marginStart=\"12.0dp\" android:layout_weight=\"1.0\" ${size("0.0dp", "wrap_content")}",
                        line(96 - i * 9 % 28), line(64 + i * 7 % 20, "android:layout_marginTop=\"8.0dp\""),
                    ),
                    image("android:src=\"@drawable/m3e_widget_row_play\" ${size("32.0dp", "32.0dp")}"),
                ).toTypedArray(),
            )
        },
    )
    fun grid(name: String) = box(
        "android:orientation=\"vertical\" $frame", header(name),
        *Array(3) { row ->
            box(
                "android:orientation=\"horizontal\" android:paddingStart=\"12.0dp\" android:paddingEnd=\"12.0dp\" android:paddingBottom=\"10.0dp\" ${size("match_parent", "wrap_content")}",
                *Array(3) { i ->
                    box(
                        "android:orientation=\"vertical\" android:gravity=\"center_horizontal\" android:layout_weight=\"1.0\" ${size("0.0dp", "wrap_content")}",
                        cover(row + i, size("68.0dp", "68.0dp"), 20), line(48, "android:layout_marginTop=\"8.0dp\""),
                    )
                },
            )
        },
    )
    mapOf(
        "" to player, "_recently_played" to list("appwidget_name_recently_played", false), "_charts" to list("appwidget_name_charts", true),
        "_radio" to grid("appwidget_name_radio"), "_pins" to grid("appwidget_name_pins"), "_recommendations" to grid("appwidget_name_recommendations"),
    ).forEach { (widget, layout) ->
        get("res/layout/m3e_widget_preview$widget.xml", false).writeText(xml(layout))
        document("res/xml/appwidget_info$widget.xml").use { it.documentElement.set("android:previewLayout" to "@layout/m3e_widget_preview$widget") }
    }
}

/** The widgets of the home screen, which the app makes with Jetpack Glance. */
internal val widgetPatch: Patch = bytecodePatch {
    dependsOn(widgetLooksPatch, colorRolesPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ widgetPatch }) {
        changeWidgets()
        changePreviews()
    }
}

private fun Method.code() = implementation?.instructions?.toList().orEmpty()
private fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
private fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
private fun Instruction.number() = (this as? NarrowLiteralInstruction)?.narrowLiteral
private fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
/** The only field of a type that every object has. */
private fun ClassDef.own(type: String) = fields.single { it.type == type && !AccessFlags.STATIC.isSet(it.accessFlags) }
private fun Method.has(number: Int) = code().any { it.number() == number }
private fun MutableMethod.result(at: Int) = (code()[at + 1] as OneRegisterInstruction).registerA
private fun MutableMethod.positions(matches: (MethodReference) -> Boolean) = code().indices.filter { i -> code()[i].call()?.let(matches) == true }

/** Puts code in the place of an instruction, also for the jumps that lead to it. */
private fun MutableMethod.exchange(at: Int, smali: String) {
    val lines = smali.trimIndent().trim().lines()
    replaceInstruction(at, lines.first())
    if (lines.size > 1) addInstructions(at + 1, lines.drop(1).joinToString("\n"))
}

private fun BytecodePatchContext.changeWidgets() {
    fun find(what: String, matches: (ClassDef) -> Boolean) = classDefByOrNull(matches) ?: fail("$what of the widgets")
    fun picture(name: String) = resourceId(ResourceType.DRAWABLE, name).toInt()
    fun ClassDef.start(matches: (Method) -> Boolean = { true }) = methods.first { it.name == "invoke" && AccessFlags.STATIC.isSet(it.accessFlags).not() && matches(it) }
    fun withPicture(name: String) = picture(name).let { id ->
        mutableClassDefBy(find(name) { type -> type.methods.any { it.name == "invoke" && it.has(id) } }.type).methods.first { it.name == "invoke" && it.has(id) }
    }
    val names = ComposeNames(this)

    // The row of playback buttons uses most parts of Jetpack Glance.
    val buttonsClass = find("buttons") { type -> type.methods.any { "widget://playback/skip-previous" in it.strings() } }
    val buttonsCode = buttonsClass.start { "widget://playback/skip-previous" in it.strings() }.code()
    val calls = buttonsCode.mapNotNull { it.call() }
    val weight = buttonsCode.first { it.opcode == Opcode.INVOKE_INTERFACE && it.call()!!.let { call -> call.types() == listOf(call.returnType) } }.call()!!
    val modifier = weight.returnType
    fun MethodReference.changesSize() = returnType == modifier && types() == listOf(modifier, "F")
    val (size, corner) = calls.filter { it.changesSize() }.distinctBy { it.toString() }
    val spacer = calls.first { it.returnType == "V" && it.types().let { types -> types.size == 3 && types[0] == modifier && types[2] == "I" } }
    val composer = spacer.types()[1]
    val box = calls.first { it.returnType == "V" && it.types().let { types -> types.size == 6 && types[0] == modifier && types[3] == composer } }
    val content = box.types()[2]
    val (width, height) = find("sizes") { it.type == size.definingClass }.methods.first { it.name == size.name && it.parameters() == size.types() }
        .code().mapNotNull { it.call() }.filter { it.changesSize() }
    val padding = names.findStatic("padding of widgets", modifier, listOf(modifier, "F", "F", "F", "F"))

    // The frame of every widget, with its background.
    val frame = withPicture("appwidget_background")
    val background = frame.code().firstNotNullOf { it.call()?.takeIf { call -> call.returnType == modifier && call.types().size == 4 } }
    val (_, image, tint) = background.types()
    val resource = frame.code().first { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString().let { type -> classDefByOrNull { c -> c.type == type }?.interfaces?.contains(image) == true } }
        .let { (it as ReferenceInstruction).reference.toString() }
    val resourceNumber = classDefBy(resource).own("I")

    // The setting for colors of the wallpaper. It is off in the app, so a new name makes it on for everyone who has not changed it since.
    val settings = find("settings") { type -> type.methods.any { "key_appwidget_dynamic_background" in it.strings() } }
    val makeKeys = mutableClassDefBy(settings.type).methods.first { it.name == "<clinit>" }
    val keyAt = makeKeys.code().indexOfFirst { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "key_appwidget_dynamic_background" }
    val key = makeKeys.code().drop(keyAt).first { it.opcode == Opcode.SPUT_OBJECT }.field()!!
    makeKeys.replaceInstruction(keyAt, "const-string v${(makeKeys.code()[keyAt] as OneRegisterInstruction).registerA}, \"key_appwidget_m3e_device_theme\"")
    fun isFalse(instruction: Instruction) = instruction.field().toString() == "Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;"
    val on = "Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;"
    var readers = 0
    classDefForEach { type ->
        type.methods.filter { method -> method.code().any { it.opcode == Opcode.SGET_OBJECT && it.field() == key } }.forEach { reader ->
            val read = mutableClassDefBy(type.type).methods.first { it.name == reader.name && it.parameters() == reader.parameters() && it.returnType == reader.returnType }
            val at = read.code().indexOfFirst { it.opcode == Opcode.SGET_OBJECT && it.field() == key } + 1
            if (isFalse(read.code()[at])) {
                read.replaceInstruction(at, "sget-object v${(read.code()[at] as OneRegisterInstruction).registerA}, $on")
                readers++
            }
        }
    }
    if (readers != 2) fail("readers of the theme setting")
    val model = find("setup") { it.type == "Lcom/apple/android/music/widget/WidgetConfigViewModel;" }
    val theme = model.methods.firstNotNullOf { method ->
        val code = method.code()
        val at = code.indexOfFirst { it.call()?.name == "getUseDeviceTheme" }
        code.takeIf { at >= 0 && code.any { it.opcode == Opcode.SGET_OBJECT && it.field() == key } }?.drop(at)?.first { it.opcode == Opcode.SGET_OBJECT }?.field()
    }
    val makeState = mutableClassDefBy(theme.definingClass).methods.first { it.name == "<clinit>" }
    val stateAt = makeState.code().indexOfFirst { it.opcode == Opcode.SPUT_OBJECT && it.field() == theme } - 2
    makeState.addInstructions(stateAt, "sget-object v${(makeState.code()[stateAt] as FiveRegisterInstruction).registerC}, $on")

    // What the extension needs.
    val widgets = mutableClassDefBy(WIDGETS)
    fun fill(name: String, smali: String) {
        val empty = widgets.methods.single { it.name == name }
        widgets.methods.remove(empty)
        // Two registers more than the parameters need.
        widgets.addStatic(name, empty.returnType, empty.parameters(), empty.parameters().size + 2, smali.trimIndent())
    }
    fill(
        "usesTheme",
        """
            sget-object v0, $theme
            invoke-virtual { v0 }, ${theme.type}->getValue()$OBJECT
            move-result-object v0
            check-cast v0, Ljava/lang/Boolean;
            invoke-virtual { v0 }, Ljava/lang/Boolean;->booleanValue()Z
            move-result v0
            return v0
        """,
    )
    fill(
        "image",
        """
            new-instance v0, $resource
            invoke-direct { v0, p0 }, $resource-><init>(I)V
            return-object v0
        """,
    )
    fill(
        "resource",
        """
            check-cast p0, $resource
            iget v0, p0, $resourceNumber
            return v0
        """,
    )
    fun change(name: String, call: Any, numbers: Int, more: String = "") = fill(
        name,
        """
            check-cast p0, $modifier
            $more
            invoke-static/range { p0 .. p$numbers }, $call
            move-result-object p0
            return-object p0
        """,
    )
    change("width", width, 1)
    change("height", height, 1)
    change("padding", padding, 4)
    fill(
        "background",
        """
            check-cast p0, $modifier
            check-cast p1, $image
            const/4 v0, 0x0
            const/4 v1, 0x6
            invoke-static { p0, p1, v0, v1 }, $background
            move-result-object p0
            return-object p0
        """,
    )
    fill(
        "weight",
        """
            check-cast p0, ${weight.definingClass}
            check-cast p1, $modifier
            invoke-interface { p0, p1 }, $weight
            move-result-object p0
            return-object p0
        """,
    )

    // Pictures and backgrounds.
    val draw = names.findStatic("pictures of widgets", "V", listOf(image, STRING, modifier, "I", tint, composer, "I", "I"))
    fun MethodReference.edit() = mutableClassDefBy(definingClass).methods.first { it.name == name && it.parameters() == types() }
    mutableClassDefBy(draw.substringBefore("->")).methods.first { it.name == draw.substringAfter("->").substringBefore('(') && it.parameters() == listOf(image, STRING, modifier, "I", tint, composer, "I", "I") }.addInstructions(
        0,
        """
            invoke-static/range { p0 .. p4 }, $WIDGETS->tint(${OBJECT}$STRING${OBJECT}I$OBJECT)$OBJECT
            move-result-object p4
            check-cast p4, $tint
            invoke-static/range { p0 .. p0 }, $WIDGETS->draw($OBJECT)$OBJECT
            move-result-object p0
            check-cast p0, $image
        """.trimIndent(),
    )
    background.edit().addInstructions(
        0,
        """
            invoke-static/range { p1 .. p2 }, $WIDGETS->tint(${OBJECT}$OBJECT)$OBJECT
            move-result-object p2
            check-cast p2, $tint
            invoke-static/range { p1 .. p1 }, $WIDGETS->draw($OBJECT)$OBJECT
            move-result-object p1
            check-cast p1, $image
        """.trimIndent(),
    )

    // The effect of a press has the shape of what is pressed.
    withPicture("glance_ripple").apply {
        val code = code()
        // A background is copied from its description to a picture that is drawn behind everything else.
        val from = code.indices.first { code[it].opcode == Opcode.IGET_OBJECT && code[it].field()?.type == image && code[it + 1].opcode == Opcode.IPUT_OBJECT }
        val behind = code[from + 1] as TwoRegisterInstruction
        val drawn = code[from + 1].field()!!
        fill("picture", "check-cast p0, ${drawn.definingClass}\niget-object p0, p0, $drawn\nreturn-object p0")
        val ripple = picture("glance_ripple")
        val at = code.indexOfFirst { it.number() == ripple }
        val number = (code[at] as OneRegisterInstruction).registerA
        addInstructions(at + 1, "invoke-static { v${behind.registerB}, v$number }, $WIDGETS->press(${OBJECT}I)I\nmove-result v$number")
    }

    // Artwork as a background would hide the colors of the wallpaper.
    val frameCall = names.findStatic("frame of widgets", "V", listOf("Z", STRING, "Z", "Z", "F", STRING, content, composer, "I", "I"))
    val frameMethod = mutableClassDefBy(frameCall.substringBefore("->")).methods.first { it.parameters() == listOf("Z", STRING, "Z", "Z", "F", STRING, content, composer, "I", "I") }
    listOf(frameMethod, frame).forEach { method ->
        val code = method.code()
        // Whether something is playing and whether the setting is on, in this order. The first is only used to choose the background.
        val reads = code.indices.filter { code[it].call()?.toString() == "Ljava/lang/Boolean;->booleanValue()Z" }.take(2)
        val (plays, themed) = reads.map { method.result(it) }
        val at = (reads[1] until code.size).first { code[it].opcode == Opcode.IF_EQZ && (code[it] as OneRegisterInstruction).registerA == plays }
        method.addInstructions(at, "or-int/2addr v$plays, v$themed\nxor-int/2addr v$plays, v$themed")
    }

    // The playback buttons become one group.
    val buttons = mutableClassDefBy(buttonsClass.type).methods.first { it.name == "invoke" && "widget://playback/skip-previous" in it.strings() }
    val row = (buttonsCode.first { it.opcode == Opcode.INVOKE_INTERFACE && it.call().toString() == weight.toString() } as FiveRegisterInstruction).registerC
    val playing = buttons.positions { it.types() == listOf("I", "Landroid/content/Context;", "Z", tint) && it.name == "<init>" }.single()
        .let { (buttons.code()[it] as FiveRegisterInstruction).registerF }
    val edits = mutableListOf<Pair<Int, String>>()
    buttons.positions { it.toString() == size.toString() }.forEachIndexed { i, at ->
        val from = (buttons.code()[at] as FiveRegisterInstruction).registerC
        edits += at to when (i) {
            0 -> "invoke-static { v$row, v$from }, $WIDGETS->previous(${OBJECT}$OBJECT)$OBJECT"
            1 -> "invoke-static { v$row, v$from, v$playing }, $WIDGETS->play(${OBJECT}${OBJECT}Z)$OBJECT"
            else -> "invoke-static { v$row, v$from }, $WIDGETS->next(${OBJECT}$OBJECT)$OBJECT"
        }
    }
    buttons.positions { it.toString() == corner.toString() }.forEach { at ->
        edits += at to "invoke-static { v${(buttons.code()[at] as FiveRegisterInstruction).registerC} }, $WIDGETS->same($OBJECT)$OBJECT"
    }
    val spaces = buttons.positions { it.toString() == weight.toString() }
    spaces.forEachIndexed { i, at ->
        val from = (buttons.code()[at] as FiveRegisterInstruction).registerD
        edits += at to "invoke-static { v$from }, $WIDGETS->${if (i == 0 || i == spaces.lastIndex) "none" else "gap"}($OBJECT)$OBJECT"
    }
    if (edits.size != 12) fail("shape of the playback buttons")
    edits.sortedByDescending { it.first }.forEach { (at, smali) ->
        buttons.addInstructions(at + 2, "check-cast v${buttons.result(at)}, $modifier")
        buttons.replaceInstruction(at, smali)
    }
    val buttonsRow = find("row of buttons") { type ->
        type.methods.any { method -> AccessFlags.STATIC.isSet(method.accessFlags) && method.code().any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == buttonsClass.type } }
    }
    mutableClassDefBy(buttonsRow.type).methods.first { method ->
        AccessFlags.STATIC.isSet(method.accessFlags) && method.code().any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == buttonsClass.type }
    }.apply {
        val at = code().indexOfFirst { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == buttonsClass.type }
        val made = (code()[at] as OneRegisterInstruction).registerA
        val line = code().drop(at).first { it is RegisterRangeInstruction && it.call()?.returnType == "V" && it.call()?.types()?.firstOrNull() == modifier } as RegisterRangeInstruction
        exchange(
            at,
            """
                invoke-static { v${line.startRegister} }, $WIDGETS->buttons($OBJECT)$OBJECT
                move-result-object v${line.startRegister}
                check-cast v${line.startRegister}, $modifier
                new-instance v$made, ${buttonsClass.type}
            """,
        )
    }

    // The colors of the setup screens, which open without the app's own screen.
    val setupLayout = resourceId(ResourceType.LAYOUT, "activity_base_appwidget_config").toInt()
    mutableClassDefBy(find("setup screens") { type -> type.methods.any { it.name == "onCreate" && it.has(setupLayout) } }.type).methods.first { it.name == "onCreate" && it.has(setupLayout) }
        .addInstructions(0, "invoke-static/range { p0 .. p0 }, Lapp/m3e/extension/M3E;->onSetup(Landroid/content/Context;)V")

    // Their lists: connected cards like in the settings, with a gap where the app has a line.
    val thin = resourceId(ResourceType.DIMEN, "horizontal_divider_thickness").toInt()
    val large = resourceId(ResourceType.DIMEN, "corner_radius_xl").toInt()
    fun Method.isCorners() = AccessFlags.STATIC.isSet(accessFlags) && returnType == names.shape && parameters().let { it.size == 3 && it.take(2) == listOf("Z", "Z") } && has(large)
    val setup = mutableClassDefBy(find("lists of the setup screens") { type -> type.methods.any { it.isCorners() } }.type)
    val corners = setup.methods.first { it.isCorners() }
    val cut = corners.code().firstNotNullOf { it.call()?.takeIf { call -> call.types() == listOf("F", "F", "F", "F", "I") } }
    setup.addStatic(
        "m3eCorners", cut.returnType, listOf("Z", "Z"), 5 + 2,
        """
            invoke-static { p0 }, $WIDGETS->corner(Z)F
            move-result v0
            move v1, v0
            invoke-static { p1 }, $WIDGETS->corner(Z)F
            move-result v2
            move v3, v2
            const/4 v4, 0x0
            invoke-static { v0, v1, v2, v3, v4 }, $cut
            move-result-object v0
            return-object v0
        """,
    )
    val apple = find("colors") { type -> type.methods.any { method -> method.strings().any { "AppleColors(systemBlack=" in it } } }.type
    fun Method.colors() = code().indices.filter { code()[it].opcode == Opcode.IGET_WIDE && code()[it].field()?.definingClass == apple }
    fun MutableMethod.recolor(at: Int, name: String) = (code()[at] as TwoRegisterInstruction).registerA.let { register ->
        addInstructions(at + 1, "const-string v$register, \"$name\"\ninvoke-static/range { v$register .. v$register }, Lapp/m3e/extension/M3E;->composeColor(Ljava/lang/String;)J\nmove-result-wide v$register")
    }
    setup.methods.first { it.parameters().size == 2 && it.parameters().last() == "I" && it.has(thin) }.apply {
        colors().also { if (it.size != 2) fail("line of the setup screens") }.reversed().forEach { at -> addInstructions(at + 1, "const-wide/16 v${(code()[at] as TwoRegisterInstruction).registerA}, 0x0") }
        val size = code().indices.first { code()[it].opcode == Opcode.MOVE_RESULT && code()[it - 1].call()?.returnType == "F" }
        addInstructions(size + 1, "const/high16 v${(code()[size] as OneRegisterInstruction).registerA}, 0x40000000")
    }
    val cornersCall = corners.toString()
    val listTypesOfSetup = mutableSetOf<String>()
    fun Method.hasRows() = code().any { it.call()?.toString() == cornersCall }
    classDefForEach { type -> if (type.methods.any { it.hasRows() }) listTypesOfSetup += type.type }
    val behindRows = setup.methods.first { it.hasRows() }.let { it.code()[it.colors().first()].field().toString() }
    listTypesOfSetup.forEach { type ->
        mutableClassDefBy(type).methods.filter { it.hasRows() }.forEach { rows -> rows.colors().filter { rows.code()[it].field().toString() == behindRows }.reversed().forEach { rows.recolor(it, "m3e_row") } }
    }
    val searchText = resourceId(ResourceType.STRING, "search").toInt()
    fun Method.isSearch() = has(large) && has(searchText) && colors().any { code()[it].field().toString() == behindRows }
    mutableClassDefBy(find("search field of the setup screens") { type -> type.methods.any { it.isSearch() } }.type).methods.first { it.isSearch() }.apply {
        colors().filter { code()[it].field().toString() == behindRows }.reversed().forEach { recolor(it, "m3e_secondary_container") }
    }
    corners.addInstructions(0, "invoke-static/range { p0 .. p1 }, ${setup.type}->m3eCorners(ZZ)${cut.returnType}\nmove-result-object p0\nreturn-object p0")

    // Rows of a list become connected cards. They learn from the list where they are.
    val listTypes = { types: List<String> -> types.size == 6 && types[0] == "Ljava/util/List;" && types[1] == modifier && types[3] == content && types[4] == composer && types[5] == "I" }
    fun static(what: String, matches: (List<String>) -> Boolean) = find(what) { type -> type.methods.any { AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "V" && matches(it.parameters()) } }
        .let { type -> mutableClassDefBy(type.type).methods.first { AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "V" && matches(it.parameters()) } }
    static("lists", listTypes).addInstructions(0, "invoke-static/range { p0 .. p0 }, $WIDGETS->list(Ljava/util/List;)V")
    val rowMethod = static("rows") { types -> types.size == 6 && types.drop(1) == listOf("F", "Z", composer, "I", "I") }
    val item = rowMethod.parameters().first()
    fun Method.made() = code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }
    val rowClass = rowMethod.made().firstNotNullOf { made ->
        classDefByOrNull { it.type == made }?.takeIf { type -> type.methods.any { it.name == "<init>" && it.parameters().firstOrNull() == "Landroid/content/Intent;" } }
    }
    val rowItem = rowClass.own(item)
    mutableClassDefBy(rowClass.type).methods.first { it.name == "invoke" }.apply {
        val at = positions { it.toString() == corner.toString() }.first()
        val call = code()[at] as FiveRegisterInstruction
        // The app has a radius there, which is not needed any more.
        val self = code().drop(at).first { it.opcode == Opcode.IGET_OBJECT && it.field()?.definingClass == rowClass.type } as TwoRegisterInstruction
        addInstructions(at + 2, "check-cast v${result(at)}, $modifier")
        exchange(
            at,
            """
                iget-object v${call.registerD}, v${self.registerB}, $rowItem
                invoke-static { v${call.registerC}, v${call.registerD} }, $WIDGETS->row(${OBJECT}$OBJECT)$OBJECT
            """,
        )
    }
    rowMethod.apply {
        val at = positions { it.returnType == modifier && it.types() == listOf(modifier, "F", "F", "F", "F", "I") }.last()
        val result = result(at)
        addInstructions(at + 2, "invoke-static/range { v$result .. v$result }, $WIDGETS->rowSpace($OBJECT)$OBJECT\nmove-result-object v$result\ncheck-cast v$result, $modifier")
    }

    // The play button keeps its distance to the end of the card.
    mutableClassDefBy(rowClass.type).methods.first { it.name == "invoke" }.apply {
        val at = positions { it.returnType == modifier && it.types() == listOf(modifier, "F", "F", "F", "F", "I") }.single()
        val result = result(at)
        addInstructions(at + 2, "invoke-static/range { v$result .. v$result }, $WIDGETS->cardSpace($OBJECT)$OBJECT\nmove-result-object v$result\ncheck-cast v$result, $modifier")
    }

    // The number in a chart has an empty line below it, which moves it up to the title.
    static("numbers") { types -> types == listOf("F", "I", "I", composer) }.made().firstNotNullOf { made ->
        mutableClassDefByOrNull { it.type == made }?.methods?.firstOrNull { it.name == "invoke" && " " in it.strings() }
    }.apply {
        val blank = code().indexOfFirst { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == " " }
        replaceInstruction((blank until code().size).first { code()[it].call()?.returnType == "V" }, "nop")
    }

    // Covers are rounder.
    static("covers") { types -> types.size == 9 && types.take(4) == listOf(modifier, "F", STRING, "I") && types[5] == STRING && types[6] == composer }.apply {
        val code = code()
        // The radius is chosen in several branches, which meet where the border is added to it.
        val at = code.indices.last { i -> code[i].opcode == Opcode.ADD_FLOAT && i < positions { it.changesSize() }.first() }
        val sum = code[at] as Instruction23x
        val cover = code.first { it.opcode == Opcode.SUB_FLOAT } as Instruction23x
        exchange(
            at,
            """
                invoke-static/range { v${cover.registerB} .. v${cover.registerB} }, $WIDGETS->corner(F)F
                move-result v${sum.registerB}
                add-float v${sum.registerA}, v${sum.registerB}, v${sum.registerC}
            """,
        )
    }

    // The play button of a row and the sign of the app are a little larger.
    fun enlarge(method: MutableMethod, from: Float, to: Float) {
        val at = method.code().indexOfFirst { it.number() == from.toRawBits() }
        if (at < 0) fail("size $from of the widgets")
        method.replaceInstruction(at, "const v${(method.code()[at] as OneRegisterInstruction).registerA}, 0x${to.toRawBits().toString(16)}")
    }
    val rowPlay = picture("appwidget_ellipse_play_fillable")
    static("play buttons") { types -> types.size == 6 && types[0] == item && types[2] == "Z" && types[3] == "Landroid/content/Context;" && types[4] == composer }
        .also { if (!it.has(rowPlay)) fail("play button of the widgets") }.made().firstNotNullOf { made ->
            mutableClassDefByOrNull { it.type == made }?.methods?.firstOrNull { method -> method.name == "invoke" && method.has(28f.toRawBits()) }
        }.let { enlarge(it, 28f, 32f) }
    enlarge(withPicture("ic_widgets_appicon_note"), 0.6f, 0.7f)

    // Text has the sizes of Material.
    val text = static("text") { types -> types.size == 7 && types[0] == STRING && types[1] == modifier && types.drop(3) == listOf("I", composer, "I", "I") }
    val style = text.parameters()[2]
    val styleClass = classDefBy(style)
    val makeStyle = styleClass.methods.single { it.name == "<init>" }
    val (_, sizeType, weightType) = makeStyle.parameters()
    fun styleField(type: String) = styleClass.own(type)
    val sizeField = classDefBy(sizeType).own("J")
    val weightField = classDefBy(weightType).own("S")
    fill(
        "textSize",
        """
            check-cast p0, $style
            iget-object p0, p0, ${styleField(sizeType)}
            iget-wide v0, p0, $sizeField
            long-to-int v0, v0
            invoke-static { v0 }, Ljava/lang/Float;->intBitsToFloat(I)F
            move-result v0
            return v0
        """,
    )
    fill("textWeight", "check-cast p0, $style\niget-object p0, p0, ${styleField(weightType)}\nreturn-object p0")
    fill("weightNumber", "check-cast p0, $weightType\niget-short v0, p0, $weightField\nreturn v0")
    val alignType = makeStyle.parameters()[3]
    val color = makeStyle.parameters()[0]
    widgets.methods.remove(widgets.methods.single { it.name == "text" })
    widgets.addStatic(
        "text", OBJECT, listOf(OBJECT, "J", "I"), 11,
        """
            check-cast p0, $style
            iget-object v1, p0, ${styleField(color)}
            new-instance v2, $sizeType
            invoke-direct { v2, p1, p2 }, $sizeType-><init>(J)V
            new-instance v3, $weightType
            invoke-direct { v3, p3 }, $weightType-><init>(I)V
            iget-object v4, p0, ${styleField(alignType)}
            const/4 v5, 0x0
            new-instance v0, $style
            invoke-direct/range { v0 .. v5 }, $makeStyle
            return-object v0
        """.trimIndent(),
    )
    val styles = find("text styles") { type -> type.fields.count { it.type == style && AccessFlags.STATIC.isSet(it.accessFlags) } >= 6 }
    mutableClassDefBy(styles.type).methods.first { it.name == "<clinit>" }.apply {
        code().indices.filter { code()[it].opcode == Opcode.SPUT_OBJECT && code()[it].field()?.type == style }.reversed().forEach { at ->
            val register = (code()[at] as OneRegisterInstruction).registerA
            addInstructions(at, "invoke-static/range { v$register .. v$register }, $WIDGETS->scale($OBJECT)$OBJECT\nmove-result-object v$register\ncheck-cast v$register, $style")
        }
    }
    val playerText = find("text of the player") { type -> type.methods.any { it.name == "invoke" && " \u2014 " in it.strings() && it.code().any { line -> line.call()?.toString() == makeStyle.toString() } } }
    mutableClassDefBy(playerText.type).methods.first { it.name == "invoke" && " \u2014 " in it.strings() }.apply {
        // The style of the title and then that of the artist. Each is in the third argument of the next text.
        val made = positions { it.toString() == makeStyle.toString() }
        if (made.size != 2) fail("styles of the player")
        listOf("artist", "title").zip(made.reversed()).forEach { (name, from) ->
            val write = (from until code().size).first { code()[it].call()?.let { call -> call.returnType == "V" && call.types() == text.parameters() } == true }
            val register = (code()[write] as RegisterRangeInstruction).startRegister + 2
            addInstructions(write, "invoke-static/range { v$register .. v$register }, $WIDGETS->$name($OBJECT)$OBJECT\nmove-result-object v$register\ncheck-cast v$register, $style")
        }
    }
}

private fun Float.bits() = "0x" + toRawBits().toUInt().toString(16)

/** The setup screens show a preview of their widget, which is an ordinary layout of the app. */
private fun BytecodePatchContext.changePreviews() {
    val names = ComposeNames(this)
    val modifier = names.modifier
    fun picture(name: String) = resourceId(ResourceType.DRAWABLE, name).toInt()
    fun Instruction.made() = ((this as? ReferenceInstruction)?.reference as? TypeReference)?.type?.takeIf { opcode == Opcode.NEW_INSTANCE }

    // Its icons are image views, all with one color.
    fun Method.setsIcon() = name == "invoke" && code().mapNotNull { it.call()?.toString() }.let { calls ->
        "Landroid/widget/ImageView;->setImageResource(I)V" in calls && "Landroid/widget/ImageView;->setColorFilter(ILandroid/graphics/PorterDuff\$Mode;)V" in calls
    }
    val icon = classDefByOrNull { type -> type.fields.map { it.type }.sorted() == listOf("I", "J") && type.methods.any { it.setsIcon() } } ?: fail("icons of the setup")
    mutableClassDefBy(icon.type).methods.first { it.setsIcon() }.apply {
        val toColor = code().firstNotNullOf { it.call()?.takeIf { call -> call.returnType == "I" && call.types() == listOf("J") } }
        val unit = code().last { it.opcode == Opcode.SGET_OBJECT }.field()
        addInstructions(
            code().indexOfFirst { it.opcode == Opcode.CHECK_CAST } + 1,
            """
                iget-wide v0, p0, ${icon.own("J")}
                invoke-static { v0, v1 }, $toColor
                move-result v1
                iget v0, p0, ${icon.own("I")}
                invoke-static { p1, v0, v1 }, $WIDGETS->preview(Landroid/widget/ImageView;II)V
                sget-object v0, $unit
                return-object v0
            """.trimIndent(),
        )
    }

    val parts = classDefByOrNull { type -> type.methods.any { method -> AccessFlags.STATIC.isSet(method.accessFlags) && method.code().any { it.made() == icon.type } } } ?: fail("parts of the setup")
    val drawIcon = parts.methods.first { method -> method.code().any { it.made() == icon.type } }
    fun Instruction.drawsIcon() = call()?.let { it.definingClass == parts.type && it.name == drawIcon.name && it.types() == drawIcon.parameters() } == true
    fun MethodReference.changesSize() = returnType == modifier && types() == listOf(modifier, "F")
    val editParts = mutableClassDefBy(parts.type)

    // Covers are as round as in the widget, apart from those of artists.
    val round = names.findStatic("corner of the setup", names.roundedShape, listOf("F"))
    val circle = classDefBy(round.substringBefore("->")).fields.single { it.type == names.roundedShape && AccessFlags.STATIC.isSet(it.accessFlags) }
    editParts.methods.single { it.returnType == modifier && it.parameters().take(2) == listOf("F", names.roundedShape) }.addInstructionsWithLabels(
        0,
        """
            sget-object v0, $circle
            if-eq p1, v0, :circle
            invoke-static { p0 }, $WIDGETS->corner(F)F
            move-result v0
            invoke-static { v0 }, $round
            move-result-object p1
            :circle
            nop
        """.trimIndent(),
    )

    /** Changes a size, and uses the register of the result for the number. */
    fun MutableMethod.resize(at: Int, from: Int, function: Any, dp: Float) {
        val result = result(at)
        replaceInstruction(at, "invoke-static { v$from, v$result }, $function")
        addInstructions(at, "const v$result, ${dp.bits()}")
    }
    fun MutableMethod.icons() = code().indices.filter { code()[it].drawsIcon() }
    /** The size of an icon is set shortly before it is drawn. */
    fun MutableMethod.sizeBefore(icon: Int) = (icon downTo 0).first { code()[it].call()?.changesSize() == true }

    // The sign of the app.
    val sign = picture("ic_widgets_appicon_note")
    editParts.methods.single { it.has(sign) }.apply {
        val at = sizeBefore(icons().single())
        resize(at, (code()[at] as FiveRegisterInstruction).registerC, code()[at].call()!!, 28f)
    }

    // A row: a card with a button, and text in the sizes of Material.
    val recent = classDefByOrNull { type -> type.methods.any { it.name == "invoke" && it.parameters().size == 2 && it.has(picture("appwidget_shield")) } } ?: fail("preview of recently played")
    val paint = recent.methods.flatMap { it.code() }.firstNotNullOf { it.call()?.takeIf { call -> call.returnType == modifier && call.types() == listOf(modifier, "J", names.shape) } }
    val play = picture("appwidget_ellipse_play")
    val row = editParts.methods.single { it.has(play) }
    val code = row.code()
    val local = code.indexOfFirst { it.opcode == Opcode.SGET_OBJECT && it.field()?.type?.let { type -> classDefByOrNull { c -> c.type == type } }?.superclass == code[code.indexOf(it) + 1].call()?.types()?.singleOrNull() }
    val read = code[local + 1].call()!!
    val colors = ((code.drop(local + 2).first { it.opcode == Opcode.CHECK_CAST } as ReferenceInstruction).reference as TypeReference).type
    val behind = classDefBy(colors).methods.first { it.name == "<init>" }.code().first { it.opcode == Opcode.IPUT_OBJECT }.field()!!
    val fillWidth = code.first { it.call()?.changesSize() == true }.call()!!
    val composer = row.parameters()[4]
    mutableClassDefBy(WIDGETS).addStatic(
        "previewCard", modifier, listOf(modifier, "F", composer), 9,
        """
            sget-object v0, ${code[local].field()}
            check-cast p2, ${read.definingClass}
            invoke-virtual { p2, v0 }, $read
            move-result-object v0
            check-cast v0, $colors
            iget-object v0, v0, $behind
            invoke-static { v0 }, $WIDGETS->previewRow($OBJECT)J
            move-result-wide v1
            const/4 v3, 0x0
            const/high16 v4, 0x3f800000
            invoke-static { p0, v3, v4, v3, v4 }, ${names.padding(4)}
            move-result-object p0
            const/high16 v0, 0x41400000
            invoke-static { v0 }, $round
            move-result-object v0
            invoke-static { p0, v1, v2, v0 }, $paint
            move-result-object p0
            invoke-static { p0, p1 }, $fillWidth
            move-result-object p0
            return-object p0
        """.trimIndent(),
    )
    row.apply {
        val widths = code().indices.filter { code()[it].call().toString() == fillWidth.toString() }
        val sizes = code().indices.filter { code()[it].call()?.let { call -> call.returnType == "J" && call.types() == listOf("I") } == true }
        if (widths.size != 2 || sizes.size != 4) fail("row of the setup")
        val button = sizeBefore(icons().single())
        resize(button, (code()[button] as FiveRegisterInstruction).registerC, code()[button].call()!!, 32f)
        // The size of the second line is the last one, and has the same number as the first line.
        val number = (code()[sizes.last()] as RegisterRangeInstruction).startRegister
        addInstructions(sizes.last(), "const/16 v$number, 0xe")
        val first = code().indexOfFirst { it.number() == 15 && (it as OneRegisterInstruction).registerA == number }
        replaceInstruction(first, "const/16 v$number, 0x10")
        val call = code()[widths[1]] as FiveRegisterInstruction
        val composing = (widths[1] downTo 0).firstNotNullOf { i -> (code()[i] as? FiveRegisterInstruction)?.takeIf { code()[i].call()?.types()?.firstOrNull() == composer } }
        replaceInstruction(widths[1], "invoke-static { v${call.registerC}, v${call.registerD}, v${composing.registerC} }, $WIDGETS->previewCard($modifier F $composer)$modifier".replace(" F ", "F"))
    }

    // Nothing is drawn over the picture, and the pill has the color of a button.
    fun MutableMethod.clear(shield: String) {
        val at = code().indexOfFirst { it.number() == picture(shield) }
        exchange(at, "invoke-static { }, $WIDGETS->nothing()I\nmove-result v${(code()[at] as OneRegisterInstruction).registerA}")
    }
    mutableClassDefBy(recent.type).methods.first { it.name == "invoke" }.apply {
        clear("appwidget_shield")
        val fade = code().indexOfFirst { it.call()?.let { call -> call.returnType == "J" && call.types() == listOf("J", "F") } == true }
        val pill = code()[fade] as FiveRegisterInstruction
        replaceInstruction(fade, "invoke-static { v${pill.registerC}, v${pill.registerD}, v${pill.registerE} }, $WIDGETS->previewPill(JF)J")
    }

    // The playback buttons share the width, like those in the widget.
    val player = classDefByOrNull { type -> type.methods.any { it.name == "invoke" && it.parameters().size == 2 && it.has(picture("widget_shield_player")) } } ?: fail("preview of the player")
    mutableClassDefBy(player.type).methods.first { it.name == "invoke" }.apply {
        clear("widget_shield_player")
        fun MethodReference.sharesWidth() = returnType == modifier && types() == listOf(modifier, "F", "Z")
        val shares = code().indices.filter { code()[it].call()?.sharesWidth() == true }
        val spaces = shares.takeLast(4)
        val buttons = icons()
        if (shares.size != 5 || buttons.size != 3) fail("playback buttons of the setup")
        val height = code().drop(shares.first()).first { it.call()?.changesSize() == true }.call()!!
        // A width is set for the number of a row.
        val width = row.code().let { lines -> lines.drop(lines.indexOfFirst { it.number() == 18f.toRawBits() }).first { it.call()?.changesSize() == true } }.call()!!
        val share = code()[spaces.first()] as FiveRegisterInstruction
        val weight = code()[spaces.first()].call()!!
        val widths = listOf(8f, 2f, 2f, 12f)
        val edits = spaces.mapIndexed { i, at -> at to { resize(at, share.registerD, width, widths[i]) } } + buttons.map { button ->
            val at = sizeBefore(button)
            at to {
                val result = result(at)
                addInstructions(
                    at + 2,
                    "invoke-virtual { v${share.registerC}, v$result, v${share.registerE}, v${share.registerF} }, $weight\nmove-result-object v$result",
                )
                resize(at, share.registerD, height, 40f)
            }
        }
        edits.sortedByDescending { it.first }.forEach { it.second() }
    }
}
