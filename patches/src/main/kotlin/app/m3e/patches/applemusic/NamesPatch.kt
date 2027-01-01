package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable

private const val NAMES = "Lapp/m3e/extension/Names;"
private const val TEXT = "Ljava/lang/String;"
private const val MODELS = "Lcom/apple/android/music/mediaapi/models"
private const val COLLECTION = "Lcom/apple/android/music/collection/mediaapi"

private object NamesTable

private val namesResourcePatch = resourcePatch {
    execute {
        // language, favorite songs, title and summary of the transfer. The first line is for all others.
        val lines = NamesTable::class.java.classLoader!!.getResourceAsStream("m3e/names.tsv")!!
            .use { it.readBytes().decodeToString() }.lines().filter(String::isNotEmpty).map { it.split('\t') }
        for ((language, favorites, title, summary) in lines) {
            val path = if (language == "-") "res/values/strings.xml" else "res/values-$language/strings.xml"
            if (!get(path).exists()) continue
            document(path).use {
                it.putValues("string", mapOf("m3e_favorite_songs" to favorites, "m3e_transfer_title" to title, "m3e_transfer_summary" to summary))
            }
        }
    }
}

/** Shows the names that the server sends in the language of the app. */
internal val namesPatch: Patch = bytecodePatch {
    dependsOn(namesResourcePatch)
    extendWith("extensions/extension.mpe")

    execute {
        val playlist = mutableClassDefBy("$MODELS/Playlist;")
        if (playlist.methods.any { it.name == "getTitle" && it.parameterTypes.isEmpty() }) fail("name of a playlist")
        playlist.methods.add(
            ImmutableMethod(
                playlist.type, "getTitle", emptyList(), TEXT, AccessFlags.PUBLIC.value, null, null,
                ImmutableMethodImplementation(3, emptyList(), null, null),
            ).toMutable().apply {
                addInstructions(
                    0,
                    """
                        invoke-super { p0 }, $MODELS/MediaEntity;->getTitle()$TEXT
                        move-result-object v0
                        invoke-virtual { p0 }, ${playlist.type}->isFavoritePlaylist()Z
                        move-result v1
                        invoke-static { v0, v1 }, $NAMES->playlist(${TEXT}Z)$TEXT
                        move-result-object v0
                        return-object v0
                    """,
                )
            },
        )

        // The list of playlists in the library still has an older kind. Its own name replaces the playlist in the same register.
        val item = "Lcom/apple/android/music/model/PlaylistCollectionItem;"
        mutableClassDefBy("Lcom/apple/android/music/model/Playlist;").methods.first { it.name == "getTitle" && it.parameterTypes.isEmpty() }.apply {
            implementation!!.instructions.toList().let { code -> code.indices.reversed().filter { code[it].opcode == Opcode.RETURN_OBJECT } }.forEach { at ->
                val register = (implementation!!.instructions.toList()[at] as OneRegisterInstruction).registerA
                addInstructions(at, "invoke-static { v$register }, $NAMES->item($TEXT)$TEXT\nmove-result-object v$register")
            }
            addInstructions(
                0,
                """
                    instance-of v0, p0, $item
                    if-eqz v0, :other
                    move-object v0, p0
                    check-cast v0, $item
                    invoke-virtual { v0 }, $item->isFavoritesPlaylist()Z
                    move-result v0
                    :other
                    invoke-static { v0 }, $NAMES->isFavorites(Z)V
                """,
            )
        }

        // The page of a playlist takes its name from somewhere else.
        var found = 0
        for (type in listOf("$COLLECTION/controller/PlaylistPageController;", "$COLLECTION/fragment/PlaylistFragment;")) {
            for (method in mutableClassDefBy(type).methods) {
                val code = method.implementation?.instructions?.toList() ?: continue
                for (at in code.indices.reversed()) {
                    val call = (code[at] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                    if (call.name != "getName" || call.definingClass != "$MODELS/internals/Attributes;") continue
                    if (code.getOrNull(at + 1)?.opcode != Opcode.MOVE_RESULT_OBJECT) continue
                    val register = (code[at + 1] as OneRegisterInstruction).registerA
                    method.addInstructions(at + 2, "invoke-static/range { v$register .. v$register }, $NAMES->shown($TEXT)$TEXT\nmove-result-object v$register")
                    found++
                }
            }
        }
        if (found == 0) fail("name on the page of a playlist")

        val bag = mutableClassDefBy("Lcom/apple/android/music/storeapi/model/BagConfig;")
        for ((getter, own) in listOf("getMliEntrySettingsTitle" to "transferTitle", "getMliEntrySettingsSummary" to "transferSummary")) {
            val method = bag.methods.firstOrNull { it.name == getter } ?: fail("transfer of music")
            val end = method.implementation!!.instructions.indexOfLast { it.opcode == Opcode.RETURN_OBJECT }
            val register = (method.implementation!!.instructions.toList()[end] as OneRegisterInstruction).registerA
            method.addInstructions(end, "invoke-static { v$register }, $NAMES->$own($TEXT)$TEXT\nmove-result-object v$register")
        }
    }
}
