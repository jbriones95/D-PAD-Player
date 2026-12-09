package com.example.dpadplayer

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentTransaction
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.example.dpadplayer.playback.PlaybackService
import com.example.dpadplayer.playback.Track
import com.example.dpadplayer.db.PlaylistEntity
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    val viewModel: MusicViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val displaySize = PreferenceManager.getDefaultSharedPreferences(newBase)
            .getString("display_size", "default") ?: "default"
        val scale = SettingsFragment.displayScale(displaySize)
        if (scale == 1.0f) {
            super.attachBaseContext(newBase)
            return
        }

        // Scale text only. Scaling density shrinks the dp canvas, so "Large"
        // made small screens fit less content instead of being easier to read.
        val configuration = Configuration(newBase.resources.configuration).apply {
            fontScale = (fontScale * scale).coerceIn(0.8f, 1.6f)
        }
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }

    // Service binding
    private var service: PlaybackService? = null
    private var bound = false

    // One bar for the whole app (see activity_main.xml).
    private lateinit var miniPlayer: MiniPlayerBinder

    // Kept so a second rescan request can't stack a duplicate completion message.
    private var scanObserver: androidx.lifecycle.Observer<Boolean>? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val svc = (binder as PlaybackService.LocalBinder).getService()
            service = svc
            // Restore the real playback state; an empty queue has no current track.
            val idx = svc.currentIndex
            val valid = idx in svc.tracks.indices
            viewModel.setCurrentIndex(if (valid) idx else -1)
            viewModel.setCurrentTrackId(if (valid) svc.tracks[idx].id else -1L)
            viewModel.setQueue(svc.tracks.toList())
            setupServiceCallbacks()
        }
        override fun onServiceDisconnected(name: ComponentName) {
            // The binding itself is still registered; onStop() unbinds it.
            service = null
        }
    }

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            if (hasStoragePermission()) onPermissionGranted()
            else showStoragePermissionRequiredDialog()
        }

    // ── Lifecycle ──────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Apply saved accent + night mode before inflating
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val accent = prefs.getString("accent", "blue") ?: "blue"
        SettingsFragment.applyTheme(prefs.getString("theme", "system") ?: "system", accent)
        setTheme(SettingsFragment.accentThemeRes(accent))

        setContentView(R.layout.activity_main)

        miniPlayer = MiniPlayerBinder(findViewById(R.id.mini_player), this)
            .attach(android.view.View.NO_ID)
        viewModel.currentIndex.observe(this) { refreshMiniPlayer() }
        viewModel.isPlaying.observe(this) { refreshMiniPlayer() }
        viewModel.position.observe(this) { refreshMiniPlayer() }
        viewModel.queue.observe(this) { refreshMiniPlayer() }
        supportFragmentManager.addOnBackStackChangedListener { refreshMiniPlayer() }

        // Show HomeFragment as the root screen
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, HomeFragment(), TAG_HOME)
                .commit()
        }

        checkPermissionsAndLoad()
    }

    override fun onStart() {
        super.onStart()
        Intent(this, PlaybackService::class.java).also { intent ->
            // Plain startService: we're in the foreground here, and promoting
            // to foreground before anything plays would post an empty media
            // notification on every launch.
            startService(intent)
            // Track the connection itself, not the service object: the bind can
            // still be pending when onStop() runs, and it must be released.
            bound = bindService(intent, connection, BIND_AUTO_CREATE)
        }
    }

    override fun onStop() {
        super.onStop()
        android.util.Log.d("MainAct", "onStop bound=$bound")
        if (bound) {
            service?.onTrackChanged         = null
            service?.onPlaybackStateChanged = null
            service?.onPositionChanged      = null
            service?.onShuffleChanged       = null
            service?.onRepeatChanged        = null
            service?.onQueueChanged         = null
            service?.onSleepTimerChanged    = null
            unbindService(connection)
            bound = false
        }
    }

    private fun refreshMiniPlayer() {
        // The full player repeats these controls, so the bar is hidden there.
        val onPlayerScreen = supportFragmentManager.findFragmentByTag(TAG_PLAYER)?.isVisible == true
        miniPlayer.bind(
            track = if (onPlayerScreen) null else currentTrack(),
            isPlaying = viewModel.isPlaying.value == true,
            positionMs = viewModel.position.value ?: 0L
        )
    }

    // ── Fragment navigation ────────────────────────────────────────────────────

    /** Forward navigation enters from the right; popping returns from the left. */
    private fun beginHorizontalTransaction(): FragmentTransaction =
        supportFragmentManager.beginTransaction().setCustomAnimations(
            R.anim.slide_in_right,
            R.anim.slide_out_left,
            R.anim.slide_in_left,
            R.anim.slide_out_right
        )

    fun openLibraryTab(tabIndex: Int) {
        viewModel.activeLibraryTab = tabIndex
        if (supportFragmentManager.findFragmentByTag(TAG_LIBRARY)?.isVisible == true) return
        beginHorizontalTransaction()
            .replace(R.id.fragment_container, LibraryFragment.newInstance(tabIndex), TAG_LIBRARY)
            .addToBackStack(null)
            .commit()
    }

    fun openSettings() {
        if (supportFragmentManager.findFragmentByTag(TAG_SETTINGS)?.isVisible == true) return
        beginHorizontalTransaction()
            .replace(R.id.fragment_container, SettingsFragment(), TAG_SETTINGS)
            .addToBackStack(null)
            .commit()
    }

    fun openPlayer() {
        if (supportFragmentManager.findFragmentByTag(TAG_PLAYER)?.isVisible == true) return
        beginHorizontalTransaction()
            .replace(R.id.fragment_container, PlayerFragment(), TAG_PLAYER)
            .addToBackStack(null)
            .commit()
    }

    fun openAlbumDetail(album: Album) {
        beginHorizontalTransaction()
            .replace(R.id.fragment_container, AlbumDetailFragment.newInstance(album.id), TAG_ALBUM)
            .addToBackStack(null)
            .commit()
    }

    fun openArtistDetail(artist: Artist) {
        beginHorizontalTransaction()
            .replace(R.id.fragment_container, ArtistDetailFragment.newInstance(artist.id), TAG_ARTIST)
            .addToBackStack(null)
            .commit()
    }

    fun openGenreDetail(genre: Genre) {
        beginHorizontalTransaction()
            .replace(R.id.fragment_container, GenreDetailFragment.newInstance(genre.id), TAG_GENRE)
            .addToBackStack(null)
            .commit()
    }

    fun openPlaylistDetail(playlist: PlaylistEntity) {
        beginHorizontalTransaction()
            .replace(R.id.fragment_container, PlaylistDetailFragment.newInstance(playlist.id), TAG_PLAYLIST)
            .addToBackStack(null)
            .commit()
    }

    fun openFolderDetail(folderPath: String) {
        beginHorizontalTransaction()
            .replace(R.id.fragment_container, FolderDetailFragment.newInstance(folderPath), TAG_FOLDER)
            .addToBackStack(null)
            .commit()
    }

    fun openQueue() {
        beginHorizontalTransaction()
            .replace(R.id.fragment_container, QueueFragment(), "queue")
            .addToBackStack(null)
            .commit()
    }

    fun getQueue(): List<Track> {
        return viewModel.queue.value ?: service?.tracks ?: emptyList()
    }

    fun playQueueItem(index: Int) {
        service?.prepareAndPlay(index)
    }

    fun playTracks(tracks: List<Track>, startIndex: Int) {
        service?.playTracks(tracks, startIndex)
    }

    fun playPlaylist(playlistId: Long, startIndex: Int) {
        lifecycleScope.launch {
            val tracks = viewModel.resolvePlaylistTracks(playlistId)
            if (tracks.isNotEmpty()) {
                playTracks(tracks, startIndex.coerceIn(0, tracks.size - 1))
            }
        }
    }

    private fun isPlayerVisible() =
        supportFragmentManager.findFragmentByTag(TAG_PLAYER)?.isVisible == true

    // ── D-pad key handling ─────────────────────────────────────────────────────

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                // Back key always pops the stack
                KeyEvent.KEYCODE_BACK -> {
                    if (supportFragmentManager.backStackEntryCount > 0) {
                        supportFragmentManager.popBackStack()
                        return true
                    }
                }
                // Media keys work from any screen
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { togglePlayPause(); return true }
                KeyEvent.KEYCODE_MEDIA_NEXT       -> { sendCmd("NEXT"); return true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS   -> { sendCmd("PREV"); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ── Public API for fragments ───────────────────────────────────────────────

    /**
     * Single feedback entry point so every message gets the same placement,
     * duration and optional Undo affordance instead of a mix of Toasts.
     */
    fun showMessage(
        text: CharSequence,
        actionLabel: CharSequence? = null,
        action: (() -> Unit)? = null
    ) {
        val bar = Snackbar.make(findViewById(android.R.id.content), text, Snackbar.LENGTH_LONG)
        if (actionLabel != null && action != null) {
            bar.setAction(actionLabel) { action() }
        }
        bar.show()
    }

    fun togglePlayPause() {
        val svc = service ?: return
        if (svc.isPlaying) sendCmd("PAUSE") else sendCmd("PLAY")
    }

    fun playTrack(index: Int) {
        service?.prepareAndPlay(index)
    }

    fun seekTo(posMs: Long) {
        service?.seekTo(posMs)
    }

    fun currentTrack(): Track? {
        val svc = service ?: return null
        if (svc.tracks.isEmpty()) return null
        val idx = svc.currentIndex
        return if (idx >= 0 && idx < svc.tracks.size) svc.tracks[idx] else null
    }

    fun toggleShuffle() {
        val svc = service ?: return
        svc.toggleShuffle()
        showMessage(getString(if (svc.shuffleOn) R.string.msg_shuffle_on else R.string.msg_shuffle_off))
    }

    fun playNext(track: Track) {
        service?.playNextTrack(track)
        showMessage(getString(R.string.msg_playing_next, track.title))
    }

    fun addToQueue(track: Track) {
        service?.enqueueTrack(track)
        showMessage(getString(R.string.msg_added_to_queue, track.title))
    }

    fun setPlaybackSpeed(speed: Float) {
        service?.setPlaybackSpeed(speed)
    }

    fun playbackSpeed(): Float = service?.getPlaybackSpeed() ?: 1.0f

    fun startSleepTimer(durationMs: Long) {
        service?.startSleepTimer(durationMs)
    }

    fun cancelSleepTimer() {
        service?.cancelSleepTimer()
    }

    fun sleepTimerRemainingMs(): Long = service?.sleepTimerRemainingMs() ?: -1L

    fun moveQueueItem(from: Int, to: Int): Boolean {
        return service?.moveQueueItem(from, to) == true
    }

    fun removeQueueItem(index: Int): Boolean {
        return service?.removeQueueItem(index) == true
    }

    fun clearQueue() {
        val svc = service ?: return
        svc.clearQueue()
        showMessage(getString(R.string.msg_queue_cleared))
    }

    fun openEqualizer() {
        val sessionId = service?.audioSessionId ?: return

        if (sessionId <= 0) {
            showMessage(getString(R.string.msg_equalizer_unavailable))
            return
        }

        val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
        }
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(intent)
        } else {
            showMessage(getString(R.string.msg_no_system_equalizer))
        }
    }

    fun showTrackMenu(anchor: android.view.View, track: Track) {
        val popup = android.widget.PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, getString(R.string.menu_add_to_playlist))
        popup.menu.add(0, 2, 0, getString(R.string.menu_play_next))
        popup.menu.add(0, 3, 0, getString(R.string.menu_add_to_queue))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> showAddToPlaylistDialog(track)
                2 -> playNext(track)
                3 -> addToQueue(track)
            }
            true
        }
        popup.show()
    }

    private fun showAddToPlaylistDialog(track: Track) {
        // Read the playlists straight from the database: the LiveData may not
        // be observed on this screen and would be null/stale here.
        lifecycleScope.launch {
            val playlists = viewModel.getPlaylistsOnce()
            if (playlists.isEmpty()) {
                showCreateAndAddDialog(track)
                return@launch
            }
            val options = (playlists.map { it.name } + listOf(getString(R.string.menu_new_playlist_with_plus))).toTypedArray()
            android.app.AlertDialog.Builder(this@MainActivity)
                .setTitle(R.string.dialog_add_to_playlist_title)
                .setItems(options) { _, which ->
                    if (which < playlists.size) {
                        viewModel.addTracksToPlaylist(playlists[which].id, listOf(track))
                        showMessage(getString(R.string.msg_added_to_playlist, playlists[which].name))
                    } else {
                        showCreateAndAddDialog(track)
                    }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }

    private fun showCreateAndAddDialog(track: Track) {
        val editText = android.widget.EditText(this)
        editText.hint = getString(R.string.hint_playlist_name)
        editText.requestFocus()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.dialog_new_playlist_title)
            .setView(editText)
            .setPositiveButton(R.string.action_create) { _, _ ->
                val name = editText.text.toString().trim()
                if (name.isNotEmpty()) {
                    viewModel.createPlaylist(name, listOf(track))
                    showMessage(getString(R.string.msg_playlist_created, name))
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    fun cycleRepeat() {
        val svc = service ?: return
        svc.cycleRepeat()
        val msg = when (svc.repeatMode) {
            1 -> R.string.msg_repeat_all
            2 -> R.string.msg_repeat_one
            else -> R.string.msg_repeat_off
        }
        showMessage(getString(msg))
    }

    fun sendCmd(cmd: String) {
        val action = when (cmd) {
            "PLAY"     -> PlaybackService.COMMAND_PLAY
            "PAUSE"    -> PlaybackService.COMMAND_PAUSE
            "NEXT"     -> PlaybackService.COMMAND_NEXT
            "PREV"     -> PlaybackService.COMMAND_PREV
            "SEEK_FWD" -> PlaybackService.COMMAND_SEEK_FWD
            "SEEK_BWD" -> PlaybackService.COMMAND_SEEK_BWD
            else       -> return
        }
        startService(Intent(this, PlaybackService::class.java).also { it.action = action })
    }

    // ── Service callbacks ──────────────────────────────────────────────────────

    private fun setupServiceCallbacks() {
        val svc = service ?: return
        svc.onTrackChanged = { index ->
            runOnUiThread {
                viewModel.setCurrentIndex(index)
                viewModel.setCurrentTrackId(svc.tracks.getOrNull(index)?.id ?: -1L)
            }
        }
        svc.onPlaybackStateChanged = { isPlaying ->
            runOnUiThread {
                viewModel.setPlaying(isPlaying)
            }
        }
        svc.onPositionChanged = { pos ->
            runOnUiThread {
                viewModel.setPosition(pos)
            }
        }
        svc.onShuffleChanged = { on ->
            runOnUiThread {
                viewModel.setShuffleOn(on)
            }
        }
        svc.onRepeatChanged = { mode ->
            runOnUiThread {
                viewModel.setRepeatMode(mode)
            }
        }
        svc.onQueueChanged = { q ->
            runOnUiThread {
                viewModel.setQueue(q)
            }
        }
        svc.onSleepTimerChanged = { remaining ->
            runOnUiThread {
                viewModel.setSleepTimerRemainingMs(remaining)
            }
        }
        viewModel.setSleepTimerRemainingMs(svc.sleepTimerRemainingMs())
    }

    // ── Permissions ────────────────────────────────────────────────────────────

    private fun checkPermissionsAndLoad() {
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.toTypedArray()

        val storageGranted = hasStoragePermission()
        if (storageGranted) {
            onPermissionGranted()
            // Still request notifications if missing, without blocking the scan
            val notifPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                Manifest.permission.POST_NOTIFICATIONS else null
            if (notifPermission != null &&
                ContextCompat.checkSelfPermission(this, notifPermission) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(arrayOf(notifPermission))
            }
        } else {
            requestPermissionLauncher.launch(permissions)
        }
    }

    private fun showStoragePermissionRequiredDialog() {
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.dialog_storage_permission_title)
            .setMessage(R.string.dialog_storage_permission_message)
            .setPositiveButton(R.string.action_open_settings) { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun hasStoragePermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            Manifest.permission.READ_MEDIA_AUDIO
        else
            Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun onPermissionGranted() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val sortOrder = prefs.getString("sort_order", "title") ?: "title"
        viewModel.loadTracks(sortOrder)
    }

    fun rescanLibrary() {
        if (!hasStoragePermission()) {
            checkPermissionsAndLoad()
            return
        }
        showMessage(getString(R.string.msg_rescanning_library))
        scanObserver?.let { viewModel.isScanning.removeObserver(it) }
        // Observe before starting: LiveData replays the current (idle) value
        // immediately, so ignore "not scanning" until a scan has actually begun.
        val observer = object : androidx.lifecycle.Observer<Boolean> {
            private var started = false
            override fun onChanged(scanning: Boolean) {
                if (scanning) {
                    started = true
                    return
                }
                if (!started) return
                viewModel.isScanning.removeObserver(this)
                scanObserver = null
                showMessage(getString(
                    R.string.scan_complete,
                    viewModel.tracks.value?.size ?: 0
                ))
            }
        }
        scanObserver = observer
        viewModel.isScanning.observe(this, observer)
        onPermissionGranted()
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private fun libraryFragment() =
        supportFragmentManager.findFragmentByTag(TAG_LIBRARY) as? LibraryFragment

    private fun isDescendantOf(view: android.view.View, parent: android.view.View): Boolean {
        var v: android.view.View? = view
        while (v != null) {
            if (v === parent) return true
            v = v.parent as? android.view.View
        }
        return false
    }

    companion object {
        const val TAG_HOME     = "home"
        const val TAG_LIBRARY  = "library"
        const val TAG_PLAYER   = "player"
        const val TAG_SETTINGS = "settings"
        const val TAG_ALBUM    = "album"
        const val TAG_PLAYLIST = "playlist"
        const val TAG_ARTIST   = "artist"
        const val TAG_GENRE    = "genre"
        const val TAG_FOLDER   = "folder"
    }
}
