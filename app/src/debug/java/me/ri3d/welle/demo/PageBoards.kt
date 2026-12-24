package me.ri3d.welle.demo

import me.ri3d.welle.R
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.FolderBrowser
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.MainLoop
import me.ri3d.welle.screen.FilesScreenWay
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place
import java.io.File

/** Pages of the settings, the information pages and the file browser. */
val pageBoards: Boards = mapOf(
    "General" to { settings(Page.GENERAL) },
    "Layout" to { settings(Page.RADIO) },
    "Sound" to { settings(Page.SOUND) },
    "About" to { settings(Page.ABOUT) },
    "AboutSearch" to {
        radio.set(radio.state.copy(tuner = TunerState.NONE))
        Shot(Place.Settings(Page.ABOUT)) { host -> press(host, host.kit.text(R.string.about_search)) }
    },
    "Privacy" to { Shot(Place.Settings(Page.ABOUT), Place.Privacy()) },
    "Licences" to { Shot(Place.Settings(Page.ABOUT), Place.Licences()) },
    "LicenceText" to { Shot(Place.Settings(Page.ABOUT), Place.Licences()) { host -> press(host, "GNU LGPL 2.1") } },
    "FilePick" to {
        files("stick/", FOLDERS + "my-stations.m3u" + "logos.zip" + "welle-backup.zip" + "night.png" + "night-flight.json")
    },
    "FilePlaces" to { files("", listOf("usbhost2/", "extsd/")) },
    "FileFolder" to { files("stick/Music/", listOf("cover.png"), "m3u", "m3u8", "pls") },
    "FileMany" to {
        files("stick/", (1..400).map { "A long name of a playlist that needs more than one line, number $it.m3u" } + "without_any_spaces_".repeat(9), "m3u")
    },
)

private val FOLDERS = listOf("Music/", "Documents/", "Download/")

private fun settings(page: Page) = Shot(Place.Settings(page))

/** The file browser with [names] in the folder [path] of a device or stick, "" is the choice between these. Names of folders end in "/". */
private fun World.files(path: String, names: List<String>, vararg endings: String): Shot {
    val top = File(welle.context.cacheDir, "demo-files")
    top.deleteRecursively()
    for (name in listOf("device/", "stick/") + names.map { path + it }) File(top, name).run {
        if (name.endsWith("/")) mkdirs() else {
            parentFile?.mkdirs()
            createNewFile()
        }
    }
    val roots = top.listFiles()!!.sorted().map { FolderBrowser.Root(it, isUsb = it.name != "device") }
    val atOnce = object : Loop by MainLoop() {
        override fun post(action: () -> Unit) = action()
    }
    val way = FilesScreenWay(FolderBrowser(endings.toList(), { roots }, atOnce) { it() })
    way.refresh()
    for (step in path.split('/').filter { it.isNotEmpty() }) {
        val page = way.page!!
        page.roots.find { it.folder.name == step }?.let(way::open) ?: way.open(page.folders.first { it.name == step })
    }
    return Shot(Place.Settings(Page.WEB), Place.Files(endings.toList()) {}.apply { kept = way })
}
