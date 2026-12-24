package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.ui.Host

/** What Welle sends over the internet and to whom, and what it keeps on the device. */
class PrivacyScreen(host: Host) : AboutPageText(host, R.string.about_privacy, Style(size = 24f, line = 32f, below = 4f, between = 16f)) {
    init {
        lay(Column(kit).apply {
            paragraphs(
                listOf(
                    R.string.privacy_short to R.string.privacy_short_text,
                    R.string.privacy_device to R.string.privacy_device_text,
                    R.string.privacy_web to R.string.privacy_web_text,
                ),
                listOf(
                    R.string.privacy_search to R.string.privacy_search_text,
                    R.string.privacy_logos to R.string.privacy_logos_text,
                ),
                listOf(
                    R.string.privacy_location to R.string.privacy_location_text,
                    R.string.privacy_usb to R.string.privacy_usb_text,
                    R.string.privacy_faults to R.string.privacy_faults_text,
                ),
            )
        })
    }
}
