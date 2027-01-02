package app.m3e.patches.applemusic

import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

private const val ANDROID = "xmlns:android=\"http://schemas.android.com/apk/res/android\""

/** Windows in which something is chosen or changed, such as the songs of a playlist: their header, lists and text fields. */
internal val editPagesPatch: Patch = resourcePatch {
    dependsOn(controlLooksPatch)

    executeIfNeeded({ editPagesPatch }) {
        // Round buttons.
        fun circle(color: String) = "<shape android:shape=\"oval\"><solid android:color=\"@color/$color\" /></shape>"
        fun button(content: String) = "<ripple $ANDROID android:color=\"@color/m3e_press\"><item>$content</item></ripple>"
        drawable("m3e_round_tonal", button(circle("m3e_secondary_container")))
        drawable("m3e_round_filled", button("<selector><item android:state_enabled=\"false\">${circle("m3e_disabled_container")}</item><item>${circle("m3e_primary")}</item></selector>"))
        get("res/color/m3e_on_round_filled.xml", false).writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<selector $ANDROID><item android:state_enabled=\"false\" android:color=\"@color/m3e_disabled_content\" />" +
                "<item android:color=\"@color/m3e_on_primary\" /></selector>\n",
        )
        fun Element.round(icon: String) {
            set(
                "android:layout_width" to "40.0dp", "android:layout_height" to "40.0dp", "android:scaleType" to "fitCenter", "android:padding" to null,
                "android:paddingTop" to "8.0dp", "android:paddingBottom" to "8.0dp", "android:paddingStart" to "8.0dp", "android:paddingEnd" to "8.0dp",
                "android:background" to if (icon == "m3e_on_round_filled") "@drawable/m3e_round_filled" else "@drawable/m3e_round_tonal",
            )
            tint(icon)
        }

        // The header: the title stands between the two buttons, and no longer above them.
        layouts("fragment_dialog_host") {
            view("prompt").set(
                "style" to "@style/BodyBold", "android:layout_height" to "40.0dp", "android:layout_marginTop" to "16.0dp",
                "android:layout_marginStart" to "72.0dp", "android:layout_marginEnd" to "72.0dp", "android:paddingLeft" to null, "android:paddingRight" to null,
                "app:layout_constraintBottom_toTopOf" to null,
            )
            listOf("negative_option" to "Start", "positive_option" to "End").forEach { (id, side) ->
                view(id).round(if (side == "End") "m3e_on_round_filled" else "m3e_on_secondary_container")
                view(id).set(
                    "android:layout_marginTop" to "16.0dp", "android:layout_marginBottom" to "16.0dp", "android:layout_margin$side" to "20.0dp",
                    "app:layout_constraintTop_toBottomOf" to null, "app:layout_constraintTop_toTopOf" to "parent",
                )
            }
            // What takes its place while songs are chosen.
            view("action_mode").set("android:background" to "@color/m3e_secondary_container")
            listOf("action_mode_destroy", "action_mode_item").forEach { view(it).tint("m3e_on_secondary_container") }
            view("action_mode_title").set("android:textColor" to "@color/m3e_on_secondary_container")
        }

        // Check boxes, and the handle to move a row.
        get("res/color/selector_checkbox_color.xml").writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<selector $ANDROID><item android:state_enabled=\"false\" android:color=\"@color/m3e_disabled_content\" />" +
                "<item android:state_checked=\"true\" android:color=\"@color/m3e_primary\" /><item android:color=\"@color/m3e_on_surface_variant\" /></selector>\n",
        )
        drawable(
            "ic_nowplaying_drag_handle",
            "<vector $ANDROID android:width=\"28.0dp\" android:height=\"28.0dp\" android:viewportWidth=\"28.0\" android:viewportHeight=\"28.0\"><group android:translateX=\"2.0\" android:translateY=\"2.0\">" +
                "<path android:fillColor=\"#ff000000\" android:pathData=\"M19,9H5c-0.55,0 -1,0.45 -1,1s0.45,1 1,1h14c0.55,0 1,-0.45 1,-1S19.55,9 19,9zM5,15h14c0.55,0 1,-0.45 1,-1s-0.45,-1 -1,-1H5c-0.55,0 -1,0.45 -1,1S4.45,15 5,15z\" /></group></vector>",
        )
        // The cross and the check mark, which were smaller and thinner.
        fun icon(name: String, color: String, path: String) = drawable(
            name,
            "<vector $ANDROID android:width=\"28.0dp\" android:height=\"28.0dp\" android:viewportWidth=\"28.0\" android:viewportHeight=\"28.0\"><group android:translateX=\"2.0\" android:translateY=\"2.0\">" +
                "<path android:fillColor=\"$color\" android:pathData=\"$path\" /></group></vector>",
        )
        icon(
            "ic_close", "@color/label_color",
            "M18.3,5.71c-0.39,-0.39 -1.02,-0.39 -1.41,0L12,10.59 7.11,5.7c-0.39,-0.39 -1.02,-0.39 -1.41,0 -0.39,0.39 -0.39,1.02 0,1.41L10.59,12 5.7,16.89c-0.39,0.39 -0.39,1.02 0,1.41 0.39,0.39 1.02,0.39 1.41,0L12,13.41l4.89,4.89c0.39,0.39 1.02,0.39 1.41,0 0.39,-0.39 0.39,-1.02 0,-1.41L13.41,12l4.89,-4.89c0.38,-0.38 0.38,-1.02 0,-1.4z",
        )
        icon(
            "ic_checkmark", "#ff000000",
            "M9,16.17L5.53,12.7c-0.39,-0.39 -1.02,-0.39 -1.41,0 -0.39,0.39 -0.39,1.02 0,1.41l4.18,4.18c0.39,0.39 1.02,0.39 1.41,0L20.29,7.71c0.39,-0.39 0.39,-1.02 0,-1.41 -0.39,-0.39 -1.02,-0.39 -1.41,0L9,16.17z",
        )
        // The button on a pinned cover that takes it away.
        document("res/drawable/library_pin_edit_mode_minus.xml").use {
            val (fill, line) = it.elements("path")
            fill.set("android:fillColor" to "@color/m3e_primary")
            line.set("android:fillColor" to "@color/m3e_on_primary")
        }

        // The songs of a playlist while it is changed, and its name and description.
        layouts("edit_playlist_list_item_with_artwork") {
            val row = view("collection_list_item")
            row.set("android:layout_height" to "64.0dp", "android:layout_marginStart" to null, "android:layout_marginEnd" to null)
            view("divider").set("android:alpha" to "0.0")
            listOf("title", "subtitle").forEach { view(it).set("android:layout_marginStart" to "14.0dp") }
            view("list_right_icon").set("app:imageview_tint" to "@color/m3e_on_surface_variant")
            view("list_right_icon").tint("m3e_on_surface_variant")
            card(row, start = 28, end = 32)
        }
        layouts("ep_new_playlist_header") {
            documentElement.set("android:layout_marginStart" to "20.0dp", "android:layout_marginEnd" to "20.0dp")
            listOf("collection_header_title", "collection_header_desc").forEach {
                view(it).field()
                view(it).set("android:gravity" to "center_vertical|start", "android:layout_height" to "wrap_content")
            }
            view("title_divider").set("android:alpha" to "0.0", "android:layout_marginTop" to "0.0dp", "android:layout_marginBottom" to "0.0dp")
            view("collection_header_desc").set("android:layout_marginTop" to "12.0dp")
            view("description_divider").set("android:alpha" to "0.0")
        }

        // The list of playlists that a song can be added to. The page gives its parts 16dp at the sides, and the other 4dp are added here.
        drawable(
            "m3e_ic_new",
            "<vector $ANDROID android:width=\"48.0dp\" android:height=\"48.0dp\" android:viewportWidth=\"48.0\" android:viewportHeight=\"48.0\">" +
                "<path android:fillColor=\"@color/m3e_secondary_container\" android:pathData=\"M0,0h48v48h-48z\" />" +
                "<path android:strokeColor=\"@color/m3e_on_secondary_container\" android:strokeWidth=\"2.4\" android:strokeLineCap=\"round\" android:pathData=\"M24,17V31M17,24H31\" /></vector>",
        )
        layouts("fragment_select_playlist") {
            view("library_details_search_bar").set("android:layout_marginStart" to "4.0dp", "android:layout_marginEnd" to "4.0dp")
            view("grouping_recycler").set("android:paddingStart" to "4.0dp", "android:paddingEnd" to "4.0dp")
        }
        layouts("ep_select_playlist_list_item") {
            val row = view("select_playlist_item_container")
            row.set("android:minHeight" to "64.0dp")
            view("top_guideline").set("app:layout_constraintGuide_begin" to "8.0dp")
            view("bottom_guideline").set("app:layout_constraintGuide_end" to "8.0dp")
            view("image").set("android:layout_marginEnd" to "14.0dp")
            // The star of favorites is in the space before the cover. The app takes away the padding of the row itself.
            view("list_favorite_icon_status").set("android:layout_marginStart" to "12.0dp")
            card(row, start = 0, end = 32, side = 16)
        }
        layouts("ep_layout_create_new_playlist_button") {
            val row = view("container")
            row.set("android:minHeight" to "64.0dp")
            view("list_left_icon").set("android:src" to "@drawable/m3e_ic_new")
            view("list_title").set("android:layout_marginStart" to "14.0dp")
            card(row, start = 28, end = 32, side = 16)
        }

        // The links on the page that adds songs, which look like the ones of the Library.
        layouts("ep_large_link_list") {
            documentElement.set("android:minHeight" to "58.0dp")
            view("icon_view").set(
                "android:layout_width" to "40.0dp", "android:layout_height" to "40.0dp", "android:background" to "@drawable/m3e_tile", "android:scaleType" to "center",
                "android:layout_marginStart" to "12.0dp", "android:layout_marginEnd" to "10.0dp",
            )
            view("icon_view").tint("m3e_on_secondary_container")
            view("label").set("android:textSize" to "17.0sp")
            view("bottom_divider").set("android:alpha" to "0.0")
            card(documentElement, start = 0, end = 16, side = 0)
        }
        // Codes of gift cards and offers.
        mapOf("gift_card_redeem_dialog_fragment" to "cancel_button", "fragment_amplify_code_loading_with_code_input" to "cancel_button", "fragment_amplify_dialog_error" to "close_button").forEach { (page, cross) ->
            layouts(page) {
                view(cross).round("m3e_on_secondary_container")
                view(cross).set("android:layout_marginTop" to "16.0dp", "android:layout_marginStart" to if (documentElement.hasAttribute("android:paddingStart") || documentElement.hasAttribute("android:paddingLeft")) null else "20.0dp")
            }
        }
        // The cross on pages that ask for something.
        layouts("activity_notifications_upsell") {
            view("close_button").round("m3e_on_secondary_container")
            view("close_button").set("app:imageview_tint" to "@color/m3e_on_secondary_container", "android:layout_marginTop" to "16.0dp")
        }
        mapOf("activity_approve_access" to "close_button", "fragment_signin_sdk_loggedin" to "signin_close_button").forEach { (page, cross) ->
            layouts(page) {
                view(cross).round("m3e_on_secondary_container")
                view(cross).set("app:imageview_tint" to "@color/m3e_on_secondary_container", "android:layout_marginTop" to "8.0dp", "android:layout_marginStart" to "20.0dp")
            }
        }
        // Who reacted to a song: a sheet, with the reactions to choose from above it.
        layouts("fragment_reactions_viewpager") {
            view("tab_layout").set("android:background" to "@drawable/m3e_sheet", "android:paddingTop" to "28.0dp")
            view("pager").set("android:background" to "@color/background_color_layer1")
        }
        layouts("epoxy_recyclerview_layout") { view("epoxy_recyclerview").set("android:background" to "@color/background_color_layer1") }
        // The window to share lyrics fills the screen of a phone, where its round corners left thin lines. On tablets it is a window with large ones.
        mapOf("values" to "0.0dp", "values-sw600dp" to "28.0dp").forEach { (values, corner) -> document("res/$values/dimens.xml").use { it.putValues("dimen", mapOf("m3e_share_corner" to corner)) } }
        layouts("fragment_share_lyrics_action_sheet") {
            view("rounded_corner_clip").set("app:cardCornerRadius" to "@dimen/m3e_share_corner")
            listOf("header_divider", "lyrics_picker_divider").forEach { view(it).set("android:alpha" to "0.0") }
            view("header_guide_start").set("app:layout_constraintGuide_begin" to "20.0dp")
            view("header_guide_end").set("app:layout_constraintGuide_end" to "20.0dp")
        }
        document("res/values/dimens.xml").use { it.setValues("dimen", mapOf("lyrics_line_padding_horiz" to "20.0dp")) }
        document("res/drawable/bg_share_lyrics_dialog.xml").use { it.elements("corners").single().set("android:topLeftRadius" to "0.0dp", "android:topRightRadius" to "0.0dp") }

        // The people who can change a playlist.
        layouts("fragment_manage_collaborators") {
            view("btn_close").round("m3e_on_secondary_container")
            view("btn_close").set("android:layout_marginStart" to "20.0dp", "android:layout_marginTop" to "16.0dp")
            view("page_title").set("android:layout_marginTop" to "8.0dp")
            view("recycler_view").set("android:layout_marginTop" to "8.0dp")
            view("divider").set("android:alpha" to "0.0")
        }
        layouts("ep_manage_collab_header") {
            documentElement.set("android:background" to null, "android:padding" to null, "android:paddingStart" to "20.0dp", "android:paddingEnd" to "20.0dp", "android:paddingTop" to "8.0dp", "android:paddingBottom" to "12.0dp")
        }
        layouts("ep_manage_collab_subheader") {
            documentElement.set(
                "android:textAllCaps" to "false", "android:textColor" to "@color/m3e_primary", "android:paddingTop" to "20.0dp", "android:paddingBottom" to "8.0dp",
                "android:layout_marginStart" to "22.0dp", "android:layout_marginEnd" to "22.0dp",
            )
        }
        drawable("m3e_tile", box("@color/m3e_secondary_container", "12.0dp"))
        layouts("ep_subheader_with_button") {
            val row = view("item_panel")
            row.set("android:layout_height" to "64.0dp")
            view("divider").set("android:alpha" to "0.0")
            view("icon").set("android:background" to "@drawable/m3e_tile", "android:padding" to "7.0dp", "android:scaleType" to "fitCenter")
            view("icon").tint("m3e_on_secondary_container")
            card(row, start = 32, end = 16)
        }
        layouts("ep_list_item_collaborator") {
            documentElement.set("android:minHeight" to "64.0dp")
            view("title").set(
                "android:layout_marginTop" to "0.0dp", "app:layout_constraintVertical_chainStyle" to "packed", "app:layout_constraintBottom_toTopOf" to "@id/subtitle",
            )
            view("subtitle").set("android:layout_marginTop" to "0.0dp", "android:paddingBottom" to "0.0dp", "app:layout_constraintBottom_toBottomOf" to "parent")
            elements("View").last().set("android:alpha" to "0.0")
            card(documentElement, start = 16, end = 20)
        }
        layouts("ep_list_item_collab_invitee") {
            documentElement.set("android:layout_height" to "64.0dp")
            elements("View").first().set("android:alpha" to "0.0")
            view("accept_btn").set("android:backgroundTint" to "@color/m3e_primary")
            view("accept_btn").tint("m3e_on_primary")
            view("decline_btn").set("android:backgroundTint" to "@color/m3e_secondary_container")
            view("decline_btn").tint("m3e_on_secondary_container")
            card(documentElement, start = 32, end = 20)
        }
        layouts("ep_small_switch") {
            val row = view("small_switch")
            (row.getElementsByTagName("LinearLayout").item(0) as Element).set(
                "android:layout_marginStart" to "18.0dp", "android:paddingTop" to "12.0dp", "android:paddingBottom" to "12.0dp", "android:minHeight" to "56.0dp", "android:gravity" to "center_vertical",
            )
            view("small_switch_title").set("android:textSize" to "16.0sp")
            elements().last { it.tagName.endsWith("CustomTextView") }.set("android:textColor" to "@color/m3e_on_surface_variant")
            view("toggle_switch").set("android:layout_marginEnd" to "16.0dp")
            card(row, start = 20, end = 20)
        }

        // The round picture of someone who has none: initials on a plain color. The other two are the header of a page that offers a subscription.
        document("res/values/colors.xml").use {
            it.setValues(
                "color",
                listOf("monogram_gradient_start", "monogram_gradient_end").associateWith { "@color/m3e_secondary_container" } +
                    listOf("upsell_button_background_start_color", "upsell_button_background_end_color").associateWith { "@color/m3e_primary" },
            )
        }
        drawable("nav_head_monogram_gradient", circle("m3e_secondary_container").replaceFirst("<shape ", "<shape $ANDROID "))
        get("res").walk().filter { it.parentFile.name.startsWith("layout") && "views.Monogram" in it.readText() }.map { "${it.parentFile.name}/${it.nameWithoutExtension}" }.toList().forEach { name ->
            layouts(name) { elements().filter { it.tagName.endsWith("views.Monogram") }.forEach { it.set("app:text_tint_color" to "@color/m3e_on_secondary_container") } }
        }
        layouts("view_badge_monogram") { view("monogram_text").set("android:textColor" to "@color/m3e_on_secondary_container") }

        // The people behind a song. Their rows are inside of another one, so its background draws the cards.
        drawable("credits_section_background", "<drawable $ANDROID class=\"app.m3e.extension.Segments\" android:color=\"@color/m3e_row\" />")
        layouts("ep_credits_section") { view("section_header").set("android:textAllCaps" to "false") }
        layouts("ep_credits_section_item") { view("divider").set("android:alpha" to "0.0") }
    }
}
