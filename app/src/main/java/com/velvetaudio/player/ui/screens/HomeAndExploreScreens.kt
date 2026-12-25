package com.velvetaudio.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.domain.model.DiscoveryItem
import com.velvetaudio.player.domain.model.DiscoveryItemType
import com.velvetaudio.player.domain.model.HomeSection
import com.velvetaudio.player.domain.model.MoodChip
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.ui.ExploreUiState
import com.velvetaudio.player.ui.HomeUiState
import com.velvetaudio.player.ui.components.ArtworkThumbnail
import com.velvetaudio.player.ui.components.DiscoveryCarouselCard
import com.velvetaudio.player.ui.components.FrostedCardSurface
import com.velvetaudio.player.ui.components.HomeGhostSkeleton
import com.velvetaudio.player.ui.components.ExploreGhostSkeleton
import com.velvetaudio.player.ui.components.HeroFeaturedCard
import com.velvetaudio.player.ui.components.SeasonalSessionManager
import com.velvetaudio.player.ui.components.TrackRowItem
import com.velvetaudio.player.ui.components.isCompactLandscapeScreen
import com.velvetaudio.player.ui.components.isLandscapeScreen
import com.velvetaudio.player.ui.components.safeHorizontalPadding
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import java.util.Calendar

@Composable
fun HomeScreen(
    homeState: HomeUiState,
    moods: List<MoodChip> = emptyList(),
    settings: UserSettings,
    recentlyPlayed: List<Track>,
    currentTrackId: String?,
    onOpenSettings: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenYtSignIn: () -> Unit,
    onOpenSpotifyImport: () -> Unit,
    onOpenSpotifySignIn: () -> Unit = {},
    onDismissConnectPrompt: () -> Unit,
    onRefresh: () -> Unit,
    onPlaySingleTrack: (Track) -> Unit = {},
    onPlayTrackQueue: (List<Track>, Int) -> Unit,
    onOpenCollection: (String) -> Unit,
    onDiscoveryClick: (DiscoveryItem, List<DiscoveryItem>) -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val sessionInfo = remember(settings.seasonalEffectsEnabled) {
        SeasonalSessionManager.buildHomeSession(settings.seasonalEffectsEnabled)
    }
    val sessionAccent = remember(sessionInfo, settings.seasonalEffectsEnabled, palette.primaryAccent) {
        if (settings.seasonalEffectsEnabled) Color(sessionInfo.vibe.accentHex) else palette.primaryAccent
    }
    val filteredSections = remember(homeState.sections, settings.hideVideosFromHome) {
        if (!settings.hideVideosFromHome) homeState.sections
        else homeState.sections.mapNotNull { sec ->
            val kept = sec.items.filterNot { it.type == DiscoveryItemType.VIDEO }
            if (kept.isEmpty()) null else sec.copy(items = kept)
        }
    }

    val isLandscape = isLandscapeScreen()
    val compactLandscape = isCompactLandscapeScreen()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .safeHorizontalPadding(),
        contentPadding = PaddingValues(top = 12.dp, bottom = if (compactLandscape) 152.dp else 190.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenCollection(sessionInfo.browseToken) }
                        .padding(vertical = 2.dp, horizontal = 2.dp)
                ) {
                    Text(
                        text = sessionInfo.headline,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 27.sp,
                            lineHeight = 31.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = CircleShape,
                        color = sessionAccent.copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = sessionAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = sessionInfo.subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = sessionAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FrostedCardSurface(
                        shape = CircleShape,
                        tintAlpha = 0.10f,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenAccounts)
                    ) {
                        if (settings.isYtConnected && !settings.ytAccountAvatarUrl.isNullOrBlank()) {
                            ArtworkThumbnail(
                                artworkUrl = settings.ytAccountAvatarUrl,
                                contentDescription = "Account",
                                isCircular = true,
                                decodeSizePx = 120,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = "Accounts & Sync",
                                    tint = if (settings.isYtConnected) palette.primaryAccent else Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    FrostedCardSurface(
                        shape = CircleShape,
                        tintAlpha = 0.10f,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenEqualizer)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Equalizer",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    FrostedCardSurface(
                        shape = CircleShape,
                        tintAlpha = 0.10f,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenSettings)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Account Connect (YouTube Music / Spotify Canvas) & Playlist Import card
        if ((!settings.isYtConnected || !settings.isSpotifyConnected) && !settings.hasDismissedConnectPrompt) {
            item {
                FrostedCardSurface(
                    shape = RoundedCornerShape(22.dp),
                    tintAlpha = 0.09f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (settings.isYtConnected) "Unlock Spotify Canvas" else "Sync Your Music World",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (settings.isYtConnected) {
                                        "Connect Spotify once to play looping vertical Canvas video covers across Now Playing."
                                    } else {
                                        "Connect YouTube Music for playlists & likes, or Spotify for animated Canvas covers."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                            }
                            IconButton(onClick = onDismissConnectPrompt, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!settings.isYtConnected) {
                                Button(
                                    onClick = onOpenYtSignIn,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primaryAccent,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("YouTube", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                            if (!settings.isSpotifyConnected) {
                                Button(
                                    onClick = onOpenSpotifySignIn,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF1DB954),
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Spotify Canvas", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenSpotifyImport,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.LibraryAdd, contentDescription = null, tint = Color(0xFF1DB954), modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import", color = Color.White, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Hero Top Picks Showcase (first section)
        val heroSection = if (!settings.hideTopPicksForYou) filteredSections.firstOrNull() else null
        val remainingSections = when {
            filteredSections.isEmpty() -> emptyList()
            settings.hideTopPicksForYou -> filteredSections
            else -> filteredSections.drop(1)
        }

        if (heroSection != null) {
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = heroSection.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(heroSection.items, key = { idx, item -> "hero_${idx}_${item.type}_${item.id}" }) { _, item ->
                            HeroFeaturedCard(
                                item = item,
                                onClick = {
                                    if (item.type == DiscoveryItemType.SONG || item.type == DiscoveryItemType.VIDEO) {
                                        onDiscoveryClick(item, heroSection.items)
                                    } else {
                                        item.browseId?.let(onOpenCollection)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        if (!settings.hideRecents && recentlyPlayed.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        text = "Recents",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val quickPicks = recentlyPlayed.take(if (isLandscape) 6 else 6)
                    val cols = if (isLandscape) 3 else 2
                    val rows = quickPicks.chunked(cols)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { track ->
                                    QuickGridCard(
                                        track = track,
                                        isActive = track.id == currentTrackId,
                                        onClick = { onPlaySingleTrack(track) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat((cols - rowItems.size).coerceAtLeast(0)) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (homeState.isLoading && homeState.sections.isEmpty()) {
            item {
                HomeGhostSkeleton(reduceAnimation = settings.reduceAnimation)
            }
        } else if (homeState.errorMessage != null && homeState.sections.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Couldn't reach YouTube Music",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = homeState.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = onRefresh,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primaryAccent,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (!settings.hideFindYourMood && moods.isNotEmpty()) {
            item {
                FindYourMoodRow(
                    moods = moods,
                    onOpenCollection = onOpenCollection
                )
            }
        }

        itemsIndexed(remainingSections, key = { idx, section -> "home_sec_${idx}_${section.id}" }) { _, section ->
            HomeSectionBlock(
                section = section,
                currentTrackId = currentTrackId,
                onOpenCollection = onOpenCollection,
                onDiscoveryClick = onDiscoveryClick,
                onTrackMoreClick = onTrackMoreClick
            )
        }
    }
}

@Composable
fun ExploreScreen(
    exploreState: ExploreUiState,
    hideFindYourMood: Boolean = false,
    currentTrackId: String?,
    onRefresh: () -> Unit,
    onOpenCollection: (String) -> Unit,
    onDiscoveryClick: (DiscoveryItem, List<DiscoveryItem>) -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val compactLandscape = isCompactLandscapeScreen()
    val visibleMoods = remember(exploreState.moods) {
        exploreState.moods.ifEmpty { InnertubeClient.curatedMoodChipsFallback() }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .safeHorizontalPadding(),
        contentPadding = PaddingValues(top = 14.dp, bottom = if (compactLandscape) 152.dp else 190.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Explore",
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White
                    )
                    Text(
                        text = "New releases, charts & moods",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
                FrostedCardSurface(
                    shape = CircleShape,
                    tintAlpha = 0.10f,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRefresh)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh Explore",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (!hideFindYourMood && visibleMoods.isNotEmpty()) {
            item {
                FindYourMoodRow(
                    moods = visibleMoods,
                    onOpenCollection = onOpenCollection
                )
            }
        }

        if (exploreState.isLoading && exploreState.sections.isEmpty()) {
            item {
                ExploreGhostSkeleton()
            }
        }

        itemsIndexed(exploreState.sections, key = { idx, section -> "exp_sec_${idx}_${section.id}" }) { _, section ->
            HomeSectionBlock(
                section = section,
                currentTrackId = currentTrackId,
                onOpenCollection = onOpenCollection,
                onDiscoveryClick = onDiscoveryClick,
                onTrackMoreClick = onTrackMoreClick
            )
        }
    }
}

@Composable
private fun FindYourMoodRow(
    moods: List<MoodChip>,
    onOpenCollection: (String) -> Unit
) {
    Column {
        Text(
            text = "Find Your Mood",
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(moods, key = { idx, chip -> "mood_${idx}_${chip.browseId}" }) { _, chip ->
                Box(
                    modifier = Modifier
                        .width(144.dp)
                        .height(98.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(chip.accentHex),
                                    Color(chip.accentHex).copy(alpha = 0.52f)
                                )
                            )
                        )
                        .clickable { onOpenCollection(InnertubeClient.encodeMoodBrowseToken(chip)) }
                        .padding(14.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Text(
                        text = chip.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickGridCard(
    track: Track,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    FrostedCardSurface(
        shape = RoundedCornerShape(14.dp),
        tintAlpha = if (isActive) 0.18f else 0.08f,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArtworkThumbnail(
                artworkUrl = track.artworkUrl,
                contentDescription = track.title,
                modifier = Modifier.size(44.dp),
                cornerRadius = 9.dp,
                decodeSizePx = 144
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = track.title,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                color = if (isActive) palette.primaryAccent else Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun HomeSectionBlock(
    section: HomeSection,
    currentTrackId: String?,
    onOpenCollection: (String) -> Unit,
    onDiscoveryClick: (DiscoveryItem, List<DiscoveryItem>) -> Unit,
    onTrackMoreClick: (Track) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            if (!section.subtitle.isNullOrBlank()) {
                Text(
                    text = section.subtitle.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.56f)
                )
            }
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White
            )
        }
        Spacer(modifier = Modifier.height(10.dp))

        val mostlyTracks = section.items.all {
            it.type == DiscoveryItemType.SONG || it.type == DiscoveryItemType.VIDEO
        }

        if (mostlyTracks && !section.isCarousel) {
            Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                section.items.take(8).forEach { item ->
                    val track = item.toTrack()
                    TrackRowItem(
                        track = track,
                        isPlayingCurrent = track.id == currentTrackId,
                        onClick = { onDiscoveryClick(item, section.items) },
                        onMoreClick = { onTrackMoreClick(track) }
                    )
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(section.items, key = { idx, item -> "sec_item_${idx}_${item.type}_${item.id}" }) { _, item ->
                    DiscoveryCarouselCard(
                        item = item,
                        onClick = {
                            if (item.type == DiscoveryItemType.SONG || item.type == DiscoveryItemType.VIDEO) {
                                onDiscoveryClick(item, section.items)
                            } else {
                                item.browseId?.let(onOpenCollection)
                            }
                        }
                    )
                }
            }
        }
    }
}
