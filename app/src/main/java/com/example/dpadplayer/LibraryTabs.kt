package com.example.dpadplayer

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.PopupMenu
import android.util.Log
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.example.dpadplayer.playback.Track
import java.io.File


// ── Songs tab ────────────────────────────────────────────────────────────────

class SongsTabFragment : Fragment(), TabWithRecycler {
    private val viewModel: MusicViewModel by activityViewModels()
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: TrackAdapter
    private var lastFocusedPos = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.fragment_tab_list, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        recycler = view.findViewById(R.id.recycler)
        lastFocusedPos = viewModel.getLibraryTabFocusPosition(0)
        adapter = TrackAdapter(
            items = emptyList(),
            onTrackClick = { index -> 
                val tracks = MusicViewModel.filterTracks(
                    viewModel.tracks.value ?: emptyList(),
                    viewModel.searchQuery.value.orEmpty()
                )
                if (tracks.isNotEmpty()) {
                    (activity as? MainActivity)?.playTracks(tracks, index)
                }
            }
        )
        adapter.menuClickListener = { anchor, track, _ ->
            showTrackMenu(anchor, track)
        }
        recycler.adapter = adapter
        val lm = FocusLinearLayoutManager(requireContext())
        lm.onFocusPosition = {
            lastFocusedPos = it
            viewModel.setLibraryTabFocusPosition(0, it)
        }
        recycler.layoutManager = lm

        fun refreshTracks() {
            val filtered = MusicViewModel.filterTracks(
                viewModel.tracks.value ?: emptyList(),
                viewModel.searchQuery.value.orEmpty()
            )
            val isLoading = viewModel.isScanning.value == true
            val isSearching = !viewModel.searchQuery.value.isNullOrBlank()
            val rescanAction = view.findViewById<View>(R.id.state_action)
            val shouldFocusRescan = isResumed && view.isShown &&
                filtered.isEmpty() && !isLoading && !isSearching &&
                (recycler.hasFocus() || rescanAction.hasFocus() || view.findFocus() == null)
            adapter.updateTracks(filtered)
            bindListState(
                root = view,
                itemCount = filtered.size,
                isLoading = isLoading,
                isSearching = isSearching,
                query = viewModel.searchQuery.value.orEmpty(),
                emptyTitle = getString(R.string.empty_title_no_songs),
                emptyBody = getString(R.string.empty_body_no_songs),
                emptyIcon = R.drawable.ic_music_note,
                actionLabel = getString(R.string.pref_rescan_title),
                onAction = { (activity as? MainActivity)?.rescanLibrary() }
            )
            if (shouldFocusRescan) {
                rescanAction.post {
                    if (rescanAction.visibility == View.VISIBLE &&
                        (view.findFocus() == null || recycler.hasFocus() || rescanAction.hasFocus())) {
                        rescanAction.requestFocus()
                    }
                }
            } else if (!isLoading && filtered.isNotEmpty() && view.findFocus() == null) {
                // Focus was dropped (e.g. the rescan button vanished when the
                // scan started or the list arrived): put it back on the list.
                recycler.focusItemAt(0)
            }
        }
        viewModel.tracks.observe(viewLifecycleOwner) { refreshTracks() }
        viewModel.searchQuery.observe(viewLifecycleOwner) { refreshTracks() }
        viewModel.isScanning.observe(viewLifecycleOwner) { refreshTracks() }
        viewModel.currentTrackId.observe(viewLifecycleOwner) { adapter.setSelectedTrackId(it) }
    }

    private fun showTrackMenu(anchor: View, track: com.example.dpadplayer.playback.Track) {
        (activity as? MainActivity)?.showTrackMenu(anchor, track)
    }

    override fun recyclerView(): RecyclerView = recycler

    override fun requestInitialFocus() {
        // Empty library state sits outside the RecyclerView, so explicitly
        // focus its rescan action when there are no songs to navigate to.
        recycler.post {
            val rescanAction = view?.findViewById<View>(R.id.state_action)
            val focusedRescan = rescanAction?.visibility == View.VISIBLE && rescanAction.requestFocus()
            Log.d("DPAD_FOCUS", "SongsTab.requestInitialFocus rescanVisible=${rescanAction?.visibility == View.VISIBLE} focused=$focusedRescan")
            if (focusedRescan) return@post

            // Otherwise focus the selected track or the first visible child.
            val preferred = lastFocusedPos.takeIf { it >= 0 } ?: (viewModel.currentIndex.value ?: 0)
            recycler.focusItemAt(preferred)
        }
    }
}

// ── Albums tab ───────────────────────────────────────────────────────────────

class AlbumsTabFragment : Fragment(), TabWithRecycler {
    private val viewModel: MusicViewModel by activityViewModels()
    private var recyclerRef: RecyclerView? = null
    private var lastFocusedPos = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.fragment_tab_list, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val recycler = view.findViewById<RecyclerView>(R.id.recycler)
        recyclerRef = recycler
        lastFocusedPos = viewModel.getLibraryTabFocusPosition(1)
        val adapter = AlbumAdapter(emptyList()) { album ->
            (activity as? MainActivity)?.openAlbumDetail(album)
        }
        recycler.adapter = adapter
        val lm = FocusLinearLayoutManager(requireContext())
        lm.onFocusPosition = {
            lastFocusedPos = it
            viewModel.setLibraryTabFocusPosition(1, it)
        }
        recycler.layoutManager = lm
        fun refreshAlbums() {
            val filtered = MusicViewModel.filterAlbums(
                viewModel.albums.value ?: emptyList(),
                viewModel.searchQuery.value.orEmpty()
            )
            adapter.update(filtered)
            bindListState(
                root = view,
                itemCount = filtered.size,
                isLoading = viewModel.isScanning.value == true,
                isSearching = !viewModel.searchQuery.value.isNullOrBlank(),
                query = viewModel.searchQuery.value.orEmpty(),
                emptyTitle = getString(R.string.empty_title_no_albums),
                emptyBody = getString(R.string.empty_body_no_albums),
                emptyIcon = R.drawable.ic_album
            )
        }
        viewModel.albums.observe(viewLifecycleOwner) { refreshAlbums() }
        viewModel.searchQuery.observe(viewLifecycleOwner) { refreshAlbums() }
        viewModel.isScanning.observe(viewLifecycleOwner) { refreshAlbums() }
    }

    override fun recyclerView(): RecyclerView? = recyclerRef

    override fun requestInitialFocus() {
        recyclerRef?.post {
            val lm = recyclerRef?.layoutManager
            val target = try { lm?.findViewByPosition(lastFocusedPos) } catch (_: Exception) { null }
            val child = (target ?: recyclerRef?.getChildAt(0))
            val clickable = child?.findViewById<View?>(R.id.clickable_item) ?: child
            Log.d("DPAD_FOCUS", "AlbumsTab.requestInitialFocus target=${clickable?.id} success=${clickable?.requestFocus()}")
        }
    }
}

// ── Artists tab ──────────────────────────────────────────────────────────────

class ArtistsTabFragment : Fragment(), TabWithRecycler {
    private val viewModel: MusicViewModel by activityViewModels()
    private var recyclerRef: RecyclerView? = null
    private var lastFocusedPos = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.fragment_tab_list, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val recycler = view.findViewById<RecyclerView>(R.id.recycler)
        recyclerRef = recycler
        lastFocusedPos = viewModel.getLibraryTabFocusPosition(2)
        val adapter = ArtistAdapter(emptyList()) { artist ->
            (activity as? MainActivity)?.openArtistDetail(artist)
        }
        recycler.adapter = adapter
        val lm = FocusLinearLayoutManager(requireContext())
        lm.onFocusPosition = {
            lastFocusedPos = it
            viewModel.setLibraryTabFocusPosition(2, it)
        }
        recycler.layoutManager = lm
        fun refreshArtists() {
            val filtered = MusicViewModel.filterArtists(
                viewModel.artists.value ?: emptyList(),
                viewModel.searchQuery.value.orEmpty()
            )
            adapter.update(filtered)
            bindListState(
                root = view,
                itemCount = filtered.size,
                isLoading = viewModel.isScanning.value == true,
                isSearching = !viewModel.searchQuery.value.isNullOrBlank(),
                query = viewModel.searchQuery.value.orEmpty(),
                emptyTitle = getString(R.string.empty_title_no_artists),
                emptyBody = getString(R.string.empty_body_no_artists),
                emptyIcon = R.drawable.ic_person
            )
        }
        viewModel.artists.observe(viewLifecycleOwner) { refreshArtists() }
        viewModel.searchQuery.observe(viewLifecycleOwner) { refreshArtists() }
        viewModel.isScanning.observe(viewLifecycleOwner) { refreshArtists() }
    }

    override fun recyclerView(): RecyclerView? = recyclerRef

    override fun requestInitialFocus() {
        recyclerRef?.post {
            val lm = recyclerRef?.layoutManager
            val target = try { lm?.findViewByPosition(lastFocusedPos) } catch (_: Exception) { null }
            val child = (target ?: recyclerRef?.getChildAt(0))
            val clickable = child?.findViewById<View?>(R.id.clickable_item) ?: child
            Log.d("DPAD_FOCUS", "ArtistsTab.requestInitialFocus target=${clickable?.id} success=${clickable?.requestFocus()}")
        }
    }
}

// ── Genres tab ───────────────────────────────────────────────────────────────

class GenresTabFragment : Fragment(), TabWithRecycler {
    private val viewModel: MusicViewModel by activityViewModels()
    private var recyclerRef: RecyclerView? = null
    private var lastFocusedPos = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.fragment_tab_list, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val recycler = view.findViewById<RecyclerView>(R.id.recycler)
        recyclerRef = recycler
        lastFocusedPos = viewModel.getLibraryTabFocusPosition(3)
        val adapter = GenreAdapter(emptyList()) { genre ->
            (activity as? MainActivity)?.openGenreDetail(genre)
        }
        recycler.adapter = adapter
        val lm = FocusLinearLayoutManager(requireContext())
        lm.onFocusPosition = {
            lastFocusedPos = it
            viewModel.setLibraryTabFocusPosition(3, it)
        }
        recycler.layoutManager = lm
        fun refreshGenres() {
            val filtered = MusicViewModel.filterGenres(
                viewModel.genres.value ?: emptyList(),
                viewModel.searchQuery.value.orEmpty()
            )
            adapter.update(filtered)
            bindListState(
                root = view,
                itemCount = filtered.size,
                isLoading = viewModel.isScanning.value == true,
                isSearching = !viewModel.searchQuery.value.isNullOrBlank(),
                query = viewModel.searchQuery.value.orEmpty(),
                emptyTitle = getString(R.string.empty_title_no_genres),
                emptyBody = getString(R.string.empty_body_no_genres),
                emptyIcon = R.drawable.ic_genre
            )
        }
        viewModel.genres.observe(viewLifecycleOwner) { refreshGenres() }
        viewModel.searchQuery.observe(viewLifecycleOwner) { refreshGenres() }
        viewModel.isScanning.observe(viewLifecycleOwner) { refreshGenres() }
    }

    override fun recyclerView(): RecyclerView? = recyclerRef

    override fun requestInitialFocus() {
        val rv = recyclerRef ?: return
        // If adapter has items, focus immediately; otherwise wait for first data load
        if ((rv.adapter?.itemCount ?: 0) > 0) {
            focusFirstItem(rv)
        } else {
            // Data not loaded yet — fire once when it arrives
            val observer = object : androidx.lifecycle.Observer<List<Genre>> {
                override fun onChanged(value: List<Genre>) {
                    if (value.isNotEmpty()) {
                        focusFirstItem(rv)
                        viewModel.genres.removeObserver(this)
                    }
                }
            }
            viewModel.genres.observe(viewLifecycleOwner, observer)
        }
    }

    private fun focusFirstItem(rv: RecyclerView) {
        rv.post {
            val lm = rv.layoutManager
            val target = try { lm?.findViewByPosition(lastFocusedPos) } catch (_: Exception) { null }
            val child = target ?: rv.getChildAt(0)
            val clickable = child?.findViewById<View?>(R.id.clickable_item) ?: child
            Log.d("DPAD_FOCUS", "GenresTab.focusFirstItem target=${clickable?.id} success=${clickable?.requestFocus()}")
        }
    }
}

// ── Playlists tab ─────────────────────────────────────────────────────────────

class PlaylistsTabFragment : Fragment(), TabWithRecycler {
    private val viewModel: MusicViewModel by activityViewModels()
    private var recyclerRef: RecyclerView? = null
    private var lastFocusedPos = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.fragment_tab_list, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val recycler = view.findViewById<RecyclerView>(R.id.recycler)
        recyclerRef = recycler
        lastFocusedPos = viewModel.getLibraryTabFocusPosition(4)

        val adapter = PlaylistAdapter(
            items = emptyList(),
            onPlaylistClick = { playlist -> (activity as? MainActivity)?.openPlaylistDetail(playlist) }
        )
        adapter.onCreateClick = { showCreatePlaylistDialog() }
        recycler.adapter = adapter
        val lm = FocusLinearLayoutManager(requireContext())
        lm.onFocusPosition = {
            lastFocusedPos = it
            viewModel.setLibraryTabFocusPosition(4, it)
        }
        recycler.layoutManager = lm
        fun refreshPlaylists() {
            val filtered = MusicViewModel.filterPlaylists(
                viewModel.playlists.value ?: emptyList(),
                viewModel.searchQuery.value.orEmpty()
            )
            adapter.update(filtered)
            bindListState(
                root = view,
                itemCount = filtered.size,
                isLoading = false,
                isSearching = !viewModel.searchQuery.value.isNullOrBlank(),
                query = viewModel.searchQuery.value.orEmpty(),
                emptyTitle = getString(R.string.empty_title_no_playlists),
                emptyBody = getString(R.string.empty_body_no_playlists),
                emptyIcon = R.drawable.ic_playlist_play
            )
        }
        viewModel.playlists.observe(viewLifecycleOwner) { refreshPlaylists() }
        viewModel.searchQuery.observe(viewLifecycleOwner) { refreshPlaylists() }
    }

    private fun showCreatePlaylistDialog() {
        val editText = EditText(requireContext())
        editText.hint = getString(R.string.hint_playlist_name)
        editText.requestFocus()
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.dialog_new_playlist_title)
            .setView(editText)
            .setPositiveButton(R.string.action_create) { _, _ ->
                val name = editText.text.toString().trim()
                if (name.isNotEmpty()) {
                    viewModel.createPlaylist(name)
                    (activity as? MainActivity)?.showMessage(getString(R.string.msg_playlist_created, name))
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    override fun recyclerView(): RecyclerView? = recyclerRef

    override fun requestInitialFocus() {
        recyclerRef?.post {
            val lm = recyclerRef?.layoutManager
            val target = try { lm?.findViewByPosition(lastFocusedPos) } catch (_: Exception) { null }
            val child = (target ?: recyclerRef?.getChildAt(0))
            val clickable = child?.findViewById<View?>(R.id.clickable_item) ?: child
            Log.d("DPAD_FOCUS", "PlaylistsTab.requestInitialFocus target=${clickable?.id} success=${clickable?.requestFocus()}")
        }
    }
}

class RecentlyPlayedTabFragment : Fragment(), TabWithRecycler {
    private val viewModel: MusicViewModel by activityViewModels()
    private var recyclerRef: RecyclerView? = null
    private var lastFocusedPos = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.fragment_tab_list, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val recycler = view.findViewById<RecyclerView>(R.id.recycler)
        recyclerRef = recycler
        lastFocusedPos = viewModel.getLibraryTabFocusPosition(6)

        var visibleTracks: List<Track> = emptyList()
        val adapter = TrackAdapter(
            items = emptyList(),
            onTrackClick = { index ->
                // Play from the full list so a search filter doesn't truncate the queue.
                val full = viewModel.recentlyPlayed.value ?: emptyList()
                val track = visibleTracks.getOrNull(index)
                val start = if (track == null) -1 else full.indexOfFirst { it.id == track.id }
                if (start >= 0) (activity as? MainActivity)?.playTracks(full, start)
            }
        )
        adapter.menuClickListener = { anchor, track, _ ->
            (activity as? MainActivity)?.showTrackMenu(anchor, track)
        }
        recycler.adapter = adapter
        val lm = FocusLinearLayoutManager(requireContext())
        lm.onFocusPosition = {
            lastFocusedPos = it
            viewModel.setLibraryTabFocusPosition(6, it)
        }
        recycler.layoutManager = lm

        fun refreshRecent() {
            visibleTracks = MusicViewModel.filterTracks(
                viewModel.recentlyPlayed.value ?: emptyList(),
                viewModel.searchQuery.value.orEmpty()
            )
            adapter.updateTracks(visibleTracks)
            bindListState(
                root = view,
                itemCount = visibleTracks.size,
                isLoading = viewModel.isScanning.value == true,
                isSearching = !viewModel.searchQuery.value.isNullOrBlank(),
                query = viewModel.searchQuery.value.orEmpty(),
                emptyTitle = getString(R.string.empty_title_no_recent),
                emptyBody = getString(R.string.empty_body_no_recent),
                emptyIcon = R.drawable.ic_history
            )
        }
        viewModel.recentlyPlayed.observe(viewLifecycleOwner) { refreshRecent() }
        viewModel.searchQuery.observe(viewLifecycleOwner) { refreshRecent() }
        viewModel.isScanning.observe(viewLifecycleOwner) { refreshRecent() }
    }

    override fun recyclerView(): RecyclerView? = recyclerRef

    override fun requestInitialFocus() {
        recyclerRef?.post {
            val lm = recyclerRef?.layoutManager
            val target = try { lm?.findViewByPosition(lastFocusedPos) } catch (_: Exception) { null }
            val child = (target ?: recyclerRef?.getChildAt(0))
            val clickable = child?.findViewById<View?>(R.id.clickable_item) ?: child
            clickable?.requestFocus()
        }
    }
}

class MostPlayedTabFragment : Fragment(), TabWithRecycler {
    private val viewModel: MusicViewModel by activityViewModels()
    private var recyclerRef: RecyclerView? = null
    private var lastFocusedPos = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.fragment_tab_list, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val recycler = view.findViewById<RecyclerView>(R.id.recycler)
        recyclerRef = recycler
        lastFocusedPos = viewModel.getLibraryTabFocusPosition(7)

        var visibleTracks: List<Track> = emptyList()
        val adapter = TrackAdapter(
            items = emptyList(),
            onTrackClick = { index ->
                // Play from the full list so a search filter doesn't truncate the queue.
                val full = viewModel.mostPlayed.value ?: emptyList()
                val track = visibleTracks.getOrNull(index)
                val start = if (track == null) -1 else full.indexOfFirst { it.id == track.id }
                if (start >= 0) (activity as? MainActivity)?.playTracks(full, start)
            }
        )
        adapter.menuClickListener = { anchor, track, _ ->
            (activity as? MainActivity)?.showTrackMenu(anchor, track)
        }
        recycler.adapter = adapter
        val lm = FocusLinearLayoutManager(requireContext())
        lm.onFocusPosition = {
            lastFocusedPos = it
            viewModel.setLibraryTabFocusPosition(7, it)
        }
        recycler.layoutManager = lm

        fun refreshTop() {
            visibleTracks = MusicViewModel.filterTracks(
                viewModel.mostPlayed.value ?: emptyList(),
                viewModel.searchQuery.value.orEmpty()
            )
            adapter.updateTracks(visibleTracks)
            bindListState(
                root = view,
                itemCount = visibleTracks.size,
                isLoading = viewModel.isScanning.value == true,
                isSearching = !viewModel.searchQuery.value.isNullOrBlank(),
                query = viewModel.searchQuery.value.orEmpty(),
                emptyTitle = getString(R.string.empty_title_no_top),
                emptyBody = getString(R.string.empty_body_no_top),
                emptyIcon = R.drawable.ic_star
            )
        }
        viewModel.mostPlayed.observe(viewLifecycleOwner) { refreshTop() }
        viewModel.searchQuery.observe(viewLifecycleOwner) { refreshTop() }
        viewModel.isScanning.observe(viewLifecycleOwner) { refreshTop() }
    }

    override fun recyclerView(): RecyclerView? = recyclerRef

    override fun requestInitialFocus() {
        recyclerRef?.post {
            val lm = recyclerRef?.layoutManager
            val target = try { lm?.findViewByPosition(lastFocusedPos) } catch (_: Exception) { null }
            val child = (target ?: recyclerRef?.getChildAt(0))
            val clickable = child?.findViewById<View?>(R.id.clickable_item) ?: child
            clickable?.requestFocus()
        }
    }
}

// ── ViewPager2 adapter ────────────────────────────────────────────────────────

class LibraryPagerAdapter(fragment: Fragment) : FragmentStateAdapter(fragment) {
    override fun getItemCount() = 8
    override fun createFragment(position: Int): Fragment = when (position) {
        0 -> SongsTabFragment()
        1 -> AlbumsTabFragment()
        2 -> ArtistsTabFragment()
        3 -> GenresTabFragment()
        4 -> PlaylistsTabFragment()
        5 -> FoldersTabFragment()
        6 -> RecentlyPlayedTabFragment()
        7 -> MostPlayedTabFragment()
        else -> SongsTabFragment()
    }
}

// New: Folders tab — simple folder listing
class FoldersTabFragment : Fragment(), TabWithRecycler {
    private val viewModel: MusicViewModel by activityViewModels()
    private var recyclerRef: RecyclerView? = null
    private var lastFocusedPos = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.fragment_tab_list, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val recycler = view.findViewById<RecyclerView>(R.id.recycler)
        recyclerRef = recycler
        lastFocusedPos = viewModel.getLibraryTabFocusPosition(5)
        val adapter = FolderAdapter(emptyList()) { folder ->
            (activity as? MainActivity)?.openFolderDetail(folder)
        }
        recycler.adapter = adapter
        val lm = FocusLinearLayoutManager(requireContext())
        lm.onFocusPosition = {
            lastFocusedPos = it
            viewModel.setLibraryTabFocusPosition(5, it)
        }
        recycler.layoutManager = lm

        fun refreshFolders() {
            val tracks = viewModel.tracks.value ?: emptyList()
            val dirs = tracks.mapNotNull { it.filePath.takeIf { p -> p.isNotBlank() } }
                .map { File(it).parent ?: it }
                .distinct()
                .sorted()
            val filtered = MusicViewModel.filterFolders(dirs, viewModel.searchQuery.value.orEmpty())
            // Hand the adapter a fresh list: mutating the one it owns makes
            // DiffUtil compare the list with itself and dispatch nothing.
            adapter.update(filtered)
            bindListState(
                root = view,
                itemCount = filtered.size,
                isLoading = viewModel.isScanning.value == true,
                isSearching = !viewModel.searchQuery.value.isNullOrBlank(),
                query = viewModel.searchQuery.value.orEmpty(),
                emptyTitle = getString(R.string.empty_title_no_folders),
                emptyBody = getString(R.string.empty_body_no_folders),
                emptyIcon = R.drawable.ic_folder
            )
        }
        viewModel.tracks.observe(viewLifecycleOwner) { refreshFolders() }
        viewModel.searchQuery.observe(viewLifecycleOwner) { refreshFolders() }
        viewModel.isScanning.observe(viewLifecycleOwner) { refreshFolders() }
    }

    override fun recyclerView(): RecyclerView? = recyclerRef

    override fun requestInitialFocus() {
        recyclerRef?.post {
            val lm = recyclerRef?.layoutManager
            val target = try { lm?.findViewByPosition(lastFocusedPos) } catch (_: Exception) { null }
            val child = (target ?: recyclerRef?.getChildAt(0))
            val clickable = child?.findViewById<View?>(R.id.clickable_item) ?: child
            clickable?.requestFocus()
        }
    }
}
