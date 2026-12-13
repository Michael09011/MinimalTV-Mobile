package com.example.minimaltv.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.minimaltv.R
import com.example.minimaltv.data.local.ThemeMode
import com.example.minimaltv.data.local.UpdateInterval
import com.example.minimaltv.ui.TvViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: TvViewModel) {
    val settingsManager = viewModel.settingsManager
    val context = LocalContext.current
    val currentVersion = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showUpdateIntervalDialog by remember { mutableStateOf(false) }

    val playlists by viewModel.playlists.collectAsState()
    val guideStatus by viewModel.guideStatus.collectAsState()
    var showGuideInterval by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<com.example.minimaltv.data.model.Playlist?>(null) }
    var source by remember { mutableStateOf("") }

    if (showGuideInterval) {
        AlertDialog(
            onDismissRequest = { showGuideInterval = false },
            title = { Text(stringResource(R.string.epg_interval)) },
            text = {
                Column {
                    listOf(0, 1, 3, 6).forEach { hours ->
                        TextButton(onClick = {
                            settingsManager.setEpgRefreshHours(hours)
                            showGuideInterval = false
                        }) { Text(epgIntervalLabel(hours)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showGuideInterval = false }) { Text(stringResource(android.R.string.cancel)) } }
        )
    }
    if (showSources) {
        AlertDialog(
            onDismissRequest = { showSources = false },
            title = { Text(stringResource(R.string.epg_sources)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        ListItem(
                            headlineContent = { Text(playlist.name) },
                            supportingContent = { Text(if (playlist.epgUrl.isBlank()) stringResource(R.string.epg_no_source) else playlist.epgUrl, maxLines = 1) },
                            modifier = Modifier.clickable { source = playlist.epgUrl; editing = playlist },
                            trailingContent = {
                                if (playlist.epgUrl.isNotBlank()) {
                                    IconButton(enabled = !guideStatus.loading, onClick = { viewModel.refreshGuide(playlist) }) {
                                        Icon(Icons.Default.Refresh, stringResource(R.string.epg_refresh))
                                    }
                                }
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSources = false }) { Text(stringResource(android.R.string.ok)) } }
        )
    }
    editing?.let { playlist ->
        val valid = source.isBlank() || com.example.minimaltv.data.parser.PlaylistParser.httpUrl(source) != null
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(playlist.name) },
            text = { OutlinedTextField(source, { source = it }, label = { Text(stringResource(R.string.epg_url_optional)) },
                singleLine = true, isError = !valid) },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    viewModel.editPlaylist(playlist, playlist.name, source)
                    editing = null
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(android.R.string.cancel)) } }
        )
    }

    // 언어 설정 다이얼로그
    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column {
                    val languages = listOf("ko" to "한국어", "en" to "English", "ja" to "日本語")
                    languages.forEach { (code, name) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    settingsManager.setLanguage(code)
                                    showLanguageDialog = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settingsManager.selectedLanguage.value == code,
                                onClick = {
                                    settingsManager.setLanguage(code)
                                    showLanguageDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = name)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    // 테마 설정 다이얼로그
    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text(stringResource(R.string.settings_theme)) },
            text = {
                Column {
                    val themes = listOf(
                        ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                        ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                        ThemeMode.DARK to stringResource(R.string.settings_theme_dark)
                    )
                    themes.forEach { (mode, name) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    settingsManager.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settingsManager.themeMode.value == mode,
                                onClick = {
                                    settingsManager.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = name)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    // 자동 업데이트 주기 설정 다이얼로그
    if (showUpdateIntervalDialog) {
        AlertDialog(
            onDismissRequest = { showUpdateIntervalDialog = false },
            title = { Text(stringResource(R.string.settings_update_interval)) },
            text = {
                Column {
                    val intervals = listOf(
                        UpdateInterval.OFF to stringResource(R.string.settings_update_off),
                        UpdateInterval.SIX_HOURS to stringResource(R.string.settings_update_6h),
                        UpdateInterval.TWELVE_HOURS to stringResource(R.string.settings_update_12h),
                        UpdateInterval.TWENTY_FOUR_HOURS to stringResource(R.string.settings_update_24h)
                    )
                    intervals.forEach { (interval, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setUpdateInterval(interval)
                                    showUpdateIntervalDialog = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settingsManager.updateInterval.value == interval,
                                onClick = {
                                    viewModel.setUpdateInterval(interval)
                                    showUpdateIntervalDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = label)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_settings), fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            item {
                SettingsSectionHeader(stringResource(R.string.settings_general))
                SettingsNavigationItem(
                    title = stringResource(R.string.settings_language),
                    description = when(settingsManager.selectedLanguage.value) {
                        "ko" -> "한국어"
                        "en" -> "English"
                        "ja" -> "日本語"
                        else -> "한국어"
                    },
                    icon = Icons.Default.Language,
                    onClick = { showLanguageDialog = true }
                )

                SettingsNavigationItem(
                    title = stringResource(R.string.settings_theme),
                    description = when(settingsManager.themeMode.value) {
                        ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
                        ThemeMode.LIGHT -> stringResource(R.string.settings_theme_light)
                        ThemeMode.DARK -> stringResource(R.string.settings_theme_dark)
                    },
                    icon = Icons.Default.Brightness4,
                    onClick = { showThemeDialog = true }
                )

                SettingsSectionHeader(stringResource(R.string.settings_playback))
                SettingsToggleItem(
                    title = stringResource(R.string.settings_hw_accel),
                    description = stringResource(R.string.settings_hw_accel_desc),
                    icon = Icons.Default.Settings,
                    checked = settingsManager.isHardwareAccelerationEnabled.value,
                    onCheckedChange = { settingsManager.setHardwareAcceleration(it) }
                )
                SettingsToggleItem(
                    title = stringResource(R.string.settings_alternate_engine),
                    description = stringResource(R.string.settings_alternate_engine_desc),
                    icon = Icons.Default.Sync,
                    checked = settingsManager.isAlternateEngineEnabled.value,
                    onCheckedChange = { settingsManager.setAlternateEngine(it) }
                )
                
                SettingsToggleItem(
                    title = stringResource(R.string.settings_vlc_first),
                    description = stringResource(R.string.settings_vlc_first_desc),
                    icon = Icons.Default.Settings,
                    checked = settingsManager.isVlcPreferred.value,
                    onCheckedChange = { settingsManager.setVlcPreferred(it) }
                )

                SettingsNavigationItem(
                    title = stringResource(R.string.settings_update_interval),
                    description = when(settingsManager.updateInterval.value) {
                        UpdateInterval.OFF -> stringResource(R.string.settings_update_off)
                        UpdateInterval.SIX_HOURS -> stringResource(R.string.settings_update_6h)
                        UpdateInterval.TWELVE_HOURS -> stringResource(R.string.settings_update_12h)
                        UpdateInterval.TWENTY_FOUR_HOURS -> stringResource(R.string.settings_update_24h)
                    },
                    icon = Icons.Default.Sync,
                    onClick = { showUpdateIntervalDialog = true }
                )

                SettingsSectionHeader(stringResource(R.string.epg_section))
                SettingsToggleItem(
                    title = stringResource(R.string.settings_epg),
                    description = stringResource(R.string.settings_epg_desc),
                    icon = Icons.Default.Info,
                    checked = settingsManager.isEpgEnabled.value,
                    onCheckedChange = { settingsManager.setEpgEnabled(it) }
                )

                SettingsNavigationItem(
                    title = stringResource(R.string.epg_sources),
                    description = when {
                        guideStatus.loading -> stringResource(R.string.epg_loading)
                        guideStatus.failed -> stringResource(R.string.epg_failed)
                        guideStatus.fetchedAt != null -> {
                            val date = java.util.Date(requireNotNull(guideStatus.fetchedAt))
                            val day = android.text.format.DateFormat.getDateFormat(context).format(date)
                            val time = android.text.format.DateFormat.getTimeFormat(context).format(date)
                            stringResource(R.string.epg_updated, "$day $time")
                        }
                        else -> stringResource(R.string.epg_source_hint)
                    },
                    icon = Icons.Default.Sync,
                    onClick = { showSources = true }
                )

                SettingsNavigationItem(
                    title = stringResource(R.string.epg_interval),
                    description = epgIntervalLabel(settingsManager.epgRefreshHours.value),
                    icon = Icons.Default.Schedule,
                    onClick = { showGuideInterval = true }
                )

                SettingsSectionHeader(stringResource(R.string.settings_info))
                SettingsNavigationItem(
                    title = stringResource(R.string.release_update_title),
                    description = stringResource(R.string.release_update_check),
                    icon = Icons.Default.Sync,
                    onClick = { context.startActivity(Intent(context, com.example.minimaltv.update.UpdateActivity::class.java)) }
                )
                CompactSettingsRow(
                    title = stringResource(R.string.settings_version),
                    description = "v$currentVersion",
                    icon = Icons.Default.Info,
                    modifier = Modifier.clickable {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Michael09011/MinimalTV-Mobile/releases"))
                        context.startActivity(intent)
                    }
                )

                SettingsNavigationItem(
                    title = stringResource(R.string.settings_release_site),
                    description = "GitHub Releases",
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Michael09011/MinimalTV-Mobile/releases"))
                        context.startActivity(intent)
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                
                Text(
                    text = stringResource(R.string.settings_copyright),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold
    )
}

@Composable
fun SettingsToggleItem(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    CompactSettingsRow(title = title, description = description, icon = icon) {
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun SettingsNavigationItem(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit = {}
) {
    CompactSettingsRow(
        title = title,
        description = description,
        icon = icon,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun CompactSettingsRow(
    title: String,
    description: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .then(modifier)
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
            modifier = Modifier.size(32.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon, contentDescription = null, modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun epgIntervalLabel(hours: Int): String = if (hours == 0) stringResource(R.string.epg_manual)
    else stringResource(R.string.epg_interval_hours, hours)
