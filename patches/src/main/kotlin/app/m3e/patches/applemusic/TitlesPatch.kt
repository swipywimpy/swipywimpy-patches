package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

/** How much further in than the mini player the titles, headings and covers of all pages begin. */
internal const val TITLE_INSET = 2f

private const val PROFILE_PAGE = "Lcom/apple/android/music/profiles/c\$d;"

/** The headings on Home, which are layouts. The title of Home is in the layout with its buttons. */
internal val titleLayoutPatch: Patch = resourcePatch {
    executeIfNeeded({ titleLayoutPatch }) {
        // The app replaces the padding of the views around these, so the texts have it themselves.
        mapOf(
            "ep_new_row_linked_header" to listOf("header_title_textview", "header_subtitle_textview"),
            "ep_new_row_linked_header_concert" to listOf("header_title_textview", "header_subtitle_textview"),
            "new_row_linked_header_non_container" to listOf("header_title_textview", "header_subtitle_textview"),
            "ep_header_section_a_listen_now" to listOf("header_main_title_textview"),
        ).forEach { (name, texts) ->
            document("res/layout/$name.xml").use { layout ->
                texts.forEach { layout.view(it).set("android:paddingStart" to "${TITLE_INSET}dp") }
            }
        }
        // The pages of Library, whose header has 16dp around it. An artist's name is in the middle.
        document("res/layout/library_details_page_fragment.xml").use {
            it.view("toolbar_title").set("android:layout_marginStart" to "${4 + TITLE_INSET}dp", "android:layout_marginEnd" to "${4 + TITLE_INSET}dp")
        }
        // The letters between the artists, which are 20dp in already.
        document("res/layout/header_section_e.xml").use {
            it.view("header_main_title_textview").set("android:layout_marginStart" to "${TITLE_INSET}dp")
        }
        // This one can have a picture before the texts.
        document("res/layout/ep_content_based_linked_header.xml").use {
            it.view("artwork").set("android:layout_marginStart" to "${TITLE_INSET}dp")
            it.view("header_eyebrow_textview").set("app:layout_goneMarginStart" to "${TITLE_INSET}dp")
        }
    }
}

/** Puts the titles of the screens and the headings of their sections in line with what is inside the cards. */
internal val titlesPatch: Patch = bytecodePatch {
    dependsOn(titleLayoutPatch, screenPatch)

    executeIfNeeded({ titlesPatch }) {
        val names = ComposeNames(this)
        val modifier = names.modifier
        val inset = "const v0, ${TITLE_INSET.toRawBits()}"

        fun Method.code() = implementation?.instructions?.toList().orEmpty()
        fun Instruction.call() = (this as? ReferenceInstruction)?.reference as? MethodReference
        fun MethodReference.types() = parameterTypes.map(CharSequence::toString)

        val home = classDefByOrNull { type -> type.methods.any { "library_header" in it.strings() } } ?: fail("title")
        mutableClassDefBy(home.type).addStatic(
            "m3eTitle", modifier, listOf(modifier), 4,
            """
                $inset
                const/4 v1, 0x0
                invoke-static { p0, v0, v1, v1, v1 }, ${names.padding(4)}
                move-result-object v0
                return-object v0
            """,
        )
        // Moves the text whose modifier is the result of the call at the index.
        fun Pair<String, Method>.move(call: Int) {
            val register = (second.code()[call + 1] as OneRegisterInstruction).registerA
            mutableClassDefBy(first).methods.first { it.name == second.name && it.parameters() == second.parameters() }.addInstructions(
                call + 2,
                """
                    invoke-static/range { v$register .. v$register }, ${home.type}->m3eTitle($modifier)$modifier
                    move-result-object v$register
                """,
            )
        }

        // These are found by their tags. New, Radio and Search share a title.
        listOf("library_header", "new_header", "recently_added_header").forEach { tagName ->
            val type = classDefByOrNull { type -> type.methods.any { tagName in it.strings() } } ?: fail("title")
            val method = type.methods.first { tagName in it.strings() }
            val code = method.code()
            val tag = code.indexOfFirst { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == tagName }
            val tagged = (tag until minOf(tag + 4, code.size)).firstOrNull { code[it].call()?.returnType == modifier } ?: fail("title")
            (type.type to method).move(tagged)
        }

        // The heading of a section, which has an arrow if there is more: (modifier, start, top, end, bottom, which ones to leave out).
        fun Method.isHeading() = parameters().firstOrNull() == modifier && "chevron-id" in strings()
        val headingClass = mutableClassDefBy((classDefByOrNull { type -> type.methods.any { it.isHeading() } } ?: fail("heading")).type)
        val heading = headingClass.methods.first { it.isHeading() }
        val headingCode = heading.code()
        val spaces = listOf(modifier, "F", "F", "F", "F", "I")
        val space = headingCode.indexOfFirst { it.call()?.let { call -> call.returnType == modifier && call.types() == spaces } == true }
        if (space == -1) fail("space of headings")
        val padding = headingCode[space].call()!!
        val first = (headingCode[space] as RegisterRangeInstruction).startRegister
        headingClass.addStatic(
            "m3eHeading", modifier, spaces, 7,
            """
                const p1, ${TITLE_INSET.toRawBits()}
                and-int/lit8 p5, p5, -0x2
                invoke-static/range { p0 .. p5 }, ${padding.definingClass}->${padding.name}(${spaces.joinToString("")})$modifier
                move-result-object v0
                return-object v0
            """,
        )
        heading.replaceInstruction(
            space, "invoke-static/range { v$first .. v${first + 5} }, ${headingClass.type}->m3eHeading(${spaces.joinToString("")})$modifier",
        )

        // The arrow after a heading in a layout. The app gives it the color of a page, and then all others have it too, as they
        // share one picture.
        fun Method.isArrow() = returnType == "Landroid/text/SpannableString;" && parameters() == listOf("Landroid/content/Context;", "Ljava/lang/String;") &&
            code().any { it.call()?.definingClass == "Landroid/text/style/ImageSpan;" }
        val arrows = classDefByOrNull { type -> type.methods.any { it.isArrow() } } ?: fail("arrow of headings")
        mutableClassDefBy(arrows.type).methods.first { it.isArrow() }.let { method ->
            val code = method.code()
            val at = code.indexOfFirst { it.call()?.name == "getIntrinsicWidth" }
            if (at == -1) fail("arrow of headings")
            val picture = (code[at] as FiveRegisterInstruction).registerC
            val drawable = "Landroid/graphics/drawable/Drawable;"
            method.addInstructions(at, "invoke-virtual { v$picture }, $drawable->mutate()$drawable\nmove-result-object v$picture")
        }

        // The title between the round buttons of a page sits higher than they do.
        val round = { types: List<String> -> types.size == 5 && types[0] == "Ljava/lang/String;" && types.filterIndexed { i, _ -> i != 2 }.drop(1).all { it == "I" } && types[2].startsWith("L") }
        fun Method.isBarTitle() = returnType == "V" && round(parameters()) && code().any { it.call()?.types() == listOf(modifier, "F", "F", "I") }
        val bar = classDefByOrNull { type -> type.methods.any { it.isBarTitle() } } ?: fail("title of pages")
        mutableClassDefBy(bar.type).methods.first { it.isBarTitle() }.apply {
            val at = code().indexOfFirst { it.call()?.types() == listOf(modifier, "F", "F", "I") }
            val sides = code()[at] as FiveRegisterInstruction
            val placed = (code()[at + 1] as OneRegisterInstruction).registerA
            // The register of the space at the sides is not needed any more, and the next one is 0.
            addInstructions(
                at + 2,
                "const v${sides.registerD}, ${3.5f.toRawBits()}\n" +
                    "invoke-static { v$placed, v${sides.registerE}, v${sides.registerD} }, ${names.offset}\nmove-result-object v$placed",
            )
        }

        // The title and the description of a page that opens from Search, such as a genre.
        val about = classDefByOrNull { it.type == PROFILE_PAGE }?.fields?.map { it.type }.orEmpty().filterNot { it.startsWith("Ljava/") }
        fun Method.sides() = code().let { code ->
            code.indices.filter { at -> code[at].call()?.let { it.returnType == modifier && it.types() == listOf(modifier, "F", "F", "I") } == true }
        }
        fun Method.isPageTitle() = returnType == "V" && parameters().let {
            it.size == 6 && it[0] == modifier && it[1] in about && it[5] == "I"
        } && sides().size == 3
        val pageClass = classDefByOrNull { type -> type.methods.any { it.isPageTitle() } } ?: fail("title of pages")
        val page = pageClass.methods.first { it.isPageTitle() }
        // The first one is around both texts.
        page.sides().drop(1).reversed().forEach { (pageClass.type to page).move(it) }
    }
}
