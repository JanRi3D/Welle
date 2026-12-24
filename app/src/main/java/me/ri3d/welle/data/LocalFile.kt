package me.ri3d.welle.data

import android.content.ContentResolver
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.InputStream

/** A file in a folder. */
class LocalFile(val file: File, val onUsb: Boolean = false) : PickedFile {
    override val name: String get() = file.name
    override fun open(): InputStream = FileInputStream(file)
}

/** A file that another app or Android itself hands out, for example the one that the picker of the system gives. */
class SharedFile(private val resolver: ContentResolver, private val address: Uri, override val name: String) : PickedFile {
    override fun open(): InputStream = resolver.openInputStream(address) ?: throw FileNotFoundException("$address")
}
