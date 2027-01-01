package com.euthopiar.ui.settings.models

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.euthopiar.data.profile.UserProfile

enum class SettingsCategory(
    val title: String,
    val icon: ImageVector,
    val description: String
) {
    Account(
        title = "Account & Profile",
        icon = androidx.compose.material.icons.Icons.Outlined.AccountCircle,
        description = "Switch active profile and manage account details"
    ),
    General(
        title = "General",
        icon = androidx.compose.material.icons.Icons.Outlined.Settings,
        description = "Playback controls, subtitles, and appearance"
    ),
    Ecosystem(
        title = "Ecosystem & Plugins",
        icon = androidx.compose.material.icons.Icons.Outlined.Extension,
        description = "External scrapers, stream addons, and sync integrations"
    ),
    Advanced(
        title = "Advanced",
        icon = androidx.compose.material.icons.Icons.Outlined.Storage,
        description = "Storage management, cache clearance, and backup"
    ),
    About(
        title = "About",
        icon = androidx.compose.material.icons.Icons.Outlined.Info,
        description = "Version, licenses, GitHub repository, and attributions"
    )
}

enum class SettingsPage(
    val route: String,
    val title: String,
    val subtitle: String,
    val category: SettingsCategory,
    val icon: ImageVector
) {
    Playback(
        route = "settings/playback",
        title = "Playback",
        subtitle = "Quality, auto-skip, buffer and captions",
        category = SettingsCategory.General,
        icon = androidx.compose.material.icons.Icons.Outlined.PlayArrow
    ),
    Appearance(
        route = "settings/appearance",
        title = "Appearance",
        subtitle = "Card scale, top 10 look, long-press sheets",
        category = SettingsCategory.General,
        icon = androidx.compose.material.icons.Icons.Outlined.Tune
    ),
    HomeCategories(
        route = "settings/home_categories",
        title = "Home categories",
        subtitle = "Choose which rows Home shows, and add your own",
        category = SettingsCategory.General,
        icon = androidx.compose.material.icons.Icons.Outlined.ViewAgenda
    ),
    Integrations(
        route = "settings/integrations",
        title = "Integrations",
        subtitle = "Trakt, Simkl, Real-Debrid, AllDebrid",
        category = SettingsCategory.Ecosystem,
        icon = androidx.compose.material.icons.Icons.Outlined.Cable
    ),
    CustomLinks(
        route = "settings/custom_links",
        title = "Custom Links",
        subtitle = "Personal M3U8 streams, account URLs and notes",
        category = SettingsCategory.Ecosystem,
        icon = androidx.compose.material.icons.Icons.Outlined.Link
    ),
    Plugins(
        route = "settings/plugins",
        title = "Plugins & Scrapers",
        subtitle = "Repositories, sources, live tester",
        category = SettingsCategory.Ecosystem,
        icon = androidx.compose.material.icons.Icons.Outlined.Extension
    ),
    TvCompanion(
        route = "settings/tv_companion",
        title = "Euthopiar TV",
        subtitle = "Pair TV, playback remote & setup push",
        category = SettingsCategory.Ecosystem,
        icon = androidx.compose.material.icons.Icons.Outlined.Tv
    ),
    TuneUp(
        route = "settings/tune_up",
        title = "Streaming tune-up",
        subtitle = "Clean up, test your speed and cut buffering",
        category = SettingsCategory.General,
        icon = androidx.compose.material.icons.Icons.Outlined.Speed
    ),
    Vpn(
        route = "settings/vpn",
        title = "VPN",
        subtitle = "Turn your VPN on or off",
        category = SettingsCategory.General,
        icon = androidx.compose.material.icons.Icons.Outlined.VpnKey
    ),
    Storage(
        route = "settings/storage",
        title = "Storage & cache",
        subtitle = "Caches, downloads and config backup",
        category = SettingsCategory.Advanced,
        icon = androidx.compose.material.icons.Icons.Outlined.Storage
    ),
    Updates(
        route = "settings/updates",
        title = "Application Updates",
        subtitle = "Check for updates, changelog and release channel",
        category = SettingsCategory.About,
        icon = androidx.compose.material.icons.Icons.Outlined.SystemUpdateAlt
    ),
    About(
        route = "settings/about",
        title = "About 2%TV",
        subtitle = "Build info, licenses and project links",
        category = SettingsCategory.About,
        icon = androidx.compose.material.icons.Icons.Outlined.Info
    );

    companion object {
        fun fromRoute(route: String?): SettingsPage? = entries.firstOrNull { it.route == route }
    }
}

fun SettingsPage.isVisibleFor(profile: UserProfile): Boolean {
    if (profile.isKids) {
        return this != SettingsPage.HomeCategories &&
               this != SettingsPage.Integrations &&
               this != SettingsPage.Plugins &&
               this != SettingsPage.CustomLinks &&
               this != SettingsPage.TvCompanion &&
               this != SettingsPage.Vpn
    }
    return true
}

data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val description: String,
    val category: SettingsCategory,
    val page: SettingsPage,
    val keywords: List<String>,
    val icon: ImageVector
) {
    val searchableText: String = (listOf(title, description, category.title, page.title) + keywords)
        .joinToString(" ")
        .lowercase()
}
