package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val FLOATING = "Lcom/apple/android/music/viewmodel/FloatingElementsViewModel;"
private const val LIBRARY = "Lcom/apple/android/music/library3/LibraryComposeContentFragment;"

/**
 * New, Radio and Library have their buttons twice: in the header, which scrolls away, and floating in the same place, which
 * the app only shows after that. Here the floating ones are always there, and the header has none, so the buttons stay put.
 */
internal val stillButtonsPatch: Patch = bytecodePatch {
    executeIfNeeded({ stillButtonsPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Method.calls() = code().mapNotNull { it.call() }
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun ClassDef.creates() = methods.flatMap { it.code() }.filter { it.opcode == Opcode.NEW_INSTANCE }
            .map { ((it as ReferenceInstruction).reference as TypeReference).type }.toSet()
        fun Method.followsTitle() = calls().any { it.definingClass == FLOATING && it.name == "isPageTitleVisible" }
        /** Calls a static method with the same registers instead. */
        fun MutableMethod.redirect(at: Int, to: String) {
            val old = code()[at]
            replaceInstruction(
                at,
                if (old is RegisterRangeInstruction) {
                    "invoke-static/range { v${old.startRegister} .. v${old.startRegister + old.registerCount - 1} }, $to"
                } else {
                    val five = old as FiveRegisterInstruction
                    val used = listOf(five.registerC, five.registerD, five.registerE, five.registerF, five.registerG).take(five.registerCount)
                    "invoke-static { ${used.joinToString { "v$it" }} }, $to"
                },
            )
        }

        // show(isTitleVisible, buttons, composer, changed, default)
        val bar = mutableClassDefBy((classDefByOrNull { type -> type.methods.count { it.followsTitle() } >= 2 } ?: fail("floating buttons")).type)
        fun MethodReference.isShow() = definingClass == bar.type && returnType == "V" && types().let { it.size == 5 && it.first() == "Z" }
        val follow = bar.methods.filter { it.followsTitle() }
        val show = follow.first().calls().firstOrNull { it.isShow() } ?: fail("visibility of floating buttons")
        val shown = "${bar.type}->m3eShow(${bar.type}${show.types().joinToString("")})V"
        follow.forEach { method -> method.redirect(method.code().indexOfFirst { it.call()?.isShow() == true }, shown) }
        bar.addStatic(
            "m3eShow", "V", listOf(bar.type) + show.types(), 6,
            """
                const/4 p1, 0x0
                invoke-virtual/range { p0 .. p5 }, $show
                return-void
            """,
        )

        // New and Radio: header(modifier, title, hasDivider, hasButtons, padding, composer, changed, default)
        val names = ComposeNames(this)
        val floating = mutableSetOf<String>()
        classDefByOrNull { type ->
            if (type.type != bar.type && "invoke" in type.methods.map { it.name } && type.methods.any { method ->
                    method.calls().any { call -> call.definingClass == bar.type && follow.any { it.name == call.name && it.parameters() == call.types() && call.types().size == 3 } }
                }
            ) {
                floating += type.type
            }
            false
        }
        fun MethodReference.isHeader() = returnType == "V" && types().let {
            it.size == 8 && it[0] == names.modifier && it[1] == "Ljava/lang/String;" && it[2] == "Z" && it[3] == "Z" && it[6] == "I" && it[7] == "I"
        }
        var pages = mutableSetOf<String>()
        classDefByOrNull { type ->
            if (type.type.startsWith("Lcom/apple/") && type.creates().any { it in floating }) pages += type.type
            false
        }
        if (pages.size < 2) fail("pages with floating buttons")
        val seen = mutableSetOf<String>()
        var headers = 0
        repeat(4) {
            val next = mutableSetOf<String>()
            classDefByOrNull { type ->
                if (type.type in pages && seen.add(type.type)) next += type.creates()
                false
            }
            next.removeAll(seen)
            classDefByOrNull { type ->
                if (type.type in next && type.methods.any { method -> method.calls().any { it.isHeader() } }) {
                    val method = mutableClassDefBy(type.type).methods.first { m -> m.calls().any { it.isHeader() } }
                    val at = method.code().indexOfFirst { it.call()?.isHeader() == true }
                    val header = method.code()[at].call()!!
                    val owner = mutableClassDefBy(header.definingClass)
                    if (owner.methods.none { it.name == "m3eHeader" }) {
                        owner.addStatic(
                            "m3eHeader", "V", header.types(), 8,
                            """
                                const/4 p3, 0x0
                                invoke-static/range { p0 .. p7 }, $header
                                return-void
                            """,
                        )
                    }
                    method.redirect(at, "${owner.type}->m3eHeader(${header.types().joinToString("")})V")
                    headers++
                }
                false
            }
            pages = next
        }
        if (headers < 2) fail("header of pages")

        // Library: buttons(list, composer, changed), which are used by the header, by the floating bar, and by themselves.
        val library = mutableClassDefBy(LIBRARY)
        fun MethodReference.isButtons() = definingClass == LIBRARY && returnType == "V" &&
            types().let { it.size == 3 && it[0] == "Ljava/util/List;" && it[2] == "I" }
        val users = mutableSetOf<String>()
        classDefByOrNull { type ->
            if (type.type != LIBRARY && type.methods.any { method -> method.calls().any { it.isButtons() } }) users += type.type
            false
        }
        val again = library.methods.filter { it.returnType == "V" && it.parameters().let { p -> p.size == 3 && p[0] == "Ljava/util/List;" && p[2] == "I" } }
        fun Method.created() = code().filter { it.opcode == Opcode.NEW_INSTANCE }.map { ((it as ReferenceInstruction).reference as TypeReference).type }
        val header = library.methods.filter { it !in again }.flatMap { it.created() }.filter { it in users }.toSet().singleOrNull()
            ?: fail("Library header")
        val method = mutableClassDefBy(header).methods.first { m -> m.calls().any { it.isButtons() } }
        val at = method.code().indexOfFirst { it.call()?.isButtons() == true }
        val types = listOf(LIBRARY) + method.code()[at].call()!!.types()
        library.addStatic("m3eNone", "V", types, 4, "return-void")
        method.redirect(at, "$LIBRARY->m3eNone(${types.joinToString("")})V")
    }
}
