package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val TABS = "Lapp/m3e/extension/SearchTabs;"
private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"

/** The tabs above search results as a group of buttons, and a real button to show all results. */
internal val searchTabsPatch: Patch = bytecodePatch {
    dependsOn(concertCardsPatch, composeButtonsPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ searchTabsPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        val padding = names.padding(4)
        val background = names.findStatic("background", modifier, listOf(modifier, "J", names.shape))
        fun MethodReference.isSame(method: Method) = definingClass == method.definingClass && name == method.name && concertTypes() == method.parameters()

        // tab(selected, on click, modifier, enabled, text, color if selected, other color, composer, changed), which is Google's
        fun Method.isTab() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 9 && it[0] == "Z" && it[2] == modifier && it[3] == "Z" && it[5] == "J" && it[6] == "J" && it[8] == "I"
        }
        val tabs = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isTab() } } ?: fail("tabs of the search")).type)
        val tab = tabs.methods.single { it.isTab() }
        val onClick = tab.parameters()[1]
        val composer = tab.parameters()[7]
        val composerClass = composeButtons.shape.substringAfter("(").substringBefore(")").removePrefix(composeButtons.source)

        tabs.addStatic(
            "m3eTab", modifier, listOf(modifier, "Z", onClick, composerClass), 10,
            """
                ${pinnedTab?.let { "invoke-static { p0, p3, p2 }, $it\nmove-result-object p0" } ?: ""}
                invoke-static { p1 }, $TABS->source(Z)$OBJECT
                move-result-object v0
                check-cast v0, ${composeButtons.source}
                invoke-static { v0, p3 }, ${composeButtons.shape}
                move-result-object v0
                invoke-static { p2 }, $TABS->start($OBJECT)F
                move-result v1
                invoke-static { p2 }, $TABS->end($OBJECT)F
                move-result v2
                const/high16 v3, 0x40800000
                invoke-static { p0, v1, v3, v2, v3 }, $padding
                move-result-object p0
                invoke-static { p0, v0 }, ${names.clip}
                move-result-object p0
                invoke-static { }, $TABS->container()J
                move-result-wide v2
                invoke-static { p0, v2, v3, v0 }, $background
                move-result-object p0
                return-object p0
            """,
        )
        tab.apply {
            val all = concertCode()
            // Here the modifier is the one that was asked for, or an empty one. It gets a description next.
            val described = all.indexOfFirst { i -> i.concertCall()?.let { it.returnType == modifier && it.concertTypes().size == 2 && it.concertTypes()[0] == modifier } == true }
            if (described < 0) fail("modifier of tabs")
            val register = (all[described] as FiveRegisterInstruction).registerC
            val at = (described downTo 0).first { all[it].opcode == Opcode.NEW_INSTANCE }
            val inner = all.last { i -> i.concertCall()?.let { it.definingClass == definingClass && it.concertTypes().take(4) == listOf("Z", onClick, modifier, "Z") } == true } as RegisterRangeInstruction
            val first = inner.startRegister
            val composerRegister = (all.first { it.concertCall()?.concertTypes() == listOf("I", "Z") } as FiveRegisterInstruction).registerC
            addInstructions(
                at,
                """
                    invoke-static { v$register, v$first, v${first + 1}, v$composerRegister }, ${tabs.type}->m3eTab(${modifier}Z$onClick$composerClass)$modifier
                    move-result-object v$register
                    invoke-static { }, $TABS->chosenText()J
                    move-result-wide v${first + 4}
                    invoke-static { }, $TABS->otherText()J
                    move-result-wide v${first + 6}
                    move-wide/from16 p7, v${first + 6}
                """,
            )
        }
        // They are 48dp high, which includes the space around them now.
        tabs.methods.first { it.name == "<clinit>" }.apply {
            val at = concertCode().indexOfFirst { it.opcode == Opcode.SGET }
            addInstructions(at + 1, "const/high16 v${(concertCode()[at] as OneRegisterInstruction).registerA}, 0x42200000")
        }

        // Both kinds of rows, one of which can be scrolled, pass the lines on to another function.
        val rows = mutableClassDefBy((classDefByOrNull { type ->
            type.methods.any { it.parameters().take(6) == listOf("F", "F", "I", "I", "J", "J") && it.returnType == "V" } &&
                type.methods.any { it.parameters().take(4) == listOf("I", modifier, "J", "J") && it.returnType == "V" }
        } ?: fail("rows of tabs")).type)
        val row = rows.methods.single { it.parameters().take(4) == listOf("I", modifier, "J", "J") && it.returnType == "V" }
        val drawn = row.parameters()[4]
        val scrolling = rows.methods.filter { it.parameters().take(6) == listOf("F", "F", "I", "I", "J", "J") }
        fun app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.withoutLines(functions: Set<String>) {
            val at = concertCode().indexOfLast { it.concertCall()?.let { c -> c.definingClass == definingClass && it.opcode == Opcode.INVOKE_STATIC_RANGE } == true }
            var register = (concertCode()[at] as RegisterRangeInstruction).startRegister
            var smali = ""
            concertCode()[at].concertCall()!!.concertTypes().forEach { type ->
                if (type in functions) smali += """
                    const-class v$register, $type
                    invoke-static/range { v$register .. v$register }, $TABS->nothing(Ljava/lang/Class;)$OBJECT
                    move-result-object v$register
                    check-cast v$register, $type
                """
                register += if (type == "J") 2 else 1
            }
            addInstructions(at, smali)
        }
        val scroller = scrolling.first { m -> m.concertCode().any { i -> i.concertCall()?.let { c -> c.definingClass == rows.type && scrolling.any { it !== m && c.isSame(it) } } == true } }
        val divider = scroller.parameters()[8]
        row.withoutLines(setOf(drawn))
        scroller.withoutLines(setOf(drawn, divider))

        // The search itself: two tabs that share the width, and a row for kinds of results.
        fun callers(method: Method, extra: (Method) -> Boolean): List<String> {
            val found = mutableListOf<String>()
            classDefByOrNull { type ->
                if (type.methods.any { m -> m.name == "invoke" && m.concertCode().any { it.concertCall()?.isSame(method) == true } && extra(m) }) found += type.type
                false
            }
            return found
        }
        val pair = callers(tab) { m -> m.concertCode().any { it.concertCall()?.name == "iterator" } }
            .singleOrNull { type -> classDefByOrNull { it.type == type }!!.fields.none { it.type == "Ljava/util/ArrayList;" } } ?: fail("two tabs of the search")
        mutableClassDefBy(pair).methods.first { it.name == "invoke" }.apply {
            val all = concertCode()
            val call = all.indexOfFirst { it.concertCall()?.isSame(tab) == true }
            val click = (all[call] as RegisterRangeInstruction).startRegister + 1
            val at = (call downTo 0).first { all[it].opcode == Opcode.NEW_INSTANCE }
            val next = all.drop(at).first { it.opcode == Opcode.INVOKE_DIRECT } as FiveRegisterInstruction
            addInstructions(at, "invoke-static { v$click, v${next.registerD} }, $TABS->place($OBJECT$OBJECT)V")
        }
        val kinds = callers(scroller) { m -> m.concertCode().any { it.concertCall()?.name == "indexOf" } }.singleOrNull() ?: fail("kinds of results")
        mutableClassDefBy(kinds).methods.first { it.name == "invoke" }.apply {
            val at = concertCode().indexOfFirst { it.concertCall()?.isSame(scroller) == true }
            // In line with the cards. Half of a gap is added to it.
            addInstructions(at, "const/high16 v${(concertCode()[at] as RegisterRangeInstruction).startRegister}, 0x41980000")
        }

        // all(changed, defaults, composer, on click, modifier, text, has divider)
        fun MethodReference.isAll() = returnType == "V" && concertTypes() == listOf("I", "I", composer, onClick, modifier, STRING, "Z")
        val all = mutableClassDefBy((classDefByOrNull { type ->
            type.fields.any { it.type.contains("/search3/viewmodel/") } && type.methods.any { m -> m.name == "invoke" && m.concertCode().any { it.concertCall()?.isAll() == true } }
        } ?: fail("button for all results")).type)
        fun Method.isButton() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameters().let {
            it.size == 11 && it[0] == STRING && it[1] == onClick && it[2] == modifier && it[3] == "Ljava/lang/Integer;" && it[4] == "J" && it[5] == "J" && it[7] == "Z" && it[8] == composer
        }
        val button = classDefByOrNull { type -> type.methods.any { it.isButton() } }?.methods?.first { it.isButton() } ?: fail("button of the app")
        // Its last number says that the icon and the style of the text are left out. The switch is for a line around it.
        all.addStatic(
            "m3eAll", "V", listOf(composer, onClick, modifier, STRING), 17,
            """
                move-object/from16 v0, p2
                const/4 v1, 0x0
                const/high16 v2, 0x41400000
                invoke-static { v0, v1, v2, v1, v1 }, $padding
                move-result-object v2
                move-object/from16 v0, p3
                move-object/from16 v1, p1
                const/4 v3, 0x0
                invoke-static { }, $TABS->buttonText()J
                move-result-wide v4
                invoke-static { }, $TABS->button()J
                move-result-wide v6
                const/4 v8, 0x0
                const/4 v9, 0x0
                move-object/from16 v10, p0
                const/4 v11, 0x0
                const/16 v12, 0x48
                invoke-static/range { v0 .. v12 }, ${button.definingClass}->${button.name}(${button.parameters().joinToString("")})V
                return-void
            """,
        )
        all.methods.first { m -> m.name == "invoke" && m.concertCode().any { it.concertCall()?.isAll() == true } }.apply {
            val at = concertCode().indexOfFirst { it.concertCall()?.isAll() == true }
            val first = (concertCode()[at] as RegisterRangeInstruction).startRegister
            replaceInstruction(at, "invoke-static/range { v${first + 2} .. v${first + 5} }, ${all.type}->m3eAll($composer$onClick$modifier$STRING)V")
        }
    }
}
