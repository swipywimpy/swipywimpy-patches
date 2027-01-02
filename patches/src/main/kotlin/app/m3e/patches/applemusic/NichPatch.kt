package app.m3e.patches.applemusic

import app.m3e.patches.shared.Constants.APPLE_MUSIC
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

private const val NICH = "Lapp/voidhack/extension/applemusic"
private const val LOOK = "Lapp/m3e/extension/NichLook;"

/** The patches of Nich87 can come after this one, so both parts wait until all others are done. */
private val nichResourcePatch = resourcePatch {
    finalize {
        get("res/drawable/m3e_back.xml", false).writeText(
            """
            <vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp"
                android:viewportWidth="24" android:viewportHeight="24" android:autoMirrored="true">
                <path android:fillColor="#ffffffff" android:pathData="M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z" />
            </vector>
            """.trimIndent(),
        )
        // The Sing button, as large as the one on the other side and at the same height.
        // Their text fields are made in code and had a plain line. The ones of the app have their look from its layouts.
        if (get("res/drawable/m3e_field.xml").exists()) document("res/values/styles.xml").use { styles ->
            fun Element.item(name: String, value: String) = appendChild(styles.createElement("item").also {
                it.setAttribute("name", name)
                it.textContent = value
            })
            val style = styles.createElement("style").also {
                it.setAttribute("name", "M3eEditText")
                it.setAttribute("parent", "@android:style/Widget.Material.EditText")
                styles.documentElement.appendChild(it)
            }
            style.item("android:background", "@drawable/m3e_field")
            listOf("android:paddingStart", "android:paddingEnd").forEach { style.item(it, "16.0dp") }
            style.item("android:minHeight", "56.0dp")
            style.item("android:textSize", "16.0sp")
            style.item("android:textColor", "@color/m3e_on_surface")
            style.item("android:textColorHint", "@color/m3e_on_surface_variant")
            styles.elements("style").firstOrNull { it.getAttribute("name") == "AppTheme" }?.item("android:editTextStyle", "@style/M3eEditText")
        }

        val slot = get("res/layout/voidhack_sing_slot.xml")
        if (slot.exists()) document("res/layout/voidhack_sing_slot.xml").use {
            it.documentElement.set(
                "android:layout_width" to "40.0dp", "android:layout_height" to "40.0dp", "android:layout_marginBottom" to "25.0dp",
            )
        }
    }
}

/** Changes nothing where the patches of Nich87 are not there, or look different than expected. */
@Suppress("unused")
val nichPatch = bytecodePatch(
    name = "Nich87 compatibility",
    description = "Gives the Sing button and the settings pages of the Nich87 patches the Material 3 Expressive look. " +
        "Only does something if the app already has those patches.",
    default = true,
) {
    compatibleWith(APPLE_MUSIC)
    dependsOn(nichResourcePatch, colorRolesPatch)
    extendWith("extensions/extension.mpe")

    finalize {
        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun has(name: String) = classDefByOrNull { it.type == "$NICH/$name;" } != null

        if (has("predictiveback/PredictiveBack")) {
            mutableClassDefBy("$NICH/predictiveback/PredictiveBack;").methods
                .firstOrNull { it.name == "attach" && it.parameters() == listOf("Landroid/app/Dialog;", "Landroid/view/View;") }
                ?.addInstructions(0, "invoke-static { p0, p1 }, $LOOK->page(Landroid/app/Dialog;Landroid/view/View;)V")
        }

        if (has("sing/SingMixSlider")) {
            mutableClassDefBy("$NICH/sing/SingMixSlider;").methods.firstOrNull { it.name == "onDraw" }?.let { draw ->
                val code = draw.code()
                fun field(at: Int) = ((code[at] as? ReferenceInstruction)?.reference as? FieldReference)?.name
                code.indices.reversed().forEach { at ->
                    val register = (code[at] as? TwoRegisterInstruction)?.registerA
                    when (field(at)) {
                        "fillColor" -> draw.addInstructions(at + 1, "invoke-static { v$register }, $LOOK->on(I)I\nmove-result v$register")
                        "darkMic" -> draw.addInstructions(at + 1, "invoke-static { v$register }, $LOOK->onIcon(Landroid/graphics/drawable/Drawable;)V")
                    }
                }
                // The corners while it is not being dragged: a circle, whether it is on or off.
                val corner = draw.code().indexOfFirst { it.opcode == Opcode.CONST_16 && (it as NarrowLiteralInstruction).narrowLiteral == 11 }
                if (corner >= 0) draw.replaceInstruction(corner, "const/16 v${(draw.code()[corner] as OneRegisterInstruction).registerA}, 0x14")
            }
        }

        if (has("sing/SingControls\$Control")) {
            mutableClassDefBy("$NICH/sing/SingControls\$Control;").methods
                .firstOrNull { it.name == "statusContent" && it.returnType == "Landroid/view/View;" }?.let { content ->
                    val end = content.code().indexOfLast { it.opcode == Opcode.RETURN_OBJECT }
                    val view = (content.code()[end] as OneRegisterInstruction).registerA
                    content.addInstructions(end, "invoke-static { v$view }, $LOOK->panel(Landroid/view/View;)Landroid/view/View;")
                }
        }
    }
}
