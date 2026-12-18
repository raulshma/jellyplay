package com.raulshma.jellyplay.feature.music.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.feature.music.albumdetail.AlbumDetailScreen
import com.raulshma.jellyplay.feature.music.albums.AlbumsScreen
import com.raulshma.jellyplay.feature.music.artistdetail.ArtistDetailScreen
import com.raulshma.jellyplay.feature.music.artists.ArtistsScreen
import com.raulshma.jellyplay.feature.music.genres.GenresScreen
import com.raulshma.jellyplay.feature.music.genres.GenreDetailScreen
import com.raulshma.jellyplay.feature.music.moodplaylist.MoodPlaylistDetailScreen
import com.raulshma.jellyplay.feature.music.moodplaylist.MoodPlaylistsScreen
import com.raulshma.jellyplay.feature.music.smartplaylist.SmartPlaylistDetailScreen
import com.raulshma.jellyplay.feature.music.smartplaylist.SmartPlaylistsScreen
import com.raulshma.jellyplay.feature.music.browse.MusicBrowseScreen
import com.raulshma.jellyplay.feature.music.playlists.PlaylistsScreen
import com.raulshma.jellyplay.feature.music.tracks.TracksScreen

fun EntryProviderScope<NavKey>.musicSection(navigator: Navigator) {
    entry<Route.MusicBrowse> {
        MusicBrowseScreen(
            onArtistClick = { artistId -> navigator.navigate(Route.ArtistDetail(artistId)) },
            onAlbumClick = { albumId -> navigator.navigate(Route.AlbumDetail(albumId)) },
            onTrackClick = { trackId -> navigator.navigate(Route.AudioPlayer(trackId)) },
            onGenreClick = { genreId, genreName -> navigator.navigate(Route.GenreDetail(genreId, genreName)) },
            onPlaylistClick = { playlistId -> navigator.navigate(Route.MediaDetail(playlistId)) },
            // Back arrow only off the start route (V-42): pushed from
            // Shortcuts in video mode (or any non-start entry) the surface
            // gets a way back; as the start destination it stays a root tab.
            onBack = if (navigator.state.startRoute == Route.MusicBrowse) null else ({ navigator.goBack() }),
        )
    }
    entry<Route.Artists> {
        ArtistsScreen(
            onItemClick = { artistId ->
                navigator.navigate(Route.ArtistDetail(artistId))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.Albums> {
        AlbumsScreen(
            onItemClick = { albumId ->
                navigator.navigate(Route.AlbumDetail(albumId))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.Tracks> {
        TracksScreen(
            onItemClick = { trackId ->
                navigator.navigate(Route.AudioPlayer(trackId))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.Genres> {
        GenresScreen(
            onItemClick = { genreId, genreName ->
                navigator.navigate(Route.GenreDetail(genreId, genreName))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.AlbumDetail> { key ->
        AlbumDetailScreen(
            albumId = key.albumId,
            onTrackClick = { trackId ->
                navigator.navigate(Route.AudioPlayer(trackId))
            },
            onArtistClick = { artistId ->
                navigator.navigate(Route.ArtistDetail(artistId))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.ArtistDetail> { key ->
        ArtistDetailScreen(
            artistId = key.artistId,
            onAlbumClick = { albumId ->
                navigator.navigate(Route.AlbumDetail(albumId))
            },
            onTrackClick = { trackId ->
                navigator.navigate(Route.AudioPlayer(trackId))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.GenreDetail> { key ->
        GenreDetailScreen(
            genreName = key.genreName,
            onItemClick = { trackId ->
                navigator.navigate(Route.AudioPlayer(trackId))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.SmartPlaylists> {
        SmartPlaylistsScreen(
            onPlaylistClick = { playlist ->
                navigator.navigate(Route.SmartPlaylistDetail(playlist.id))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.SmartPlaylistDetail> { key ->
        SmartPlaylistDetailScreen(
            playlistId = key.playlistId,
            onTrackClick = { trackId ->
                navigator.navigate(Route.AudioPlayer(trackId))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.MoodPlaylists> {
        MoodPlaylistsScreen(
            onPlaylistClick = { playlist ->
                navigator.navigate(Route.MoodPlaylistDetail(playlist.id))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.MoodPlaylistDetail> { key ->
        MoodPlaylistDetailScreen(
            playlistId = key.playlistId,
            onTrackClick = { trackId ->
                navigator.navigate(Route.AudioPlayer(trackId))
            },
            onBack = { navigator.goBack() },
        )
    }
    entry<Route.Playlists> {
        PlaylistsScreen(
            onPlaylistClick = { playlistId, _ ->
                navigator.navigate(Route.MediaDetail(playlistId))
            },
            onBack = { navigator.goBack() },
        )
    }
}
