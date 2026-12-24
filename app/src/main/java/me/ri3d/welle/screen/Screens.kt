package me.ri3d.welle.screen

import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Screen
import me.ri3d.welle.ui.WebTab

/** Builds the screen for a place. */
fun open(place: Place, host: Host): Screen = when (place) {
    is Place.Radio -> RadioScreen(host, place)
    is Place.Stations -> StationsScreen(host, place)
    is Place.Scan -> ScanScreen(host)
    is Place.StartCar -> StartCarScreen(host, place)
    is Place.Settings -> when (place.page) {
        Page.GENERAL -> GeneralPage(host)
        Page.RADIO -> LayoutPage(host)
        Page.WHEEL -> WheelPage(host)
        Page.PICTURE -> PicturePage(host)
        Page.SOUND -> SoundPage(host)
        Page.LOOK -> LookPage(host)
        Page.LOGOS -> LogosPage(host, place)
        Page.WEB -> WebFindPage(host, Place.Web())
        Page.BACKUP -> BackupPage(host, place)
        Page.ABOUT -> AboutPage(host)
    }
    is Place.Themes -> ThemesPage(host)
    is Place.Web -> when (place.tab) {
        WebTab.FIND -> WebFindPage(host, place)
        WebTab.PLAYLIST -> WebPlaylistPage(host, place)
        WebTab.BY_HAND -> WebAddPage(host, place)
        WebTab.MINE -> WebMinePage(host, place)
        WebTab.DATA -> WebDataPage(host, place)
    }
    is Place.SearchService -> SearchServicePage(host, place)
    is Place.Privacy -> PrivacyScreen(host)
    is Place.Licences -> LicencesScreen(host, place)
    is Place.Files -> FilesScreen(host, place)
}
