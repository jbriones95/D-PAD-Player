package com.example.dpadplayer

import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.preference.PreferenceManager
import android.content.SharedPreferences
import android.util.Log
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayoutMediator

class LibraryFragment : Fragment() {

    private val viewModel: MusicViewModel by activityViewModels()

    // Views live in a nullable holder so onDestroyView can release them while
    // this fragment sits on the back stack.
    private class Views(
        val viewPager: androidx.viewpager2.widget.ViewPager2,
        val tabLayout: com.google.android.material.tabs.TabLayout,
        val btnBack: MaterialButton,
        val btnSearch: MaterialButton,
        val btnTabs: MaterialButton,
    )

    private var views: Views? = null

    private val viewPager get() = views!!.viewPager
    private val tabLayout get() = views!!.tabLayout
    private val btnBack get() = views!!.btnBack
    private val btnSearch get() = views!!.btnSearch
    private val btnTabs get() = views!!.btnTabs

    private var restoringInitialTab = false
    private var requestedInitialTab = 0

    private val tabTitles by lazy { resources.getStringArray(R.array.library_tab_titles) }

    private val pageChangeCallback = object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            super.onPageSelected(position)
            if (restoringInitialTab && position != requestedInitialTab) {
                Log.d("DPAD_FOCUS", "Ignoring unexpected onPageSelected position=$position while restoring tab=$requestedInitialTab")
                return
            }
            Log.d("DPAD_FOCUS", "ViewPager onPageSelected: position=$position (old activeTabPosition=${viewModel.activeLibraryTab})")
            viewModel.activeLibraryTab = position
            updateTitle()
            requestFocusForTab(position)
        }
    }

    companion object {
        private const val ARG_TAB = "tab"
        fun newInstance(tabIndex: Int = 0) = LibraryFragment().apply {
            arguments = Bundle().also { it.putInt(ARG_TAB, tabIndex) }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_library, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        views = Views(
            viewPager = view.findViewById(R.id.view_pager),
            tabLayout = view.findViewById(R.id.tab_layout),
            btnBack   = view.findViewById(R.id.btn_back),
            btnSearch = view.findViewById(R.id.btn_search),
            btnTabs   = view.findViewById(R.id.btn_tabs),
        )

        // Setup ViewPager2 with tabs
        viewPager.adapter = LibraryPagerAdapter(this)
        TabLayoutMediator(tabLayout, viewPager) { tab, position ->
            tab.text = tabTitles[position]
        }.attach()
        tabLayout.isFocusable = false
        tabLayout.isFocusableInTouchMode = false
        tabLayout.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        styleTabViews()

        // Apply "show_top_bar" preference immediately
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        applyTopBarVisibility(prefs.getBoolean("show_top_bar", true))

        prefs.registerOnSharedPreferenceChangeListener(prefChangeListener)

        // The pager itself must never be a focus stop (it has no visual focus
        // state); it only groups its children.
        viewPager.isFocusable = false
        viewPager.isFocusableInTouchMode = false
        viewPager.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        viewPager.registerOnPageChangeCallback(pageChangeCallback)

        // Restore tab position from memory or arguments
        requestedInitialTab = if (viewModel.activeLibraryTab >= 0) viewModel.activeLibraryTab else (arguments?.getInt(ARG_TAB, 0) ?: 0)
        restoringInitialTab = true
        viewPager.setCurrentItem(requestedInitialTab, false)

        // Fire initial focus for the starting tab once the pager settles.
        viewPager.post {
            if (viewPager.currentItem != requestedInitialTab) {
                viewPager.setCurrentItem(requestedInitialTab, false)
            }
            restoringInitialTab = false
            updateTitle()
            requestFocusForTab(viewPager.currentItem)
        }

        // Back button
        btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        applyPlayerControlFocusBackground(btnBack)
        btnBack.setupDpadItem(onFocusChanged = materialButtonFocusChangeHandler(btnBack)) {
            parentFragmentManager.popBackStack()
        }

        btnSearch.setOnClickListener { openSearchDialog() }
        applyPlayerControlFocusBackground(btnSearch)
        btnSearch.setupDpadItem(onFocusChanged = materialButtonFocusChangeHandler(btnSearch)) {
            openSearchDialog()
        }

        // When the tab strip is hidden this button is the only way to reach the
        // other sections, so it always opens a tab picker.
        btnTabs.setOnClickListener { showTabPicker() }
        applyPlayerControlFocusBackground(btnTabs)
        btnTabs.setupDpadItem(onFocusChanged = materialButtonFocusChangeHandler(btnTabs)) {
            showTabPicker()
        }

        observeViewModel()
    }

    override fun onResume() {
        super.onResume()
        // Don't steal focus if the user left it on a toolbar button or tab.
        if (view?.findFocus() != null) return
        Log.d("DPAD_FOCUS", "LibraryFragment.onResume — re-requesting focus into active tab")
        viewPager.post {
            requestFocusForCurrentTab()
        }
    }

    override fun onDestroyView() {
        try {
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                .unregisterOnSharedPreferenceChangeListener(prefChangeListener)
        } catch (_: Exception) { }
        viewPager.unregisterOnPageChangeCallback(pageChangeCallback)
        viewPager.adapter = null
        views = null
        super.onDestroyView()
    }

    private val prefChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "show_top_bar") {
                applyTopBarVisibility(prefs.getBoolean(key, true))
            }
        }

    /**
     * Hiding the tab strip must not hide the other sections, so the toolbar
     * gains a tab-picker button whenever the strip is off.
     */
    private fun applyTopBarVisibility(showTopBar: Boolean) {
        tabLayout.visibility = if (showTopBar) View.VISIBLE else View.GONE
        btnTabs.visibility = if (showTopBar) View.GONE else View.VISIBLE
        viewPager.visibility = View.VISIBLE
    }

    private fun showTabPicker() {
        val current = (viewModel.activeLibraryTab.takeIf { it >= 0 } ?: viewPager.currentItem)
        android.app.AlertDialog.Builder(requireContext())
            .setTitle(R.string.cd_switch_tabs)
            .setSingleChoiceItems(tabTitles, current) { dialog, which ->
                selectTab(which)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    fun selectTab(index: Int) {
        if (views != null) {
            viewModel.activeLibraryTab = index
            viewPager.setCurrentItem(index, true)
        }
    }

    private fun styleTabViews() {
        tabLayout.post {
            val tabStrip = tabLayout.getChildAt(0) as? ViewGroup ?: return@post
            val horizontalMargin = (4 * resources.displayMetrics.density).toInt()
            val verticalMargin = (4 * resources.displayMetrics.density).toInt()
            for (i in 0 until tabStrip.childCount) {
                val tabView = tabStrip.getChildAt(i)
                applyTopBarTabFocusBackground(tabView)
                tabView.isFocusable = true
                tabView.isFocusableInTouchMode = false

                val params = tabView.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
                if (params.marginStart != horizontalMargin ||
                    params.marginEnd != horizontalMargin ||
                    params.topMargin != verticalMargin ||
                    params.bottomMargin != verticalMargin) {
                    params.marginStart = horizontalMargin
                    params.marginEnd = horizontalMargin
                    params.topMargin = verticalMargin
                    params.bottomMargin = verticalMargin
                    tabView.layoutParams = params
                }
            }
        }
    }

    private fun requestFocusForTab(position: Int) {
        val tag = "f$position"
        val f = childFragmentManager.findFragmentByTag(tag)
        Log.d("DPAD_FOCUS", "requestFocusForTab position=$position tag=$tag fragment=$f")
        if (f is TabWithRecycler) {
            f.requestInitialFocus()
        } else {
            // The page isn't created yet. Wait for it instead of focusing
            // whichever other tab happens to be resumed (off-screen).
            viewPager.post {
                (childFragmentManager.findFragmentByTag(tag) as? TabWithRecycler)?.requestInitialFocus()
            }
        }
        // An empty tab may have nothing focusable; never leave the user
        // without a focused control.
        viewPager.post {
            if (view?.findFocus() != null) return@post
            val strip = tabLayout.getChildAt(0) as? ViewGroup ?: return@post
            strip.getChildAt(position)?.requestFocus()
        }
    }

    /** Toolbar title is the active tab, so the header always says where you are. */
    private fun updateTitle() {
        val position = viewModel.activeLibraryTab.takeIf { it in tabTitles.indices } ?: viewPager.currentItem
        val base = tabTitles.getOrNull(position) ?: getString(R.string.home_title)
        val query = viewModel.searchQuery.value.orEmpty()
        val suffix = if (query.isBlank()) "" else " (${query.trim()})"
        view?.findViewById<TextView>(R.id.tv_app_title)?.text = base + suffix
    }

    private fun requestFocusForCurrentTab() {
        val currentItem = viewModel.activeLibraryTab.takeIf { it >= 0 } ?: viewPager.currentItem
        if (viewPager.currentItem != currentItem) {
            viewPager.setCurrentItem(currentItem, false)
        }
        Log.d("DPAD_FOCUS", "LibraryFragment.onResume — active tab is position=$currentItem")
        requestFocusForTab(currentItem)
    }

    private fun observeViewModel() {
        viewModel.searchQuery.observe(viewLifecycleOwner) { updateTitle() }
    }

    private fun openSearchDialog() {
        val current = viewModel.searchQuery.value.orEmpty()
        val input = EditText(requireContext()).apply {
            setText(current)
            setSelection(text.length)
            hint = getString(R.string.hint_search)
        }
        android.app.AlertDialog.Builder(requireContext())
            .setTitle(R.string.dialog_search_title)
            .setView(input)
            .setPositiveButton(R.string.dialog_apply) { _, _ ->
                viewModel.setSearchQuery(input.text.toString())
            }
            .setNeutralButton(R.string.search_clear) { _, _ ->
                viewModel.setSearchQuery("")
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

}
