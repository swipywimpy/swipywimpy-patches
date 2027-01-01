package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val OBJECT = "Ljava/lang/Object;"
private const val COMPOSE_VIEW = "Landroidx/compose/ui/platform/a;"

/** The type of Compose states, which have a method "getValue". */
internal lateinit var readableState: String

/** Gives the extension access to the states and views of Jetpack Compose. */
internal val composeStatePatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ composeStatePatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)
        fun find(what: String, matches: (ClassDef) -> Boolean) = classDefByOrNull(matches) ?: fail(what)

        // Compose states, by the names of their only methods, which the app has kept.
        val state = find("state") { type ->
            type.methods.singleOrNull()?.let { it.name == "setValue" && it.parameters() == listOf(OBJECT) } == true && type.interfaces.size == 1
        }
        val readable = state.interfaces.single()
        readableState = readable
        // The ones for numbers have more interfaces than this general one.
        val stateClass = find("kind of state") { type ->
            "Landroid/os/Parcelable;" in type.interfaces && classDefByOrNull { it.type == type.superclass }?.interfaces?.singleOrNull()
                ?.let { kind -> classDefByOrNull { it.type == kind }?.interfaces?.contains(state.type) } == true
        }
        val access = mutableClassDefBy("Lapp/m3e/extension/ComposeState;")
        fun fill(name: String, smali: String) = access.methods.first { it.name == name }.addInstructions(0, smali)
        fill(
            "create",
            """
                invoke-static { p0 }, ${ComposeNames(this).findStatic("new state", stateClass.type, listOf(OBJECT))}
                move-result-object p0
                return-object p0
            """,
        )
        fill(
            "get",
            """
                check-cast p0, $readable
                invoke-interface { p0 }, $readable->getValue()$OBJECT
                move-result-object p0
                return-object p0
            """,
        )
        fill(
            "set",
            """
                check-cast p0, ${state.type}
                invoke-interface { p0, p1 }, ${state.type}->setValue($OBJECT)V
                return-void
            """,
        )

        // Android asks a Compose view if it can scroll at the last touch. This asks the same for any place.
        val view = mutableClassDefBy(COMPOSE_VIEW)
        val scroll = view.methods.first { it.name == "canScrollVertically" }.code()
        val helper = scroll.first { it.opcode == Opcode.IGET_OBJECT }.field()!!
        val canScroll = scroll.firstNotNullOf { it.call() }
        if (canScroll.types() != listOf("I", "J", "Z")) fail("scroll check")
        view.addStatic(
            "m3eCanScroll", "Z", listOf("Landroid/view/View;", "J", "I"), 9,
            """
                check-cast p0, $COMPOSE_VIEW
                iget-object v0, p0, $helper
                move v1, p3
                move-wide v2, p1
                const/4 v4, 0x1
                invoke-virtual { v0, v1, v2, v3, v4 }, $canScroll
                move-result v0
                return v0
            """,
        )
        fill(
            "canScroll",
            """
                invoke-static { p0, p1, p2, p3 }, $COMPOSE_VIEW->m3eCanScroll(Landroid/view/View;JI)Z
                move-result p0
                return p0
            """,
        )
    }
}
