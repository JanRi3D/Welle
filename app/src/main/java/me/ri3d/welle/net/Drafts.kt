package me.ri3d.welle.net

import java.io.File

/**
 * Puts a finished [draft] in the place of this file, so that there is never half of one. Some file systems want the old
 * one gone first.
 */
internal fun File.replaceBy(draft: File): Boolean = draft.renameTo(this) || draft.isFile && delete() && draft.renameTo(this)
