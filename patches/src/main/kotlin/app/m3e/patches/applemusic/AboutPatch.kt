package app.m3e.patches.applemusic

import app.m3e.patches.shared.VERSION
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val ABOUT = "Lapp/m3e/extension/AboutPage;"
private const val SETTINGS = "Lcom/apple/android/music/settings2/model/SettingsViewModel;"

private object Pictures

/** The pictures on the page about these patches. */
private val picturesPatch = resourcePatch {
    execute {
        listOf("drawable" to "m3e_github.xml", "drawable-nodpi" to "m3e_swipywimpy.png").forEach { (folder, name) ->
            val picture = Pictures::class.java.classLoader!!.getResourceAsStream("m3e/drawable/$name") ?: fail("picture $name")
            get("res/$folder/$name", false).apply { parentFile.mkdirs() }.writeBytes(picture.use { it.readBytes() })
        }
    }
}

/** A row in the settings that opens a page about these patches. It is there no matter which parts are turned off. */
internal val aboutPatch: Patch = bytecodePatch {
    dependsOn(colorRolesPatch, picturesPatch)
    extendWith("extensions/extension.mpe")

    execute {
        val about = mutableClassDefBy(ABOUT)
        about.methods.first { it.name == "version" }.addInstructions(0, "const-string v0, \"$VERSION\"\nreturn-object v0")

        val method = mutableClassDefBy(SETTINGS).methods.first { it.name == "getAboutCategory" }
        val code = method.implementation!!.instructions.toList()
        fun call(at: Int) = (code[at] as? ReferenceInstruction)?.reference as? MethodReference
        // row(title, summary, ..., on click, which ones to leave out)
        val row = code.indices.mapNotNull(::call).firstOrNull { call ->
            call.name == "<init>" && call.parameterTypes.map(CharSequence::toString).let {
                it.size == 7 && it[0] == "Ljava/lang/String;" && it[1] == it[0] && it[2] == "Z" && it[3] == it[0] && it[6] == "I"
            }
        } ?: fail("rows about the app")
        val action = row.parameterTypes[5].toString()
        about.interfaces.add(action)
        about.addStatic(
            "m3eRows", "Ljava/util/List;", listOf("Ljava/util/List;"), 9,
            """
                new-instance v0, ${row.definingClass}
                invoke-static { }, $ABOUT->title()Ljava/lang/String;
                move-result-object v1
                const/4 v2, 0x0
                const/4 v3, 0x0
                const/4 v4, 0x0
                const/4 v5, 0x0
                new-instance v6, $ABOUT
                invoke-direct { v6 }, $ABOUT-><init>()V
                const/16 v7, 0x17e
                invoke-direct/range { v0 .. v7 }, ${row.definingClass}-><init>(${row.parameterTypes.joinToString("")})V
                invoke-static { v0, p0 }, $ABOUT->withRow(Ljava/lang/Object;Ljava/util/List;)Ljava/util/List;
                move-result-object v0
                return-object v0
            """,
        )
        val list = code.indices.lastOrNull { call(it)?.returnType == "Ljava/util/List;" && code[it + 1].opcode == Opcode.MOVE_RESULT_OBJECT }
            ?: fail("list about the app")
        val register = (code[list + 1] as OneRegisterInstruction).registerA
        method.addInstructions(list + 2, "invoke-static/range { v$register .. v$register }, $ABOUT->m3eRows(Ljava/util/List;)Ljava/util/List;\nmove-result-object v$register")
    }
}
