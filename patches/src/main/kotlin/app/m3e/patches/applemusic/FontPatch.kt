package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import java.nio.ByteBuffer

private object Fonts

private const val MAIN = "sf_pro_android_ui"
private const val ROUNDED = "sf_pro_rounded_android_ui"
private const val AXES = "[Landroid/graphics/fonts/FontVariationAxis;"

private val WEIGHTS = listOf("regular", "medium", "semibold", "bold", "black")
private val SCRIPTS = listOf(
    "arabic", "armenian", "bangla", "devanagari", "georgian", "gujarati", "gurmukhi", "hebrew", "kannada", "malayalam",
    "odia", "tamil", "telugu",
)

/** Finds a table of a font file. */
private fun ByteBuffer.table(name: String) = (0 until getShort(4)).map { 12 + 16 * it }
    .firstOrNull { at -> String(ByteArray(4) { get(at + it) }, Charsets.US_ASCII) == name }?.let { getInt(it + 8) }
    ?: throw PatchException("A font has no table \"$name\"")

/** Gives a font the line height of another one, because all screens are made for that. The letters stay the same. */
private fun ByteArray.withLinesOf(other: ByteArray): ByteArray {
    val from = ByteBuffer.wrap(other)
    val result = copyOf()
    val to = ByteBuffer.wrap(result)
    val scale = to.getShort(to.table("head") + 18).toDouble() / from.getShort(from.table("head") + 18)
    fun copy(table: String, at: Int, source: String = table, sourceAt: Int = at) =
        to.putShort(to.table(table) + at, Math.round(from.getShort(from.table(source) + sourceAt) * scale).toInt().toShort())
    // The lowest and the highest point, which become the space around the first and the last line.
    copy("head", 38)
    copy("head", 42)
    // Above the line, below it, and between lines. The new font has the same numbers in two places.
    listOf(4, 6, 8).forEach {
        copy("hhea", it)
        copy("OS/2", it + 64, "hhea", it)
    }
    // The heights for Windows, which are much larger in the new font. Some phones seem to use them as well.
    copy("OS/2", 74)
    copy("OS/2", 76)
    // Which of these to prefer is a flag, and the old font does not have it.
    val flags = to.table("OS/2") + 62
    to.putShort(flags, (to.getShort(flags).toInt() and 0x80.inv()).toShort())
    // Baselines of other scripts, which the old font does not have either. An unknown name makes this table unused.
    (0 until to.getShort(4)).map { 12 + 16 * it }.firstOrNull { to.getInt(it) == 0x42415345 }?.let { to.putInt(it, 0x42415358) }
    return result
}

private val fontFilesPatch: Patch = resourcePatch {
    executeIfNeeded({ fontFilesPatch }) {
        fun bundled(name: String) = Fonts::class.java.classLoader!!.getResourceAsStream("m3e/font/$name")?.use { it.readBytes() }
            ?: throw PatchException("Missing bundled font file $name")
        fun font(name: String) = get("res/font/$name").also {
            if (!it.exists()) throw PatchException("The font \"$name\" was not found, this app version is not supported")
        }

        // The app finds its fonts by these names, so only the contents are new.
        val original = font("$MAIN.ttf").readBytes()
        val google = bundled("google_sans_flex.ttf").withLinesOf(original)
        font("$MAIN.ttf").writeBytes(google)
        font("$ROUNDED.ttf").writeBytes(google)
        get("assets/fonts/GoogleSansFlex-OFL.txt", false).apply { parentFile.mkdirs() }.writeBytes(bundled("OFL.txt"))
        get("assets/fonts/RobotoFlex-OFL.txt", false).writeBytes(bundled("RobotoFlex-OFL.txt"))

        // Other scripts come from the fonts of the phone, which are used for everything that a font does not have. These
        // files are still loaded, so they become one that only has numbers.
        val numbers = font("roboto_medium_numbers.ttf").readBytes()
        SCRIPTS.flatMap { listOf("sf_$it.ttf", "sf_${it}_rounded.ttf") }
            .map { get("res/font/$it") }.filter { it.exists() }.forEach { it.writeBytes(numbers) }

        // The old font had Cyrillic and Greek letters, but the new one does not. Some phones, such as those from Samsung, have them in
        // fewer weights, and lyrics looked thin. The app tries the fonts of other scripts before those of the phone, with the same
        // weight, so one of them becomes the other variable font of Material.
        val letters = bundled("roboto_flex.ttf").withLinesOf(original)
        listOf("sf_armenian.ttf", "sf_armenian_rounded.ttf").forEach { font(it).writeBytes(letters) }

        WEIGHTS.forEach { weight ->
            SCRIPTS.map { "${weight}_$it" }.forEach { name ->
                font("$name.xml")
                document("res/font/$name.xml").use { it.elements("font").forEach { font -> font.set("android:font" to "@font/$MAIN") } }
            }
            document("res/font/${weight}_rounded.xml").use {
                it.elements("font").forEach { font ->
                    font.set("android:fontVariationSettings" to font.getAttribute("android:fontVariationSettings") + ", 'ROND' 100")
                }
            }
        }

        // The heaviest weight is much heavier than in the old font. Large titles in Material 3 Expressive are bold.
        (listOf("black", "black_rounded") + SCRIPTS.map { "black_$it" }).forEach { name ->
            document("res/font/$name.xml").use {
                it.elements("font").forEach { font ->
                    font.set(
                        "android:fontWeight" to "700",
                        "android:fontVariationSettings" to font.getAttribute("android:fontVariationSettings").replace("1000", "700"),
                    )
                }
            }
        }

        // The app moves the letters of its old font closer together, depending on their size. The new one does not need that.
        document("res/values/bools.xml").use {
            it.setValues("bool", mapOf("should_apply_letter_spacing_sf_font" to "false", "skip_letter_spacing_nav_tabs" to "true"))
        }

        // Dialogs and other parts from Google's own libraries use the font of the system.
        val system = mapOf(
            "sans-serif" to "regular", "sans-serif-light" to "regular", "sans-serif-medium" to "medium",
            "@string/m3_ref_typeface_brand_regular" to "regular", "@string/m3_ref_typeface_plain_regular" to "regular",
            "@string/m3_ref_typeface_brand_medium" to "medium", "@string/m3_ref_typeface_plain_medium" to "medium",
        )
        document("res/values/styles.xml").use { styles ->
            styles.elements("item").filter { it.getAttribute("name").substringAfter(':') == "fontFamily" }.forEach { item ->
                system[item.textContent.trim()]?.let { item.textContent = "@font/$it" }
            }
        }
    }
}

internal val fontPatch: Patch = bytecodePatch {
    dependsOn(fontFilesPatch, koreanLinesPatch, textLinesPatch)
    extendWith("extensions/extension.mpe")

    // The app sets the weight and the optical size of its fonts by code: font(context, id, axes, weight).
    executeIfNeeded({ fontPatch }) {
        val parameters = listOf("Landroid/content/Context;", "I", AXES, "I")
        val font = "Landroid/graphics/fonts/Font;"
        val owner = classDefByOrNull { type -> type.methods.any { it.returnType == font && it.parameters() == parameters } }
            ?: throw PatchException("The code that loads fonts was not found, this app version is not supported")
        mutableClassDefBy(owner.type).methods.first { it.returnType == font && it.parameters() == parameters }.addInstructions(
            0,
            """
                invoke-static { p0, p1, p2 }, Lapp/m3e/extension/Fonts;->axes(Landroid/content/Context;I$AXES)$AXES
                move-result-object p2
            """,
        )

        // Google's own parts for Jetpack Compose have the font of the phone: font(name or null, weight, italic or not).
        val typeface = "Landroid/graphics/Typeface;"
        fun Method.isSystemFont() = returnType == typeface && AccessFlags.STATIC.isSet(accessFlags) && parameters().let { it.size == 3 && it[0] == "Ljava/lang/String;" && it[2] == "I" } &&
            implementation?.instructions?.any { ((it as? ReferenceInstruction)?.reference as? FieldReference)?.toString() == "$typeface->DEFAULT:$typeface" } == true
        val system = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isSystemFont() } } ?: fail("font of the phone")).type).methods.first { it.isSystemFont() }
        val weight = classDefBy(system.parameters()[1]).instanceFields.singleOrNull { it.type == "I" } ?: fail("weight of fonts")
        system.addInstructionsWithLabels(
            0,
            """
                iget v0, p1, $weight
                invoke-static { p0, v0, p2 }, Lapp/m3e/extension/Fonts;->system(Ljava/lang/String;II)$typeface
                move-result-object v0
                if-eqz v0, :other
                return-object v0
            """,
            ExternalLabel("other", system.getInstruction(0)),
        )
    }
}
