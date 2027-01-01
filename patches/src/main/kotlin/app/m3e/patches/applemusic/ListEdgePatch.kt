package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation

private const val EDGE = "Lapp/m3e/extension/ListEdge;"
private const val LIST = "Landroidx/recyclerview/widget/RecyclerView;"
private const val REFRESH = "Landroidx/swiperefreshlayout/widget/SwipeRefreshLayout;"

/** Sheets and pages of their own, whose lists begin below a title or a search field. The ones on the tabs are found while they are shown. */
private val SHEETS = mapOf(
    "fragment_select_playlist" to "grouping_recycler",
    "fragment_suggested_picker" to "grouping_recycler",
    "fragment_manage_collaborators" to "recycler_view",
    "fragment_share_lyrics_action_sheet" to "lyrics_picker_recycler",
    "activity_onboard_search_artist" to "search_results_recyclerview",
)

private val sheetFadePatch: Patch = resourcePatch {
    executeIfNeeded({ sheetFadePatch }) {
        SHEETS.forEach { (name, list) ->
            document("res/layout/$name.xml").use {
                (it.elements().firstOrNull { view -> view.getAttribute("android:id") == "@id/$list" } ?: fail("list in $name"))
                    .set("android:requiresFadingEdge" to "vertical", "android:fadingEdgeLength" to "32.0dp")
            }
        }
    }
}

/** Lists fade in and out softly at their top, and the circle that refreshes them has the colors of the theme. */
internal val listEdgePatch: Patch = bytecodePatch {
    dependsOn(sheetFadePatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ listEdgePatch }) {
        // Only asked for lists that have a fade.
        val list = mutableClassDefBy(LIST)
        fun strength(name: String, registers: Int, code: String) {
            if (list.methods.any { it.name == name }) fail("fade of lists")
            list.methods.add(
                ImmutableMethod(
                    LIST, name, emptyList(), "F", AccessFlags.PROTECTED.value, null, null,
                    ImmutableMethodImplementation(registers, emptyList(), null, null),
                ).toMutable().apply { addInstructions(0, code) },
            )
        }
        strength(
            "getTopFadingEdgeStrength", 2,
            """
                invoke-virtual { p0 }, Landroid/view/View;->computeVerticalScrollOffset()I
                move-result v0
                invoke-static { p0, v0 }, $EDGE->fade(Landroid/view/View;I)F
                move-result v0
                return v0
            """,
        )
        // The blur behind the tab bar is there already.
        strength("getBottomFadingEdgeStrength", 2, "const/4 v0, 0x0\nreturn v0")

        val refresh = mutableClassDefBy(REFRESH)
        // The one that moves the circle along with the finger: the only one that sets its size by itself.
        fun Method.sizes() = implementation?.instructions?.withIndex()?.filter { (_, it) ->
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name.let { name -> name == "setScaleX" || name == "setScaleY" }
        }.orEmpty().map { it.index }
        val pull = refresh.methods.singleOrNull { it.parameters() == listOf("F") && it.name != "setAnimationProgress" && it.sizes().size == 2 } ?: fail("pull of lists")
        val (width, height) = pull.sizes()
        val circle = (pull.implementation!!.instructions[width] as FiveRegisterInstruction).registerC
        pull.replaceInstruction(width, "invoke-static { v$circle, p1 }, $EDGE->grow(Landroid/view/View;F)V")
        pull.replaceInstruction(height, "nop")

        val made = refresh.methods.first { it.name == "<init>" && it.parameters().size == 2 }
        made.addInstructions(
            made.implementation!!.instructions.indexOfLast { it.opcode == Opcode.RETURN_VOID },
            """
                invoke-static { p0 }, $EDGE->flatten(Landroid/view/ViewGroup;)V
                invoke-static { }, $EDGE->circle()I
                move-result v0
                invoke-virtual { p0, v0 }, $REFRESH->setProgressBackgroundColorSchemeColor(I)V
                invoke-static { }, $EDGE->arrow()[I
                move-result-object v0
                invoke-virtual { p0, v0 }, $REFRESH->setColorSchemeColors([I)V
            """,
        )
    }
}
