package app.m3e.patches.applemusic

import app.morphe.patcher.patch.PatchException
import org.w3c.dom.Document
import org.w3c.dom.Element

internal fun Document.elements(tag: String = "*"): List<Element> {
    val nodes = getElementsByTagName(tag)
    return List(nodes.length) { nodes.item(it) as Element }
}

/** Finds a view by its id, and fails with a readable message if an app update removed it. */
internal fun Document.view(id: String) = elements().firstOrNull {
    it.getAttribute("android:id").substringAfter('/') == id
} ?: throw PatchException("The view \"$id\" was not found, this app version is not supported")

internal fun Element.set(vararg attributes: Pair<String, String?>) = attributes.forEach { (name, value) ->
    if (value == null) removeAttribute(name) else setAttribute(name, value)
}

/** Swaps the class of a view, and keeps its attributes and children. */
internal fun Element.replaceTag(tag: String) {
    val replacement = ownerDocument.createElement(tag)
    for (i in 0 until attributes.length) attributes.item(i).let { replacement.setAttribute(it.nodeName, it.nodeValue) }
    while (firstChild != null) replacement.appendChild(firstChild)
    parentNode.replaceChild(replacement, this)
}

/** Sets values that must exist, so a renamed resource is not silently skipped. */
internal fun Document.setValues(tag: String, values: Map<String, String>) {
    val existing = elements(tag).associateBy { it.getAttribute("name") }
    values.forEach { (name, value) ->
        val element = existing[name]
            ?: throw PatchException("The $tag \"$name\" was not found, this app version is not supported")
        element.textContent = value
    }
}

internal fun Document.putValues(tag: String, values: Map<String, String>) {
    val existing = elements(tag).associateBy { it.getAttribute("name") }
    values.forEach { (name, value) ->
        val element = existing[name] ?: createElement(tag).also {
            it.setAttribute("name", name)
            documentElement.appendChild(it)
        }
        element.textContent = value
    }
}
