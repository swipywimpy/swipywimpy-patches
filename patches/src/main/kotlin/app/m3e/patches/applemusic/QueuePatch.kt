package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation

private const val VIEW_MODEL = "Lcom/apple/android/music/player/queuefa/NewPlayerQueueViewModel;"
private const val QUEUE_PAGE = "Lcom/apple/android/music/player/fragment/NewPlayerQueueViewFragment;"
private const val DRAWABLES = "Landroid/graphics/drawable/"

/** The songs in the queue and the history of the player, as groups of cards. Their colors come from RowBackground. */
private val queueRowsPatch: Patch = resourcePatch {
    executeIfNeeded({ queueRowsPatch }) {
        // The app has an older page of the queue as well.
        listOf("new_fragment_player_queue_view", "fragment_player_queue_sheet").forEach { name ->
            document("res/layout/$name.xml").use {
                val list = it.view("queue_main_content")
                val fade = it.createElement("app.m3e.extension.QueueFade")
                fade.set("android:layout_width" to "fill_parent", "android:layout_height" to "fill_parent")
                list.parentNode.replaceChild(fade, list)
                fade.appendChild(list)
            }
        }
        mapOf(
            "small_list_d_upnext_item" to "upnext_item_container",
            "small_list_d_upnext_shareplay_item" to "upnext_item_container",
            "small_list_d_history_item" to "history_item_container",
        ).forEach { (file, id) ->
            document("res/layout/$file.xml").use {
                val row = it.view(id)
                // Both kinds of rows are equally high, with the covers in line with the one of the current song.
                row.set(
                    "android:background" to null,
                    "android:paddingTop" to null,
                    "android:paddingBottom" to null,
                    "android:layout_height" to "66.0dp",
                    "android:paddingStart" to "32.0dp",
                )
                // The same sides, height and spaces around the cover as in playlists.
                val card = it.createElement("app.m3e.extension.RowBackground")
                card.set(
                    "android:layout_width" to "0.0dp",
                    "android:layout_height" to "0.0dp",
                    "android:paddingStart" to "20.0dp",
                    "android:paddingEnd" to "20.0dp",
                )
                row.insertBefore(card, row.firstChild)
                if (id == "history_item_container") {
                    it.view("list_profile_icon").set("android:layout_marginEnd" to "12.0dp")
                } else {
                    it.view("begin_barrier").set("app:barrierMargin" to "12.0dp")
                    it.view("list_right_icon").set("android:paddingEnd" to "32.0dp")
                }
            }
        }
    }
}

private fun Method.firstRow() = implementation?.instructions?.firstNotNullOfOrNull {
    ((it as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf { call ->
        call.definingClass == "Landroidx/recyclerview/widget/LinearLayoutManager;" && call.returnType == "I" && call.parameterTypes.isEmpty()
    }
}

private fun MutableClass.addMethod(name: String, returns: String, registers: Int, of: String, smali: String) {
    if (methods.any { it.name == name }) fail("the queue without $name")
    interfaces.add(of)
    methods.add(
        ImmutableMethod(
            type, name, null, returns, AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null,
            ImmutableMethodImplementation(registers, emptyList(), null, null),
        ).toMutable().apply { addInstructionsWithLabels(0, smali) },
    )
}

internal val queuePatch: Patch = bytecodePatch {
    dependsOn(queueRowsPatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ queuePatch }) {
        // The drawing beside a song that is swiped away: first a color, and then a bin on it.
        fun Method.draws() = implementation?.instructions?.toList().orEmpty().mapIndexedNotNull { index, instruction ->
            val call = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            index.takeIf { call?.name == "draw" && call.definingClass.startsWith(DRAWABLES) }
        }
        fun Method.isSwipe() = parameterTypes.size == 7 && parameterTypes[0].toString() == "Landroid/graphics/Canvas;" && draws().size == 2
        val type = classDefByOrNull { type -> type.fields.any { it.type == VIEW_MODEL } && type.methods.any { it.isSwipe() } }
            ?: fail("swiping songs of the queue away")
        val swipe = mutableClassDefBy(type).methods.first { it.isSwipe() }
        swipe.draws().zip(listOf("drawCard(${DRAWABLES}ColorDrawable;", "drawIcon(${DRAWABLES}Drawable;")).forEach { (index, draw) ->
            val call = swipe.implementation!!.instructions.toList()[index] as FiveRegisterInstruction
            swipe.replaceInstruction(
                index,
                "invoke-static { v${call.registerC}, v${call.registerD} }, Lapp/m3e/extension/QueueDelete;->${draw}Landroid/graphics/Canvas;)V",
            )
        }

        // The page listens for songs that are added to or removed from its list.
        fun Method.isChange() = returnType == "V" && parameterTypes.map { it.toString() } == listOf("I", "I")
        val listener = classDefByOrNull { type ->
            type.superclass?.startsWith("Landroidx/recyclerview/widget/RecyclerView\$") == true &&
                type.fields.count() == 2 && type.fields.any { it.type == QUEUE_PAGE } && type.methods.count { it.isChange() } >= 3
        } ?: fail("changes of the queue")
        val field = listener.fields.first { it.type == QUEUE_PAGE }
        // When the player opens, the page goes to the first song that is still to come if this switch is on.
        val page = mutableClassDefBy(QUEUE_PAGE)
        val slide = page.methods.firstOrNull { it.name == "onBottomSheetSlide" && it.parameters() == listOf("F") } ?: fail("the start of the queue")
        val switch = slide.implementation!!.instructions.first { it.opcode == Opcode.IGET_BOOLEAN }.let { (it as ReferenceInstruction).reference }
        // It uses the list, and the position of the heading before that song in the adapter.
        val fields = slide.implementation!!.instructions.mapNotNull { (it as? ReferenceInstruction)?.reference as? FieldReference }
        val adapter = fields.first { field -> fields.any { it.definingClass == field.type && it.type == "I" } }
        val heading = fields.first { it.definingClass == adapter.type && it.type == "I" }
        val manager = fields.first { it.definingClass == QUEUE_PAGE && it != adapter && it.type.startsWith("L") }
        // The heading above the list depends on the position of the first row, which is asked for while scrolling.
        val first = classDefByOrNull { type ->
            type.superclass?.startsWith("Landroidx/recyclerview/widget/RecyclerView\$") == true &&
                type.fields.any { it.type == QUEUE_PAGE } && type.methods.any { it.firstRow() != null }
        }?.methods?.firstNotNullOf { it.firstRow() } ?: fail("the first row of the queue")
        page.addMethod("run", "V", 2, "Ljava/lang/Runnable;", """
            const/4 v0, 0x1
            iput-boolean v0, p0, $switch
            const/4 v0, 0x0
            invoke-virtual { p0, v0 }, $QUEUE_PAGE->onBottomSheetSlide(F)V
            return-void
        """)
        page.addMethod("getAsInt", "I", 3, "Ljava/util/function/IntSupplier;", """
            iget-object v0, p0, $manager
            if-eqz v0, :unknown
            invoke-virtual { v0 }, $first
            move-result v0
            iget-object v1, p0, $adapter
            if-eqz v1, :unknown
            iget v1, v1, $heading
            sub-int/2addr v0, v1
            add-int/lit8 v0, v0, -0x1
            return v0
            :unknown
            const/4 v0, 0x0
            return v0
        """)
        mutableClassDefBy(listener).methods.filter { it.isChange() }.forEach {
            // After a song is removed, the page skips the next update of the heading, which can be the one that matters.
            it.implementation!!.instructions.toList().forEachIndexed { index, instruction ->
                if (instruction.opcode == Opcode.IPUT_BOOLEAN) it.replaceInstruction(index, "nop")
            }
            it.addInstructions(
                0,
                """
                    iget-object p1, p0, ${listener.type}->${field.name}:$QUEUE_PAGE
                    invoke-static { p1 }, Lapp/m3e/extension/QueueHeading;->setPage(Ljava/lang/Runnable;)V
                    invoke-virtual { p1 }, $QUEUE_PAGE->getRecyclerView()Landroidx/recyclerview/widget/RecyclerView;
                    move-result-object p1
                    invoke-static { p1 }, Lapp/m3e/extension/QueueHeading;->onChange(Landroid/view/View;)V
                """,
            )
        }
    }
}
