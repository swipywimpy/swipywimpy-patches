package app.m3e.patches.applemusic

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

private const val ALERT = "AppTheme.Overlay.MaterialComponents.MaterialAlertDialog"

/** The alerts of the app as Material dialogs, with the layout from Google's library that is already in the app. */
internal val dialogsPatch: Patch = resourcePatch {
    dependsOn(buttonShapesPatch)

    executeIfNeeded({ dialogsPatch }) {
        // Dialogs have a space of 16dp around them.
        get("res/drawable/m3e_dialog_background.xml", false).writeText(
            """
                <?xml version="1.0" encoding="utf-8"?>
                <inset xmlns:android="http://schemas.android.com/apk/res/android" android:inset="16dp">
                    <shape android:shape="rectangle">
                        <corners android:radius="28dp" />
                        <solid android:color="@color/m3e_dialog" />
                    </shape>
                </inset>
            """.trimIndent(),
        )
        document("res/values/dimens.xml").use {
            it.setValues(
                "dimen",
                mapOf(
                    "abc_dialog_padding_top_material" to "24.0dp",
                    "m3_alert_dialog_action_top_padding" to "24.0dp",
                    "m3_alert_dialog_action_bottom_padding" to "24.0dp",
                    // The buttons have enough space above them already.
                    "quality_disclosure_message_margin_bottom" to "0.0dp",
                ),
            )
        }

        document("res/values/styles.xml").use { styles ->
            fun style(name: String, vararg items: Pair<String, String>) {
                val style = styles.elements("style").firstOrNull { it.getAttribute("name") == name }
                    ?: throw PatchException("The style \"$name\" was not found, this app version is not supported")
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
            fun newStyle(name: String, parent: String, vararg items: Pair<String, String>) {
                styles.documentElement.appendChild(
                    styles.createElement("style").also {
                        it.setAttribute("name", name)
                        it.setAttribute("parent", parent)
                    },
                )
                style(name, *items)
            }

            newStyle("M3eAlertDialog", "@style/AlertDialog.AppCompat", "android:layout" to "@layout/m3_alert_dialog")
            style(
                "$ALERT.BaseTitle",
                "android:textSize" to "24.0sp",
                "android:fontFamily" to "@font/regular",
                "fontFamily" to "@font/regular",
                "android:textColor" to "@color/m3e_on_surface",
            )
            style("$ALERT.BaseMessage", "android:textSize" to "14.0sp", "android:textColor" to "@color/m3e_on_surface_variant")
            // Text buttons.
            listOf("BaseButton" to "Button", "BasePositiveButton" to "PositiveButton").forEach { (base, name) ->
                style(
                    "$ALERT.$base",
                    "android:textSize" to "14.0sp",
                    "android:fontFamily" to "@font/medium",
                    "android:textColor" to "@color/m3e_primary",
                    "android:background" to "@drawable/m3e_button_text",
                    "backgroundTint" to "@null",
                    "android:minHeight" to "40.0dp",
                    "android:minWidth" to "48.0dp",
                    "android:paddingLeft" to "12.0dp",
                    "android:paddingRight" to "12.0dp",
                    "android:paddingTop" to "0.0dp",
                    "android:paddingBottom" to "0.0dp",
                    "android:layout_marginStart" to "8.0dp",
                    "android:layout_marginLeft" to "8.0dp",
                )
                style("$ALERT.$name", "android:textAppearance" to "@style/DefaultFontMedium")
            }

            val buttons = listOf(
                "NegativeButton" to "Button", "NeutralButton" to "Button", "PositiveButton" to "PositiveButton",
            ).map { (button, name) -> "buttonBar${button}Style" to "@style/$ALERT.$name" }
            val text = arrayOf(
                "materialAlertDialogTitleTextStyle" to "@style/$ALERT.Title",
                "materialAlertDialogBodyTextStyle" to "@style/$ALERT.Message",
                "materialAlertDialogTitlePanelStyle" to "@style/MaterialAlertDialog.Material3.Title.Panel",
                "materialAlertDialogTitleIconStyle" to "@style/MaterialAlertDialog.Material3.Title.Icon",
                "materialAlertDialogButtonSpacerVisibility" to "@integer/mtrl_view_invisible",
                "alertDialogStyle" to "@style/M3eAlertDialog",
            )
            // Some alerts are made by Google's library, and others by Android itself.
            // The layout of Android already has 4dp of the 24dp around the buttons, and 12dp beside them.
            newStyle(
                "M3eAlertButtons", "@android:style/Widget.Material.ButtonBar",
                "android:background" to "@null",
                "android:paddingTop" to "20.0dp",
                "android:paddingBottom" to "20.0dp",
                "android:paddingLeft" to "12.0dp",
                "android:paddingRight" to "12.0dp",
            )
            val android = (buttons + ("buttonBarStyle" to "@style/M3eAlertButtons")).map { (item, style) -> "android:$item" to style }.toTypedArray()
            val background = "android:windowBackground" to "@drawable/m3e_dialog_background"
            style("AppTheme.RoundedDialog.BaseAlert", background, *text, *android)
            style(ALERT, "android:background" to "@color/m3e_dialog", *text)
            listOf("", ".Light").forEach { mode ->
                style(
                    "Base.ThemeOverlay.MaterialComponents$mode.Dialog.Alert.Framework",
                    background,
                    "android:colorAccent" to "@color/m3e_primary",
                    "android:windowTitleStyle" to "@style/$ALERT.Title",
                    *android,
                )
            }
        }

        // Messages about errors have a layout of their own.
        document("res/layout/default_dialog_fragment.xml").use {
            it.view("webdialog_container").set(
                "android:background" to "@color/m3e_dialog",
                "android:padding" to "24.0dp",
                "android:minWidth" to "280.0dp",
            )
            val sides = arrayOf<Pair<String, String?>>("android:paddingStart" to null, "android:paddingEnd" to null)
            it.view("title").set(
                *sides,
                "style" to "@style/DefaultFont",
                "android:textSize" to "24.0sp",
                "android:textColor" to "@color/m3e_on_surface",
                "android:paddingTop" to null,
                "android:layout_marginBottom" to "16.0dp",
            )
            it.view("message").set(
                *sides,
                "android:textSize" to "14.0sp",
                "android:textColor" to "@color/m3e_on_surface_variant",
                "android:layout_marginTop" to null,
                "android:layout_marginBottom" to "24.0dp",
            )
            it.view("buttons_container").set(*sides, "android:paddingBottom" to null, "android:minWidth" to null)
        }

        // The quality of a song: an icon, a headline and a text in the center.
        document("res/layout/dialog_quality_disclosure.xml").use {
            it.documentElement.set("android:background" to null)
            it.view("badge").set(
                "android:layout_width" to "39.0dp",
                "android:layout_height" to "24.0dp",
                "android:layout_marginTop" to "24.0dp",
                "android:layout_marginBottom" to "16.0dp",
                "android:tint" to "@color/m3e_secondary",
            )
            it.view("dialog_title").set(
                "android:layout_marginBottom" to "16.0dp",
                "android:textSize" to "24.0sp",
                "style" to "@style/Title3",
                "android:textColor" to "@color/m3e_on_surface",
            )
            listOf("encoding_info", "source_info").forEach { id ->
                it.view(id).set("android:textSize" to "14.0sp", "android:textColor" to "@color/m3e_on_surface_variant")
            }
        }
    }
}
