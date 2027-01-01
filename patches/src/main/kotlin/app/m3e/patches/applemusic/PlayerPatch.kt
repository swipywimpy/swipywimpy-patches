package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.w3c.dom.Element

private const val SEEK_BAR = "Lcom/apple/android/music/common/MinimalSeekBar;"
private const val ARTWORK = "Lcom/apple/android/music/player/NowPlayingContentView;"
private const val TABS = "home,new,radio,library,search"

private object Bundled

private val layoutPatch: Patch = resourcePatch {
    executeIfNeeded({ layoutPatch }) {
        val drawables = TABS.split(',').flatMap { listOf("m3e_tab_$it", "m3e_tab_${it}_filled", "m3e_tab_${it}_outline") } +
            listOf(
                "m3e_segment_start", "m3e_segment_middle", "m3e_segment_end",
                "m3e_skip_start", "m3e_skip_end", "m3e_mini_play", "m3e_next", "m3e_next_small", "m3e_previous",
            )
        drawables.forEach { name ->
            val source = Bundled::class.java.classLoader!!.getResourceAsStream("m3e/drawable/$name.xml")
                ?: throw PatchException("Missing bundled drawable $name")
            get("res/drawable/$name.xml", false).apply { parentFile.mkdirs() }
                .outputStream().use { out -> source.use { it.copyTo(out) } }
        }

        // The tab bar is filled by code, so the app's own icon files are replaced with the new ones.
        mapOf(
            "tabbar_home" to "home",
            "ic_uitabbar_browse" to "new",
            "ic_uitabbar_radio" to "radio",
            "ic_uitabbar_library" to "library",
            "ic_uitabbar_search" to "search",
        ).forEach { (original, tab) ->
            get("res/drawable/$original.xml").writeText(get("res/drawable/m3e_tab_$tab.xml", false).readText())
        }
        mapOf(
            "ic_nowplaying_mp_fforward" to "m3e_next_small",
            "ic_nowplaying_fforward" to "m3e_next",
            "ic_nowplaying_rewind" to "m3e_previous",
        ).forEach { (original, icon) ->
            get("res/drawable/$original.xml").writeText(get("res/drawable/$icon.xml", false).readText())
        }

        document("res/values/colors.xml").use {
            it.putValues(
                "color",
                mapOf(
                    "m3e_player_button" to "#2EFFFFFF",
                    "m3e_player_segment" to "#24FFFFFF",
                    "m3e_nav_container" to "@android:color/system_accent2_100",
                    "m3e_indicator" to "@android:color/system_accent1_200",
                    "m3e_tab_idle" to "@android:color/system_neutral2_700",
                ),
            )
        }
        document("res/values-night/colors.xml").use {
            it.putValues(
                "color",
                mapOf(
                    "m3e_nav_container" to "@android:color/system_neutral2_800",
                    "m3e_indicator" to "@android:color/system_accent1_700",
                    "m3e_tab_idle" to "@android:color/system_neutral2_300",
                ),
            )
        }
        document("res/values/dimens.xml").use {
            it.setValues(
                "dimen",
                mapOf(
                    "miniplayer_height" to "64.0dp",
                    "mini_player_thumbnail_height" to "46.0dp",
                    "mini_player_thumbnail_radius" to "16.0dp",
                    "mini_player_button_size" to "44.0dp",
                    "mini_player_inset_button_padding" to "7.0dp",
                    "mini_player_padding_start" to "9.0dp",
                    "mini_player_padding_end" to "9.0dp",
                    "navigation_tabs_height" to "66.0dp",
                    "bottom_navigation_view_item_icon_size" to "24.0dp",
                    "bottom_navigation_view_item_padding_top" to "8.0dp",
                    "bottom_navigation_view_item_padding_bottom" to "8.0dp",
                    "bottom_navigation_view_padding_horizontal" to "8.0dp",
                    "bottom_navigation_view_textsize" to "12.0dp",
                ),
            )
        }

        // Wide screens use a side bar instead, so only the phone layout has this view.
        document("res/layout/fragment_music_content.xml").use { layout ->
            layout.view("bottom_nav_view").set(
                // The new bar draws its own background, because it changes width.
                "android:background" to "@android:color/transparent",
                "android:paddingHorizontal" to "0.0dp",
            )
            layout.view("bottom_nav_view").appendChild(
                layout.createElement("app.m3e.extension.FloatingBar").also {
                    it.set("android:layout_width" to "fill_parent", "android:layout_height" to "fill_parent")
                },
            )
            layout.view("bottom_nav_blur").set("android:alpha" to "0.0")
            layout.view("tab_navigation_host").replaceTag("app.m3e.extension.ScrollHost")
        }

        document("res/color/selector_bottom_navigation_text.xml").use { selector ->
            selector.elements("item").first { it.hasAttribute("android:state_checked") }
                .set("android:color" to "@color/m3e_tab_active")
        }

        // The app changes the layers of this background whenever a page has colors of its own, so they have to be there.
        // Without a size, they stay invisible under the new backdrop.
        get("res/drawable/m3e_mini_player_layers.xml", false).writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<layer-list xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
                listOf("artwork_color_scheme_layer" to "layer_artwork_color_scheme", "material_layer" to "layer_apple_material").joinToString("") { (id, layer) ->
                    "    <item android:id=\"@id/$id\" android:drawable=\"@drawable/$layer\" android:width=\"0dp\" android:height=\"0dp\" />\n"
                } + "</layer-list>\n",
        )
        document("res/layout/mini_player.xml").use { layout ->
            layout.view("mini_player_content").set("android:background" to "@drawable/m3e_mini_player_layers")
            layout.view("mini_player_play_btn").set(
                "android:background" to "@drawable/m3e_mini_play",
                "android:padding" to "9.0dp",
                "android:translationX" to "2.0dp",
            )
            layout.documentElement.insertBefore(
                layout.createElement("app.m3e.extension.MiniBackground").also {
                    it.set(
                        "android:layout_gravity" to "center|top",
                        "android:layout_width" to "fill_parent",
                        "android:layout_height" to "@dimen/miniplayer_height",
                        "android:layout_marginStart" to "@dimen/mini_player_horizontal_margin",
                        "android:layout_marginEnd" to "@dimen/mini_player_horizontal_margin",
                    )
                },
                layout.documentElement.firstChild,
            )
            // Brings the play button closer to the next button.
            layout.view("mini_player_next_btn").set("android:layout_marginStart" to "0.0dp")
            layout.view("miniplayer_text_container").apply {
                // The padding lifts the text, whose line height leaves more room above the letters than below the line.
                set("android:layout_marginStart" to "12.0dp", "android:paddingBottom" to "3.5dp")
                appendChild(
                    layout.createElement("app.m3e.extension.MiniProgress").also {
                        it.set(
                            "android:layout_width" to "fill_parent",
                            "android:layout_height" to "4.0dp",
                            "android:layout_marginTop" to "5.0dp",
                            "android:layout_marginEnd" to "12.0dp",
                        )
                    },
                )
            }
            layout.view("mini_player_title").set("android:textSize" to "15.0sp", "android:fontFamily" to "@font/bold")
        }

        document("res/layout/music_player.xml").use { layout ->
            layout.view("title").set("android:textSize" to "28.0sp", "android:fontFamily" to "@font/black")
            layout.view("subtitle").set("android:textSize" to "17.0sp")
        }

        // These were tuned for the app's additive blending, and are too faint without it.
        document("res/values/colors.xml").use {
            it.setValues("color", mapOf("player_vibrant_secondary" to "#BFFFFFFF"))
        }
        document("res/color/player_time_progress_states.xml").use { selector ->
            selector.elements("item").last().set("android:color" to "@color/player_vibrant_secondary")
        }

        // Favorite and more, whose icons came with a circle.
        listOf("more", "favorite").forEach { name ->
            document("res/drawable/ic_nowplaying_$name.xml").use { icon ->
                icon.elements("path").first().apply { parentNode.removeChild(this) }
            }
        }
        val favorited = get("res/drawable/ic_nowplaying_favorited.xml")
        val circle = Regex("android:pathData=\"M14,0C[^Z]*Z")
        val star = favorited.readText()
        if (!circle.containsMatchIn(star)) throw PatchException("The favorite icon was not found, this app version is not supported")
        get("res/drawable/m3e_favorited.xml", false).writeText(star.replace(circle, "android:pathData=\""))
        favorited.writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<drawable xmlns:android=\"http://schemas.android.com/apk/res/android\"" +
                " class=\"app.m3e.extension.OnIcon\" android:drawable=\"@drawable/m3e_favorited\" />\n",
        )
        listOf(
            "layout/music_player", "layout-w600dp/music_player", "layout/fragment_player_lyrics_sheet",
            "layout/fragment_player_queue_sheet", "layout/layout_currently_playing_header",
        ).forEach { file ->
            document("res/$file.xml").use { layout ->
                layout.elements("ImageView").filter { it.getAttribute("android:src") in listOf("more", "favorite", "favorited").map { name -> "@drawable/ic_nowplaying_$name" } }.forEach {
                    // Only the app's own kind of image view reads the other attribute.
                    if (it.hasAttribute("app:tint")) it.set("android:tint" to it.getAttribute("app:tint"), "app:tint" to null)
                    it.set("android:background" to null)
                    // 40dp wide and 3dp apart, around icons of 28dp. They end in line with the times and the queue's buttons.
                    if (it.getAttribute("android:src") == "@drawable/ic_nowplaying_more") {
                        it.set("android:paddingStart" to "7.0dp", "android:paddingEnd" to "22.0dp")
                    } else {
                        it.set("android:paddingEnd" to "7.0dp")
                        if (file.endsWith("music_player")) it.set("android:paddingStart" to "12.0dp")
                    }
                    it.replaceTag("app.m3e.extension.SmallIconButton")
                }
            }
        }

        document("res/drawable/ic_nowplaying_translate.xml").use { icon -> icon.elements("path").first().apply { parentNode.removeChild(this) } }
        document("res/drawable/selector_nowplaying_translations.xml").use { selector ->
            selector.elements("item").forEach { it.set("android:drawable" to "@drawable/ic_nowplaying_translate") }
        }
        document("res/layout/fragment_player_lyrics_sheet.xml").use { it.view("translations_button").replaceTag("app.m3e.extension.SmallIconButton") }

        // The button itself shows that it is on, so its icon stays the same instead of getting a box around it.
        listOf("lyrics", "queue").forEach { name ->
            document("res/drawable/selector_nowplaying_$name.xml").use { selector ->
                selector.elements("item").forEach { it.set("android:drawable" to "@drawable/ic_nowplaying_$name") }
            }
        }

        document("res/layout/player_progress_seek_bar.xml").use {
            it.view("progress").set("android:layout_height" to "36.0dp", "android:paddingVertical" to "0.0dp")
            // The times and the audio quality, in the middle between the line and the buttons.
            (it.view("current_time_progress").parentNode as Element).set("android:translationY" to "-4.0dp")
        }

        document("res/layout/constraint_player_media_controls.xml").use { layout ->
            val clear = arrayOf<Pair<String, String?>>(
                "android:layout_marginStart" to null,
                "android:layout_marginEnd" to null,
                "app:layout_constraintLeft_toRightOf" to null,
                "app:layout_constraintRight_toLeftOf" to null,
                "app:layout_constraintHorizontal_bias" to null,
                "android:layout_width" to "0.0dp",
            )

            fun transport(id: String, weight: String, start: Pair<String, String>, end: Pair<String, String>) =
                layout.view(id).apply {
                    set(*clear)
                    set(
                        "android:layout_height" to "0.0dp",
                        "android:padding" to "0.0dp",
                        "android:scaleType" to "center",
                        "android:layout_marginTop" to "4.0dp",
                        "android:layout_marginBottom" to "14.0dp",
                        "app:layout_constraintHeight_max" to "92.0dp",
                        "app:layout_constraintHorizontal_weight" to weight,
                        "app:layout_constraintTop_toBottomOf" to "@id/seek_bar_controls",
                        "app:layout_constraintBottom_toTopOf" to "@id/player_lyrics",
                        start,
                        end,
                    )
                }

            val parentStart = "app:layout_constraintStart_toStartOf" to "parent"
            val parentEnd = "app:layout_constraintEnd_toEndOf" to "parent"
            fun after(id: String) = "app:layout_constraintStart_toEndOf" to "@id/$id"
            fun before(id: String) = "app:layout_constraintEnd_toStartOf" to "@id/$id"

            transport("previous_rewind", "1.0", parentStart, before("play_pause")).set(
                "android:background" to "@drawable/m3e_skip_start",
                "android:layout_marginStart" to "24.0dp",
            )
            transport("next_fast_forward", "1.0", after("play_pause"), parentEnd).set(
                "android:background" to "@drawable/m3e_skip_end",
                "android:layout_marginEnd" to "24.0dp",
            )
            transport("play_pause", "2.3", after("previous_rewind"), before("next_fast_forward")).apply {
                set(
                    parentStart.first to null,
                    parentEnd.first to null,
                    "android:background" to null,
                    "android:layout_marginStart" to "4.0dp",
                    "android:layout_marginEnd" to "4.0dp",
                )
                replaceTag("app.m3e.extension.PlayButton")
            }

            layout.view("player_lyrics").apply {
                set(*clear)
                set(
                    "android:background" to "@drawable/m3e_segment_start",
                    "android:layout_height" to "56.0dp",
                    "android:padding" to "12.0dp",
                    "android:scaleType" to "center",
                    "android:layout_marginStart" to "24.0dp",
                    "android:layout_marginBottom" to "24.0dp",
                    "app:layout_constraintHorizontal_weight" to "1.0",
                    parentStart,
                    before("media_route_button"),
                )
            }
            layout.view("media_route_button").apply {
                set(*clear)
                set(
                    "app:layout_constraintStart_toStartOf" to null,
                    "app:layout_constraintEnd_toEndOf" to null,
                )
                set(
                    "android:background" to "@drawable/m3e_segment_middle",
                    "android:layout_height" to "0.0dp",
                    "android:layout_marginStart" to "3.0dp",
                    "android:layout_marginEnd" to "3.0dp",
                    "app:layout_constraintHorizontal_weight" to "1.0",
                    after("player_lyrics"),
                    before("player_queue"),
                )
            }
            layout.view("player_queue").apply {
                set(*clear)
                set(
                    "android:background" to "@drawable/m3e_segment_end",
                    "android:layout_height" to "56.0dp",
                    "android:padding" to "12.0dp",
                    "android:scaleType" to "center",
                    "android:layout_marginEnd" to "24.0dp",
                    "android:layout_marginBottom" to "24.0dp",
                    "app:layout_constraintHorizontal_weight" to "1.0",
                    after("media_route_button"),
                    parentEnd,
                )
            }
            listOf("player_lyrics", "player_queue").forEach { layout.view(it).replaceTag("app.m3e.extension.SegmentButton") }
            layout.view("badge_platter").set(
                "app:layout_constraintStart_toStartOf" to "@id/player_queue",
                "app:layout_constraintHorizontal_bias" to "0.68",
                "android:layout_marginTop" to "8.0dp",
            )
            layout.view("router_name_textview").set(
                "app:layout_constraintTop_toBottomOf" to "@id/player_lyrics",
                "android:layout_marginTop" to "4.0dp",
            )
        }
    }
}

internal val playerPatch: Patch = bytecodePatch {
    dependsOn(layoutPatch, playerMotionPatch, playerCoversPatch, playerFadePatch)
    extendWith("extensions/extension.mpe")

    executeIfNeeded({ playerPatch }) {
        // The page with the cover also lit up the lyrics button if the lyrics were open before, but a song without them stays there.
        fun Method.lightsLyrics() = parameterTypes.isEmpty() && returnType == "V" && implementation?.instructions?.mapNotNull {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name
        }.orEmpty().let { "getArguments" in it && "setSelected" in it }
        mutableClassDefBy("Lcom/apple/android/music/player/fragment/PlayerSongViewFragment;").methods.first { it.lightsLyrics() }.let { method ->
            val code = method.implementation!!.instructions.toList()
            val at = code.indexOfFirst { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.let { call -> call.definingClass == "Ljava/lang/Boolean;" && call.name == "valueOf" } == true }
            if (at == -1) fail("lyrics button")
            method.addInstructions(at, "const/4 v${(code[at] as FiveRegisterInstruction).registerC}, 0x0")
        }

        mutableClassDefBy(ARTWORK).methods.first {
            it.name == "setBackgroundColor" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;")
        }.addInstructions(
            0,
            "invoke-static { p0, p1 }, Lapp/m3e/extension/M3E;->onArtworkColor(Landroid/view/View;Ljava/lang/String;)V",
        )

        // The name of the class that the cast button extends is obfuscated.
        val castButton = classDefByOrNull { it.type == "Lcom/apple/android/music/player/mediarouter/cast/CustomMediaRouteButton;" }
            ?: throw PatchException("The cast button was not found")
        (mutableClassDefBy(castButton.superclass!!).methods.firstOrNull { it.name == "setVisibility" && it.returnType == "V" }
            ?: throw PatchException("The visibility of the cast button was not found")).addInstructions(
            0,
            """
                invoke-static { p0, p1 }, Lapp/m3e/extension/CastButton;->visibility(Landroid/view/View;I)I
                move-result p1
            """,
        )

        // The helper that blends player views into the background. Its names are obfuscated, so it is found by shape.
        fun isBlendHelper(method: Method) = method.returnType == "V" &&
            method.parameterTypes.map(CharSequence::toString) == listOf("[Landroid/view/View;") &&
            method.implementation?.instructions?.toList().orEmpty().let { code ->
                val references = code.filterIsInstance<ReferenceInstruction>().map { it.reference.toString() }
                references.any { it.startsWith("Landroid/graphics/PorterDuff\$Mode;->ADD") } &&
                    references.any { "->setLayerType(" in it }
            }

        val helperClass = classDefByOrNull { type -> type.methods.any(::isBlendHelper) }
            ?: throw PatchException("The player blending helper was not found")
        mutableClassDefBy(helperClass).methods.first(::isBlendHelper).apply {
            val index = implementation!!.instructions.indexOfFirst {
                it is ReferenceInstruction && it.reference.toString() == "Landroid/view/View;->setLayerType(ILandroid/graphics/Paint;)V"
            }
            val call = getInstruction<FiveRegisterInstruction>(index)
            replaceInstruction(
                index,
                "invoke-static { v${call.registerC}, v${call.registerD}, v${call.registerE} }, " +
                    "Lapp/m3e/extension/M3E;->blend(Landroid/view/View;ILandroid/graphics/Paint;)V",
            )
        }

        // The media session is Android's own API, so these calls keep their names in every app version.
        val sessionCalls = mapOf(
            "Landroid/media/session/MediaSession;->setPlaybackState(Landroid/media/session/PlaybackState;)V" to
                "setPlaybackState(Landroid/media/session/MediaSession;Landroid/media/session/PlaybackState;)V",
            "Landroid/media/session/MediaSession;->setMetadata(Landroid/media/MediaMetadata;)V" to
                "setMetadata(Landroid/media/session/MediaSession;Landroid/media/MediaMetadata;)V",
        )
        fun Method.sessionCallIndices() = implementation?.instructions?.withIndex()?.filter { (_, it) ->
            it is ReferenceInstruction && it.opcode == Opcode.INVOKE_VIRTUAL && it.reference.toString() in sessionCalls
        }?.map { it.index }.orEmpty()

        val sessionClasses = mutableListOf<ClassDef>()
        classDefByOrNull { type ->
            if (!type.type.startsWith("Lapp/m3e/") && type.methods.any { it.sessionCallIndices().isNotEmpty() }) {
                sessionClasses += type
            }
            false
        }
        if (sessionClasses.isEmpty()) throw PatchException("The app does not report its playback position")
        sessionClasses.forEach { type ->
            mutableClassDefBy(type).methods.forEach { method ->
                method.sessionCallIndices().forEach { index ->
                    val call = method.getInstruction<FiveRegisterInstruction>(index)
                    val reference = (call as ReferenceInstruction).reference.toString()
                    method.replaceInstruction(
                        index,
                        "invoke-static { v${call.registerC}, v${call.registerD} }, " +
                            "Lapp/m3e/extension/Playback;->${sessionCalls[reference]}",
                    )
                }
            }
        }

        val seekBar = mutableClassDefBy(SEEK_BAR)
        if (seekBar.methods.any { it.name == "onDraw" }) throw PatchException("The seek bar already draws itself")
        // The app's base class makes onDraw final, and Android refuses to load a class that overrides it.
        val superOnDraw = mutableClassDefBy(seekBar.superclass!!).methods.first { it.name == "onDraw" }
        superOnDraw.accessFlags = superOnDraw.accessFlags and AccessFlags.FINAL.value.inv()
        seekBar.methods.add(
            ImmutableMethod(
                SEEK_BAR,
                "onDraw",
                listOf(ImmutableMethodParameter("Landroid/graphics/Canvas;", null, null)),
                "V",
                superOnDraw.accessFlags,
                null,
                null,
                ImmutableMethodImplementation(3, emptyList(), null, null),
            ).toMutable().apply {
                addInstructions(
                    0,
                    """
                        invoke-static { p0, p1 }, Lapp/m3e/extension/WavySeekBar;->draw(Landroid/widget/SeekBar;Landroid/graphics/Canvas;)Z
                        move-result v0
                        if-nez v0, :done
                        invoke-super { p0, p1 }, ${seekBar.superclass}->onDraw(Landroid/graphics/Canvas;)V
                        :done
                        return-void
                    """,
                )
            },
        )
    }
}
