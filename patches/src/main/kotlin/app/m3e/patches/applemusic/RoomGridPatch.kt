package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

private const val RECYCLER = "Landroidx/recyclerview/widget/RecyclerView;"
private const val GRID = "Landroidx/recyclerview/widget/GridLayoutManager;"
private const val ROOMS = "Lcom/apple/android/music/room/"

/** The covers of genres and the like, with the corners of all other covers: 16dp. */
private val roomCoverPatch: Patch = resourcePatch {
    executeIfNeeded({ roomCoverPatch }) {
        listOf("grid_b", "grid_b_square").forEach { name ->
            document("res/layout/$name.xml").use {
                (it.getElementsByTagName("com.apple.android.music.common.CustomImageView").item(0) as? Element ?: fail("cover in $name"))
                    .set("app:roundedCornerRadius" to "@dimen/corner_radius_m")
            }
        }
    }
}

/** Pages with a grid of covers that open from a heading, such as the genres on New. */
internal val roomGridPatch: Patch = bytecodePatch {
    dependsOn(roomCoverPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ roomGridPatch }) {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun Instruction.field() = (this as? ReferenceInstruction)?.reference as? FieldReference
        // offsets(space, item, list, state), where the class above sets the space and these only add to it.
        fun Method.isOffsets() = returnType == "V" && parameters().let {
            it.size == 4 && it[0] == "Landroid/graphics/Rect;" && it[1] == "Landroid/view/View;" && it[2] == RECYCLER
        }
        fun Method.superCall() = code().indexOfFirst { it.opcode == Opcode.INVOKE_SUPER && it.call()!!.let { c -> c.name == name && c.parameterTypes.size == 4 } }

        // The one for grids says so, if it is used with something else.
        val spaces = classDefByOrNull { type -> type.methods.any { it.isOffsets() && "Bad layout params" in it.strings() } } ?: fail("space between covers")
        val reads = spaces.methods.first { it.isOffsets() }.code()
        val columns = reads.firstNotNullOfOrNull { i -> i.field()?.takeIf { i.opcode == Opcode.IGET && it.definingClass == GRID } } ?: fail("columns of a grid")
        val at = reads.indexOfFirst { it.field()?.toString() == columns.toString() }
        val (column, span) = reads.drop(at + 1).filter { it.opcode == Opcode.IGET }.take(2).map { it.field()!! }
        if (column.definingClass != span.definingClass || !column.definingClass.startsWith(GRID.dropLast(1) + "$")) fail("column of a cover")
        val manager = reads.firstNotNullOfOrNull { i -> i.call()?.takeIf { it.definingClass == RECYCLER && it.name == "getLayoutManager" } } ?: fail("grid of covers")

        // They either belong to these pages, or keep one of them.
        val users = mutableListOf<String>()
        classDefByOrNull { type ->
            if (type.superclass == spaces.type && type.methods.any { it.isOffsets() && it.superCall() >= 0 } &&
                (type.type.startsWith(ROOMS) || type.fields.any { it.type.startsWith(ROOMS) })
            ) users += type.type
            false
        }
        if (users.size != 3) fail("pages with a grid of covers (${users.size})")
        mutableClassDefBy(spaces.type).addStatic(
            "m3ePlace", "V", listOf("Landroid/graphics/Rect;", "Landroid/view/View;", RECYCLER), 8,
            """
                invoke-virtual { p2 }, $manager
                move-result-object v0
                instance-of v1, v0, $GRID
                if-eqz v1, :other
                check-cast v0, $GRID
                iget v2, v0, $columns
                invoke-virtual { p1 }, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup${'$'}LayoutParams;
                move-result-object v0
                instance-of v1, v0, ${column.definingClass}
                if-eqz v1, :other
                check-cast v0, ${column.definingClass}
                iget v3, v0, $column
                iget v4, v0, $span
                move-object v0, p0
                move-object v1, p1
                invoke-static { v0, v1, v2, v3, v4 }, Lapp/m3e/extension/RoomGrid;->place(Landroid/graphics/Rect;Landroid/view/View;III)V
                :other
                return-void
            """,
        )
        users.forEach { name ->
            val method = mutableClassDefBy(name).methods.first { it.isOffsets() }
            val call = method.superCall()
            val registers = method.code()[call] as FiveRegisterInstruction
            method.addInstructions(
                call + 1,
                "invoke-static { v${registers.registerD}, v${registers.registerE}, v${registers.registerF} }, " +
                    "${spaces.type}->m3ePlace(Landroid/graphics/Rect;Landroid/view/View;$RECYCLER)V",
            )
        }
    }
}
