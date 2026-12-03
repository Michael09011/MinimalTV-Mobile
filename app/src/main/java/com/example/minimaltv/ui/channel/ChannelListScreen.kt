package com.example.minimaltv.ui.channel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.minimaltv.R
import com.example.minimaltv.data.model.Channel
import com.example.minimaltv.data.parser.PlaylistParser
import androidx.compose.ui.text.style.TextOverflow
import com.example.minimaltv.ui.TvViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelListScreen(
    viewModel: TvViewModel,
    categoryName: String,
    onBackClick: () -> Unit,
    onChannelClick: (Channel) -> Unit,
    onFavoriteToggle: (Channel) -> Unit
) {
    val guide by viewModel.guide.collectAsState()
    val channels by viewModel.selectedChannels.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    
    var showMenu by remember { mutableStateOf(false) }
    val allCategoryLabel = stringResource(R.string.channel_category_all)
    var selectedCategory by remember { mutableStateOf(allCategoryLabel) }
    var isSearchMode by remember { mutableStateOf(searchQuery.isNotEmpty()) }
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    
    val categories = remember(channels, allCategoryLabel) {
        listOf(allCategoryLabel) + channels.map { it.category }.distinct().sorted()
    }

    val filteredChannels by remember(allCategoryLabel) {
        derivedStateOf {
            val category = selectedCategory
            val query = searchQuery
            if (category == allCategoryLabel && query.isEmpty()) {
                channels
            } else {
                channels.filter { channel ->
                    (category == allCategoryLabel || channel.category == category) &&
                        (channel.name.contains(query, ignoreCase = true) ||
                            channel.description.contains(query, ignoreCase = true) ||
                            channel.number.contains(query, ignoreCase = true) ||
                            channel.tvgId.contains(query, ignoreCase = true))
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    if (isSearchMode) {
                        TextField(
                            value = searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            placeholder = { Text(stringResource(R.string.channel_search_placeholder)) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })
                        )
                    } else {
                        Column {
                            Text(categoryName, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            if (selectedCategory != allCategoryLabel) {
                                Text(selectedCategory, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (isSearchMode && searchQuery.isEmpty()) {
                            isSearchMode = false
                        } else if (isSearchMode) {
                            viewModel.setSearchQuery("")
                        } else {
                            onBackClick()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.channel_back))
                    }
                },
                actions = {
                    if (!isSearchMode) {
                        IconButton(onClick = { isSearchMode = true }) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.favorites_search))
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.common_more))
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                Text(stringResource(R.string.channel_filter_title), modifier = Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                categories.forEach { category ->
                                    DropdownMenuItem(
                                        text = { Text(category) },
                                        onClick = { 
                                            selectedCategory = category
                                            showMenu = false 
                                        },
                                        trailingIcon = {
                                            if (selectedCategory == category) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.channel_clear_search))
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (filteredChannels.isNotEmpty() || searchQuery.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (searchQuery.isEmpty()) {
                            stringResource(R.string.channel_total_count, filteredChannels.size)
                        } else {
                            stringResource(R.string.channel_search_result, searchQuery, filteredChannels.size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(
                    items = filteredChannels,
                    key = { it.id } // 고유 키 지정으로 성능 향상
                ) { channel ->
                    ChannelListItem(
                        channel = channel,
                        guide = guide[channel.id],
                        onClick = onChannelClick,
                        onFavoriteToggle = { onFavoriteToggle(channel) }
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }
    }
}

@Composable
fun ChannelListItem(channel: Channel, onClick: (Channel) -> Unit, onFavoriteToggle: () -> Unit, guide: com.example.minimaltv.data.ChannelGuide? = null) {
    var showMenu by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    val playable = channel.streamUrl.isNotBlank()
    val hasDetails = channel.description.isNotBlank() || channel.number.isNotBlank() ||
        channel.country.isNotBlank() || channel.tvgId.isNotBlank() || channel.live == true ||
        channel.featured == true || (channel.currentProgram?.isNotBlank() == true && channel.category.isNotBlank())
    val alternatives = remember(channel.alternativesJson) { PlaylistParser.alternatives(channel) }
    val context = LocalContext.current
    val logoRequest = remember(context, channel.thumbnail) {
        ImageRequest.Builder(context)
            .data(channel.thumbnail)
            .crossfade(true)
            .size(160)
            .build()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = playable) { onClick(channel) }
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = logoRequest,
            contentDescription = null,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Fit,
            error = painterResource(id = android.R.drawable.ic_menu_gallery),
            placeholder = painterResource(id = android.R.drawable.ic_menu_gallery)
        )

        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = if (!playable) stringResource(R.string.channel_unavailable)
                else listOf(channel.country, channel.category).filter { it.isNotBlank() }.distinct().joinToString(" · ")
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (playable) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (playable && guide != null) ProgrammeDetails(guide)
        }
        if (hasDetails || alternatives.size > 1) {
            Box {
                IconButton(onClick = { showMenu = true }) {
                    val label = if (alternatives.size > 1) R.string.channel_stream_options
                        else R.string.channel_details
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(label))
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    if (hasDetails) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.channel_details)) },
                            onClick = {
                                showMenu = false
                                showDetails = true
                            }
                        )
                    }
                    if (alternatives.size > 1) {
                        alternatives.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(listOf(option.quality, option.name)
                                    .filter { it.isNotBlank() }.joinToString(" · ")) },
                                onClick = {
                                    showMenu = false
                                    onClick(channel.copy(streamUrl = option.url, streamType = option.type))
                                }
                            )
                        }
                    }
                }
            }
        }
        IconToggleButton(
            checked = channel.isFavorite,
            enabled = playable || channel.isFavorite,
            onCheckedChange = { onFavoriteToggle() }
        ) {
            Icon(
                imageVector = if (channel.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = stringResource(R.string.channel_favorite_toggle),
                tint = if (channel.isFavorite) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (showDetails) {
        val metadata = listOfNotNull(
            channel.number.takeIf { it.isNotBlank() },
            channel.category.takeIf { it.isNotBlank() },
            channel.country.takeIf { it.isNotBlank() },
            channel.tvgId.takeIf { it.isNotBlank() }?.let { stringResource(R.string.channel_epg_identifier, it) },
            if (channel.live == true) stringResource(R.string.channel_live) else null,
            if (channel.featured == true) stringResource(R.string.channel_featured) else null
        )
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text(channel.name) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (metadata.isNotEmpty()) {
                        Text(metadata.joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                    }
                    if (channel.description.isNotBlank()) Text(channel.description)
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetails = false }) { Text(stringResource(R.string.close)) }
            }
        )
    }
}
