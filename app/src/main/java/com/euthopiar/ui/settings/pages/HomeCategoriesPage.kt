package com.euthopiar.ui.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.euthopiar.core.addons.AddonRepository
import com.euthopiar.core.addons.buildHomeCatalogDefinitions
import com.euthopiar.core.addons.isSports
import com.euthopiar.core.model.ContentRegionPreset
import com.euthopiar.core.util.CategoryGenre
import com.euthopiar.core.util.CategoryRequest
import com.euthopiar.core.util.CategoryService
import com.euthopiar.core.util.CustomCategory
import com.euthopiar.core.util.HomeCategoryChoices
import com.euthopiar.core.util.TmdbBridge
import com.euthopiar.core.util.arrange
import com.euthopiar.core.util.builtInHomeCategories
import com.euthopiar.core.util.moveHomeRow
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.ui.home.HomeRows
import com.euthopiar.ui.settings.components.OpenSettingsSectionHeader
import com.euthopiar.ui.settings.components.OpenSettingsToggleRow
import com.euthopiar.ui.settings.components.SettingsPillButton
import com.euthopiar.ui.settings.components.SettingsScaffold
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.TextSecondary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val ownRows = HomeRows.ALL
private val decades = listOf(2020, 2010, 2000, 1990, 1980, 1970, 1960, 1950)
private const val MAX_ADDED = 12

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeCategoriesPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    create: suspend (CategoryRequest) -> CustomCategory? = { TmdbBridge.createCategory(it) }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember(context) { PreferencesRepository.getInstance(context) }
    val choices by settings.homeCategories.collectAsState(HomeCategoryChoices())
    val preset by settings.contentRegionPreset.collectAsState(ContentRegionPreset.UNITED_STATES)
    val builtIn = remember(preset) { builtInHomeCategories(preset) }
    val addOnRows = remember {
        buildHomeCatalogDefinitions(AddonRepository.getInstanceOrNull()?.uiState?.value?.addons.orEmpty())
            .filterNot { it.isSports }.map { it.defaultTitle }.distinct().filterNot { it in builtIn }
    }
    val scroll = rememberScrollState()
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    // Home needs at least one row that always has titles in it.
    val shown = builtIn.count { it !in choices.hidden } + choices.visibleCustom.size

    // Where each row is when nobody has moved anything.
    val usualOrder = builtIn.partition(TmdbBridge::isStreamingServiceRow).let { (services, others) ->
        ownRows + services + choices.custom.map { it.title } + others + addOnRows
    }
    var ordering by remember { mutableStateOf(false) }

    fun move(title: String, steps: Int) {
        scope.launch { settings.updateHomeCategories { it.copy(order = moveHomeRow(it.arrange(usualOrder), it.hidden, title, steps)) } }
    }

    fun show(title: String, visible: Boolean) {
        scope.launch { settings.updateHomeCategories { it.copy(hidden = if (visible) it.hidden - title else it.hidden + title) } }
    }

    @Composable
    fun Switches(titles: List<String>, feedsHome: Boolean) = titles.forEach { title ->
        val on = title !in choices.hidden
        OpenSettingsToggleRow(
            title = title,
            checked = on,
            enabled = !(feedsHome && on && shown == 1),
            onCheckedChange = { show(title, it) }
        )
    }

    SettingsScaffold(title = "Home categories", onBack = onBack, modifier = modifier, scrollState = scroll) {
        Text(
            "Turn off the rows you don't want on Home, put them in your own order, or add new ones. Changes save by themselves.",
            style = AppTypography.bodyLarge,
            color = TextSecondary
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 16.dp)
        ) {
            SettingsPillButton(
                text = if (adding) "Cancel" else "Add a category",
                isSolidWhite = !adding && !ordering,
                onClick = {
                    ordering = false
                    message = if (!adding && choices.custom.size >= MAX_ADDED) "You have $MAX_ADDED already. Remove one to add another." else null
                    adding = !adding && message == null
                }
            )
            SettingsPillButton(
                text = if (ordering) "Done" else "Change the order",
                isSolidWhite = ordering,
                onClick = {
                    adding = false
                    message = null
                    ordering = !ordering
                }
            )
            if (ordering && choices.order.isNotEmpty()) {
                SettingsPillButton(
                    text = "Use the usual order",
                    onClick = { scope.launch { settings.updateHomeCategories { it.copy(order = emptyList()) } } }
                )
            }
            if (!ordering && choices.hidden.isNotEmpty()) {
                SettingsPillButton(
                    text = "Show everything",
                    onClick = { scope.launch { settings.updateHomeCategories { it.copy(hidden = emptySet()) } } }
                )
            }
        }
        message?.let { Live(it) }
        if (adding) {
            AddCategory(
                taken = { title -> (builtIn + addOnRows + ownRows + choices.custom.map { it.title }).any { it.equals(title, ignoreCase = true) } },
                create = create,
                onAdded = { category ->
                    scope.launch { settings.updateHomeCategories { it.copy(
                                custom = it.custom + category,
                                hidden = it.hidden - category.title,
                                // Once somebody has their own order, a new row starts at the top of it.
                                order = if (it.order.isEmpty()) it.order else listOf(category.title) + it.order
                            )
                        }
                    }
                    message = "Added ${category.title}."
                    adding = false
                    scope.launch { scroll.scrollTo(0) }
                }
            )
        }

        if (ordering) {
            OpenSettingsSectionHeader(title = "Home, from top to bottom")
            val shownRows = choices.arrange(usualOrder).filter { it !in choices.hidden }
            shownRows.forEachIndexed { index, title ->
                key(title) { OrderRow(index + 1, title, onMove = { steps -> move(title, steps) }) }
            }
            Spacer(Modifier.height(32.dp))
            return@SettingsScaffold
        }

        if (choices.custom.isNotEmpty()) {
            OpenSettingsSectionHeader(title = "Added by you")
            choices.custom.forEach { category ->
                Switches(listOf(category.title), feedsHome = true)
                SettingsPillButton(
                    text = "Remove",
                    enabled = !(shown == 1 && category.title !in choices.hidden),
                    modifier = Modifier.semantics { contentDescription = "Remove ${category.title}" },
                    onClick = {
                        message = "Removed ${category.title}."
                        scope.launch { settings.updateHomeCategories { it.copy(
                                    custom = it.custom - category,
                                    hidden = it.hidden - category.title,
                                    order = it.order - category.title
                                )
                            }
                        }
                    }
                )
            }
        }

        OpenSettingsSectionHeader(title = "Top of Home")
        Switches(ownRows, feedsHome = false)

        val (services, others) = builtIn.partition { title ->
            TmdbBridge.isStreamingServiceRow(title) || CategoryService.entries.any { title == "${it.label} Shows" } || title.startsWith("Popular on ")
        }
        if (services.isNotEmpty()) {
            OpenSettingsSectionHeader(title = "Streaming services")
            Switches(services, feedsHome = true)
        }
        OpenSettingsSectionHeader(title = "Movies and shows")
        Switches(others, feedsHome = true)
        if (addOnRows.isNotEmpty()) {
            OpenSettingsSectionHeader(title = "From your add-ons")
            Switches(addOnRows, feedsHome = false)
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun OrderRow(place: Int, title: String, onMove: (Int) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Text("$place", style = AppTypography.bodyMedium, color = TextSecondary, modifier = Modifier.width(28.dp))
        Text(title, style = AppTypography.bodyLarge, color = EuthopiarColors.TextWhite96, modifier = Modifier.weight(1f))
        MoveButton("Top", "Move $title to the top") { onMove(-place) }
        MoveButton("↑", "Move $title up") { onMove(-1) }
        MoveButton("↓", "Move $title down") { onMove(1) }
    }
}

@Composable
private fun MoveButton(text: String, description: String, onClick: () -> Unit) {
    SettingsPillButton(text = text, onClick = onClick, modifier = Modifier.semantics { contentDescription = description })
}

@Composable
private fun AddCategory(taken: (String) -> Boolean, create: suspend (CategoryRequest) -> CustomCategory?, onAdded: (CustomCategory) -> Unit) {
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf(CategoryRequest()) }
    var working by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun change(next: CategoryRequest) {
        problem = null
        request = next
    }

    Column(Modifier.fillMaxWidth()) {
        Choices("What kind", listOf(false, true), request.tv, { if (it) "TV shows" else "Movies" }) { tv ->
            change(request.copy(tv = tv, genre = request.genre?.takeIf { it.id(tv) != null }))
        }
        Choices("Genre", listOf(null) + CategoryGenre.entries.filter { it.id(request.tv) != null }, request.genre, { it?.label ?: "Any genre" }) {
            change(request.copy(genre = it))
        }
        Choices("Streaming service", listOf(null) + CategoryService.entries, request.service, { it?.label ?: "Any service" }) {
            change(request.copy(service = it))
        }
        Choices("Years", listOf(null) + decades, request.decade, { it?.let { year -> "${year}s" } ?: "Any year" }) {
            change(request.copy(decade = it))
        }
        OutlinedTextField(
            value = request.topic,
            onValueChange = { change(request.copy(topic = it.take(40))) },
            label = { Text(if (request.tv) "Topic, like zombies (optional)" else "Topic or actor, like Christmas (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
        )
        OutlinedTextField(
            value = request.name,
            onValueChange = { change(request.copy(name = it.take(40))) },
            label = { Text("Name (optional)") },
            placeholder = { Text(request.title()) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
        Spacer(Modifier.height(10.dp))
        SettingsPillButton(
            text = if (working) "Checking…" else "Add \"${request.title()}\"",
            isSolidWhite = true,
            enabled = !request.isEmpty && !working,
            onClick = {
                if (taken(request.title())) {
                    problem = "Home already has a row called ${request.title()}. Type a different name."
                } else {
                    working = true
                    problem = null
                    val asked = request
                    scope.launch {
                        try {
                            create(asked)?.let(onAdded) ?: run { problem = "Nothing matches that. Try fewer choices or another topic." }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            problem = "Couldn't check that right now. Try again in a minute."
                        } finally {
                            working = false
                        }
                    }
                }
            }
        )
        if (request.isEmpty) Live("Pick at least one thing: a genre, a service, years or a topic.")
        problem?.let { Live(it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, options: List<T>, current: T, label: (T) -> String, onPick: (T) -> Unit) {
    Text(title, style = AppTypography.bodyLarge, color = EuthopiarColors.TextWhite96, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { option ->
            SettingsPillButton(
                text = label(option),
                isSolidWhite = option == current,
                modifier = Modifier.semantics { selected = option == current },
                onClick = { onPick(option) }
            )
        }
    }
}

@Composable
private fun Live(text: String) {
    Text(
        text,
        style = AppTypography.bodyLarge,
        color = EuthopiarColors.TextWhite96,
        modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
}
