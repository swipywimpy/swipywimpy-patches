package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method

/** Most texts, and the descriptions of playlists and albums. */
private val TEXT_VIEWS = listOf("CustomTextView", "EditorsTextParagraph").map { "Lcom/apple/android/music/common/views/$it;" }
private const val KEEP_WORDS = "Lapp/m3e/extension/KoreanLines;->keepWords(Ljava/lang/CharSequence;)Ljava/lang/CharSequence;"

/** Breaks the lines of Korean texts between words only, both in views and in Jetpack Compose. */
internal val koreanLinesPatch: Patch = bytecodePatch {
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ koreanLinesPatch }) {
        fun app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.keepWords(text: String) = addInstructions(
            0,
            "invoke-static/range { $text .. $text }, $KEEP_WORDS\nmove-result-object $text",
        )
        TEXT_VIEWS.forEach { view ->
            mutableClassDefBy(view).methods.first {
                it.name == "setText" && it.parameters() == listOf("Ljava/lang/CharSequence;", "Landroid/widget/TextView\$BufferType;")
            }.keepWords("p1")
        }

        // The function of Compose that lays out a text with more than one line.
        fun Method.isLayout() = AccessFlags.STATIC.isSet(accessFlags) && returnType == "Landroid/text/StaticLayout;" &&
            parameters().let { it.size > 10 && it[0] == "Ljava/lang/CharSequence;" && it[1] == "Landroid/text/TextPaint;" }
        val layout = classDefByOrNull { type -> type.methods.any { it.isLayout() } } ?: fail("layout of texts")
        mutableClassDefBy(layout.type).methods.first { it.isLayout() }.keepWords("p0")
    }
}
