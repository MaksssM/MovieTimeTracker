package com.example.movietime.ui.planned

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import android.view.ActionMode
import com.google.android.material.snackbar.Snackbar
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.movietime.R
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.databinding.FragmentPlannedBinding
import com.example.movietime.ui.details.DetailsActivity
import com.example.movietime.ui.details.TvDetailsActivity
import com.example.movietime.ui.search.EnhancedSearchActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class PlannedFragment : Fragment() {

    private var _binding: FragmentPlannedBinding? = null
    private val binding get() = _binding!!

    private val viewModel: PlannedViewModel by viewModels()

    private lateinit var plannedAdapter: PlannedAdapter

    // ── Multi-selection (long-press) ──────────────────────────────────────
    private val selectedKeys = mutableSetOf<String>()
    private var selectionActionMode: ActionMode? = null
    private var currentFilter = "all"
    private var currentSort = SortType.DATE_NEWEST
    private var searchQuery = ""

    enum class SortType {
        DATE_NEWEST, DATE_OLDEST,
        NAME_ASC, NAME_DESC,
        RATING_HIGH, RATING_LOW,
        RUNTIME_LONG, RUNTIME_SHORT,
        YEAR_NEWEST, YEAR_OLDEST
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPlannedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        setupTabs()
        setupSortAndSearch()
        setupClickListeners()
        observeViewModel()
        loadPlannedContent()
        animateEntrance()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun animateEntrance() {
        binding.fabAddPlanned.alpha = 0f
        binding.fabAddPlanned.scaleX = 0f
        binding.fabAddPlanned.scaleY = 0f
        binding.fabAddPlanned.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(500)
            .setStartDelay(400)
            .setInterpolator(OvershootInterpolator(2.5f))
            .start()

        binding.etSearch.let { search ->
            search.alpha = 0f
            search.translationY = 30f
            search.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(400)
                .setStartDelay(200)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        binding.btnSort.let { sort ->
            sort.alpha = 0f
            sort.scaleX = 0f
            sort.scaleY = 0f
            sort.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(400)
                .setStartDelay(300)
                .setInterpolator(OvershootInterpolator(2f))
                .start()
        }
    }

    private fun selectionKey(item: WatchedItem) = "${item.id}|${item.mediaType}"

    private fun toggleSelection(item: WatchedItem) {
        val key = selectionKey(item)
        if (!selectedKeys.add(key)) selectedKeys.remove(key)
        plannedAdapter.notifyDataSetChanged()
        if (selectedKeys.isEmpty()) {
            selectionActionMode?.finish()
        } else {
            selectionActionMode?.title = getString(R.string.bulk_selected_count, selectedKeys.size)
        }
    }

    private fun enterSelection(item: WatchedItem) {
        if (selectionActionMode != null) {
            toggleSelection(item)
            return
        }
        selectedKeys.clear()
        selectedKeys.add(selectionKey(item))
        selectionActionMode = requireActivity().startActionMode(selectionCallback)
        plannedAdapter.notifyDataSetChanged()
    }

    private fun clearSelection() {
        selectedKeys.clear()
        selectionActionMode = null
        plannedAdapter.notifyDataSetChanged()
    }

    private fun selectedItems(): List<WatchedItem> =
        plannedAdapter.currentList.filter { selectionKey(it) in selectedKeys }

    private fun showUndoSnackbar(message: String, onUndo: () -> Unit) {
        val anchor = view ?: return
        Snackbar.make(anchor, message, Snackbar.LENGTH_LONG)
            .setAction(R.string.undo) { onUndo() }
            .show()
    }

    private val selectionCallback = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
            mode?.menuInflater?.inflate(R.menu.menu_list_selection, menu)
            mode?.title = getString(R.string.bulk_selected_count, selectedKeys.size)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean {
            menu?.findItem(R.id.action_move_to_planned)?.isVisible = false
            return false
        }

        override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean {
            val selected = selectedItems()
            if (selected.isEmpty()) return false
            when (item?.itemId) {
                R.id.action_delete -> {
                    viewModel.deletePlannedItems(selected)
                    showUndoSnackbar(getString(R.string.bulk_deleted_count, selected.size)) {
                        viewModel.restorePlannedItems(selected)
                    }
                }
                R.id.action_move_to_watched -> {
                    viewModel.movePlannedToWatched(selected)
                    Toast.makeText(requireContext(), R.string.moved_to_watched, Toast.LENGTH_SHORT).show()
                }
                R.id.action_move_to_watching -> {
                    viewModel.movePlannedToWatching(selected)
                    Toast.makeText(requireContext(), R.string.moved_to_watching, Toast.LENGTH_SHORT).show()
                }
            }
            mode?.finish()
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode?) {
            clearSelection()
        }
    }

    private fun setupRecyclerView() {
        plannedAdapter = PlannedAdapter(
            onItemClick = { item ->
                val targetActivity = if (item.mediaType == "tv") {
                    TvDetailsActivity::class.java
                } else {
                    DetailsActivity::class.java
                }
                val intent = Intent(requireContext(), targetActivity).apply {
                    putExtra("ITEM_ID", item.id)
                    putExtra("MEDIA_TYPE", item.mediaType)
                }
                startActivity(intent)
            },
            onDeleteClick = { item ->
                showDeleteConfirmDialog(item)
            },
            onMoveToWatchingClick = { item ->
                viewModel.moveToWatching(item)
                Toast.makeText(requireContext(), getString(R.string.moved_to_watching), Toast.LENGTH_SHORT).show()
            },
            isSelectionActive = { selectionActionMode != null },
            isItemSelected = { selectionKey(it) in selectedKeys },
            onItemSelectionToggle = ::toggleSelection,
            onItemLongClick = ::enterSelection
        )

        binding.rvPlanned.apply {
            adapter = plannedAdapter
            layoutManager = LinearLayoutManager(requireContext())
            setHasFixedSize(true)
            setItemViewCacheSize(15)
            layoutAnimation = AnimationUtils.loadLayoutAnimation(
                context,
                R.anim.layout_animation_flip_in
            )
        }
    }

    private fun showDeleteConfirmDialog(item: WatchedItem) {
        val options = arrayOf(
            getString(R.string.move_to_watched),
            getString(R.string.delete)
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(item.title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        viewModel.moveToWatched(item)
                        Toast.makeText(requireContext(), getString(R.string.moved_to_watched), Toast.LENGTH_SHORT).show()
                    }
                    1 -> {
                        viewModel.removeFromPlanned(item)
                        showUndoSnackbar(getString(R.string.item_deleted)) {
                            viewModel.addToPlanned(item)
                        }
                    }
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun setupTabs() {
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                selectionActionMode?.finish()
                currentFilter = when (tab?.position) {
                    0 -> "all"
                    1 -> "movie"
                    2 -> "tv"
                    else -> "all"
                }
                filterContent()
            }

            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun setupClickListeners() {
        binding.fabAddPlanned.setOnClickListener {
            startActivity(Intent(requireContext(), EnhancedSearchActivity::class.java))
        }

        // Shared empty-state component content (icon/texts/action)
        binding.layoutEmpty.apply {
            ivEmptyIcon.setImageResource(com.example.movietime.R.drawable.ic_bookmark_24)
            androidx.core.widget.ImageViewCompat.setImageTintList(
                ivEmptyIcon,
                android.content.res.ColorStateList.valueOf(0xFFE4E4E7.toInt())
            )
            tvEmptyTitle.text = getString(com.example.movietime.R.string.no_planned_content)
            tvEmptyMessage.apply {
                text = getString(com.example.movietime.R.string.add_content_to_planned)
                isVisible = true
            }
            btnEmptyAction.apply {
                text = getString(com.example.movietime.R.string.browse_content)
                isVisible = true
            }
        }

        binding.layoutEmpty.btnEmptyAction.setOnClickListener {
            startActivity(Intent(requireContext(), EnhancedSearchActivity::class.java))
        }
    }

    private fun setupSortAndSearch() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString()?.trim() ?: ""
                filterContent()
            }
        })

        binding.btnSort.setOnClickListener {
            showSortDialog()
        }
    }

    private fun showSortDialog() {
        val sortOptions = arrayOf(
            getString(R.string.sort_by_date_newest),
            getString(R.string.sort_by_date_oldest),
            getString(R.string.sort_by_name_asc),
            getString(R.string.sort_by_name_desc),
            getString(R.string.sort_by_rating_high),
            getString(R.string.sort_by_rating_low),
            getString(R.string.sort_by_runtime_long),
            getString(R.string.sort_by_runtime_short),
            getString(R.string.sort_by_year_newest),
            getString(R.string.sort_by_year_oldest)
        )

        val currentIndex = when (currentSort) {
            SortType.DATE_NEWEST -> 0
            SortType.DATE_OLDEST -> 1
            SortType.NAME_ASC -> 2
            SortType.NAME_DESC -> 3
            SortType.RATING_HIGH -> 4
            SortType.RATING_LOW -> 5
            SortType.RUNTIME_LONG -> 6
            SortType.RUNTIME_SHORT -> 7
            SortType.YEAR_NEWEST -> 8
            SortType.YEAR_OLDEST -> 9
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.sort)
            .setSingleChoiceItems(sortOptions, currentIndex) { dialog, which ->
                currentSort = when (which) {
                    0 -> SortType.DATE_NEWEST
                    1 -> SortType.DATE_OLDEST
                    2 -> SortType.NAME_ASC
                    3 -> SortType.NAME_DESC
                    4 -> SortType.RATING_HIGH
                    5 -> SortType.RATING_LOW
                    6 -> SortType.RUNTIME_LONG
                    7 -> SortType.RUNTIME_SHORT
                    8 -> SortType.YEAR_NEWEST
                    9 -> SortType.YEAR_OLDEST
                    else -> SortType.DATE_NEWEST
                }
                filterContent()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun applySorting(items: List<WatchedItem>): List<WatchedItem> {
        return when (currentSort) {
            SortType.DATE_NEWEST -> items.sortedByDescending { it.lastUpdated ?: 0L }
            SortType.DATE_OLDEST -> items.sortedBy { it.lastUpdated ?: 0L }
            SortType.NAME_ASC -> items.sortedBy { it.title.lowercase() }
            SortType.NAME_DESC -> items.sortedByDescending { it.title.lowercase() }
            SortType.RATING_HIGH -> items.sortedByDescending { it.voteAverage ?: 0.0 }
            SortType.RATING_LOW -> items.sortedBy { it.voteAverage ?: 0.0 }
            SortType.RUNTIME_LONG -> items.sortedByDescending { it.runtime ?: 0 }
            SortType.RUNTIME_SHORT -> items.sortedBy { it.runtime ?: 0 }
            SortType.YEAR_NEWEST -> items.sortedByDescending { it.releaseDate?.take(4)?.toIntOrNull() ?: 0 }
            SortType.YEAR_OLDEST -> items.sortedBy { it.releaseDate?.take(4)?.toIntOrNull() ?: 0 }
        }
    }

    private fun observeViewModel() {
        viewModel.plannedContent.observe(viewLifecycleOwner) { content ->
            binding.layoutLoading.isVisible = false

            val moviesCount = content.count { it.mediaType == "movie" }
            val tvCount = content.count { it.mediaType == "tv" }
            binding.tvPlannedTotalCount.text = content.size.toString()
            binding.tvPlannedMoviesCount.text = moviesCount.toString()
            binding.tvPlannedTvCount.text = tvCount.toString()

            if (content.isEmpty()) {
                showEmptyState()
            } else {
                showContent()
                filterContent()
            }
        }

        viewModel.isLoading.observe(viewLifecycleOwner) { isLoading ->
            binding.layoutLoading.isVisible = isLoading
            binding.rvPlanned.isVisible = !isLoading && (viewModel.plannedContent.value?.isNotEmpty() == true)
            binding.layoutEmpty.root.isVisible = !isLoading && (viewModel.plannedContent.value?.isEmpty() == true)
        }
    }

    private fun loadPlannedContent() {
        viewModel.loadPlannedContent()
    }

    private fun filterContent() {
        val allContent = viewModel.plannedContent.value ?: emptyList()

        var filteredContent = when (currentFilter) {
            "movie" -> allContent.filter { it.mediaType == "movie" }
            "tv" -> allContent.filter { it.mediaType == "tv" }
            else -> allContent
        }

        if (searchQuery.isNotEmpty()) {
            filteredContent = filteredContent.filter {
                it.title.contains(searchQuery, ignoreCase = true)
            }
        }

        filteredContent = applySorting(filteredContent)
        plannedAdapter.updateItems(filteredContent)

        if (filteredContent.isEmpty()) {
            binding.rvPlanned.isVisible = false
            binding.layoutEmpty.root.isVisible = true
        } else {
            binding.rvPlanned.isVisible = true
            binding.layoutEmpty.root.isVisible = false
            binding.rvPlanned.scheduleLayoutAnimation()
        }
    }

    private fun showEmptyState() {
        binding.rvPlanned.isVisible = false
        binding.layoutEmpty.root.isVisible = true
    }

    private fun showContent() {
        binding.rvPlanned.isVisible = true
        binding.layoutEmpty.root.isVisible = false
    }
}
