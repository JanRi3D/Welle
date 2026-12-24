package me.ri3d.welle.data

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Walks through the folders of a device that has no file picker of its own. For the main thread;
 * the folders are read in the background, because a stick can be slow.
 */
class FolderBrowser internal constructor(
    endings: List<String>,
    private val findRoots: () -> List<Root>,
    private val loop: Loop,
    private val work: (() -> Unit) -> Unit,
) {
    /** Shows only files with one of the [endings], such as "zip" or ".zip", or all if there are none. */
    constructor(context: Context, endings: List<String>, loop: Loop) : this(endings, { rootsOf(context) }, loop, errands("folders"))

    /** Where folders begin: the storage of the device, or a stick. */
    class Root(val folder: File, val isUsb: Boolean)

    /**
     * What there is to choose from: the [folders] and [files] in a [folder] of a [root]. If the device
     * has several roots, a page without folder comes before that, and its [roots] are the choice.
     */
    class Page(
        val root: Root?,
        val folder: File?,
        /** There is a page above this one, see [up]. */
        val hasUp: Boolean = false,
        val roots: List<Root> = emptyList(),
        val folders: List<File> = emptyList(),
        val files: List<LocalFile> = emptyList(),
    )

    /** Null until [start] has found something. */
    var page: Page? = null
        private set

    val changes = Changes<Page>()

    private val endings = endings.map { "." + it.removePrefix(".") }

    /** The last question silences those before it. */
    private var question = 0

    /** Goes to the top: to the choice of the roots, or right into the only one. Sticks are looked for each time. */
    fun start() = show(::top)

    fun open(root: Root) = show { inside(root, root.folder, hasUp = true) ?: top() }

    /** Opens one of [Page.folders]. If its stick is gone, the top shows again. */
    fun open(folder: File) {
        val root = page?.root ?: return
        show { inside(root, folder, hasUp = true) ?: top() }
    }

    /** Opens the page above. False if there is none. */
    fun up(): Boolean {
        val page = page?.takeIf { it.hasUp } ?: return false
        val above = page.folder?.parentFile
        if (page.root == null || above == null || page.folder == page.root.folder) start()
        else show { inside(page.root, above, hasUp = above != page.root.folder || findRoots().size > 1) ?: top() }
        return true
    }

    private fun show(find: () -> Page) {
        val mine = ++question
        work {
            val found = find()
            loop.post {
                if (mine == question) {
                    page = found
                    changes.tell(found)
                }
            }
        }
    }

    private fun top(): Page {
        val roots = findRoots()
        return roots.singleOrNull()?.let { inside(it, it.folder, hasUp = false) } ?: Page(null, null, roots = roots)
    }

    private fun inside(root: Root, folder: File, hasUp: Boolean): Page? {
        val names = folder.listFiles()?.filter { !it.name.startsWith(".") && it.name !in CLUTTER } ?: return null
        val (folders, files) = names.map { Station.plain(it.name) to it }.sortedBy { it.first }.map { it.second }.partition { it.isDirectory }
        return Page(root, folder, hasUp, folders = folders, files = files.filter(::fits).map { LocalFile(it, root.isUsb) })
    }

    private fun fits(file: File) = endings.isEmpty() || endings.any { file.name.endsWith(it, ignoreCase = true) }

    private companion object {
        /** Folders that other systems hide. */
        val CLUTTER = setOf("LOST.DIR", "System Volume Information", "\$RECYCLE.BIN")

        fun rootsOf(context: Context): List<Root> {
            val device = Environment.getExternalStorageDirectory().takeIf { it.canRead() }
            return listOfNotNull(device?.let { Root(it, isUsb = false) }) + Sticks(context).roots.map { Root(it, isUsb = true) }
        }
    }
}
