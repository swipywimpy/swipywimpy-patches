package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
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

private const val MENU = "Lapp/m3e/extension/SearchMenu;"
private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"

/** The menu on the Search page stays at the top, and the search field makes room for it when it arrives there. */
internal val searchMenuPatch: Patch = bytecodePatch {
    dependsOn(composeStatePatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ searchMenuPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun List<Instruction>.at(what: String, from: Int = 0, matches: (Instruction) -> Boolean): Int =
            (from until size).firstOrNull { matches(this[it]) } ?: fail(what)
        fun method(what: String, matches: Method.() -> Boolean): MutableMethod {
            val type = classDefByOrNull { type -> type.methods.any { it.matches() } } ?: fail(what)
            return mutableClassDefBy(type.type).methods.first { it.matches() }
        }

        // row(modifier, title, has divider, has menu, blur, composer, changed, missing)
        fun MethodReference.isTitle() = returnType == "V" && types().let {
            it.size == 8 && it[0] == modifier && it[1] == STRING && it[2] == "Z" && it[3] == "Z" && it[6] == "I" && it[7] == "I"
        }
        val screen = method("Search page") { name == "invoke" && "shadow-search-bar" in strings() }
        val made = screen.code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { (it as ReferenceInstruction).reference.toString() }.toSet()
        val title = method("title of the Search page") { definingClass in made && code().any { it.call()?.isTitle() == true } }
        val titleAt = title.code().at("title row") { it.call()?.isTitle() == true }
        val titleRow = title.code()[titleAt].call()!!
        val titleFirst = (title.code()[titleAt] as RegisterRangeInstruction).startRegister
        val landing = title.code().first { it.opcode == Opcode.INSTANCE_OF }.let { (it as ReferenceInstruction).reference.toString() }
        val flag = "v${titleFirst + 3}"
        val kept = "v${titleFirst + 1}"
        title.addInstructions(
            titleAt,
            """
                invoke-static { $flag, $kept }, $MENU->inTitle(Z$STRING)Z
                move-result $flag
            """,
        )

        // Everything on the page gets its blur from a local value, which the title row passes on to the menu.
        val composer = titleRow.types()[5]
        val blur = titleRow.types()[4]
        val page = method("search field on its page") { name == "invoke" && "SearchBarTranslationYAnimation" in strings() }
        val code = page.code()
        val searching = code.at("state of the search") { it.opcode == Opcode.INSTANCE_OF }
        val state = (code[searching] as TwoRegisterInstruction).registerB
        val moved = code.at("way of the search field") { it.opcode == Opcode.SGET_SHORT }
        val distance = (code.subList(0, moved).last { it.opcode == Opcode.MOVE } as TwoRegisterInstruction).registerA
        val wide = code[code.at("kind of the Search page", moved) { it.opcode == Opcode.IGET_BOOLEAN }]
        // These two are set to other values right after this.
        val (first, second) = code.subList(moved + 1, moved + 4).filter { it.opcode == Opcode.CONST_4 }.map { (it as OneRegisterInstruction).registerA }
        val fieldAt = code.indices.lastOrNull { at ->
            code[at].opcode == Opcode.INVOKE_STATIC_RANGE && code[at].call()!!.types().let { it.size == 16 && it[0] == modifier && it[12] == composer }
        } ?: fail("search field on its page")
        val field = (code[fieldAt] as RegisterRangeInstruction).startRegister
        val read = code.firstNotNullOfOrNull { i -> i.call()?.takeIf { it.definingClass == composer && it.returnType == OBJECT && it.types().size == 1 } } ?: fail("local values")
        val row = classDefBy(titleRow.definingClass).methods.first { it.name == titleRow.name && it.parameters() == titleRow.types() }.code()
        val provides = row.at("blur of the menu") { i ->
            i.opcode == Opcode.INVOKE_VIRTUAL && i.call()!!.let { it.types() == listOf(OBJECT) && it.returnType != "Z" && it.returnType != "V" && it.definingClass != composer && it.definingClass.startsWith("L") }
        }
        val blurLocal = row.subList(0, provides).last { it.opcode == Opcode.SGET_OBJECT }.field()!!
        if (blurLocal.type != row[provides].call()!!.definingClass) fail("blur of the menu")

        val locals = classDefBy("Landroidx/compose/ui/platform/AndroidCompositionLocals_androidKt;")
        val viewDefault = (classDefByOrNull { type -> type.methods.any { "LocalView" in it.strings() } } ?: fail("local view")).type
        val setup = locals.methods.first { it.name == "<clinit>" }.code()
        val localView = setup[setup.at("local view", setup.at("local view") { it.field()?.type == viewDefault }) { it.opcode == Opcode.SPUT_OBJECT }].field()!!
        val empty = classDefByOrNull { type ->
            type.interfaces == listOf(modifier) && type.staticFields.singleOrNull()?.type == type.type &&
                type.methods.any { it.parameters() == listOf(modifier) && it.returnType == modifier } && type.instanceFields.none()
        } ?: fail("empty modifier")

        // The field lies in a bar that is as wide as the screen and raised by 1, which would take all touches. Of two parts that
        // are raised by the same, the later one is above.
        val raise = classDefByOrNull { type -> type.methods.any { "ZIndexElement(zIndex=" in it.strings() } } ?: fail("height of the menu")
        if (raise.methods.none { it.name == "<init>" && it.parameterTypes.isEmpty() }) fail("height of the menu")
        val then = classDefBy(modifier).methods.single { it.parameters() == listOf(modifier) && it.returnType == modifier }.name

        // The same row once more, above the page and without a title, so the menu is exactly where it was. The list has 20dp at its sides.
        val menu = mutableClassDefBy(MENU)
        menu.addStatic(
            "m3eMenu", "V", listOf(composer, OBJECT), 10,
            """
                instance-of v0, p1, $landing
                if-eqz v0, :none
                sget-object v0, $localView
                invoke-interface { p0, v0 }, $read
                move-result-object v0
                invoke-static { v0 }, $MENU->top($OBJECT)F
                move-result v2
                sget-object v0, ${empty.type}->${empty.staticFields.single().name}:${empty.type}
                const/high16 v1, ${(-20f).toRawBits()}
                invoke-static { v0, v1, v2 }, ${names.offset}
                move-result-object v0
                new-instance v1, ${raise.type}
                invoke-direct { v1 }, ${raise.type}-><init>()V
                invoke-interface { v0, v1 }, $modifier->$then($modifier)$modifier
                move-result-object v0
                sget-object v1, $blurLocal
                invoke-interface { p0, v1 }, $read
                move-result-object v4
                check-cast v4, $blur
                const-string v1, ""
                const/4 v2, 0x0
                const/4 v3, 0x1
                move-object v5, p0
                const/4 v6, 0x0
                const/4 v7, 0x0
                invoke-static/range { v0 .. v7 }, $titleRow
                :none
                return-void
            """,
        )
        page.addInstructions(fieldAt + 1, "invoke-static { v${field + 12}, v${field + 1} }, $MENU->m3eMenu($composer$OBJECT)V")
        page.addInstructions(
            moved + 1,
            """
                instance-of v$first, v$state, ${(code[searching] as ReferenceInstruction).reference}
                iget-boolean v$second, v${(wide as TwoRegisterInstruction).registerB}, ${wide.field()}
                invoke-static { v$distance, v$first, v$second }, $MENU->place(FZZ)V
            """,
        )

        // The space at the sides of the field, as an object that is asked while the field is measured.
        val padding = classDefByOrNull { type -> type.methods.any { m -> m.strings().any { it.startsWith("PaddingValues(start=") } } } ?: fail("space around the field")
        val spaces = padding.interfaces.single()
        menu.interfaces.add(spaces)
        classDefBy(spaces).methods.filter { AccessFlags.ABSTRACT.isSet(it.accessFlags) }.forEach { method ->
            val parameters = method.parameters()
            menu.methods.add(
                ImmutableMethod(
                    MENU, method.name, parameters.map { ImmutableMethodParameter(it, null, null) }, method.returnType,
                    AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null,
                    ImmutableMethodImplementation(6 + parameters.size, emptyList(), null, null),
                ).toMutable().apply {
                    addInstructions(
                        0,
                        """
                            invoke-static { }, $MENU->end()F
                            move-result v3
                            const/4 v1, 0x0
                            const/4 v2, 0x0
                            const/4 v4, 0x0
                            new-instance v0, ${padding.type}
                            invoke-direct { v0, v1, v2, v3, v4 }, ${padding.type}-><init>(FFFF)V
                            invoke-virtual { v0${parameters.indices.joinToString("") { ", p${it + 1}" }} }, ${padding.type}->${method.name}(${parameters.joinToString("")})F
                            move-result v0
                            return v0
                        """,
                    )
                },
            )
        }
        val pad = names.findStatic("space around the field", modifier, listOf(modifier, spaces))
        menu.addStatic(
            "m3eField", modifier, listOf(modifier), 2,
            """
                sget-object v0, $MENU->SPACE:$OBJECT
                check-cast v0, $spaces
                invoke-static { p0, v0 }, $pad
                move-result-object v0
                return-object v0
            """,
        )
        // The field is the one with 12 parameters, and the first space it gets is the one to the sides of the screen.
        val bar = method("search field") {
            returnType == "V" && AccessFlags.STATIC.isSet(accessFlags) && parameters().let { it.size == 12 && it.subList(1, 4) == listOf(STRING, "Z", "Z") && it[10] == composer }
        }
        val sides = bar.code().at("sides of the search field") { i -> i.call()?.let { it.returnType == modifier && it.types() == listOf(modifier, "F", "F", "I") } == true }
        val result = (bar.code()[sides + 1] as OneRegisterInstruction).registerA
        bar.addInstructions(sides + 2, "invoke-static/range { v$result .. v$result }, $MENU->m3eField($modifier)$modifier\nmove-result-object v$result")
    }
}
