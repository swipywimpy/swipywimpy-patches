package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.ResourcePatchContext
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import com.android.tools.smali.dexlib2.AccessFlags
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
import org.w3c.dom.Document
import org.w3c.dom.Element

private const val CONTROLS = "Lapp/m3e/extension/Controls;"
private const val ANDROID = "xmlns:android=\"http://schemas.android.com/apk/res/android\""
private const val HEADER = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
/** Pictures with a color of Apple, and what takes their place if they have more than one shape. */
private val OLD_ICONS = listOf("ic_arrow_back", "action_item_add", "actionitemdownload", "actionitemshuffle", "ic_close", "actionitem_close").associateWith { it } +
    mapOf("actionitemmore" to "ic_actionitem_more", "my_music_playlist_add_songs_glyph" to "playlist_suggestedsong_add")

internal fun ResourcePatchContext.layouts(vararg names: String, change: Document.() -> Unit) = names.forEach { name ->
    document("res/${if ('/' in name) name else "layout/$name"}.xml").use {
        it.documentElement.setAttribute("xmlns:app", "http://schemas.android.com/apk/res-auto")
        it.change()
    }
}

internal fun ResourcePatchContext.drawable(name: String, content: String) = get("res/drawable/$name.xml", false).writeText(HEADER + content + "\n")

internal fun box(fill: String, corner: String, more: String = "") =
    "<shape $ANDROID android:shape=\"rectangle\"><solid android:color=\"$fill\" /><corners android:radius=\"$corner\" />$more</shape>"

/** Some pictures have a tint for newer and one for older versions of Android. */
internal fun Element.tint(color: String) = set("android:tint" to "@color/$color", "app:tint" to "@color/$color")

internal fun Element.field() = set(
    "android:background" to "@drawable/m3e_field", "android:minHeight" to "56.0dp", "android:padding" to null,
    "android:paddingStart" to "16.0dp", "android:paddingEnd" to "16.0dp", "android:paddingTop" to "8.0dp", "android:paddingBottom" to "8.0dp",
    "android:textSize" to "16.0sp", "android:textColor" to "@color/m3e_on_surface", "android:textColorHint" to "@color/m3e_on_surface_variant",
)

/** Controls that are made with layouts and were still the ones of Android or Apple. */
internal val controlLooksPatch: Patch = resourcePatch {
    dependsOn(pageLayoutPatch, dialogsPatch, rowLayoutPatch)

    executeIfNeeded({ controlsPatch }) {
        // Switches.
        layouts(
            "collab_upsell_insert_approve_switch", "fragment_notifications_settings", "view_eq_toggle", "toolbar_collapsing_actionbar",
            "toolbar_collapsing_actionbar_with_upsell", "layout-w600dp/toolbar_collapsing_actionbar", "layout-w400dp/activity_social_update_setup",
        ) {
            elements().filter { it.tagName.substringAfterLast('.') in listOf("SwitchCompat", "CustomSwitch") }.forEach {
                it.set(
                    "android:thumb" to "@drawable/m3e_switch_thumb", "app:thumbTint" to "@null",
                    "app:track" to "@drawable/m3e_switch_track", "app:trackTint" to "@null", "app:switchMinWidth" to "52.0dp",
                )
            }
        }
        layouts("preference_widget_switch") {
            elements("Switch").single().set(
                "android:thumb" to "@drawable/m3e_switch_thumb", "android:thumbTint" to "@null",
                "android:track" to "@drawable/m3e_switch_track", "android:trackTint" to "@null", "android:switchMinWidth" to "52.0dp",
            )
        }

        // Sliders.
        fun progress(type: String, color: String, rest: String) = "<layer-list $ANDROID><item android:id=\"@android:id/progress\">" +
            "<drawable class=\"app.m3e.extension.$type\" android:color=\"$color\" android:colorBackground=\"$rest\" /></item></layer-list>"
        // The handle beside a long list, and the letter that is shown while it is dragged. The corner of the letter points to the handle.
        drawable("fastscroller_bubble", "<shape $ANDROID android:shape=\"rectangle\"><corners android:radius=\"4.0dp\" /><solid android:color=\"@color/m3e_primary\" /><size android:width=\"8.0dp\" android:height=\"48.0dp\" /></shape>")
        mapOf("drawable" to "bottomRight", "drawable-ldrtl" to "bottomLeft").forEach { (folder, pointed) ->
            val corners = listOf("topLeft", "topRight", "bottomLeft", "bottomRight").joinToString(" ") { "android:${it}Radius=\"${if (it == pointed) 8 else 40}.0dp\"" }
            get("res/$folder/fastscroller_handle.xml", false).writeText("$HEADER<shape $ANDROID android:shape=\"rectangle\"><corners $corners /><solid android:color=\"@color/m3e_primary_container\" /><size android:width=\"80.0dp\" android:height=\"80.0dp\" /></shape>\n")
        }
        layouts("fastscroller") { view("fastscroller_handle").set("android:textColor" to "@color/m3e_on_primary_container", "android:textSize" to "36.0sp") }
        // A page of text in the settings starts where its title does.
        layouts("layout_about_diagnostics") {
            view("diagnostics_about_text").set("android:padding" to null, "android:paddingLeft" to "24.0dp", "android:paddingRight" to "24.0dp", "android:paddingTop" to "12.0dp", "android:paddingBottom" to "20.0dp")
        }
        // Web pages of Apple in the app show their address at the top.
        layouts("mli_page_layout") {
            view("title").set("android:textSize" to "14.0sp", "android:textColor" to "@color/m3e_on_surface_variant", "android:drawableTint" to "@color/m3e_on_surface_variant", "android:background" to null)
        }

        drawable("m3e_slider", progress("SliderTrack", "@color/m3e_primary", "@color/m3e_secondary_container"))
        fun handle(width: Int) = "<shape android:shape=\"rectangle\"><size android:width=\"$width.0dp\" android:height=\"44.0dp\" />" +
            "<solid android:color=\"@color/m3e_primary\" /><corners android:radius=\"2.0dp\" /></shape>"
        drawable(
            "m3e_slider_thumb",
            "<selector $ANDROID><item android:state_pressed=\"true\"><inset android:insetLeft=\"1.0dp\" android:insetRight=\"1.0dp\">${handle(2)}</inset></item><item>${handle(4)}</item></selector>",
        )
        val slider = arrayOf(
            "android:progressDrawable" to "@drawable/m3e_slider", "android:thumb" to "@drawable/m3e_slider_thumb",
            "android:minHeight" to "44.0dp", "android:maxHeight" to "44.0dp", "android:splitTrack" to "false",
        )
        layouts("preference_slider", "preference_widget_seekbar", "preference_widget_seekbar_material") { view("seekbar").set(*slider) }

        // Progress.
        drawable("m3e_progress", progress("ProgressLine", "@color/m3e_primary", "@color/m3e_secondary_container"))
        drawable("shows_progress_horizontal", progress("ProgressLine\$Flat", "@color/white", "@color/white_alpha_30"))
        drawable(
            "m3e_progress_endless",
            "<drawable $ANDROID class=\"app.m3e.extension.ProgressLine\$Endless\" android:color=\"@color/m3e_primary\" android:colorBackground=\"@color/m3e_secondary_container\" />",
        )
        layouts("view_loader", "ep_library_update_banner_basic_param_types", "ep_offline_banner", "ep_progress_banner") {
            elements("com.google.android.material.progressindicator.LinearProgressIndicator").forEach {
                it.set(
                    "app:indicatorColor" to "@color/m3e_primary", "app:trackColor" to "@color/m3e_secondary_container", "app:trackThickness" to "4.0dp",
                    "app:trackCornerRadius" to "2.0dp", "app:indicatorTrackGapSize" to "4.0dp", "app:trackStopIndicatorSize" to "4.0dp",
                )
            }
        }
        layouts("library_update_banner") {
            view("library_update_progress_bar").set("android:progressDrawable" to "@drawable/m3e_progress", "android:layout_height" to "12.0dp", "android:minHeight" to "12.0dp")
        }
        layouts("show_library_detail_page", "layout-sw600dp/fragment_search_library") {
            view("library_progress_bar").set("android:progressDrawable" to "@drawable/m3e_progress", "android:layout_height" to "4.0dp", "android:minHeight" to "4.0dp")
        }
        layouts("dialog_share_story_loader") { view("horizontal_loader").set("android:indeterminateDrawable" to "@drawable/m3e_progress_endless") }

        // Text fields.
        fun line(height: Int, color: String) = "<item><layer-list><item><shape android:shape=\"rectangle\"><solid android:color=\"@color/m3e_surface_highest\" />" +
            "<corners android:topLeftRadius=\"4.0dp\" android:topRightRadius=\"4.0dp\" /></shape></item>" +
            "<item android:gravity=\"bottom|fill_horizontal\" android:height=\"$height.0dp\"><shape android:shape=\"rectangle\"><solid android:color=\"$color\" /></shape></item></layer-list></item>"
        val field = "<selector $ANDROID>${line(2, "@color/m3e_primary").replaceFirst("<item>", "<item android:state_focused=\"true\">")}${line(1, "@color/m3e_on_surface_variant")}</selector>"
        drawable("m3e_field", field)
        layouts(
            "mli_pw_alert", "gift_card_redeem_dialog_fragment", "preference_dialog_edittext", "fragment_send_email", "fragment_signin", "fragment_signin_sdk_loggedin",
            "fragment_password_confirmation", "fragment_password_confirmation_new", "fragment_amplify_code_loading_with_code_input",
        ) {
            elements().filter { it.tagName.endsWith("EditText") }.forEach { it.field() }
        }
        layouts("fragment_send_email") {
            view("send_input").set("android:layout_height" to "wrap_content")
            view("signin_title").set("android:textColor" to "@color/m3e_on_surface")
        }
        layouts("gift_card_redeem_dialog_fragment") { view("loader_container").set("android:background" to "@color/translucent_dark_30") }

        layouts(
            "layout-w600dp/collection_notes_dialog", "layout-w600dp/collection_page_list_item", "layout-w600dp/collection_page_list_item_with_artwork", "layout-w600dp/header_page_e",
            "layout-w600dp/header_page_f", "activity_approve_access", "collection_page_list_item", "collection_page_list_item_with_artwork", "ep_header_b_common", "ep_list_item_collab_invitee",
            "ep_small_list_f_item", "fragment_amplify_code_loading_with_code_input", "fragment_amplify_dialog_error", "gift_card_redeem_dialog_fragment", "header_page_b_common", "header_page_d",
            "header_page_e", "header_page_f", "library_details_search_bar", "library_search_layout", "onboard_search_artist_layout", "search_list_a", "shuffle_all", "small_list_f_item",
            "view_download_caramella_progress", "view_track_action_button", "activity_notifications_upsell",
        ) {
            elements().forEach {
                val icon = OLD_ICONS[it.getAttribute("android:src").substringAfter('/')] ?: return@forEach
                it.set("android:src" to "@drawable/$icon")
                if (it.tagName.endsWith("TintableImageView")) it.set("app:imageview_tint" to "@color/m3e_on_surface_variant")
                it.tint("m3e_on_surface_variant")
            }
        }
        // The round play buttons on top of pictures.
        drawable(
            "m3e_ic_play",
            "<vector $ANDROID android:width=\"24.0dp\" android:height=\"24.0dp\" android:viewportWidth=\"24.0\" android:viewportHeight=\"24.0\">" +
                "<path android:fillColor=\"@color/m3e_on_secondary_container\" android:pathData=\"M8,6.82v10.36c0,0.79 0.87,1.27 1.54,0.84l8.14,-5.18c0.62,-0.39 0.62,-1.29 0,-1.69L9.54,5.98C8.87,5.55 8,6.03 8,6.82z\" /></vector>",
        )
        // The same for the ring around a download. The app colors these.
        fun plain(name: String, path: String) = drawable(
            name,
            "<vector $ANDROID android:width=\"24.0dp\" android:height=\"24.0dp\" android:viewportWidth=\"24.0\" android:viewportHeight=\"24.0\"><path android:fillColor=\"@color/m3e_primary\" android:pathData=\"$path\" /></vector>",
        )
        plain("m3e_ic_play_arrow", "M8,6.82v10.36c0,0.79 0.87,1.27 1.54,0.84l8.14,-5.18c0.62,-0.39 0.62,-1.29 0,-1.69L9.54,5.98C8.87,5.55 8,6.03 8,6.82z")
        plain("m3e_ic_pause", "M8,19c1.1,0 2,-0.9 2,-2L10,7c0,-1.1 -0.9,-2 -2,-2s-2,0.9 -2,2v10c0,1.1 0.9,2 2,2zM14,7v10c0,1.1 0.9,2 2,2s2,-0.9 2,-2L18,7c0,-1.1 -0.9,-2 -2,-2s-2,0.9 -2,2z")
        fun play(size: Int, icon: Int) = "<layer-list $ANDROID><item android:width=\"$size.0dp\" android:height=\"$size.0dp\" android:gravity=\"center\">" +
            "<shape android:shape=\"oval\"><solid android:color=\"@color/m3e_secondary_container\" /></shape></item>" +
            "<item android:width=\"$icon.0dp\" android:height=\"$icon.0dp\" android:gravity=\"center\" android:drawable=\"@drawable/m3e_ic_play\" /></layer-list>"
        drawable("m3e_play_small", play(40, 24))
        drawable("m3e_play_large", play(56, 28))
        layouts(
            "action_sheet_header", "medium_list_item", "stacked_grid_f", "swiping_grid_e", "layout-w600dp/header_page_e", "header_page_e", "ep_header_page_h_param_basic_types",
            "layout-w600dp/header_page_f", "header_page_d", "header_page_f", "stacked_grid_f4",
        ) {
            elements().filter { it.getAttribute("android:src").startsWith("@drawable/actionitem_play") }.forEach {
                it.set("android:src" to if (it.getAttribute("android:src").endsWith("large")) "@drawable/m3e_play_large" else "@drawable/m3e_play_small")
            }
        }
        layouts("action_sheet_header") {
            elements("com.apple.android.music.common.CustomImageView").first().set("app:roundedBackground" to "true", "app:roundedCornerRadius" to "16.0dp")
        }
        // The plus that becomes a check mark while songs are chosen.
        get("res/color/m3e_check.xml", false).writeText(
            "$HEADER<selector $ANDROID><item android:state_checked=\"true\" android:color=\"@color/m3e_primary\" /><item android:color=\"@color/m3e_on_surface_variant\" /></selector>\n",
        )
        layouts(
            "layout-w600dp/collection_page_list_item", "layout-w600dp/collection_page_list_item_with_artwork", "layout-w600dp/ep_collection_page_header", "layout-w600dp/ep_room_swiping_chart_list_a2",
            "button_checkbox", "collection_page_list_item", "collection_page_list_item_with_artwork", "ep_collection_page_header", "ep_collection_page_uber_header", "ep_recommended_song",
            "ep_swiping_chart_list_a2", "large_list_a_item_library", "nh_added_music_collection_page_header", "search_list_a", "small_list_d_item",
        ) {
            elements().filter { it.getAttribute("android:button") == "@drawable/addtomusic_checkbox" }.forEach { it.set("android:buttonTint" to "@color/m3e_check") }
        }

        // Surfaces.
        drawable("m3e_card", box("@color/m3e_row", "20.0dp"))
        listOf("connect_item_background", "social_cta_background", "rounded_background_customgray").forEach { drawable(it, box("@color/m3e_row", "20.0dp")) }
        drawable("light_identity_platter_background", box("@color/m3e_row", "20.0dp"))
        layouts("connect_content_type_a", "connect_content_type_b", "onboarding_list_d", "shuffle_all") {
            elements().forEach {
                when (it.getAttribute("android:textColor")) {
                    "@color/system_gray" -> it.set("android:textColor" to "@color/m3e_on_surface_variant")
                    "@color/black" -> it.set("android:textColor" to "@color/m3e_on_surface")
                }
            }
        }
        layouts("ep_about_paragraph_vertical", "ep_about_paragraph_horizontal") { documentElement.set("android:background" to "@drawable/m3e_card") }
        layouts("library_offline_banner", "playlist_addtomusic_banner") {
            documentElement.set("android:background" to "@drawable/m3e_card", "android:layout_marginStart" to "20.0dp", "android:layout_marginEnd" to "20.0dp")
            view("offline_banner_text").set("android:textColor" to "@color/m3e_on_surface_variant")
        }
        layouts("non_subscribed_search_upsell_layout", "layout-w600dp/non_subscribed_search_upsell_layout") {
            documentElement.set("app:cardBackgroundColor" to "@color/m3e_row", "app:cardCornerRadius" to "20.0dp", "app:cardElevation" to "0.0dp")
            elements().filter { it.getAttribute("android:background") == "@color/background_color_layer1" }.forEach { it.set("android:background" to null) }
            view("search_upsell_close_button").set("app:tint" to "@color/m3e_on_surface_variant")
        }
        layouts("listitem_manage_sub") { elements("View").last().set("android:background" to "@color/m3e_outline_variant") }
        fun offer(fill: String, line: String, width: Int) = "<shape android:shape=\"rectangle\"><solid android:color=\"$fill\" /><corners android:radius=\"20.0dp\" /><stroke android:width=\"$width.0dp\" android:color=\"$line\" /></shape>"
        drawable(
            "offer_button_background",
            "<selector $ANDROID><item android:state_selected=\"true\">${offer("@color/m3e_secondary_container", "@color/m3e_primary", 2)}</item><item>${offer("@android:color/transparent", "@color/m3e_outline_variant", 1)}</item></selector>",
        )
        layouts("activity_notifications_upsell") { view("close_button").set("android:background" to "?attr/selectableItemBackgroundBorderless") }
        layouts("textview_picker") { elements("View").last().set("android:background" to "@color/m3e_outline") }
        // The dates on pictures of concerts.
        layouts("calendar_badge_extra_small", "calendar_badge_large") {
            elements("com.google.android.material.card.MaterialCardView").single().set(
                "app:cardBackgroundColor" to "@color/m3e_secondary_container", "app:strokeWidth" to "0.0dp",
            )
            listOf("concert_date_month", "concert_date_day").forEach { view(it).set("android:textColor" to "@color/m3e_on_secondary_container") }
        }
        layouts("ep_view_listen_now_set_up_social_profile_block") {
            documentElement.set("android:background" to "@drawable/m3e_card")
            view("upsell_subtitle").set("android:textColor" to "@color/m3e_on_surface_variant")
        }

        // Reactions.
        drawable("rounded_background_12", box("@color/m3e_surface_highest", "24.0dp"))
        drawable("selected_reaction_background", "<shape $ANDROID android:shape=\"oval\"><solid android:color=\"@color/m3e_secondary_container\" /></shape>")
        document("res/drawable/background_grey_circle.xml").use { it.elements("path").first().set("android:fillColor" to "@color/m3e_secondary_container") }
        // The button for more of them, whose plus stayed black in dark mode.
        layouts("more_emojis_button") { documentElement.tint("m3e_on_secondary_container") }
        layouts("emojikeyboard_layout", "emojikeyboard_search", "ep_emoji_key", "ep_emoji_subgroup_title", "emojicategories_fragment") {
            elements().filter { it.getAttribute("android:background") == "@color/tooltip_classical_background_color" }
                .forEach { it.set("android:background" to "@color/background_color_layer1") }
        }
        layouts("emojikeyboard_layout") {
            view("tab_layout").set(
                "app:tabIndicator" to "@drawable/m3e_tab_line", "app:tabIndicatorFullWidth" to "false", "app:tabIndicatorHeight" to "3.0dp", "app:tabIndicatorColor" to "@color/m3e_primary",
            )
        }

        // The windows to cast music: the list of speakers, and the controls.
        layouts("mr_chooser_dialog") {
            view("mr_chooser_title").set("android:textAppearance" to "@style/DefaultFont", "android:textSize" to "24.0sp", "android:textColor" to "@color/m3e_on_surface", "android:layout_marginBottom" to "16.0dp")
            listOf("mr_chooser_searching", "mr_chooser_wifi_warning_description").forEach { view(it).set("android:textColor" to "@color/m3e_on_surface_variant") }
            view("mr_chooser_search_progress_bar").set("android:indeterminateDrawable" to "@drawable/m3e_progress_endless", "android:layout_height" to "4.0dp", "android:layout_marginTop" to "16.0dp", "android:minHeight" to "4.0dp")
        }
        layouts("mr_chooser_list_item") {
            view("mr_chooser_route_icon").tint("m3e_on_surface_variant")
            view("mr_chooser_route_progress_bar").set("android:indeterminateDrawable" to "@drawable/m3e_loading")
            view("mr_chooser_route_name").set("android:textColor" to "@color/m3e_on_surface")
            view("mr_chooser_route_desc").set("android:textColor" to "@color/m3e_on_surface_variant")
        }
        val corners = listOf("bg_bottom_sheet_dialog")
        corners.forEach { drawable(it, "<inset $ANDROID android:drawable=\"@drawable/m3e_sheet\" />") }
        drawable("m3e_cast_cover", box("@color/m3e_surface_highest", "28.0dp"))
        fun part(name: String, fill: String, left: Int, right: Int) = drawable(
            name,
            "<ripple $ANDROID android:color=\"@color/m3e_cast_press\"><item><shape android:shape=\"rectangle\"><solid android:color=\"$fill\" />" +
                "<corners android:topLeftRadius=\"$left.0dp\" android:bottomLeftRadius=\"$left.0dp\" android:topRightRadius=\"$right.0dp\" android:bottomRightRadius=\"$right.0dp\" /></shape></item></ripple>",
        )
        get("res/color/m3e_cast_press.xml", false).writeText("$HEADER<selector $ANDROID><item android:alpha=\"0.14\" android:color=\"@color/m3e_on_surface\" /></selector>\n")
        part("m3e_cast_previous", "@color/m3e_secondary_container", 28, 8)
        part("m3e_cast_play", "@color/m3e_primary", 28, 28)
        part("m3e_cast_next", "@color/m3e_secondary_container", 8, 28)
        layouts("cast_controller_dialog") {
            (documentElement.getElementsByTagName("*").item(0) as Element).set("android:paddingTop" to "36.0dp", "android:paddingBottom" to "16.0dp", "android:paddingHorizontal" to "24.0dp")
            view("cast_album_art").set("android:background" to "@drawable/m3e_cast_cover", "android:clipToOutline" to "true")
            view("cast_artist").set("android:textColor" to "@color/m3e_on_surface_variant")
            listOf("cast_skip_back" to "previous", "cast_play_pause" to "play", "cast_skip_forward" to "next").forEach { (id, name) ->
                view(id).set(
                    "android:background" to "@drawable/m3e_cast_$name", "android:layout_width" to if (name == "play") "96.0dp" else "72.0dp", "android:layout_height" to "56.0dp",
                    "android:padding" to "14.0dp",
                    "android:scaleType" to "fitCenter", "android:layout_marginStart" to if (name == "previous") "0.0dp" else "4.0dp", "android:layout_marginEnd" to "0.0dp",
                )
                view(id).tint(if (name == "play") "m3e_on_primary" else "m3e_on_secondary_container")
            }
            view("cast_volume_seekbar").set(*slider, "android:progressTint" to null, "android:thumbTint" to null, "android:paddingStart" to "4.0dp", "android:paddingEnd" to "4.0dp")
            view("cast_disconnect_button").set(
                "android:background" to "@drawable/m3e_button_tonal", "android:textColor" to "@color/m3e_on_secondary_container", "android:textSize" to "16.0sp", "android:minHeight" to "56.0dp", "android:paddingVertical" to "0.0dp",
            )
        }

        // The app's own equalizer, which is only there if the phone has none.
        drawable(
            "m3e_spinner",
            "<layer-list $ANDROID><item><shape android:shape=\"rectangle\"><solid android:color=\"@color/m3e_secondary_container\" /><corners android:radius=\"28.0dp\" />" +
                "<padding android:left=\"12.0dp\" android:right=\"44.0dp\" /></shape></item>" +
                "<item android:width=\"24.0dp\" android:height=\"24.0dp\" android:gravity=\"end|center_vertical\" android:end=\"16.0dp\" android:drawable=\"@drawable/m3e_ic_down\" /></layer-list>",
        )
        drawable(
            "m3e_ic_down",
            "<vector $ANDROID android:width=\"24.0dp\" android:height=\"24.0dp\" android:viewportWidth=\"24.0\" android:viewportHeight=\"24.0\">" +
                "<path android:fillColor=\"@color/m3e_on_secondary_container\" android:pathData=\"M7.41,8.59L12,13.17l4.59,-4.58L18,10l-6,6 -6,-6z\" /></vector>",
        )
        layouts("fragment_equalizer") {
            view("presets_drop_down").set(
                "android:background" to "@drawable/m3e_spinner", "android:popupBackground" to "@drawable/m3e_menu", "android:layout_width" to "match_parent", "android:layout_height" to "56.0dp", "android:layout_marginEnd" to "@dimen/endMargin",
            )
        }

        document("res/values/styles.xml").use { styles ->
            fun style(name: String, vararg items: Pair<String, String>) {
                val style = styles.elements("style").firstOrNull { it.getAttribute("name") == name } ?: fail("style $name")
                val nodes = style.getElementsByTagName("item")
                val existing = List(nodes.length) { nodes.item(it) as Element }
                items.forEach { (item, value) ->
                    (existing.firstOrNull { it.getAttribute("name") == item }
                        ?: styles.createElement("item").also { it.setAttribute("name", item); style.appendChild(it) }).textContent = value
                }
            }
            style("PreferencesSeekBarStyle", *slider)
            // For texts that say nothing about their font.
            style("AppTheme", "android:fontFamily" to "@font/regular")
            // Google's library puts its own theme on top of the one of the app.
            listOf("AppTheme.CastDialog", "Theme.MediaRouter", "Theme.MediaRouter.Light").forEach {
                style(
                    it, "android:fontFamily" to "@font/regular", "android:windowBackground" to "@drawable/m3e_dialog_background", "colorAccent" to "@color/m3e_primary",
                    "android:textColorPrimary" to "@color/m3e_on_surface", "android:textColorSecondary" to "@color/m3e_on_surface_variant",
                )
            }
        }
    }
}

/** Controls that draw themselves by code. */
internal val controlsPatch: Patch = bytecodePatch {
    dependsOn(editPagesPatch, popupsPatch, composePartsPatch, peoplePatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ controlsPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun Method.end() = code().indexOfLast { it.opcode == Opcode.RETURN_VOID }

        // The app's own slider sets its look when it is made, and its thumb once more when it is turned on.
        val seek = mutableClassDefBy("Lcom/apple/android/music/common/PlayerSeekBar;")
        val style = "invoke-static/range { p0 .. p0 }, $CONTROLS->slider(Landroid/widget/SeekBar;)V"
        val make = seek.methods.firstOrNull { it.name == "<init>" && it.parameterTypes.size == 3 } ?: fail("sliders")
        val drawn = make.code().indexOfLast { it.call()?.name == "setProgressDrawable" }
        if (drawn == -1) fail("look of sliders")
        make.replaceInstruction(drawn, style)
        seek.methods.first { it.name == "setEnabled" }.let { enable ->
            val thumb = enable.code().indexOfFirst { it.call()?.name == "setThumb" }
            if (thumb == -1) fail("thumb of sliders")
            enable.replaceInstruction(thumb, style)
        }

        // The page that adds songs to a playlist is a bit further from the sides, like all others.
        val side = resourceId(ResourceType.DIMEN, "playlist_item_margin_horizontal").toInt()
        val sides = listOf("getDimension" to "F", "getDimensionPixelSize" to "I")
        val moved = mutableClassDefBy("Lcom/apple/android/music/collection/mediaapi/controller/AddMusicSuggestionsEpoxyController;").methods.sumOf { method ->
            val numbers = mutableMapOf<Int, Int?>()
            val reads = mutableListOf<Int>()
            method.code().forEachIndexed { at, it ->
                val call = it.call()
                if (call?.definingClass == "Landroid/content/res/Resources;" && (call.name to call.returnType) in sides && numbers[(it as FiveRegisterInstruction).registerD] == side) reads += at
                if (it.opcode.setsRegister()) numbers[(it as OneRegisterInstruction).registerA] = (it as? NarrowLiteralInstruction)?.narrowLiteral
            }
            reads.forEach { at ->
                val it = method.code()[at] as FiveRegisterInstruction
                val returns = method.code()[at].call()!!.returnType
                method.replaceInstruction(at, "invoke-static { v${it.registerC}, v${it.registerD} }, $CONTROLS->side$returns(Landroid/content/res/Resources;I)$returns")
            }
            reads.size
        }
        if (moved < 4) fail("sides of the page that adds songs")

        // The app's own view for loading has its color in its code: black, or white in dark mode.
        mutableClassDefBy("Lcom/apple/android/music/common/views/Loader;").methods.first { it.name == "<init>" && it.parameterTypes.size == 3 }.let { make ->
            val paint = make.code().withIndex().filter { (_, it) -> it.call()?.let { call -> call.definingClass == "Landroid/content/res/Resources;" && call.name == "getColor" } == true }.getOrNull(1)?.index ?: fail("color of loading")
            val color = (make.code()[paint + 1] as OneRegisterInstruction).registerA
            make.addInstructions(paint + 2, "const-string v$color, \"m3e_primary\"\ninvoke-static { v$color }, Lapp/m3e/extension/M3E;->color(Ljava/lang/String;)I\nmove-result v$color")
        }

        // The menu item to report something had a picture in two shades. Another menu has a plain one for the same.
        val report = resourceId(ResourceType.DRAWABLE, "ic_actionsheet_report").toInt()
        val reports = listOf("actionsheet_report", "actionsheet_report_profile").map { resourceId(ResourceType.DRAWABLE, it).toInt() }
        fun Instruction.isReport() = opcode == Opcode.CONST && (this as NarrowLiteralInstruction).narrowLiteral in reports
        val menus = mutableListOf<String>()
        classDefForEach { type -> if (type.methods.any { method -> method.code().any { it.isReport() } }) menus += type.type }
        if (menus.isEmpty()) fail("icon to report something")
        menus.forEach { type ->
            mutableClassDefBy(type).methods.filter { method -> method.code().any { it.isReport() } }.forEach { method ->
                method.code().withIndex().filter { (_, it) -> it.isReport() }.forEach { (at, it) -> method.replaceInstruction(at, "const v${(it as OneRegisterInstruction).registerA}, $report") }
            }
        }

        // The ring around the button of a download or a preview.
        val arc = "Landroid/graphics/Canvas;->drawArc(Landroid/graphics/RectF;FFZLandroid/graphics/Paint;)V"
        mutableClassDefBy("Lcom/apple/android/music/common/views/CircleProgressView;").methods.first { it.name == "onDraw" }.let { draw ->
            val at = draw.code().indexOfFirst { it.call()?.toString() == arc }
            if (at == -1) fail("ring")
            val first = (draw.code()[at] as RegisterRangeInstruction).startRegister
            draw.replaceInstruction(at, "invoke-static/range { v$first .. v${first + 5} }, $CONTROLS->arc(Landroid/graphics/Canvas;Landroid/graphics/RectF;FFZLandroid/graphics/Paint;)V")
        }

        // What is inside of that ring.
        listOf("collection/mediaapi/model/PreviewProgressView", "download/views/DownloadProgressButton", "download/views/SwipingDownloadProgressButton").forEach { name ->
            val button = mutableClassDefBy("Lcom/apple/android/music/$name;")
            mapOf("getPauseIconResource" to "m3e_ic_pause", "getProgressIconResource" to "m3e_ic_play_arrow").forEach { (method, icon) ->
                val get = button.methods.firstOrNull { it.name == method && it.returnType == "I" && it.parameterTypes.isEmpty() } ?: fail("icon of downloads")
                get.addInstructions(0, "const-string v0, \"$icon\"\ninvoke-static { v0 }, $CONTROLS->icon(Ljava/lang/String;)I\nmove-result v0\nreturn v0")
            }
        }

        // Lists that can be pulled at their top.
        val pull = mutableClassDefBy("Landroidx/swiperefreshlayout/widget/SwipeRefreshLayout;").methods.firstOrNull { it.name == "<init>" && it.parameterTypes.size == 2 } ?: fail("lists that can be pulled")
        pull.replaceInstruction(pull.end(), "invoke-static/range { p0 .. p0 }, Lapp/m3e/extension/RefreshShape;->replace(Landroid/view/ViewGroup;)V")
        pull.addInstructions(pull.code().size, "return-void")
    }
}
