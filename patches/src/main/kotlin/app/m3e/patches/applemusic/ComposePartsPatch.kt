package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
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

/** Parts that come from Google's library for Jetpack Compose, or that Apple made in its place. */
internal val composePartsPatch: Patch = bytecodePatch {
    dependsOn(sheetPatch, pageColorsPatch, pinsCardPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ composePartsPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun Instruction.literal() = (this as? NarrowLiteralInstruction)?.narrowLiteral
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun Method.isStatic() = AccessFlags.STATIC.isSet(accessFlags)
        val names = ComposeNames(this)
        val modifier = names.modifier
        /** Puts one of our colors into a pair of registers. */
        fun color(register: Int, name: String) =
            "const-string v$register, \"$name\"\ninvoke-static/range { v$register .. v$register }, Lapp/m3e/extension/M3E;->composeColor(Ljava/lang/String;)J\nmove-result-wide v$register"
        fun find(what: String, matches: Method.() -> Boolean): MutableMethod =
            mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.matches() } } ?: fail(what)).type).methods.first { it.matches() }

        // The same for lists that are made with Jetpack Compose: a function with whether it loads, how far it is pulled, and two colors.
        fun Method.isPull() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 7 && it[0] == "Z" && it[2] == modifier && it[3] == "J" && it[4] == "J" && it[6] == "I"
        }
        val pulls = classDefByOrNull { type -> type.methods.count { it.isPull() } == 1 } ?: fail("pull-down circle")
        val circle = mutableClassDefBy(pulls.type).methods.single { it.isPull() }
        val state = circle.parameters()[1]
        val content = circle.code().indexOfFirst { it.opcode == Opcode.INVOKE_DIRECT && it.call()?.types() == listOf("J", state) }
        val fill = circle.code().indexOfFirst { it.opcode == Opcode.INVOKE_STATIC && it.call()?.let { call -> call.returnType == modifier && call.types().let { all -> all.size == 3 && all[0] == modifier && all[1] == "J" } } == true }
        if (content == -1 || fill == -1 || fill > content) fail("colors of the pull-down circle")
        val inside = circle.code()[content].call()!!.definingClass
        circle.addInstructions(content, color((circle.code()[content] as FiveRegisterInstruction).registerD, "m3e_on_primary_container"))
        circle.addInstructions(fill, color((circle.code()[fill] as FiveRegisterInstruction).registerD, "m3e_primary_container"))
        // Both pictures inside of it are as large as in the other lists.
        mutableClassDefBy(inside).methods.first { it.name == "invoke" }.let { show ->
            fun sizes() = show.code().withIndex().filter { (_, it) -> it.call()?.let { call -> call.returnType == modifier && call.types() == listOf(modifier, "F") } == true }
            val last = sizes().last().value.call()!!.name
            sizes().filter { it.value.call()!!.name == last }.reversed().forEach { (at, it) -> show.addInstructions(at, "const v${(it as FiveRegisterInstruction).registerD}, 0x42040000") }
        }
        val arrow = pulls.methods.flatMap { it.code() }.mapNotNull { it.call() }
            .firstOrNull { it.name == "<init>" && it.types().let { all -> all.size == 4 && all[0] == state && all[2] == "J" } }?.definingClass ?: fail("arrow of the pull-down circle")
        mutableClassDefBy(arrow).methods.first { it.name == "invoke" }.let { draw ->
            val code = draw.code()
            val done = code.indexOfFirst { it.opcode == Opcode.DIV_FLOAT_2ADDR }
            val paint = code.firstOrNull { it.opcode == Opcode.IGET_WIDE } as? TwoRegisterInstruction ?: fail("color of the arrow")
            val scope = code.firstOrNull { it.opcode == Opcode.CHECK_CAST } as? OneRegisterInstruction ?: fail("canvas of the arrow")
            val first = scope.registerA
            draw.addInstructions(
                done + 1,
                """
                    invoke-static { v$first, v${paint.registerA}, v${paint.registerA + 1}, v${(code[done] as TwoRegisterInstruction).registerA} }, Lapp/m3e/extension/LoadingShape;->composePulled(Ljava/lang/Object;JF)V
                    sget-object v$first, Lkotlin/Unit;->a:Lkotlin/Unit;
                    return-object v$first
                """,
            )
        }

        // The colors of everything that comes from Google's library for Jetpack Compose. The app leaves most of them as they are.
        val scheme = classDefByOrNull { type -> type.methods.any { method -> method.name == "toString" && method.strings().any { it.startsWith("ColorScheme(primary=") } } } ?: fail("color scheme")
        val create = mutableClassDefBy(scheme.type).methods.firstOrNull { it.name == "<init>" && it.parameters().let { all -> all.size > 30 && all.all { type -> type == "J" } } } ?: fail("colors of the scheme")
        val after = create.code().indexOfFirst { it.opcode == Opcode.INVOKE_DIRECT || it.opcode == Opcode.INVOKE_DIRECT_RANGE } + 1
        create.addInstructions(
            after,
            create.parameters().indices.joinToString("\n") {
                "invoke-static/range { p${1 + 2 * it} .. p${2 + 2 * it} }, Lapp/m3e/extension/ComposeColors;->scheme(J)J\nmove-result-wide p${1 + 2 * it}"
            },
        )

        // Older versions of Material mixed some of the main color into a surface that lies above another one. Now these have colors of their own.
        val roles = scheme.methods.first { method -> method.name == "toString" }.strings().map { it.substringAfter('(').trim(',', ' ', '=') }.filter { it.isNotEmpty() && it != ")" }
        if (roles.size != create.parameters().size || roles.first() != "primary") fail("names of the scheme's colors")
        fun role(name: String) = (1 + 2 * roles.indexOf(name).also { if (it == -1) fail("color $name") }).let { "p$it" }
        create.addInstructions(after + 2 * roles.size, "move-wide/from16 ${role("surfaceTint")}, ${role("surface")}")

        // Every screen gets one of two sets from the theme of the app, the light one being the first. Apple chose some of their colors,
        // and these are left out here, so that none of Google's parts has a color that does not go with the others.
        val set = scheme.type
        fun Method.sets() = code().withIndex().filter { (_, it) -> it.opcode == Opcode.SGET_OBJECT && it.field()?.type == set }
        fun Method.isTheme() = name != "<clinit>" && AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && sets().size == 2
        val theme = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isTheme() } } ?: fail("theme")).type).methods.first { it.isTheme() }
        val sets = theme.sets()
        val makers = sets.map { (_, read) ->
            val holder = classDefBy(read.field()!!.definingClass)
            holder.methods.first { it.name == "<clinit>" }.code().mapNotNull { it.call() }.firstOrNull { it.returnType == set && it.types() == List(15) { "J" } + "I" } ?: fail("maker of colors")
        }
        val own = mutableClassDefBy("Lapp/m3e/extension/ComposeScheme;")
        // Fifteen colors, and a number in which each bit stands for one that is left out. The dark set of this app cannot do without
        // four of them: the three main colors, and the one on the background. Google's own are given for these.
        val needed = listOf(0 to 0, 4 to 5, 8 to 9, 13 to 14)
        val rest = needed.fold(-1) { bits, (_, bit) -> bits and (1 shl bit).inv() }
        listOf("light" to listOf(0xFF6750A4, 0xFF625B71, 0xFF7D5260, 0xFF1D1B20), "dark" to listOf(0xFFD0BCFF, 0xFFCCC2DC, 0xFFEFB8C8, 0xFFE6E0E9)).forEachIndexed { index, (name, main) ->
            val given = needed.map { it.first }.zip(main).toMap()
            mutableClassDefBy(set).addStatic(
                "m3e_$name", set, emptyList(), 31,
                (0 until 15).joinToString("\n") { "const-wide v${2 * it}, ${(given[it] ?: 0L) shl 32}L" } + "\nconst v30, $rest\ninvoke-static/range { v0 .. v30 }, ${makers[index]}\nmove-result-object v0\nreturn-object v0",
            )
            own.methods.first { it.name == name && it.returnType == "Ljava/lang/Object;" }.addInstructions(0, "invoke-static { }, $set->m3e_$name()$set\nmove-result-object v0\nreturn-object v0")
        }
        sets.withIndex().reversed().forEach { (index, read) ->
            val register = (read.value as OneRegisterInstruction).registerA
            theme.replaceInstruction(read.index, "const/16 v$register, 0x$index")
            theme.addInstructions(
                read.index + 1,
                "invoke-static/range { v$register .. v$register }, Lapp/m3e/extension/ComposeScheme;->get(Z)Ljava/lang/Object;\nmove-result-object v$register\ncheck-cast v$register, $set",
            )
        }

        // The springs of Google's parts: those of Material 3 Expressive bounce a bit more than the standard ones.
        val springs = classDefByOrNull { type ->
            type.methods.any { method -> method.name == "<clinit>" && method.code().filterIsInstance<NarrowLiteralInstruction>().map { it.narrowLiteral }.containsAll(listOf(0.9f, 700f, 1400f, 300f, 3800f).map(Float::toRawBits)) }
        } ?: fail("springs")
        mutableClassDefBy(springs.type).methods.first { it.name == "<clinit>" }.let { make ->
            val calls = make.code().withIndex().filter { (_, it) -> it.call()?.types()?.take(2) == listOf("F", "F") }
            if (calls.size != 6) fail("values of springs")
            // How much it bounces and how fast it is: normal, fast and slow. The other three are for colors, and are the same.
            listOf(0.8f to 380f, 0.6f to 800f, 0.8f to 200f).withIndex().reversed().forEach { (index, spring) ->
                val (at, call) = calls[index]
                call as FiveRegisterInstruction
                make.addInstructions(at, "const v${call.registerC}, ${spring.first.toRawBits()}\nconst v${call.registerD}, ${spring.second.toRawBits()}")
            }
        }

        // Titles, texts and buttons of the app's own dialogs: as large as Material wants them.
        fun Instruction.style() = field()?.takeIf { opcode == Opcode.IGET_OBJECT && classDefByOrNull(it.type)?.methods?.any { method -> method.name == "<init>" && method.parameters() == listOf("J", "I", "I", "J") } == true }?.type
        fun Method.isText(vararg rest: String) = isStatic() && returnType == "V" && parameters().let { it.size == 3 + rest.size + 1 && it[0] == modifier && it[1] == "Ljava/lang/String;" && it.drop(3).filter { type -> type.length == 1 } == rest.toList() } && code().any { it.style() != null }
        val title = find("titles of dialogs") { isText("J", "I") && parameters()[3] == "J" }
        val text = find("texts of dialogs") { isText("J", "I", "I", "I") && parameters()[3] == "J" }
        val button = find("buttons of dialogs") { isStatic() && returnType == "V" && parameters().let { it.size == 8 && it[0] == "Ljava/lang/String;" && it[2] == modifier && it[3] == "J" && it[4] == title.parameters()[2] && it[6] == "I" && it[7] == "I" } && code().any { it.style() != null } }
        val style = title.code().firstNotNullOf { it.style() }
        val confirm = find("button of a form") {
            isStatic() && returnType == "V" && parameters().let { it.size == 7 && it.take(3) == listOf("Ljava/lang/String;", "Z", "I") && it.takeLast(2) == listOf("I", "I") } &&
                code().any { it.literal() == resourceId(ResourceType.DIMEN, "settings_list_item_vertical_padding").toInt() } && code().any { it.call()?.toString() == names.clip }
        }
        val sp = classDefByOrNull { type -> type.methods.any { method -> method.code().count { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == style } > 10 } }
            ?.methods?.flatMap { it.code() }?.firstNotNullOfOrNull { i -> i.call()?.takeIf { it.returnType == "J" && it.types() == listOf("I") } } ?: fail("sizes of text")
        listOf(Triple(title, "regular", 24 to 32), Triple(text, "regular", 14 to 20), Triple(button, "medium", 14 to 20), Triple(confirm, "medium", 16 to 24)).forEachIndexed { index, (part, font, size) ->
            val at = part.code().indexOfFirst { it.opcode == Opcode.INVOKE_VIRTUAL && it.call()?.let { call -> call.definingClass == style && call.returnType == title.parameters()[2] } == true }
            if (at == -1) fail("style of dialogs")
            val made = part.code()[at].call()!!
            own.addStatic(
                "style$index", made.returnType, made.types(), 8,
                """
                    const/16 v0, 0x${size.first.toString(16)}
                    invoke-static { v0 }, $sp
                    move-result-wide v1
                    const/16 v0, 0x${size.second.toString(16)}
                    invoke-static { v0 }, $sp
                    move-result-wide v5
                    new-instance v0, $style
                    const v3, ${resourceId(ResourceType.FONT, font).toInt()}
                    const/16 v4, 0x14
                    invoke-direct/range { v0 .. v6 }, $style-><init>(JIIJ)V
                    invoke-virtual { v0, p0 }, $made
                    move-result-object v0
                    return-object v0
                """,
            )
            val composer = (part.code()[at] as FiveRegisterInstruction).registerD
            val result = (part.code()[at + 1] as OneRegisterInstruction).registerA
            part.addInstructions(at + 2, "invoke-static/range { v$composer .. v$composer }, Lapp/m3e/extension/ComposeScheme;->style$index(${made.types().single()})${made.returnType}\nmove-result-object v$result")
        }

        // The handle on top of the app's own sheets is as large as in Material, and as far from the edge as on the other ones.
        val apple = classDefByOrNull { type -> type.methods.any { method -> method.strings().any { it.startsWith("AppleColors(systemBlack=") } } }?.type ?: fail("colors of handles")
        text.code().withIndex().filter { (_, it) -> it.opcode == Opcode.IGET_WIDE && it.field()?.definingClass == apple }.reversed()
            .forEach { (at, it) -> text.addInstructions(at + 1, color((it as TwoRegisterInstruction).registerA, "m3e_on_surface_variant")) }
        val handle = find("handle") { isStatic() && returnType == "V" && parameters().let { it.size == 5 && it.take(3) == listOf("I", "I", "J") && it[4] == modifier } && code().let { c -> listOf(0.1f, 0.2f).all { part -> c.any { it.literal() == part.toRawBits() } } } }
        fun MutableMethod.brighten() = code().withIndex().filter { (_, it) -> it.opcode == Opcode.IGET_WIDE && it.field()?.definingClass == apple }.reversed()
            .forEach { (at, it) -> addInstructions(at + 1, color((it as TwoRegisterInstruction).registerA, "m3e_on_surface_variant")) }
        val plain = find("handle of a sheet") { name == "invoke" && code().let { c -> c.any { it.call()?.let { call -> call.definingClass == handle.definingClass && call.name == handle.name && call.types() == handle.parameters() } == true } && c.any { it.field()?.definingClass == apple } && c.any { it.literal() == 16f.toRawBits() } } }
        val tall = plain.code().indexOfFirst { it.literal() == 16f.toRawBits() }
        val height = plain.code().drop(tall).firstNotNullOfOrNull { i -> i.call()?.takeIf { it.returnType == modifier && it.types() == listOf(modifier, "F") } } ?: fail("height of a handle")
        plain.replaceInstruction(tall, "const/high16 v${(plain.code()[tall] as OneRegisterInstruction).registerA}, ${44f.toRawBits()}")
        plain.brighten()
        handle.brighten()
        // Google's functions for a size and for one that ignores the space there is differ in a single bit.
        val square = classDefBy(height.definingClass).methods.firstOrNull { m -> m.isStatic() && m.returnType == modifier && m.parameters() == listOf(modifier, "F", "F") && m.code().filter { it.opcode == Opcode.CONST_4 }.map { it.literal() } == listOf(1) } ?: fail("size of a handle")
        listOf(0.1f to (4f to height.toString()), 0.2f to (32f to null)).forEach { (part, size) ->
            val at = handle.code().indexOfFirst { it.literal() == part.toRawBits() }
            val use = (at until handle.code().size).first { handle.code()[it].opcode == Opcode.INVOKE_STATIC && handle.code()[it].call()!!.types() == listOf(modifier, "F") }
            val call = handle.code()[use] as FiveRegisterInstruction
            handle.replaceInstruction(use, size.second?.let { "invoke-static { v${call.registerC}, v${call.registerD} }, $it" } ?: "invoke-static { v${call.registerC}, v${call.registerD}, v${call.registerD} }, $square")
            handle.replaceInstruction(at, "const/high16 v${(handle.code()[at] as OneRegisterInstruction).registerA}, ${size.first.toRawBits()}")
        }

        // Where a city for concerts is chosen: cards like in the other sheets, and a search field like in the library.
        val round = names.findStatic("round corners", names.roundedShape, listOf("F"))
        find("location cards") { isStatic() && "concert_hub_location_section" in strings() }.let { card ->
            val colors = card.code().indexOfLast { it.opcode == Opcode.INVOKE_DIRECT_RANGE && it.call()?.types() == listOf("J", "J", "J", "J") }
            val draw = card.code().indexOfLast { it.opcode == Opcode.INVOKE_STATIC_RANGE && it.call()?.types()?.take(2) == listOf(modifier, names.shape) }
            if (colors == -1 || draw < colors) fail("look of location cards")
            val shape = (card.code()[draw] as RegisterRangeInstruction).startRegister + 1
            card.addInstructions(draw, "const/high16 v$shape, ${20f.toRawBits()}\ninvoke-static/range { v$shape .. v$shape }, $round\nmove-result-object v$shape")
            card.addInstructions(colors, color((card.code()[colors] as RegisterRangeInstruction).startRegister + 1, "m3e_sheet_row"))
        }
        val page = classDefByOrNull { type -> type.methods.any { it.isStatic() && "concert_hub_location_screen" in it.strings() } } ?: fail("location page")
        val border = listOf("F", "J", modifier, names.shape)
        // This sheet is as high as the screen allows, so it makes up for the space that its handle got.
        mutableClassDefBy(page.type).methods.first { it.isStatic() && "concert_hub_location_screen" in it.strings() }.let { sheet ->
            val at = sheet.parameters().takeWhile { it != "F" }.sumOf { (if (it == "J" || it == "D") 2 else 1).toInt() }
            sheet.addInstructions(0, "const/high16 v0, ${28f.toRawBits()}\nsub-float p$at, p$at, v0")
        }
        mutableClassDefBy(page.type).methods.firstOrNull { m -> m.code().any { it.call()?.types() == border } }?.let { field ->
            val line = field.code().indexOfFirst { it.call()?.types() == border }
            val (width, inside, shape) = (field.code()[line] as FiveRegisterInstruction).let { listOf(it.registerC, it.registerF, it.registerG) }
            val result = (field.code()[line + 1] as OneRegisterInstruction).registerA
            // White and black that let a part of the sheet through, for a field that is not in use and for one that is.
            listOf(0.4f, 0.2f).forEach { part ->
                val at = field.code().indexOfFirst { it.literal() == part.toRawBits() }
                val done = (at until field.code().size).first { field.code()[it].opcode == Opcode.MOVE_RESULT_WIDE }
                field.addInstructions(done + 1, color((field.code()[done] as OneRegisterInstruction).registerA, "m3e_secondary_container"))
            }
            // No line around it, but round ends.
            field.replaceInstruction(line + 1, "invoke-static { v$width }, $round")
            field.addInstructions(line + 2, "move-result-object v$shape\ninvoke-static { v$inside, v$shape }, ${names.clip}\nmove-result-object v$result")
            field.replaceInstruction(line, "const/high16 v$width, ${80f.toRawBits()}")
            // The function of the field lays a soft light from above over it.
            val draw = field.code().mapNotNull { it.call() }.lastOrNull { it.returnType == "V" && it.types().let { all -> all.size == 13 && all.take(2) == listOf(modifier, "Ljava/lang/String;") } } ?: fail("search field")
            mutableClassDefBy(draw.definingClass).methods.first { it.name == draw.name && it.parameters() == draw.types() }.let { box ->
                box.code().withIndex().filter { (_, it) -> it.literal() == 0.05f.toRawBits() }.forEach { (at, it) -> box.replaceInstruction(at, "const v${(it as OneRegisterInstruction).registerA}, 0x0") }
            }
        } ?: fail("search field for locations")

        // Check boxes, where the app chose black and white.
        fun Method.isCheckBox() = isStatic() && returnType == "V" && parameters().let { all ->
            all.size == 8 && all[0] == "Z" && all[2] == modifier && all[3] == "Z" && all[6] == "I" && all[7] == "I" &&
                classDefByOrNull(all[4])?.methods?.any { it.name == "<init>" && it.parameters() == List(12) { "J" } } == true
        }
        val boxes = classDefByOrNull { type -> type.methods.any { it.isCheckBox() } } ?: fail("check boxes")
        val box = boxes.methods.first { it.isCheckBox() }
        val look = box.parameters()[4]
        find("check boxes of the library") {
            definingClass != boxes.type && code().let { c -> c.any { it.call()?.let { call -> call.definingClass == look && call.name == "<init>" } == true } && c.any { it.call()?.toString() == box.toString() } }
        }.let { row ->
            val at = row.code().indexOfFirst { it.call()?.toString() == box.toString() }
            val more = (row.code()[at] as RegisterRangeInstruction).startRegister + 7
            // One bit for each value that is left out.
            row.addInstructions(at, "or-int/lit8 v$more, v$more, 0x10")
            // The handle to move such a row could hardly be seen.
            val handleIcon = row.code().indexOfFirst { it.literal() == resourceId(ResourceType.DRAWABLE, "ic_nowplaying_drag_handle").toInt() }
            val faint = resourceId(ResourceType.COLOR, "tertiary_label_color").toInt()
            val tint = row.code().withIndex().indexOfFirst { (i, it) -> i > handleIcon && it.literal() == faint }
            if (handleIcon == -1 || tint == -1) fail("handle of a category")
            row.replaceInstruction(tint, "const v${(row.code()[tint] as OneRegisterInstruction).registerA}, ${resourceId(ResourceType.COLOR, "secondary_label_color").toInt()}")
        }

        // The round picture of someone who has none: initials on a plain color.
        fun Method.appleColors() = code().withIndex().filter { (_, it) -> it.opcode == Opcode.IGET_WIDE && it.field()?.definingClass == apple }.reversed()
        fun MutableMethod.recolor(name: String) = appleColors().forEach { (at, it) -> addInstructions(at + 1, color((it as TwoRegisterInstruction).registerA, name)) }
        val font = resourceId(ResourceType.FONT, "medium_rounded").toInt()
        find("initials") { name == "invoke" && appleColors().size == 2 && code().any { it.literal() == font } }.let { circle ->
            circle.recolor("m3e_secondary_container")
            val avatar = classDefByOrNull { type -> type.type != circle.definingClass && type.methods.any { m -> m.isStatic() && m.code().any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == circle.definingClass } } } ?: fail("initials")
            val text = avatar.methods.first { it.isStatic() && it.parameters().firstOrNull() == "Ljava/lang/String;" }.code().first { it.opcode == Opcode.NEW_INSTANCE } as ReferenceInstruction
            mutableClassDefBy(text.reference.toString()).methods.first { it.name == "invoke" }.recolor("m3e_on_secondary_container")
        }

        // Some pages draw the same circle by themselves. The page to change one's own profile has a picture in it, and is handled with that page.
        val initials = resourceId(ResourceType.COLOR, "monogram_gradient_start").toInt()
        val photo = resourceId(ResourceType.STRING, "add_photo").toInt()
        fun Method.hasInitials() = code().let { c -> c.any { it.literal() == initials } && c.none { it.literal() == photo } }
        val circles = mutableListOf<String>()
        classDefForEach { type -> if (type.methods.any { it.hasInitials() }) circles += type.type }
        circles.forEach { type ->
            mutableClassDefBy(type).methods.filter { it.hasInitials() }.forEach { page ->
                val start = page.code().indexOfFirst { it.literal() == initials }
                val white = (start until page.code().size).firstOrNull { page.code()[it].opcode == Opcode.SGET_WIDE } ?: fail("initials of a page")
                page.addInstructions(white + 1, color((page.code()[white] as OneRegisterInstruction).registerA, "m3e_on_secondary_container"))
            }
        }

        // The page that offers a subscription to someone who wants to share music: a header in a single color, and one main button.
        val later = resourceId(ResourceType.STRING, "welcome_button_notnow").toInt()
        val header = find("header of an offer") { isStatic() && code().let { c -> c.any { it.literal() == later } && c.any { it.literal() == resourceId(ResourceType.COLOR, "upsell_button_background_start_color").toInt() } } }
        val logo = header.code().indexOfFirst { it.opcode == Opcode.SGET_WIDE }
        if (logo == -1) fail("color of an offer")
        header.addInstructions(logo + 1, color((header.code()[logo] as OneRegisterInstruction).registerA, "m3e_on_primary"))
        val offer = mutableClassDefBy(header.definingClass).methods.firstOrNull { it.name != header.name && it.isStatic() && it.code().any { line -> line.literal() == later } } ?: fail("buttons of an offer")
        offer.code().withIndex().filter { (_, it) -> it.opcode == Opcode.INVOKE_STATIC_RANGE && it.call()?.types()?.let { all -> all.size == 11 && all[2] == modifier && all[4] == "J" && all[5] == "J" } == true }
            .also { if (it.size != 2) fail("buttons of an offer") }.zip(listOf("m3e_primary", null)).reversed().forEach { (call, fill) ->
                val first = (call.value as RegisterRangeInstruction).startRegister
                // One bit for each value that is left out: the color of the text, and the one behind it.
                offer.addInstructions(
                    call.index,
                    color(first + 4, if (fill == null) "m3e_primary" else "m3e_on_primary") + "\n" + (if (fill == null) "" else color(first + 6, fill) + "\n") +
                        "and-int/lit8 v${first + 12}, v${first + 12}, ${if (fill == null) "-0x11" else "-0x31"}",
                )
            }

        // The cross on the page that asks whether friends can find someone.
        val circle40 = mutableClassDefBy("Lapp/m3e/extension/ButtonCircle;")
        circle40.interfaces.add(drawFunction)
        circle40.addStatic("behind", modifier, listOf(modifier), 2, "invoke-static { }, Lapp/m3e/extension/ButtonCircle;->create()Ljava/lang/Object;\nmove-result-object v0\ncheck-cast v0, $drawFunction\ninvoke-static { p0, v0 }, $drawBehind\nmove-result-object v0\nreturn-object v0")
        find("page about friends") { isStatic() && code().any { it.literal() == resourceId(ResourceType.STRING, "social_profile_privacy_consent_title").toInt() } }.let { page ->
            val cross = page.code().indexOfFirst { it.opcode == Opcode.INVOKE_STATIC_RANGE && it.call()?.types()?.let { all -> all.size == 9 && all[1] == modifier && all[2] == "Z" && all[4] == names.shape } == true }
            val picture = page.code().take(maxOf(cross, 0)).lastOrNull { it.opcode == Opcode.SGET_OBJECT && it.field()?.type == page.code()[cross].call()!!.types()[5] }?.field() ?: fail("cross of a page")
            val at = (page.code()[cross] as RegisterRangeInstruction).startRegister + 1
            page.addInstructions(cross, "invoke-static/range { v$at .. v$at }, Lapp/m3e/extension/ButtonCircle;->behind($modifier)$modifier\nmove-result-object v$at")
            // What is in the button is made once, together with the ones of other pages.
            val made = classDefBy(picture.definingClass).methods.first { it.name == "<clinit>" }.code().let { c -> c.take(c.indexOfFirst { it.opcode == Opcode.SPUT_OBJECT && it.field()?.name == picture.name }).last { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() != picture.type } }
            mutableClassDefBy((made as ReferenceInstruction).reference.toString()).methods.first { it.name == "invoke" }.let { icon ->
                val tint = icon.code().indexOfFirst { it.call()?.let { call -> call.returnType == "J" && call.types().lastOrNull() == "I" } == true }
                if (tint == -1) fail("color of a cross")
                icon.addInstructions(tint + 2, color((icon.code()[tint + 1] as OneRegisterInstruction).registerA, "m3e_on_secondary_container"))
            }
        }

        // The date on the picture of a concert.
        val badges = resourceId(ResourceType.DIMEN, "calendar_badge_stroke_width").toInt()
        find("dates of concerts") { name == "invoke" && appleColors().size == 2 && code().any { it.literal() == badges } }.let { badge ->
            badge.code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }.forEach { inside ->
                mutableClassDefBy(inside).methods.firstOrNull { it.name == "invoke" && it.appleColors().isNotEmpty() }?.recolor("m3e_on_secondary_container")
            }
            // The first color is the one behind it, and the other one is the line around it.
            val (at, fill) = badge.appleColors().last()
            badge.addInstructions(at + 1, color((fill as TwoRegisterInstruction).registerA, "m3e_secondary_container"))
        }

        // The two round buttons to accept and decline someone. Their pictures were white, which is hard to see on the colors of dark mode.
        val accept = resourceId(ResourceType.DRAWABLE, "ic_social_card_close").toInt()
        find("requests to follow") { isStatic() && code().any { it.literal() == accept } && code().count { it.call()?.definingClass == definingClass } > 1 }.let { card ->
            val button = card.code().mapNotNull { it.call() }.first { it.definingClass == card.definingClass && it.types().take(3) == listOf("I", "F", "J") }
            mutableClassDefBy(card.definingClass).methods.first { it.name == button.name && it.parameters() == button.types() }.let { draw ->
                val white = draw.code().indexOfLast { it.opcode == Opcode.SGET_WIDE }
                val size = draw.code().indexOfFirst { it.literal() == 28f.toRawBits() }
                if (white == -1 || size == -1) fail("buttons of requests")
                draw.addInstructions(white + 1, color((draw.code()[white] as OneRegisterInstruction).registerA, "m3e_on_primary"))
                draw.replaceInstruction(size, "const/high16 v${(draw.code()[size] as OneRegisterInstruction).registerA}, ${36f.toRawBits()}")
            }
        }

        // The invitation to subscribe on top of some pages: white on the main color.
        val note = resourceId(ResourceType.DRAWABLE, "app_icon_music_note_cropped_tight").toInt()
        find("invitation") { isStatic() && code().any { it.literal() == note } }.let { banner ->
            val white = banner.code().indexOfFirst { it.opcode == Opcode.SGET_WIDE }
            if (white == -1) fail("color of the invitation")
            banner.addInstructions(white + 1, color((banner.code()[white] as OneRegisterInstruction).registerA, "m3e_on_primary"))
        }

        // Thin lines between the rows of a card become gaps: what someone can report, and the people behind a song.
        val gap = mutableClassDefBy("Lapp/m3e/extension/RowGap;")
        gap.interfaces.add(drawFunction)
        fun Instruction.isLine() = opcode == Opcode.INVOKE_STATIC_RANGE && call()?.let { it.returnType == "V" && it.types().let { all -> all.size == 6 && all.take(3) == listOf(modifier, "F", "J") && all.takeLast(2) == listOf("I", "I") } } == true
        fun MutableMethod.gap(name: String, start: Float, end: Float, color: String) {
            val at = code().indexOfFirst { it.isLine() }
            if (at == -1) fail("lines of $name")
            val line = code()[at].call()!!
            val first = (code()[at] as RegisterRangeInstruction).startRegister
            gap.addStatic(
                name, "V", line.types(), 7 + 3,
                """
                    const v0, ${start.toRawBits()}
                    const v1, ${end.toRawBits()}
                    const-string v2, "$color"
                    invoke-static { v0, v1, v2 }, Lapp/m3e/extension/RowGap;->create(FFLjava/lang/String;)Ljava/lang/Object;
                    move-result-object v0
                    check-cast v0, $drawFunction
                    invoke-static { p0, v0 }, $drawBehind
                    move-result-object p0
                    const-wide/16 p2, 0x0
                    and-int/lit8 p6, p6, -0x5
                    invoke-static/range { p0 .. p6 }, $line
                    return-void
                """,
            )
            replaceInstruction(at, "invoke-static/range { v$first .. v${first + 6} }, Lapp/m3e/extension/RowGap;->$name(${line.types().joinToString("")})V")
        }
        val concern = resourceId(ResourceType.DIMEN, "report_concern_item_height").toInt()
        find("rows of concerns") { name == "invoke" && code().any { it.literal() == concern } && code().any { it.isLine() } }.gap("m3eConcern", 16f, 16f, "secondary_background_color")
        // A row of the credits keeps 62dp before its line and 16dp after it, where its picture and its end are.
        find("rows of credits") { isStatic() && code().let { c -> c.any { it.isLine() } && listOf(62f, 57f, 9f, 30f).all { part -> c.any { it.literal() == part.toRawBits() } } } }.gap("m3eCredit", 62f, 16f, "background_color")

        // Forms, such as the ones for the account of a child: a card with the fields, and a button below it, which was only a text in such a card.
        val corners = names.findStatic("corners", names.roundedShape, listOf("F", "F", "F", "F", "I"))
        listOf(20, 28).forEach { dp ->
            own.addStatic("shape$dp", names.shape, emptyList(), 2, "const/high16 v0, ${dp.toFloat().toRawBits()}\nconst/4 v1, 0x0\ninvoke-static { v0, v0, v0, v0, v1 }, $corners\nmove-result-object v0\nreturn-object v0")
        }
        /** Gives something other corners, and returns where it is cut to them. */
        fun MutableMethod.cut(dp: Int): Int {
            val at = code().indexOfFirst { it.call()?.toString() == names.clip }
            if (at == -1) fail("corners of a form")
            addInstructions(at, "invoke-static { }, Lapp/m3e/extension/ComposeScheme;->shape$dp()${names.shape}\nmove-result-object v${(code()[at] as FiveRegisterInstruction).registerD}")
            return at + 2
        }
        val beside = resourceId(ResourceType.DIMEN, "settings_list_item_horizontal_padding").toInt()
        val behind = listOf(modifier, "J", names.shape)
        val between = find("lines of a form") {
            isStatic() && parameters().let { it.size == 2 && it[1] == "I" } && code().any { it.isLine() } && code().any { it.literal() == beside } &&
                classDefBy(definingClass).methods.any { m -> m.isStatic() && m.parameters().let { it.size == 5 && it[0] == modifier } && m.code().any { it.call()?.types() == behind } }
        }
        between.gap("m3eForm", 20f, 0f, "background_color")
        val form = mutableClassDefBy(between.definingClass).methods.first { m -> m.isStatic() && m.parameters().let { it.size == 5 && it[0] == modifier } && m.code().any { it.call()?.types() == behind } }
        form.cut(20)
        val paint = form.code().indexOfFirst { it.call()?.types() == behind }
        val background = form.code()[paint].call()!!
        form.addInstructions(paint, color((form.code()[paint] as FiveRegisterInstruction).registerD, "m3e_row"))
        confirm.let { button ->
            val cut = button.cut(28)
            val click = button.code().indexOfFirst { it.opcode == Opcode.INVOKE_STATIC_RANGE && it.call()?.let { call -> call.returnType == modifier && call.types().take(3) == listOf(modifier, "Z", "Ljava/lang/String;") } == true }
            val on = button.code().drop(cut).firstOrNull { it.opcode == Opcode.IF_EQZ } as? OneRegisterInstruction
            val high = button.code().indexOfFirst { it.literal() == resourceId(ResourceType.DIMEN, "settings_list_item_vertical_padding").toInt() }
            if (click < cut || on == null || high < click || button.appleColors().size != 2) fail("button of a form")
            button.appleColors().zip(listOf("m3e_disabled_content", "m3e_on_primary")).forEach { (line, name) -> button.addInstructions(line.index + 1, color((line.value as TwoRegisterInstruction).registerA, name)) }
            val size = (high until button.code().size).first { button.code()[it].opcode == Opcode.MOVE_RESULT }
            button.addInstructions(size + 1, "const/high16 v${(button.code()[size] as OneRegisterInstruction).registerA}, ${16f.toRawBits()}")
            // The call that follows is the first one to fill these two.
            val free = (button.code()[click] as RegisterRangeInstruction).startRegister + 1
            val all = (button.code()[cut + 1] as OneRegisterInstruction).registerA
            button.addInstructions(
                cut + 2,
                "invoke-static/range { v${on.registerA} .. v${on.registerA} }, Lapp/m3e/extension/ComposeScheme;->button(Z)J\nmove-result-wide v$free\n" +
                    "invoke-static { v$all, v$free, v${free + 1}, v${(button.code()[cut] as FiveRegisterInstruction).registerD} }, $background\nmove-result-object v$all",
            )
        }
        // The line above the buttons to agree or not.
        find("bar of an agreement") { isStatic() && parameters().let { it.size == 4 && it[0] == it[1] && it[0].startsWith("L") && it[3] == "I" } && code().any { it.isLine() } }.let { bar ->
            val at = bar.code().indexOfFirst { it.isLine() }
            val line = bar.code()[at].call()!!
            val first = (bar.code()[at] as RegisterRangeInstruction).startRegister
            gap.addStatic("noLine", "V", line.types(), 7, "const-wide/16 p2, 0x0\nand-int/lit8 p6, p6, -0x5\ninvoke-static/range { p0 .. p6 }, $line\nreturn-void")
            bar.replaceInstruction(at, "invoke-static/range { v$first .. v${first + 6} }, Lapp/m3e/extension/RowGap;->noLine(${line.types().joinToString("")})V")
        }

        // Chips that are chosen: these are secondary in Material, and the button below them stays the only thing in the main color.
        find("chips of sheets") { isStatic() && "concert_hub_filter_bottom_sheet_chip" in strings() }.let { chip ->
            val at = chip.code().indexOfFirst { it.opcode == Opcode.INVOKE_STATIC_RANGE && it.call()?.types()?.take(6) == List(6) { "J" } }
            if (at == -1) fail("colors of chips")
            val first = (chip.code()[at] as RegisterRangeInstruction).startRegister
            chip.addInstructions(at, color(first + 6, "m3e_secondary_container") + "\n" + color(first + 8, "m3e_on_secondary_container") + "\n" + color(first + 10, "m3e_on_secondary_container"))
        }
    }
}
