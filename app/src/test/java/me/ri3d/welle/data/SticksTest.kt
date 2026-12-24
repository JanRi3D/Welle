package me.ri3d.welle.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SticksTest {
    private fun find(mounts: String) = sticksAmong(mounts.trimIndent().lineSequence())

    @Test
    fun findsWhatCarRadiosMount() {
        assertEquals(
            listOf(
                "/mnt/usbhost1", "/mnt/usbhost1/8_1", "/mnt/usb_storage/USB_DISK2/udisk0", "/mnt/udisk", "/storage/usbotg", "/storage/1A2B-3C4D",
                "/mnt/extsd", "/storage/sdcard1", "/mnt/sda1", "/mnt/sdb/sdb1", "/storage/external_storage/sda1",
            ),
            find(
                """
                rootfs / rootfs ro,relatime 0 0
                tmpfs /mnt tmpfs rw,relatime,mode=755,gid=1000 0 0
                tmpfs /mnt/usb tmpfs rw,relatime,mode=755,gid=1000 0 0
                /dev/block/vold/179:5 /mnt/sdcard vfat rw,dirsync,nosuid 0 0
                /dev/block/vold/179:5 /mnt/secure/asec vfat rw,dirsync,nosuid 0 0
                /dev/block/vold/8:1 /mnt/usbhost1 vfat rw,dirsync,nosuid 0 0
                /dev/block/vold/8:1 /mnt/usbhost1/8_1 vfat rw,dirsync,nosuid 0 0
                /dev/block/vold/8:17 /mnt/usb_storage/USB_DISK2/udisk0 vfat rw 0 0
                /dev/block/sda1 /mnt/udisk ntfs ro 0 0
                /dev/fuse /storage/usbotg fuse rw,nosuid,nodev 0 0
                /dev/fuse /storage/1A2B-3C4D fuse rw,nosuid,nodev 0 0
                /dev/fuse /storage/emulated/0 fuse rw,nosuid,nodev 0 0
                /dev/fuse /storage/sdcard0 fuse rw,nosuid,nodev 0 0
                /dev/block/vold/179:9 /mnt/extsd vfat rw 0 0
                /dev/fuse /storage/sdcard1 fuse rw,nosuid,nodev 0 0
                /dev/block/vold/8:1 /mnt/media_rw/1A2B-3C4D vfat rw 0 0
                /dev/block/sda1 /mnt/sda1 vfat rw 0 0
                /dev/block/sdb1 /mnt/sdb/sdb1 ntfs rw 0 0
                /dev/block/vold/8:1 /storage/external_storage/sda1 vfat rw 0 0
                /dev/block/vold/179:5 /mnt/sdcard/.hidden vfat rw 0 0
                /dev/block/sda /mnt/sdext4 ext4 rw 0 0
                """,
            ),
        )
    }

    @Test
    fun readsNamesWithSpacesAndForgivesOddLines() {
        assertEquals(listOf("/storage/usb disk"), find("/dev/sda1 /storage/usb\\040disk vfat rw 0 0\n\nnonsense\n/dev/sda2 /storage/usb2"))
    }
}
