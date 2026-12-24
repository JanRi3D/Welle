package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.FolderBrowser
import java.io.File

/** The steps of the listener through the folders. It stays when the screen is built again. */
class FilesScreenWay(private val browser: FolderBrowser) {
    val page get() = browser.page
    val changes get() = browser.changes

    /** The places that one could choose from on the way here. */
    var roots: List<FolderBrowser.Root> = emptyList()
        private set

    /** The first card that could be seen when the screen went away. */
    var scrolled = 0

    private var asked: File? = null
    private var left: File? = null

    /** The folder that was asked for did not open: it cannot be read, or its stick is gone. */
    val isLost get() = asked != null && page?.folder != asked

    /** The card to begin with: the folder that one comes from, or else the first one after the way up. */
    val first: Int
        get() {
            val page = page ?: return 0
            val folders = page.roots.map { it.folder } + page.folders
            val up = if (page.hasUp) 1 else 0
            return minOf(up + maxOf(0, folders.indexOf(left)), maxOf(0, up + folders.size + page.files.size - 1))
        }

    fun open(root: FolderBrowser.Root) {
        roots = page?.roots.orEmpty()
        asked = root.folder
        left = null
        browser.open(root)
    }

    fun open(folder: File) {
        asked = folder
        left = null
        browser.open(folder)
    }

    /** False if there is nothing above. */
    fun up(): Boolean {
        asked = null
        left = page?.folder
        return browser.up()
    }

    /** Looks what is there now. Sticks come and go. */
    fun refresh() {
        val page = page
        val root = page?.root
        val folder = page?.folder
        // At the top there may be more places to choose from now.
        asked = folder.takeIf { page?.hasUp == true }
        when {
            root == null || folder == null || !page.hasUp -> browser.start()
            folder == root.folder -> browser.open(root)
            else -> browser.open(folder)
        }
    }
}

/** What this place is called: the device, a stick or a memory card. */
val FolderBrowser.Root.title: Int
    get() = when {
        !isUsb -> R.string.app_this_device
        !folder.path.contains("usb", ignoreCase = true) && CARD.containsMatchIn(folder.path) -> R.string.files_card
        else -> R.string.app_usb_stick
    }

/** As in "extsd" or "sdcard1", but not in "sda1", which is a stick. */
private val CARD = Regex("sd(?![a-z]\\d*(/|$))", RegexOption.IGNORE_CASE)
