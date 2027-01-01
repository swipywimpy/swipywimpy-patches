package app.m3e.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal const val ROW_TAG = "com.apple.android.music:id/collection_list_item"

internal fun fail(what: String): Nothing =
    throw PatchException("The $what of song rows was not found, this app version is not supported")

internal fun Method.parameters() = parameterTypes.map(CharSequence::toString)

internal fun Method.strings() = implementation?.instructions?.filterIsInstance<ReferenceInstruction>()
    ?.mapNotNull { (it.reference as? StringReference)?.string }.orEmpty()

/** The parts of Jetpack Compose that rows need. Their names are obfuscated, so they are found by what they look like. */
internal class ComposeNames(private val context: BytecodePatchContext) {
    val rowClass = context.classDefByOrNull { type -> type.methods.any { ROW_TAG in it.strings() } } ?: fail("function")
    val modifier = rowClass.methods.first { ROW_TAG in it.strings() }.parameters().first()
    val roundedShape = context.classDefByOrNull { type ->
        type.methods.any { method -> method.strings().any { it.startsWith("RoundedCornerShape(topStart") } }
    }?.type ?: fail("shape")
    val shape = generateSequence(context.classDefByOrNull { it.type == roundedShape }) { type ->
        type.superclass?.let { parent -> context.classDefByOrNull { it.type == parent } }
    }.flatMap { it.interfaces }.firstOrNull() ?: fail("shape type")

    val clip = findStatic("clip", modifier, listOf(modifier, shape))

    /** The class with paddings is the one that has these for one, two and four sides, but only once each. */
    fun padding(sides: Int) = findStatic("padding", modifier, listOf(modifier) + List(sides) { "F" }) { type ->
        listOf(1, 2, 4).all { count ->
            type.methods.count { it.returnType == modifier && it.parameters() == listOf(modifier) + List(count) { "F" } } == 1
        }
    }

    /** Moves something without changing its size. The class behind it says its name in its description. */
    val offset by lazy {
        val element = context.classDefByOrNull { type -> type.methods.any { "OffsetModifierElement(x=" in it.strings() } }?.type ?: fail("offset")
        findStatic("offset", modifier, listOf(modifier, "F", "F")) { type ->
            type.methods.any { method ->
                method.parameters() == listOf(modifier, "F", "F") && method.implementation?.instructions?.toList().orEmpty().any {
                    it.opcode == Opcode.NEW_INSTANCE && ((it as ReferenceInstruction).reference as TypeReference).type == element
                }
            }
        }
    }

    /** Finds a static method that is the only one of its kind in a class. */
    fun findStatic(what: String, returns: String, parameters: List<String>, inClass: (ClassDef) -> Boolean = { true }): String {
        fun ClassDef.matches() = methods.filter {
            AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == returns && it.parameters() == parameters
        }
        val type = context.classDefByOrNull { it.matches().size == 1 && inClass(it) } ?: fail(what)
        return "${type.type}->${type.matches().single().name}(${parameters.joinToString("")})$returns"
    }
}

/** Adds a static method to a class. The register count includes the parameters. */
internal fun MutableClass.addStatic(name: String, returns: String, parameters: List<String>, registers: Int, smali: String) {
    methods.add(
        ImmutableMethod(
            type,
            name,
            parameters.map { ImmutableMethodParameter(it, null, null) },
            returns,
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(registers, emptyList(), null, null),
        ).toMutable().apply { addInstructions(0, smali) },
    )
}
