package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val CARD = "Lapp/m3e/extension/PinsCard;"
private const val FRAGMENT = "Lcom/apple/android/music/library3/LibraryComposeContentFragment;"
private const val OPENING = "Lapp/m3e/extension/LibraryOpening;"
private const val PIN_KEY = "library-pin_item-key-type:"

/** Set by [pinsCardPatch], for other patches that draw. */
internal lateinit var drawBehind: String
internal lateinit var drawInstead: String
internal lateinit var drawFunction: String

/** One card behind all of the pinned covers on the Library screen. */
internal val pinsCardPatch: Patch = bytecodePatch {
    dependsOn(screenPatch, composeStatePatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ pinsCardPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Method.calls() = code().mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun type(name: String) = classDefByOrNull { it.type == name } ?: fail("class $name")
        fun ClassDef.getter(what: String, returns: String) =
            methods.singleOrNull { it.returnType == returns && it.parameterTypes.isEmpty() } ?: fail(what)

        // The grid: grid(columns, modifier, state, ...).
        val screen = mutableClassDefBy(FRAGMENT)
        fun gridCall(method: Method) = method.code().indexOfFirst {
            it.opcode == Opcode.INVOKE_STATIC_RANGE && ((it as ReferenceInstruction).reference as MethodReference).let { call ->
                call.returnType == "V" && call.types().size == 13 && call.types()[1] == modifier
            }
        }
        val page = screen.methods.firstOrNull { gridCall(it) != -1 } ?: fail("grid")
        val gridAt = gridCall(page)
        val grid = (page.code()[gridAt] as ReferenceInstruction).reference as MethodReference
        val state = grid.types()[2]
        val function = grid.types()[9]

        // What the grid tells about its layout and items.
        val layoutGetter = type(state).methods.singleOrNull { getter ->
            getter.parameterTypes.isEmpty() && getter.returnType.startsWith("L") &&
                classDefByOrNull { it.type == getter.returnType }?.let { result ->
                    AccessFlags.INTERFACE.isSet(result.accessFlags) && result.methods.any { it.returnType == "Ljava/util/List;" }
                } == true
        } ?: fail("grid layout")
        val layout = type(layoutGetter.returnType)
        val layoutClass = classDefByOrNull { layout.type in it.interfaces } ?: fail("grid layout class")
        val items = layout.getter("grid items", "Ljava/util/List;")
        val viewport = layout.getter("grid size", "J")
        // The padding before the items is kept as a negative start.
        val before = layoutClass.methods.singleOrNull { method ->
            method.returnType == "I" && method.code().any { it.opcode == Opcode.NEG_INT }
        } ?: fail("grid padding")
        val item = classDefByOrNull { candidate ->
            AccessFlags.INTERFACE.isSet(candidate.accessFlags) && candidate.methods.count() == 6 &&
                candidate.methods.any { it.name == "getKey" } && candidate.methods.any { it.name == "getIndex" } &&
                candidate.methods.count { it.returnType == "J" } == 2 && candidate.methods.count { it.returnType == "I" } == 3
        } ?: fail("grid item")
        val itemClass = classDefByOrNull { item.type in it.interfaces } ?: fail("grid item class")
        fun Method.longField() = code().firstOrNull { it.opcode == Opcode.IGET_WIDE }
            ?.let { ((it as ReferenceInstruction).reference as FieldReference).name }
        // offset(index) is there for lists that have several things in each item, and returns the same field.
        val offsetField = itemClass.methods.firstOrNull { it.returnType == "J" && it.parameters() == listOf("I") }?.longField()
        val (offsets, sizes) = item.methods.filter { it.returnType == "J" }.partition { getter ->
            itemClass.methods.first { it.name == getter.name && it.parameterTypes.isEmpty() && it.returnType == "J" }
                .longField() == offsetField
        }
        val offset = offsets.singleOrNull() ?: fail("item offset")
        val size = sizes.singleOrNull() ?: fail("item size")

        // From the drawing scope to an ordinary canvas.
        lateinit var unwrap: Method
        val unwrapClass = classDefByOrNull { candidate ->
            val method = candidate.methods.firstOrNull {
                AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "Landroid/graphics/Canvas;" && it.parameterTypes.size == 1 &&
                    it.code().any { code -> code.opcode == Opcode.CHECK_CAST }
            }
            method?.let { unwrap = it }
            method != null
        } ?: fail("canvas")
        val canvas = unwrap.parameters().single()
        val drawing = classDefByOrNull { candidate ->
            candidate.methods.any { it.returnType == canvas && it.parameterTypes.isEmpty() }
        } ?: fail("drawing context")
        val scope = classDefByOrNull { candidate ->
            AccessFlags.INTERFACE.isSet(candidate.accessFlags) &&
                candidate.methods.any { it.returnType == drawing.type && it.parameterTypes.isEmpty() }
        } ?: fail("drawing scope")

        // Compose has three of these in one class: behind, instead of, and with a cache. The first one goes on to draw
        // the contents after calling the function.
        val drawModifiers = classDefByOrNull { candidate ->
            candidate.methods.count {
                AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == modifier && it.parameters() == listOf(modifier, function)
            } == 3
        } ?: fail("drawing modifiers")
        fun created(method: Method) = method.code().filter { it.opcode == Opcode.NEW_INSTANCE }
            .map { ((it as ReferenceInstruction).reference).toString() }
        val behind = drawModifiers.methods.filter { it.parameters() == listOf(modifier, function) }.singleOrNull { method ->
            val node = created(method).firstNotNullOfOrNull { element ->
                type(element).methods.filter { it.parameterTypes.isEmpty() }.flatMap(::created).firstOrNull()
            } ?: return@singleOrNull false
            type(node).methods.any { draw ->
                val calls = draw.calls()
                draw.returnType == "V" && draw.parameterTypes.size == 1 &&
                    calls.any { it.definingClass == function && it.name == "invoke" } &&
                    calls.any { it.returnType == "V" && it.parameterTypes.isEmpty() }
            }
        } ?: fail("drawing behind")

        val card = mutableClassDefBy(CARD)
        card.interfaces.add(function)
        fun fill(name: String, smali: String) = card.methods.first { it.name == name }.addInstructions(0, smali)
        fun Method.on(owner: String) = "$owner->$name()$returnType"
        fun getter(name: String, owner: String, method: Method, kind: String, result: String, returns: String) = fill(
            name,
            """
                check-cast p0, $owner
                invoke-$kind { p0 }, ${method.on(owner)}
                move-result$result
                return$returns
            """,
        )
        getter("layout", state, layoutGetter, "virtual", "-object p0", "-object p0")
        getter("items", layout.type, items, "interface", "-object p0", "-object p0")
        getter("paddingBefore", layout.type, before, "interface", " p0", " p0")
        getter("viewport", layout.type, viewport, "interface", "-wide v0", "-wide v0")
        getter("key", item.type, item.methods.first { it.name == "getKey" }, "interface", "-object p0", "-object p0")
        getter("offset", item.type, offset, "interface", "-wide v0", "-wide v0")
        getter("size", item.type, size, "interface", "-wide v0", "-wide v0")
        drawBehind = "${drawModifiers.type}->${behind.name}($modifier$function)$modifier"
        drawFunction = function
        run {
            fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
            // The modifier that draws instead of the contents, which the function then draws itself.
            val drawModifiers = drawBehind.substringBefore("->")
            val behind = drawBehind.substringAfter("->").substringBefore("(")
            fun node(method: Method): Method? {
                fun Method.created() = code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }
                val element = method.created().singleOrNull() ?: return null
                val node = type(element).methods.filter { it.parameterTypes.isEmpty() }.flatMap { it.created() }.singleOrNull() ?: return null
                return type(node).methods.firstOrNull { draw ->
                    draw.returnType == "V" && draw.parameterTypes.size == 1 &&
                        draw.code().any { it.call()?.let { call -> call.definingClass == drawFunction && call.name == "invoke" } == true }
                }
            }
            fun Instruction.isContent() = call()?.let { it.returnType == "V" && it.parameterTypes.isEmpty() } == true
            val modifiers = type(drawModifiers).methods.filter { it.returnType == modifier && it.parameters() == listOf(modifier, drawFunction) }
            val content = node(modifiers.first { it.name == behind })?.code()?.lastOrNull { it.isContent() } ?: fail("drawing the contents")
            val instead = modifiers.singleOrNull { it.name != behind && node(it)?.code()?.none { code -> code.isContent() } == true }
                ?: fail("drawing instead of the contents")
            drawInstead = "$drawModifiers->${instead.name}($modifier$drawFunction)$modifier"
            val contentCall = content.call()!!
            val kind = if (content.opcode == Opcode.INVOKE_INTERFACE) "interface" else "virtual"
            mutableClassDefBy("Lapp/m3e/extension/ComposeDraw;").methods.first { it.name == "content" }.addInstructions(
                0,
                """
                    check-cast p0, ${contentCall.definingClass}
                    invoke-$kind { p0 }, $contentCall
                    return-void
                """,
            )
        }
        val access = mutableClassDefBy("Lapp/m3e/extension/ComposeDraw;")
        val context = """
            check-cast p0, ${scope.type}
            invoke-interface { p0 }, ${scope.getter("drawing context", drawing.type).on(scope.type)}
            move-result-object p0
        """
        access.methods.first { it.name == "size" }.addInstructions(
            0,
            """
                $context
                invoke-virtual { p0 }, ${drawing.getter("drawing size", "J").on(drawing.type)}
                move-result-wide v0
                return-wide v0
            """,
        )
        access.methods.first { it.name == "canvas" }.addInstructions(
            0,
            """
                $context
                invoke-virtual { p0 }, ${drawing.getter("canvas", canvas).on(drawing.type)}
                move-result-object p0
                invoke-static { p0 }, ${unwrapClass.type}->${unwrap.name}($canvas)Landroid/graphics/Canvas;
                move-result-object p0
                return-object p0
            """,
        )

        fun helper(owner: String, name: String, parameters: List<String>, registers: Int, smali: String) =
            mutableClassDefBy(owner).methods.add(
                ImmutableMethod(
                    owner,
                    name,
                    parameters.map { ImmutableMethodParameter(it, null, null) },
                    modifier,
                    AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                    null,
                    null,
                    ImmutableMethodImplementation(registers, emptyList(), null, null),
                ).toMutable().apply { addInstructions(0, smali) },
            )
        helper(
            FRAGMENT, "m3ePinsCard", listOf(modifier, state), 3,
            """
                new-instance v0, $CARD
                invoke-direct { v0, p1 }, $CARD-><init>(Ljava/lang/Object;)V
                invoke-static { p0, v0 }, $drawBehind
                move-result-object p0
                return-object p0
            """,
        )
        val first = (page.code()[gridAt] as RegisterRangeInstruction).startRegister
        page.addInstructions(
            gridAt,
            """
                invoke-static/range { v${first + 1} .. v${first + 2} }, $FRAGMENT->m3ePinsCard($modifier$state)$modifier
                move-result-object v${first + 1}
            """,
        )

        // The screen waits for the covers, and its items only slide once it was open for a while.
        val create = screen.methods.first { it.name == "onCreateView" }
        create.code().withIndex().filter { (_, it) -> it.opcode == Opcode.RETURN_OBJECT }.reversed().forEach { (at, end) ->
            create.addInstructions(at, "invoke-static/range { v${(end as OneRegisterInstruction).registerA} .. v${end.registerA} }, $OPENING->opened(Landroid/view/View;)V")
        }
        val sliding = classDefByOrNull { type -> type.methods.any { m -> m.name == "toString" && m.strings().any { it.startsWith("LazyLayoutAnimateItemElement(") } } }
            ?: fail("sliding items")
        mutableClassDefBy(sliding.type).methods.single { it.name == "<init>" }.let { method ->
            val specs = method.parameters()
            if (specs.size != 3 || specs.distinct().size != 1) fail("animations of items")
            method.addInstructions(
                0,
                (1..3).joinToString("\n") {
                    "invoke-static { p$it }, $OPENING->animation(Ljava/lang/Object;)Ljava/lang/Object;\nmove-result-object p$it\ncheck-cast p$it, ${specs[0]}"
                },
            )
        }

        // The cells: their key, their place, and the padding that they already have.
        val cellClass = classDefByOrNull { type -> type.methods.any { PIN_KEY in it.strings() } && type.fields.any { it.type == "Ljava/util/List;" } &&
            type.fields.any { it.type == FRAGMENT } }
            ?: fail("pin")
        val cell = mutableClassDefBy(cellClass.type).methods.first { PIN_KEY in it.strings() }
        val code = cell.code()
        fun call(at: Int) = (code[at] as? ReferenceInstruction)?.reference as? MethodReference
        fun result(at: Int) = (code[at + 1] as OneRegisterInstruction).registerA
        val get = code.indices.first { call(it)?.let { c -> c.definingClass == "Ljava/util/List;" && c.name == "get" } == true }
        val getter = code[get] as FiveRegisterInstruction
        val key = code.indices.first { call(it)?.let { c -> c.definingClass == "Ljava/lang/StringBuilder;" && c.name == "toString" } == true }
        val padded = (key until code.size).first { call(it)?.returnType == modifier }
        val list = ((code[get - 1] as? TwoRegisterInstruction)?.takeIf { code[get - 1].opcode == Opcode.IGET_OBJECT }
            ?: fail("list of pins")).let { (it as ReferenceInstruction).reference as FieldReference }
        // The padding of the app is the same above and below every cell, so this begins without it.
        val empty = code.take(padded).last { it.opcode == Opcode.SGET_OBJECT }.let { (it as ReferenceInstruction).reference as FieldReference }
        if (modifier !in type(empty.type).interfaces) fail("empty modifier")
        helper(
            cellClass.type, "m3eInset", listOf(modifier, "Ljava/lang/String;", "I", cellClass.type), 9,
            """
                iget-object v0, p3, $list
                invoke-static { p1, p2, v0 }, $CARD->onCell(Ljava/lang/String;ILjava/util/List;)V
                sget-object p0, $empty
                invoke-static { p2 }, $CARD->shift(I)F
                move-result v0
                const/4 v1, 0x0
                invoke-static { p0, v0, v1 }, ${names.offset}
                move-result-object p0
                invoke-static { p2 }, $CARD->above(I)F
                move-result v2
                invoke-static { }, $CARD->end()F
                move-result v3
                invoke-static { p2 }, $CARD->below(I)F
                move-result v4
                invoke-static { p0, v1, v2, v3, v4 }, ${names.padding(4)}
                move-result-object p0
                return-object p0
            """,
        )
        val padding = result(padded)
        val self = (code[get - 1] as TwoRegisterInstruction).registerB
        cell.addInstructions(
            padded + 2,
            """
                invoke-static { v$padding, v${result(key)}, v${getter.registerD}, v$self }, ${cellClass.type}->m3eInset(${modifier}Ljava/lang/String;I${cellClass.type})$modifier
                move-result-object v$padding
            """,
        )

        // The code that lists everything on the screen makes the pins' spans right before the pins: spans(columns).
        val content = classDefByOrNull { type ->
            type.methods.any { m -> m.name == "invoke" && m.calls().any { it.definingClass == cellClass.type && it.name == "<init>" } }
        } ?: fail("screen contents")
        val calls = content.methods.first { m -> m.calls().any { it.definingClass == cellClass.type } }.calls()
        val spans = calls.take(calls.indexOfFirst { it.definingClass == cellClass.type })
            .lastOrNull { it.name == "<init>" && it.types() == listOf("I") } ?: fail("columns")
        mutableClassDefBy(spans.definingClass).methods.first { it.name == "<init>" }
            .addInstructions(0, "invoke-static { p1 }, $CARD->setColumns(I)V")
    }
}
