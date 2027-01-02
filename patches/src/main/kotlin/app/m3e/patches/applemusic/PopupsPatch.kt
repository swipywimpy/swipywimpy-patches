package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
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

private const val ANDROID = "xmlns:android=\"http://schemas.android.com/apk/res/android\""
private const val CHOICES = "Lapp/m3e/extension/Choices;"
private const val MESSAGES = "Lapp/m3e/extension/Messages;"
private const val MENU_CORNER = 16

/** Puts a card behind a row of a sheet. Rows that touch form a group, see RowBackground. */
internal fun Document.card(row: Element, start: Int = 36, end: Int = 36, side: Int = 20) {
    row.set(
        "android:background" to null, "android:foreground" to null,
        "android:paddingStart" to "$start.0dp", "android:paddingEnd" to "$end.0dp",
    )
    row.insertBefore(
        createElement("app.m3e.extension.RowBackground").also {
            it.set(
                "android:layout_width" to "0.0dp", "android:layout_height" to "0.0dp",
                "android:paddingStart" to "$side.0dp", "android:paddingEnd" to "$side.0dp",
                "android:backgroundTint" to "@color/m3e_sheet_row",
            )
        },
        row.firstChild,
    )
}

/** Menus, sheets with a list, tips and messages that are made with layouts. */
private val popupLooksPatch: Patch = resourcePatch {
    dependsOn(pageLayoutPatch, dialogsPatch)

    executeIfNeeded({ popupsPatch }) {
        get("res/drawable/m3e_menu.xml", false).writeText(
            """
                <?xml version="1.0" encoding="utf-8"?>
                <shape $ANDROID android:shape="rectangle">
                    <solid android:color="@color/m3e_dialog" />
                    <corners android:radius="$MENU_CORNER.0dp" />
                    <padding android:top="8.0dp" android:bottom="8.0dp" />
                </shape>
            """.trimIndent(),
        )

        // The menu of a song, an album and so on.
        document("res/layout/ep_small_list_h_item.xml").use {
            val row = it.view("list_layout_container")
            it.view("list_left_icon").set(
                "android:layout_width" to "24.0dp", "android:layout_height" to "24.0dp", "android:scaleType" to "fitCenter",
                "app:imageview_tint" to "@color/m3e_on_surface_variant",
            )
            (it.view("list_title").parentNode as Element).set("android:layout_marginTop" to "18.0dp", "android:layout_marginBottom" to "18.0dp")
            it.view("list_subtitle").set(
                "android:layout_gravity" to "center_vertical", "android:layout_marginTop" to "0.0dp", "android:layout_marginBottom" to "0.0dp",
            )
            it.view("list_checkmark").set("app:imageview_tint" to "@color/m3e_on_secondary_container")
            listOf("list_arrow_forward", "list_chevron_icon").forEach { icon -> it.view(icon).set("android:tint" to "@color/m3e_on_surface_variant") }
            it.card(row)
        }
        document("res/layout/action_sheet_header.xml").use {
            it.documentElement.set(
                "android:padding" to null, "android:paddingStart" to "22.0dp", "android:paddingEnd" to "22.0dp",
                "android:paddingTop" to "4.0dp", "android:paddingBottom" to "16.0dp",
            )
            it.view("chevron").set("android:background" to null, "app:tint" to "@color/m3e_on_surface_variant")
        }
        document("res/layout/item_player_action_sheet.xml").use { it.card(it.documentElement, start = 20, end = 24) }
        // The two buttons at the end of such a menu.
        document("res/layout/small_list_h_item_centered.xml").use {
            it.view("item_layout").set(
                "android:background" to "@drawable/m3e_button_tonal", "android:gravity" to "center", "android:minHeight" to "56.0dp",
            )
            it.view("list_left_icon").set("android:layout_marginEnd" to "8.0dp")
        }
        document("res/layout/action_sheet.xml").use {
            it.view("action_sheet_bottom_items").set(
                "android:paddingStart" to "20.0dp", "android:paddingEnd" to "20.0dp", "android:paddingTop" to "8.0dp", "android:paddingBottom" to "16.0dp",
            )
            it.view("action_sheet_bottom_shadow").set("android:alpha" to "0.0")
            it.view("action_sheet_bottom_right").set("android:layout_marginStart" to "8.0dp")
        }
        document("res/layout/ep_list_item_actionsheet.xml").use {
            val row = it.view("list_layout_container")
            row.set("android:paddingTop" to "18.0dp", "android:paddingBottom" to "18.0dp", "android:gravity" to "center_vertical")
            listOf("checkmark", "sort_direction").forEach { icon -> it.view(icon).set("android:tint" to "@color/m3e_on_secondary_container") }
            it.card(row)
        }
        document("res/layout/ep_list_item_actionsheet_title.xml").use {
            it.documentElement.set("android:background" to null)
            it.elements("View").last().set("android:visibility" to "invisible")
        }
        document("res/layout/cancel_all.xml").use {
            val label = it.documentElement.getElementsByTagName("*").item(0) as Element
            label.set(
                "android:background" to "@drawable/m3e_button_tonal", "android:duplicateParentState" to "true", "android:textColor" to "@color/m3e_on_secondary_container",
                "android:paddingStart" to "24.0dp", "android:paddingEnd" to "24.0dp", "android:paddingTop" to "10.0dp", "android:paddingBottom" to "10.0dp",
            )
        }
        // The description of an album or a playlist. On tablets it is a dialog.
        document("res/layout/collection_notes_dialog.xml").use {
            it.documentElement.set(
                "android:background" to "@drawable/m3e_sheet", "android:paddingTop" to "28.0dp", "android:paddingBottom" to "24.0dp",
                "android:paddingStart" to "24.0dp", "android:paddingEnd" to "24.0dp",
            )
            it.view("notes_text").set("android:textColor" to "@color/m3e_on_surface_variant", "android:paddingEnd" to "0.0dp")
        }

        // Menus that are windows of their own. The patch below gives them their background.
        document("res/layout/recycler_popup_window.xml").use { it.documentElement.set("android:background" to null) }
        document("res/layout/item_sort_submenu.xml").use { it.documentElement.set("android:layout_marginEnd" to null) }
        // The one in the player for the translation and the pronunciation of lyrics was black, with a line between both.
        document("res/layout/popup_menu_lyrics_translations.xml").use {
            it.view("translations_popup_menu").set("android:background" to "@drawable/m3e_menu", "android:paddingTop" to "8.0dp", "android:paddingBottom" to "8.0dp", "android:minWidth" to "200.0dp")
        }
        document("res/layout/menu_item_lyrics_translations.xml").use {
            it.view("lyrics_translations_menu_item").set(
                "android:textColor" to "@color/m3e_on_surface", "android:textSize" to "16.0sp", "android:drawableTint" to "@color/m3e_on_surface_variant", "android:gravity" to "center_vertical",
                "android:drawablePadding" to "12.0dp", "android:paddingHorizontal" to "16.0dp", "android:paddingVertical" to "12.0dp", "android:foreground" to "?android:attr/selectableItemBackground",
            )
        }
        get("res/drawable/bg_menu_item_lyrics_translations.xml", false).writeText("<shape $ANDROID android:shape=\"rectangle\"><solid android:color=\"#00000000\" /></shape>")
        // Tips.
        listOf("bubble_tip_standard", "bubble_tip_actionable").forEach { name ->
            document("res/layout/$name.xml").use {
                it.view("bubble_tip_card").set("app:cardCornerRadius" to "12.0dp")
                it.view("bubble_tip_subtitle").set("android:textColor" to "@color/m3e_on_surface_variant")
                it.view("bubble_tip_close").set("android:tint" to "@color/m3e_on_surface_variant", "app:tint" to "@color/m3e_on_surface_variant")
            }
        }
        document("res/layout/bubble_tip_empty.xml").use { it.view("bubble_tip_card").set("app:cardCornerRadius" to "12.0dp") }
        listOf("res/values/colors.xml", "res/values-night/colors.xml").forEach { file ->
            document(file).use { it.putValues("color", mapOf("tooltip_background_color" to "@color/m3e_dialog", "tooltip_classical_background_color" to "@color/m3e_dialog")) }
        }
        document("res/values/dimens.xml").use { it.setValues("dimen", mapOf("tooltip_shadow_elevation" to "3.0dp")) }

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
            listOf("AppPopupMenuStyle", "PopupMenuStyle").forEach {
                style(it, "android:popupBackground" to "@drawable/m3e_menu", "android:popupElevation" to "3.0dp", "android:dropDownVerticalOffset" to "4.0dp")
            }
            // Messages are as wide as the mini player, which they open above. Without the first one, the same space would be on all sides.
            style(
                "AppSnackBarStyle", "android:backgroundTint" to "@color/m3e_inverse_surface", "android:layout_margin" to "@null",
                "android:layout_marginStart" to "20.0dp", "android:layout_marginEnd" to "20.0dp", "android:layout_marginBottom" to "8.0dp",
            )
            style("NotesBottomSheetDialogTheme", "bottomSheetStyle" to "@style/NoShadowBottomSheet", "colorSurface" to "@android:color/transparent")
        }
    }
}

/** Menus, sheets with choices and messages that are made by code. */
internal val popupsPatch: Patch = bytecodePatch {
    dependsOn(popupLooksPatch, sheetPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ popupsPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun Instruction.number() = (this as? NarrowLiteralInstruction)?.narrowLiteral
        fun Instruction.first() = (this as? RegisterRangeInstruction)?.startRegister ?: (this as FiveRegisterInstruction).registerC
        val corners = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))

        // The menu behind the three dots: a box that the app draws itself, inside of the one from Google's library.
        val box = listOf("apple_material_bg_stroke", "corner_radius_xxl", "floating_view_elevation").map { resourceId(ResourceType.DIMEN, it).toInt() }
        fun Method.isBox() = name == "invoke" && parameterTypes.size == 3 && code().mapNotNull { it.number() }.containsAll(box)
        val boxClass = classDefByOrNull { type -> type.methods.any { it.isBox() } } ?: fail("menus")
        val draw = mutableClassDefBy(boxClass.type).methods.first { it.isBox() }
        val colorsAt = draw.code().indices.filter { draw.code()[it].opcode == Opcode.IGET_WIDE && draw.code()[it].field()!!.type == "J" }
        if (colorsAt.size != 2) fail("colors of menus")
        colorsAt.asReversed().forEachIndexed { at, index ->
            val color = (draw.code()[index] as TwoRegisterInstruction).registerA
            // The line around it is the last one.
            draw.addInstructions(
                index + 1,
                if (at == 0) "const-wide/16 v$color, 0x0"
                else "invoke-static {}, Lapp/m3e/extension/ComposeColors;->menu()J\nmove-result-wide v$color",
            )
        }
        fun Method.makesBox() = returnType == "V" && code().any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == boxClass.type }
        val menuClass = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.makesBox() } } ?: fail("place of menus")).type)
        fun corner(radius: Int) = """
            const/high16 v0, ${radius.toFloat().toRawBits()}
            move v1, v0
            move v2, v0
            move v3, v0
            const/4 v4, 0x0
            invoke-static/range { v0 .. v4 }, $corners
            move-result-object v0
        """
        menuClass.addStatic("m3eMenuShape", names.roundedShape, listOf(names.roundedShape), 6, "${corner(MENU_CORNER)}\nreturn-object v0")
        menuClass.methods.first { it.makesBox() }.let { menu ->
            val shapes = menu.code().indices.filter { menu.code()[it].opcode == Opcode.IGET_OBJECT && menu.code()[it].field()!!.type == names.roundedShape }
            if (shapes.isEmpty()) fail("shape of menus")
            shapes.asReversed().forEach {
                val shape = (menu.code()[it] as TwoRegisterInstruction).registerA
                menu.addInstructions(it + 1, "invoke-static/range { v$shape .. v$shape }, ${menuClass.type}->m3eMenuShape(${names.roundedShape})${names.roundedShape}\nmove-result-object v$shape")
            }
        }

        // item(text, on click, modifier, icon, enabled, colors, space inside, composer, changed), which is between 112 and 280dp wide.
        fun MethodReference.isItem() = returnType == "V" && types().let { it.size == 9 && it[2] == modifier && it[4] == "Z" && it[8] == "I" }
        fun Method.isItem() = parameters().let { it.size == 9 && it[2] == modifier && it[4] == "Z" && it[8] == "I" } &&
            code().mapNotNull { it.number() }.containsAll(listOf(112f.toRawBits(), 280f.toRawBits()))
        val itemClass = classDefByOrNull { type -> type.methods.any { it.isItem() } } ?: fail("items of menus")
        val item = itemClass.methods.first { it.isItem() }
        fun Method.usesItem() = code().any { it.call()?.let { call -> call.isItem() && call.definingClass == itemClass.type && call.name == item.name } == true }
        menuClass.addStatic(
            "m3eItem", modifier, listOf(modifier), 7,
            """
                const/high16 v0, ${4f.toRawBits()}
                const/4 v1, 0x0
                invoke-static { p0, v0, v1 }, ${names.padding(2)}
                move-result-object p0
                ${corner(MENU_CORNER - 4)}
                invoke-static { p0, v0 }, ${names.clip}
                move-result-object p0
                return-object p0
            """,
        )
        val users = mutableListOf<String>()
        classDefByOrNull { type -> if (type.type != itemClass.type && type.methods.any { it.usesItem() }) users += type.type; false }
        if (users.isEmpty()) fail("use of menu items")
        users.forEach { name ->
            mutableClassDefBy(name).methods.filter { it.usesItem() }.forEach { user ->
                val at = user.code().indexOfFirst { it.call()?.let { call -> call.isItem() && call.definingClass == itemClass.type && call.name == item.name } == true }
                val register = user.code()[at].first() + 2
                user.addInstructions(at, "invoke-static/range { v$register .. v$register }, ${menuClass.type}->m3eItem($modifier)$modifier\nmove-result-object v$register")
            }
        }

        // The rows of sheets with choices.
        val check = resourceId(ResourceType.DRAWABLE, "ic_actionsheet_check").toInt()
        // clickable(modifier, enabled, label, role, on click, missing)
        fun Instruction.isClick() = call()?.let { call ->
            call.returnType == modifier && call.types().let { it.size == 6 && it[0] == modifier && it[1] == "Z" && it[2] == "Ljava/lang/String;" && it[5] == "I" }
        } == true
        // icon(picture, description, modifier, color, composer, changed, missing)
        fun Instruction.isIcon() = call()?.let { call ->
            call.returnType == "V" && call.types().let { it.size == 7 && it[1] == "Ljava/lang/String;" && it[2] == modifier && it[3] == "J" && it[6] == "I" }
        } == true
        // text(text, modifier, color, ...)
        fun Instruction.isText() = call()?.let { call ->
            call.returnType == "V" && call.types().let { it.size > 15 && it[0] == "Ljava/lang/String;" && it[1] == modifier && it[2] == "J" }
        } == true
        fun Method.isChoice() = name == "invoke" && parameterTypes.size == 4 && code().let { code -> code.any { it.number() == check } && code.count { it.isClick() } == 1 }
        val choices = mutableListOf<String>()
        val lists = mutableListOf<Method>()
        // list(modifier, space around it, space between rows, ...), only for sheets
        fun Instruction.isList() = call()?.let { call ->
            call.returnType == "V" && call.types().let { it.size == 14 && it[0] == modifier && it[2] == "F" && it[3] == "J" && it[4] == "J" && it[5] == "F" && it[13] == "I" }
        } == true
        val space = 10f.toRawBits()
        classDefByOrNull { type ->
            if (type.methods.any { it.isChoice() }) choices += type.type
            type.methods.filterTo(lists) { method -> method.code().let { code -> code.count { it.isList() } == 1 && code.any { it.number() == space } } }
            false
        }
        if (choices.size < 4) fail("choices (${choices.size})")
        if (lists.size != 3) fail("lists of choices (${lists.size})")
        val rows = mutableClassDefBy(CHOICES)
        rows.interfaces.add(drawFunction)
        rows.addStatic(
            "m3eCard", modifier, listOf(modifier), 2,
            """
                invoke-static {}, $CHOICES->card()Ljava/lang/Object;
                move-result-object v0
                check-cast v0, $drawFunction
                invoke-static { p0, v0 }, $drawInstead
                move-result-object p0
                return-object p0
            """,
        )
        listOf("m3eInside" to 0f, "m3eTall" to 12f).forEach { (name, height) ->
            rows.addStatic(
                name, modifier, listOf(modifier), 3,
                """
                    const/high16 v0, ${16f.toRawBits()}
                    const v1, ${height.toRawBits()}
                    invoke-static { p0, v0, v1 }, ${names.padding(2)}
                    move-result-object p0
                    return-object p0
                """,
            )
        }
        choices.forEach { name ->
            val row = mutableClassDefBy(name).methods.first { it.isChoice() }
            val code = row.code()
            val click = code.indexOfFirst { it.isClick() }
            val mark = code.withIndex().first { (at, it) -> it.isIcon() && code.take(at).any { i -> i.number() == check } }.index
            val text = code.withIndex().first { (at, it) -> at > mark && it.isText() }.index
            val height = code.take(click).indexOfFirst { it.number() == 42f.toRawBits() }
            fun color(register: Int, use: String) = "invoke-static/range { v$register .. v${register + 1} }, $CHOICES->$use(J)V"
            row.addInstructions(text, color(code[text].first() + 2, "text"))
            row.addInstructions(mark, color(code[mark].first() + 3, "mark"))
            val made = (code[click + 1] as OneRegisterInstruction).registerA
            row.addInstructions(
                click + 2,
                "invoke-static/range { v$made .. v$made }, $CHOICES->${if (height == -1) "m3eTall" else "m3eInside"}($modifier)$modifier\nmove-result-object v$made",
            )
            val before = code[click].first()
            row.addInstructions(click, "invoke-static/range { v$before .. v$before }, $CHOICES->m3eCard($modifier)$modifier\nmove-result-object v$before")
            // As high as the rows of other lists, with the space between two cards.
            if (height != -1) row.replaceInstruction(height, "const/high16 v${(code[height] as OneRegisterInstruction).registerA}, ${58f.toRawBits()}")
            row.addInstructions(0, "invoke-static/range { p0 .. p2 }, $CHOICES->begin(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V")
        }
        lists.forEach { found ->
            val list = mutableClassDefBy(found.definingClass).methods.first { it.name == found.name && it.parameters() == found.parameters() }
            val at = list.code().indexOfFirst { it.isList() }
            list.addInstructions(at, "const/4 v${list.code()[at].first() + 2}, 0x0")
        }

        // Messages at the bottom of the screen.
        val bar = "Lcom/google/android/material/snackbar/BaseTransientBottomBar;"
        val message = mutableClassDefBy("Lcom/google/android/material/snackbar/Snackbar;")
        val view = classDefByOrNull { it.type == bar }!!.instanceFields.firstOrNull { it.type.startsWith(bar.dropLast(1) + "$") && it.type.let { type ->
            classDefByOrNull { layout -> layout.type == type }?.superclass == "Landroid/widget/FrameLayout;"
        } } ?: fail("messages")
        val show = message.methods.filter { it.returnType == "V" && it.parameterTypes.isEmpty() && it.code().any { i -> i.call()?.name == "getRecommendedTimeoutMillis" } }.singleOrNull() ?: fail("how messages are shown")
        if (show.implementation!!.registerCount < 2) fail("space for messages")
        show.addInstructions(
            0,
            "iget-object v0, p0, $bar->${view.name}:${view.type}\ninvoke-static { v0 }, $MESSAGES->show(Landroid/view/View;)V",
        )

        // A menu that is a window of its own, in the charts.
        val window = resourceId(ResourceType.LAYOUT, "recycler_popup_window").toInt()
        val background = "Landroid/widget/PopupWindow;->setBackgroundDrawable(Landroid/graphics/drawable/Drawable;)V"
        fun Method.isWindow() = code().let { code -> code.any { it.number() == window } && code.any { it.call()?.toString() == background } }
        mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isWindow() } } ?: fail("menu window")).type).methods.first { it.isWindow() }.let { open ->
            val at = open.code().indexOfFirst { it.call()?.toString() == background }
            val (owner, drawable) = (open.code()[at] as FiveRegisterInstruction).let { it.registerC to it.registerD }
            open.replaceInstruction(at, "invoke-static { v$owner, v$drawable }, $MESSAGES->menu(Landroid/widget/PopupWindow;Landroid/graphics/drawable/Drawable;)V")
        }

        // The line below the header of a song's menu, and the two buttons at its end.
        val sheet = mutableClassDefBy("Lcom/apple/android/music/common/actionsheet/ActionSheetDialogFragment;").methods.firstOrNull { it.name == "onCreateView" } ?: fail("song menu")
        val decoration = sheet.code().mapNotNull { it.call() }.firstOrNull { call ->
            call.definingClass == "Landroidx/recyclerview/widget/RecyclerView;" && call.types().singleOrNull()?.startsWith("Landroidx/recyclerview/widget/RecyclerView$") == true &&
                classDefByOrNull { it.type == call.types().single() }?.methods?.any { it.parameters().firstOrNull() == "Landroid/graphics/Canvas;" } == true
        } ?: fail("lines of the song menu")
        val line = sheet.code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }
            .firstOrNull { name -> classDefByOrNull { it.type == name }?.superclass == decoration.types().single() } ?: fail("line of the song menu")
        mutableClassDefBy(line).methods.filter { it.parameters().firstOrNull() == "Landroid/graphics/Canvas;" }.forEach { it.addInstructions(0, "return-void") }
        val paint = "Landroid/view/View;->setBackgroundColor(I)V"
        sheet.code().indices.filter { sheet.code()[it].call()?.toString() == paint }.forEach {
            val (button, color) = (sheet.code()[it] as FiveRegisterInstruction).let { call -> call.registerC to call.registerD }
            sheet.replaceInstruction(it, "invoke-static { v$button, v$color }, $MESSAGES->choose(Landroid/view/View;I)V")
        }
    }
}
