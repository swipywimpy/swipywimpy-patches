package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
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
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val PLAIN = "Lapp/m3e/extension/PlainButtons;"
private const val AREA = "Lapp/m3e/extension/SharpArea;"
private const val HOST = "Lapp/m3e/extension/ScrollHost;"
private const val OBJECT = "Ljava/lang/Object;"

/** Tells where a tab below the search field is. Not there if the top bar is turned off. */
internal var pinnedTab: String? = null

internal val topBarPatch: Patch = bytecodePatch {
    // This has the view around all pages, which sees when they scroll.
    dependsOn(playerPatch, composeStatePatch, composeButtonsPatch, stillButtonsPatch, searchMenuPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ topBarPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun Method.calls() = code().mapNotNull { it.call() }
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun find(what: String, matches: (ClassDef) -> Boolean) = classDefByOrNull(matches) ?: fail(what)
        fun List<Instruction>.at(what: String, from: Int = 0, matches: (Instruction) -> Boolean): Int =
            (from until size).firstOrNull { matches(this[it]) } ?: fail(what)

        // The app can hide the fade itself, but only does so on some pages.
        fun Method.isFade() = calls().any { it.name == "isTopGradientVisible" } &&
            calls().any { it.name == "getMusicContentContainerTopGradientOverlayColor" }
        val fade = mutableClassDefBy(find("fade") { type -> type.methods.any { it.isFade() } }.type).methods.first { it.isFade() }
        val fadeCode = fade.code()
        val visible = fadeCode.at("fade setting", fadeCode.at("fade") { it.call()?.name == "isTopGradientVisible" }) {
            it.call()?.let { c -> c.returnType == "Z" && c.types() == listOf(OBJECT, OBJECT) } == true
        }
        fade.replaceInstruction(visible + 1, "const/16 v${(fadeCode[visible + 1] as OneRegisterInstruction).registerA}, 0x0")

        // Pages that open over the tabs, like the settings, are not in the view around those, so each gets its own.
        val composeView = "Landroidx/compose/ui/platform/ComposeView;"
        fun Method.createsPage() = name == "onCreateView" && calls().any { it.definingClass == composeView && it.name == "setContent" } &&
            code().last().opcode == Opcode.RETURN_OBJECT
        val create = mutableClassDefBy(
            find("page") { type ->
                type.superclass == "Lcom/apple/android/music/common/BaseActivityFragment;" &&
                    type.methods.any { it.name == "PageContent" } && type.methods.any { it.createsPage() }
            }.type,
        ).methods.first { it.createsPage() }
        val end = create.code().lastIndex
        val page = (create.code()[end] as OneRegisterInstruction).registerA
        create.addInstructions(end, "invoke-static { v$page }, $HOST->wrap(Landroid/view/View;)Landroid/view/View;\nmove-result-object v$page")
        create.addInstructions(0, "invoke-static/range { p2 .. p2 }, $HOST->container(Landroid/view/ViewGroup;)V")

        val names = ComposeNames(this)
        val locals = find("local values") { it.type == "Landroidx/compose/ui/platform/AndroidCompositionLocals_androidKt;" }
        val viewDefault = find("local view") { type -> type.methods.any { "LocalView" in it.strings() } }.type
        val setup = locals.methods.first { it.name == "<clinit>" }.code()
        val localView = setup[setup.at("local view", setup.at("local view") { it.field()?.type == viewDefault }) { it.opcode == Opcode.SPUT_OBJECT }]
            .field()!!

        // The round button. Its circle is made of a blur, a tint, a shadow, a background and a border.
        val background = names.findStatic("background", names.modifier, listOf(names.modifier, "J", names.shape))
        fun Method.isButton() = returnType == "V" && parameters().size == 8 && parameters().first() == names.modifier &&
            calls().any { it.name == "getFloatingElementColorScheme" } && calls().any { it.toString() == background }
        val buttons = mutableClassDefBy(find("round button") { type -> type.methods.any { it.isButton() } }.type)
        val button = buttons.methods.first { it.isButton() }
        val code = button.code()

        val fill = code.at("circle") { it.call()?.toString() == background }
        val border = code.at("circle border", fill) { it.call()?.types() == listOf("F", "J", names.modifier, names.shape) }
        val shadow = (fill downTo 0).first { code[it].call()?.types() == listOf(names.modifier, "F", names.shape) }
        fun cast(what: String, matches: (String) -> Boolean) = code.at(what) {
            it.opcode == Opcode.CHECK_CAST && matches((it as ReferenceInstruction).reference.let { type -> (type as TypeReference).type })
        }
        val activity = cast("activity") { it == "Landroid/app/Activity;" }
        val casts = (activity until shadow).filter { code[it].opcode == Opcode.CHECK_CAST }
        // Activity, what to blur, and another kind of blur.
        val other = casts[2]
        val local = (activity downTo 0).first { code[it].call()?.let { c -> c.returnType == OBJECT && c.types().size == 1 } == true }
        val read = code[local].call()!!
        val scheme = code.at("button colors", code.at("button colors") { it.call()?.name == "getFloatingElementColorScheme" }) { it.opcode == Opcode.SGET_OBJECT && it.field()!!.let { f -> f.type == f.definingClass } }
        val schemeField = code[scheme].field()!!
        val look = (code[scheme] as OneRegisterInstruction).registerA
        // Pages with the colors of a cover give the buttons an object of their own.
        val propagate = mutableClassDefBy("Lcom/apple/android/music/viewmodel/FloatingElementsViewModel;").methods.first { it.name == "propagate" }
        val propagated = propagate.code()
        val created = propagated.at("colors of a page") { it.call()?.let { c -> c.name == "<init>" && c.definingClass == schemeField.type } == true }
        val colors = propagate.parameterTypes.single().toString()
        fun ofPage(type: String) = propagated.mapNotNull { it.call() }.first { it.definingClass == colors && it.returnType == type && it.types().isEmpty() }
        propagate.addInstructions(
            created + 1,
            """
                invoke-virtual { p1 }, ${ofPage("I")}
                move-result v1
                invoke-virtual { p1 }, ${ofPage("Z")}
                move-result v2
                invoke-static { v${(propagated[created] as FiveRegisterInstruction).registerC}, v1, v2 }, $PLAIN->page(${OBJECT}IZ)V
            """,
        )
        // Both ways of getting the colors meet at the next one, so this has to come after it.
        val start = code.at("button", scheme + 1) { it.opcode == Opcode.SGET_OBJECT } + 1

        // Collected first, because every insertion moves what comes after it.
        val edits = mutableListOf<Pair<Int, String>>()
        fun color(at: Int, register: Int, method: String = "color") {
            edits += at to """
                invoke-static/range { v$register .. v${register + 1} }, $PLAIN->$method(J)J
                move-result-wide v$register
            """
        }
        /** Lets the extension replace an object right after it was put into a register. */
        fun exchange(at: Int, method: String, type: String) {
            val register = (code[at] as OneRegisterInstruction).registerA
            edits += at + 1 to """
                invoke-static/range { v$register .. v$register }, $PLAIN->$method($OBJECT)$OBJECT
                move-result-object v$register
                check-cast v$register, $type
            """
        }
        fun FiveRegisterInstruction.last() = registerG
        color(border, (code[border] as FiveRegisterInstruction).registerD, "border")
        color(fill, (code[fill] as FiveRegisterInstruction).registerD)
        val size = (code[shadow] as FiveRegisterInstruction).registerD
        edits += shadow to "invoke-static { v$size }, $PLAIN->shadow(F)F\nmove-result v$size"
        listOf(activity to "activity", casts[1] to "target", other to "haze").forEach { (it, method) ->
            exchange(it, method, (code[it] as ReferenceInstruction).reference.toString())
        }
        // The shape and ripple of a Material icon button, instead of a circle that never changes.
        code.indices.filter { code[it].opcode == Opcode.SGET_OBJECT && code[it].field()!!.type == names.roundedShape }
            .forEach { exchange(it, "shape", names.roundedShape) }
        val sourceCast = code.at("touch source", border) {
            it.opcode == Opcode.CHECK_CAST && (it as ReferenceInstruction).reference.toString() == composeButtons.source
        }
        exchange(sourceCast, "source", composeButtons.source)
        val ripple = code.at("ripple", sourceCast) { it.call()?.types() == listOf("F", "I", "J", "Z") }
        edits += ripple to "const/4 v${(code[ripple] as FiveRegisterInstruction).registerD}, 0x7"
        val bordered = (code[border + 1] as OneRegisterInstruction).registerA
        edits += border + 2 to """
            invoke-static { v$bordered, v${(code[border] as FiveRegisterInstruction).last()} }, ${names.clip}
            move-result-object v$bordered
        """
        // Two ways to paint a circle over the blur, for pages with and without colors of their own. The fill has its color already.
        val paints = (other until shadow).filter { code[it].call()?.toString() == drawBehind }
        if (paints.size != 2) fail("colors over the blur")
        paints.forEach {
            button.replaceInstruction(it + 1, "move-object v${(code[it + 1] as OneRegisterInstruction).registerA}, v${(code[it] as FiveRegisterInstruction).registerC}")
            button.replaceInstruction(it, "nop")
        }
        edits.withIndex().sortedByDescending { it.value.first }.forEach { (_, edit) -> button.addInstructions(edit.first, edit.second) }

        // Which corners are at the start: top start, top end, bottom end and bottom start.
        val corners = listOf(1, 0, 0, 1)
        val interfaceCall = code[local].opcode == Opcode.INVOKE_INTERFACE
        buttons.addStatic(
            "m3eBegin", "V", listOf(read.definingClass), 7,
            """
                sget-object v0, $localView
                ${if (interfaceCall) "invoke-interface" else "invoke-virtual"} { p0, v0 }, $read
                move-result-object v0
                invoke-static { v0 }, $PLAIN->begin($OBJECT)V
                ${composeButtons.rememberSource("p0", "v0", "v1")}
                invoke-static { v0, p0 }, ${composeButtons.shape}
                move-result-object v1
                invoke-static { }, $PLAIN->isJoined()Z
                move-result v2
                if-eqz v2, :alone
                ${corners.withIndex().joinToString("\n") { (register, start) -> """
                    const/4 v${register + 2}, $start
                    invoke-static { v${register + 2} }, $PLAIN->corner(Z)$OBJECT
                    move-result-object v${register + 2}
                    check-cast v${register + 2}, ${composeButtons.corner}
                """ }}
                new-instance v1, ${names.roundedShape}
                invoke-direct { v1, v2, v3, v4, v5 }, ${composeButtons.newShape}
                :alone
                invoke-static { v1, v0 }, $PLAIN->morph($OBJECT$OBJECT)V
                return-void
            """,
        )
        button.addInstructions(
            start,
            """
                invoke-static/range { v$look .. v$look }, $PLAIN->scheme($OBJECT)V
                invoke-static { v${(code[local] as FiveRegisterInstruction).registerC} }, ${buttons.type}->m3eBegin(${read.definingClass})V
            """,
        )

        // The color of the icon, which can be missing.
        val colorBox = button.parameterTypes[3].toString()
        val colorValue = (classDefByOrNull { it.type == colorBox } ?: fail("color")).fields.single { it.type == "J" && !AccessFlags.STATIC.isSet(it.accessFlags) }
        buttons.addStatic(
            "m3eContent", "V", listOf(colorBox), 3,
            """
                const-wide/16 v0, 0x0
                if-eqz p0, :none
                iget-wide v0, p0, $colorBox->${colorValue.name}:J
                :none
                invoke-static { v0, v1 }, $PLAIN->content(J)V
                return-void
            """,
        )

        // Buttons beside each other are joined. How is kept in the space around them, because Compose already compares that.
        val padding = find("space around buttons") { type -> type.methods.any { m -> m.strings().any { it.startsWith("PaddingValues(start=") } } }
        val sides = padding.methods.first { it.name == "<init>" && it.parameters() == List(4) { "F" } }.code()
            .filter { it.opcode == Opcode.IPUT }.map { it.field()!! }
        if (sides.size != 4) fail("sides of the space around buttons")
        val spaces = button.parameterTypes[1].toString()
        buttons.addStatic(
            "m3eSpace", "V", listOf(spaces), 4,
            """
                const/4 v0, 0x0
                const/4 v1, 0x0
                instance-of v2, p0, ${padding.type}
                if-eqz v2, :none
                check-cast p0, ${padding.type}
                iget v0, p0, ${sides[0]}
                iget v1, p0, ${sides[2]}
                :none
                invoke-static { v0, v1 }, $PLAIN->space(FF)V
                return-void
            """,
        )
        buttons.addStatic(
            "m3eJoin", padding.type, listOf(padding.type, "I"), 7,
            """
                iget v0, p0, ${sides[0]}
                iget v1, p0, ${sides[1]}
                iget v2, p0, ${sides[2]}
                iget v3, p0, ${sides[3]}
                invoke-static { v0, p1 }, $PLAIN->start(FI)F
                move-result v0
                invoke-static { v2, p1 }, $PLAIN->end(FI)F
                move-result v2
                new-instance v4, ${padding.type}
                invoke-direct { v4, v0, v1, v2, v3 }, ${padding.type}-><init>(FFFF)V
                return-object v4
            """,
        )
        button.addInstructions(
            0,
            """
                invoke-static/range { p4 .. p4 }, ${buttons.type}->m3eContent($colorBox)V
                invoke-static/range { p2 .. p2 }, ${buttons.type}->m3eSpace($spaces)V
            """,
        )

        // The actions of a page: a button for each item of a list, and one for the menu if there is one.
        fun Method.makes() = code().indices.filter { code()[it].call()?.let { c -> c.name == "<init>" && c.definingClass == padding.type } == true }
        fun Instruction.isButton() = call()?.let { it.definingClass == buttons.type && it.returnType == "V" && it.types().size > 2 && it.types()[1] == spaces } == true
        fun Method.isRow() = name == "invoke" && makes().size == 2 && code().count { it.isButton() } == 2
        val row = mutableClassDefBy(find("row of buttons") { type -> type.methods.any { it.isRow() } }.type).methods.first { it.isRow() }
        val rowCode = row.code()
        val (each, menu) = row.makes()
        fun made(at: Int) = (rowCode[at] as FiveRegisterInstruction).registerC
        val list = rowCode.first { it.opcode == Opcode.IGET_OBJECT && it.field()!!.type == "Ljava/util/List;" }
        val click = rowCode.withIndex().last { (at, it) -> at < menu && it.opcode == Opcode.IGET_OBJECT && it.field()!!.definingClass == row.definingClass }
        val self = (list as TwoRegisterInstruction).registerB
        val item = rowCode.first { it.opcode == Opcode.CHECK_CAST && (it as ReferenceInstruction).reference.toString().let { t -> t.startsWith(buttons.type.dropLast(1) + "$") } }
            .let { (it as OneRegisterInstruction).registerA }
        // The number of the button is counted up from its register, which is copied before.
        val count = rowCode.at("number of the button") { it.opcode == Opcode.ADD_INT_LIT8 }
        val number = (rowCode[count] as TwoRegisterInstruction).registerB
        val kept = rowCode.subList(count, each).first { (it.opcode == Opcode.MOVE || it.opcode == Opcode.MOVE_FROM16) && (it as TwoRegisterInstruction).registerB == number }
            .let { (it as TwoRegisterInstruction).registerA }
        buttons.addStatic(
            "m3ePlace", padding.type, listOf(OBJECT, padding.type, "I"), 5,
            """
                check-cast p0, ${row.definingClass}
                iget-object v0, p0, ${list.field()}
                iget-object v1, p0, ${click.value.field()}
                invoke-static { v0, v1, p2 }, $PLAIN->place(Ljava/util/List;${OBJECT}I)I
                move-result v0
                invoke-static { p1, v0 }, ${buttons.type}->m3eJoin(${padding.type}I)${padding.type}
                move-result-object v0
                return-object v0
            """,
        )
        buttons.addStatic(
            "m3eMenu", padding.type, listOf(OBJECT, padding.type), 3,
            """
                const/4 v0, -0x1
                invoke-static { p0, p1, v0 }, ${buttons.type}->m3ePlace($OBJECT${padding.type}I)${padding.type}
                move-result-object v0
                return-object v0
            """,
        )
        // The register of an item is not needed after the last one. The row itself is, for the menu.
        row.addInstructions(
            menu + 1,
            "invoke-static { v$item, v${made(menu)} }, ${buttons.type}->m3eMenu($OBJECT${padding.type})${padding.type}\nmove-result-object v${made(menu)}",
        )
        row.addInstructions(click.index + 1, "move-object v$item, v$self")
        row.addInstructions(
            each + 1,
            "invoke-static { v$self, v${made(each)}, v$kept }, ${buttons.type}->m3ePlace($OBJECT${padding.type}I)${padding.type}\nmove-result-object v${made(each)}",
        )

        // Tells where the buttons are, because the page is blurred around them. The app asks for the place of its buttons as well.
        val placed = rowCode.firstNotNullOfOrNull { it.call()?.takeIf { c -> it.opcode == Opcode.INVOKE_STATIC && c.returnType == names.modifier && c.types().let { t -> t.size == 2 && t[0] == names.modifier && t[1].startsWith("L") } } }
            ?: fail("place of buttons")
        val listener = placed.types()[1]
        val watcher = rowCode.filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }
            .mapNotNull { name -> classDefByOrNull { it.type == name } }.firstOrNull { listener in it.interfaces } ?: fail("listener for the place of buttons")
        val coordinates = watcher.methods.first { it.name == "invoke" && it.parameterTypes.size == 1 }.calls().filter { it.parameterTypes.size < 2 && it.definingClass.startsWith("L") }
        fun asks(what: String, type: String, parameters: List<String>) = coordinates.firstOrNull { it.returnType == type && it.types() == parameters } ?: fail(what)
        val (attached, position, extent) = listOf(asks("whether a button is there", "Z", emptyList()), asks("place of a button", "J", listOf("J")), asks("size of a button", "J", emptyList()))
        mutableClassDefBy(AREA).interfaces.add(listener)
        mutableClassDefBy("Lapp/m3e/extension/ComposeState;").methods.let { state ->
            fun fill(name: String, call: MethodReference, before: String, arguments: String, result: String, end: String) = state.first { it.name == name }.addInstructions(
                0,
                """
                    $before
                    check-cast p0, ${call.definingClass}
                    invoke-interface { $arguments }, $call
                    move-result$result v0
                    return$end v0
                """,
            )
            fill("isAttached", attached, "", "p0", "", "")
            fill("position", position, "const-wide/16 v0, 0x0", "p0, v0, v1", "-wide", "-wide")
            fill("size", extent, "", "p0", "-wide", "-wide")
        }
        buttons.addStatic(
            "m3eWatched", names.modifier, listOf(names.modifier, OBJECT), 3,
            """
                invoke-static { p1 }, $AREA->of($OBJECT)$OBJECT
                move-result-object v0
                check-cast v0, $listener
                invoke-static { p0, v0 }, $placed
                move-result-object v0
                return-object v0
            """,
        )
        val then = classDefBy(names.modifier).methods.single { it.parameters() == listOf(names.modifier) && it.returnType == names.modifier }.name
        buttons.addStatic(
            "m3eThen", names.modifier, listOf(names.modifier, names.modifier), 4,
            """
                invoke-static { }, $PLAIN->screen()$OBJECT
                move-result-object v0
                invoke-static { p1, v0 }, ${buttons.type}->m3eWatched(${names.modifier}$OBJECT)${names.modifier}
                move-result-object v0
                invoke-interface { p0, v0 }, ${names.modifier}->$then(${names.modifier})${names.modifier}
                move-result-object v0
                return-object v0
            """,
        )
        // The size of the button is what it was asked to be, after the space around it.
        val asked = button.implementation!!.registerCount - button.parameterTypes.size
        val own = (button.code().first { it.opcode == Opcode.MOVE_OBJECT_FROM16 && (it as TwoRegisterInstruction).registerB == asked } as TwoRegisterInstruction).registerA
        val joined = button.code().indexOfFirst { it.opcode == Opcode.INVOKE_INTERFACE && it.call()!!.let { c -> c.name == then && c.definingClass == names.modifier } && (it as FiveRegisterInstruction).registerD == own }
        if (joined == -1) fail("size of the round button")
        button.replaceInstruction(
            joined,
            "invoke-static { v${(button.code()[joined] as FiveRegisterInstruction).registerC}, v$own }, ${buttons.type}->m3eThen(${names.modifier}${names.modifier})${names.modifier}",
        )

        // The bar of the other pages, with the size and place of the buttons in the Library: 40dp, 20dp from the sides and 4dp lower.
        val sizeField = (menu until rowCode.size).firstNotNullOf { at -> rowCode[at].takeIf { it.opcode == Opcode.IGET && it.field()!!.type == "F" }?.field() }
        fun Method.isSized() = name == "invoke" && code().any { it.field()?.toString() == sizeField.toString() } && code().any { it.isButton() }
        fun Method.isBack() = isSized() && makes().size == 1 && code().none { it.opcode == Opcode.IGET_OBJECT && it.field()!!.type == "Ljava/util/List;" }
        fun Method.isMenu() = isSized() && makes().size == 1 && !isBack()
        fun invokes(what: String, matches: Method.() -> Boolean): MutableMethod {
            val found = mutableListOf<String>()
            classDefByOrNull { type -> if (type.methods.any { it.matches() }) found += type.type; false }
            if (found.size != 1) fail("$what ($found)")
            return mutableClassDefBy(found.single()).methods.first { it.matches() }
        }
        val back = invokes("back button") { isBack() }
        val menuOnly = invokes("row with only a menu") { isMenu() }
        listOf(back to 4, menuOnly to 8).forEach { (method, side) ->
            val at = method.makes().single()
            val make = method.code()[at] as FiveRegisterInstruction
            // The number for the space is not needed after this, but the size can be in the same register.
            method.addInstructions(
                at + 1,
                """
                    const/16 v${make.registerD}, $side
                    invoke-static { v${make.registerC}, v${make.registerD} }, ${buttons.type}->m3eJoin(${padding.type}I)${padding.type}
                    move-result-object v${make.registerC}
                """,
            )
        }
        listOf(row, back, menuOnly).forEach { method ->
            method.code().withIndex().filter { (_, it) -> it.field()?.toString() == sizeField.toString() }.reversed().forEach { (at, it) ->
                method.addInstructions(at + 1, "const/high16 v${(it as TwoRegisterInstruction).registerA}, 0x42200000")
            }
        }
        // bar(title, modifier, back, actions, height, insets, colors, composer, state, which parameters are not given)
        fun MethodReference.isBar() = returnType == "V" && types().let {
            it.size == 10 && it[1] == names.modifier && it[4] == "F" && it[8] == "I" && it[9] == "I" && it[0] == it[2]
        }
        val bars = invokes("bar with buttons") { name == "invoke" && code().any { it.call()?.isBar() == true } && code().any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == back.definingClass } }
        val at = bars.code().indexOfFirst { it.call()?.isBar() == true }
        val first = (bars.code()[at] as RegisterRangeInstruction).startRegister
        val missing = first + 9
        val given = bars.code().take(at).last { it is NarrowLiteralInstruction && (it as OneRegisterInstruction).registerA == missing } as NarrowLiteralInstruction
        if (given.narrowLiteral and 2 == 0) fail("place of the bar")
        val empty = classDefByOrNull { type ->
            type.interfaces == listOf(names.modifier) && type.staticFields.singleOrNull()?.type == type.type &&
                type.methods.any { it.parameters() == listOf(names.modifier) && it.returnType == names.modifier } && type.instanceFields.none()
        } ?: fail("empty modifier")
        buttons.addStatic(
            "m3eLower", names.modifier, emptyList(), 3,
            """
                sget-object v0, ${empty.type}->${empty.staticFields.single().name}:${empty.type}
                const/4 v1, 0x0
                const/high16 v2, 0x40800000
                invoke-static { v0, v1, v2 }, ${names.offset}
                move-result-object v0
                return-object v0
            """,
        )
        bars.addInstructions(
            at,
            """
                invoke-static { }, ${buttons.type}->m3eLower()${names.modifier}
                move-result-object v${first + 1}
                const/16 v$missing, ${given.narrowLiteral and 2.inv()}
            """,
        )

        // The Library has its own: a button to make a playlist, and the menu.
        fun Method.isLibrary() = definingClass.startsWith("Lcom/apple/android/music/library") && code().any { it.isButton() } &&
            parameters().firstOrNull() == "Ljava/util/List;"
        fun MethodReference.isSpace() = returnType == padding.type && types() == listOf("F", "F", "F", "F", "I")
        val library = mutableClassDefBy(find("buttons of the library") { type -> type.methods.any { it.isLibrary() } }.type).methods.first { it.isLibrary() }
        val made = library.code().let { all -> all.indices.filter { all[it].call()?.isSpace() == true } }
        if (made.size != 2) fail("space around the buttons of the library")
        made.withIndex().reversed().forEach { (index, at) ->
            val result = (library.code()[at + 1] as OneRegisterInstruction).registerA
            library.addInstructions(
                at + 2,
                """
                    invoke-static { v$result }, ${buttons.type}->m3eLibrary$index(${padding.type})${padding.type}
                    move-result-object v$result
                """,
            )
        }
        repeat(2) { index ->
            buttons.addStatic(
                "m3eLibrary$index", padding.type, listOf(padding.type), 2,
                """
                    const/4 v0, $index
                    invoke-static { v0 }, $PLAIN->library(I)I
                    move-result v0
                    invoke-static { p0, v0 }, ${buttons.type}->m3eJoin(${padding.type}I)${padding.type}
                    move-result-object v0
                    return-object v0
                """,
            )
        }

        // The search field lies on a blurred copy of the page too, but its own color covers that. The field is told apart by the
        // request for the keyboard and by its blur.
        val haze = (code[other] as ReferenceInstruction).reference.toString()
        fun Method.isSearchField() = returnType == "V" && AccessFlags.STATIC.isSet(accessFlags) && parameters().size == 12 &&
            parameters().subList(1, 4) == listOf("Ljava/lang/String;", "Z", "Z") && parameters()[4] == schemeField.type &&
            code().any { it.opcode == Opcode.CHECK_CAST && (it as ReferenceInstruction).reference.toString() == haze }
        val field = mutableClassDefBy(find("search field") { type -> type.methods.any { it.isSearchField() } }.type).methods.first { it.isSearchField() }
        val fieldCode = field.code()
        val container = code.take(fill).last { it.opcode == Opcode.IGET_WIDE }.field()!!
        // One color for the page with the categories, and one for the page with the results.
        val normal = fieldCode.at("color of the search field") { it.opcode == Opcode.IGET_WIDE && it.field().toString() == container.toString() }
        val moved = fieldCode.at("color of the search field", normal) { it.opcode == Opcode.MOVE_WIDE_FROM16 }
        val color = (fieldCode[moved] as TwoRegisterInstruction).registerA
        val both = fieldCode.indices.filter { it <= moved && fieldCode[it].opcode == Opcode.MOVE_WIDE_FROM16 && (fieldCode[it] as TwoRegisterInstruction).registerA == color }
        if (both.size != 2) fail("colors of the search field")
        buttons.addStatic(
            "m3eField", names.modifier, listOf(names.modifier, read.definingClass), 4,
            """
                sget-object v0, $localView
                ${if (interfaceCall) "invoke-interface" else "invoke-virtual"} { p1, v0 }, $read
                move-result-object v0
                invoke-static { p0, v0 }, ${buttons.type}->m3eWatched(${names.modifier}$OBJECT)${names.modifier}
                move-result-object v0
                return-object v0
            """,
        )
        // The tabs below it, by what happens on a click.
        buttons.addStatic(
            "m3ePinned", names.modifier, listOf(names.modifier, OBJECT, OBJECT), 4,
            """
                check-cast p1, ${read.definingClass}
                sget-object v0, $localView
                ${if (interfaceCall) "invoke-interface" else "invoke-virtual"} { p1, v0 }, $read
                move-result-object v0
                invoke-static { v0, p2 }, $AREA->limit($OBJECT$OBJECT)$OBJECT
                move-result-object v0
                check-cast v0, $listener
                invoke-static { p0, v0 }, $placed
                move-result-object v0
                return-object v0
            """,
        )
        pinnedTab = "${buttons.type}->m3ePinned(${names.modifier}$OBJECT$OBJECT)${names.modifier}"
        val shaped = fieldCode.at("shape of the search field") { it.call()?.toString() == names.clip }
        val reads = fieldCode.first { it.call()?.toString() == read.toString() } as FiveRegisterInstruction
        val outside = (fieldCode[shaped] as FiveRegisterInstruction).registerC
        if (shaped < both.max()) fail("order of the search field")
        field.addInstructions(shaped, "invoke-static { v$outside, v${reads.registerC} }, ${buttons.type}->m3eField(${names.modifier}${read.definingClass})${names.modifier}\nmove-result-object v$outside")
        both.reversed().forEach {
            field.addInstructions(it + 1, "invoke-static/range { v$color .. v${color + 1} }, $PLAIN->search(J)J\nmove-result-wide v$color")
        }
    }
}
