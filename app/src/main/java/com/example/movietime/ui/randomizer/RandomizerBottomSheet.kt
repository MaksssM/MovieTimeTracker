package com.example.movietime.ui.randomizer

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import coil.load
import com.example.movietime.R
import com.example.movietime.data.db.PlannedItem
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.data.model.MovieResult
import com.example.movietime.data.model.TvShowResult
import com.example.movietime.data.repository.AppRepository
import com.example.movietime.databinding.BottomSheetRandomizerBinding
import com.example.movietime.service.RecommendationService
import com.example.movietime.ui.details.DetailsActivity
import com.example.movietime.ui.details.TvDetailsActivity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class RandomMovieCandidate(
    val id: Int,
    val title: String,
    val posterPath: String?,
    val rating: Double?,
    val mediaType: String,
    val releaseYear: String?,
    val runtimeOrEpisodes: String?,
    val genreIds: List<Int> = emptyList()
)

/** Pure candidate-pool rules for the randomizer (no Android/network deps). */
object RandomizerLogic {

    fun candidateKey(candidate: RandomMovieCandidate): String =
        "${candidate.mediaType}:${candidate.id}"

    /** Never suggest titles from future years — nothing to watch yet. */
    fun filterFutureYears(candidates: List<RandomMovieCandidate>, currentYear: Int): List<RandomMovieCandidate> =
        candidates.filter { candidate ->
            val year = candidate.releaseYear?.toIntOrNull()
            year == null || year <= currentYear
        }

    /**
     * Prefer candidates not picked recently ([recentKeys], most recent first).
     * When the pool is exhausted, older picks are allowed again except the
     * single most recent one (no immediate repeat).
     */
    fun avoidRecentlyPicked(
        candidates: List<RandomMovieCandidate>,
        recentKeys: List<String>
    ): List<RandomMovieCandidate> {
        val uniqueCandidates = candidates.distinctBy(::candidateKey)
        if (uniqueCandidates.isEmpty()) return emptyList()

        val unseen = uniqueCandidates.filterNot { candidateKey(it) in recentKeys }
        if (unseen.isNotEmpty()) return unseen

        val mostRecentKey = recentKeys.firstOrNull() ?: return uniqueCandidates
        return uniqueCandidates.filterNot { candidateKey(it) == mostRecentKey }
            .ifEmpty { uniqueCandidates }
    }

    /** True when fewer than [minUnseen] candidates were not picked recently (pool should be topped up). */
    fun needsPoolTopUp(candidates: List<RandomMovieCandidate>, recentKeys: Set<String>, minUnseen: Int): Boolean =
        candidates.distinctBy(::candidateKey).count { candidateKey(it) !in recentKeys } < minUnseen
}

@AndroidEntryPoint
class RandomizerBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetRandomizerBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var repository: AppRepository

    @Inject
    lateinit var recommendationService: RecommendationService

    private var currentCandidates: List<RandomMovieCandidate> = emptyList()
    private var selectedCandidate: RandomMovieCandidate? = null
    private var candidateLoadVersion = 0
    private var candidateLoadJob: Job? = null
    private var isSpinning = false

    private enum class CandidateSource {
        PLANNED,
        RECOMMENDATIONS,
        TOP_RATED
    }

    private data class GenreSelection(
        val movieIds: List<Int>,
        val tvIds: List<Int>
    ) {
        fun idsFor(mediaType: String): List<Int> = when (mediaType) {
            "movie" -> movieIds
            "tv" -> tvIds
            else -> emptyList()
        }

        fun matches(candidate: RandomMovieCandidate): Boolean =
            candidate.genreIds.any { it in idsFor(candidate.mediaType) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetRandomizerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupBehavior()
        setupListeners()
        determineInitialSourceAndLoad()
    }

    private fun setupBehavior() {
        dialog?.setOnShowListener { dialogInterface ->
            val bottomSheetDialog = dialogInterface as com.google.android.material.bottomsheet.BottomSheetDialog
            val bottomSheet = bottomSheetDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true

                // Set max height to 90% of screen (same as TV progress sheet)
                val screenHeight = resources.displayMetrics.heightPixels
                it.layoutParams.height = (screenHeight * 0.9).toInt()
                it.requestLayout()
            }
        }
    }

    private fun determineInitialSourceAndLoad() {
        viewLifecycleOwner.lifecycleScope.launch {
            val plannedCount = withContext(Dispatchers.IO) {
                try { repository.getTotalPlannedCount() } catch (_: Exception) { 0 }
            }
            if (_binding == null) return@launch
            if (plannedCount > 0) {
                binding.chipPlanned.isChecked = true
            } else {
                binding.chipRecommendations.isChecked = true
            }
            loadCandidatesForCurrentFilters()
        }
    }

    private fun setupListeners() {
        binding.btnClose.setOnClickListener {
            dismiss()
        }

        binding.chipGroupSource.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                loadCandidatesForCurrentFilters()
            }
        }

        binding.chipGroupType.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                loadCandidatesForCurrentFilters()
            }
        }

        binding.chipGroupGenre.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                loadCandidatesForCurrentFilters()
            }
        }

        binding.btnSpin.setOnClickListener {
            spinWheel()
        }

        binding.btnViewDetails.setOnClickListener {
            selectedCandidate?.let { candidate ->
                val intent = if (candidate.mediaType == "tv") {
                    Intent(requireContext(), TvDetailsActivity::class.java).apply {
                        putExtra("ITEM_ID", candidate.id)
                        putExtra("MEDIA_TYPE", "tv")
                    }
                } else {
                    Intent(requireContext(), DetailsActivity::class.java).apply {
                        putExtra("ITEM_ID", candidate.id)
                        putExtra("MEDIA_TYPE", "movie")
                    }
                }
                startActivity(intent)
                dismiss()
            }
        }
    }

    private fun getSelectedGenreSelection(): GenreSelection? {
        val safeBinding = _binding ?: return null
        return when {
            safeBinding.chipGenreAction.isChecked -> GenreSelection(movieIds = listOf(28, 12), tvIds = listOf(10759))
            safeBinding.chipGenreComedy.isChecked -> GenreSelection(movieIds = listOf(35), tvIds = listOf(35))
            safeBinding.chipGenreDrama.isChecked -> GenreSelection(movieIds = listOf(18), tvIds = listOf(18))
            safeBinding.chipGenreScifi.isChecked -> GenreSelection(movieIds = listOf(878, 14), tvIds = listOf(10765))
            safeBinding.chipGenreHorror.isChecked -> GenreSelection(movieIds = listOf(27), tvIds = emptyList())
            safeBinding.chipGenreThriller.isChecked -> GenreSelection(movieIds = listOf(53, 9648), tvIds = listOf(9648))
            safeBinding.chipGenreAnimation.isChecked -> GenreSelection(movieIds = listOf(16), tvIds = listOf(16))
            safeBinding.chipGenreRomance.isChecked -> GenreSelection(movieIds = listOf(10749), tvIds = emptyList())
            safeBinding.chipGenreCrime.isChecked -> GenreSelection(movieIds = listOf(80), tvIds = listOf(80))
            safeBinding.chipGenreFamily.isChecked -> GenreSelection(movieIds = listOf(10751), tvIds = listOf(10751))
            else -> null // All
        }
    }

    private fun getSelectedMediaType(): String {
        val safeBinding = _binding ?: return "all"
        return when {
            safeBinding.chipTypeMovies.isChecked -> "movie"
            safeBinding.chipTypeTv.isChecked -> "tv"
            else -> "all"
        }
    }

    private fun loadCandidatesForCurrentFilters() {
        val safeBinding = _binding ?: return
        candidateLoadJob?.cancel()
        val source = when {
            safeBinding.chipRecommendations.isChecked -> CandidateSource.RECOMMENDATIONS
            safeBinding.chipTopRated.isChecked -> CandidateSource.TOP_RATED
            else -> CandidateSource.PLANNED
        }
        val mediaType = getSelectedMediaType()
        val genreSelection = getSelectedGenreSelection()
        val loadVersion = ++candidateLoadVersion

        selectedCandidate = null
        currentCandidates = emptyList()
        safeBinding.layoutMovieResult.isVisible = false
        safeBinding.layoutPlaceholder.isVisible = true
        safeBinding.btnViewDetails.isVisible = false
        safeBinding.btnSpin.isEnabled = false
        safeBinding.btnSpin.text = getString(R.string.loading)

        candidateLoadJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val candidates = withContext(Dispatchers.IO) {
                    loadCandidates(source, mediaType, genreSelection)
                }
                val currentBinding = _binding ?: return@launch
                if (loadVersion != candidateLoadVersion) return@launch

                currentCandidates = avoidRecentlyPicked(candidates)
                currentBinding.btnSpin.isEnabled = true
                currentBinding.btnSpin.text = getString(R.string.spin_wheel)

                if (currentCandidates.isEmpty()) {
                    val message = if (
                        mediaType == "tv" && genreSelection != null && genreSelection.idsFor("tv").isEmpty()
                    ) {
                        R.string.genre_not_available_for_tv
                    } else {
                        R.string.no_random_items
                    }
                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val currentBinding = _binding ?: return@launch
                if (loadVersion != candidateLoadVersion) return@launch
                currentCandidates = emptyList()
                currentBinding.btnSpin.isEnabled = true
                currentBinding.btnSpin.text = getString(R.string.spin_wheel)
                Toast.makeText(requireContext(), R.string.no_random_items, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun loadCandidates(
        source: CandidateSource,
        targetMediaType: String,
        genreSelection: GenreSelection?
    ): List<RandomMovieCandidate> = try {
        val rawCandidates: List<RandomMovieCandidate> = when (source) {
            CandidateSource.PLANNED -> {
                val planned = repository.getPlannedItemsSync().map { it.toRandomCandidate() }
                if (planned.isEmpty()) {
                    loadFromDiscover(targetMediaType, genreSelection)
                } else {
                    planned
                }
            }

            CandidateSource.RECOMMENDATIONS -> {
                val recommendations = recommendationService.getPersonalizedRecommendations()
                val list = (recommendations.movies.map { it.toRandomCandidate() } +
                        recommendations.tvShows.map { it.toRandomCandidate() }).shuffled()
                list.ifEmpty { loadFromDiscover(targetMediaType, genreSelection) }
            }

            CandidateSource.TOP_RATED -> if (genreSelection == null) {
                loadTopRatedCandidates(targetMediaType)
            } else {
                loadFromDiscover(targetMediaType, genreSelection, sortBy = "vote_average.desc")
            }
        }

        // 1. Фільтрація за типом медіа (all, movie, tv)
        var filtered = when (targetMediaType) {
            "movie" -> rawCandidates.filter { it.mediaType == "movie" }
            "tv" -> rawCandidates.filter { it.mediaType == "tv" }
            else -> rawCandidates
        }

        // 2. Фільтрація за жанром, якщо вибрано
        if (genreSelection != null) {
            val genreFiltered = filtered.filter(genreSelection::matches)

            if (genreFiltered.isNotEmpty()) {
                filtered = genreFiltered
            } else if (source == CandidateSource.TOP_RATED) {
                filtered = emptyList()
            } else {
                // Якщо в локальних списках немає цього жанру, підвантажуємо з онлайн discover
                filtered = loadFromDiscover(targetMediaType, genreSelection)
            }
        }

        // Top up a thin pool with a fresh random discover page so spins do not
        // cycle through the same handful of titles.
        var pool = filtered.distinctBy(RandomizerLogic::candidateKey)
        val recentKeySet = getRecentPickKeys().toSet()
        if (RandomizerLogic.needsPoolTopUp(pool, recentKeySet, MIN_POOL_SIZE)) {
            val extraSortBy = if (source == CandidateSource.TOP_RATED) "vote_average.desc" else "popularity.desc"
            val extra = loadFromDiscover(targetMediaType, genreSelection, sortBy = extraSortBy)
            pool = (pool + extra).distinctBy(RandomizerLogic::candidateKey)
        }

        val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        pool = RandomizerLogic.filterFutureYears(pool, currentYear)

        pool.shuffled()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        if (source == CandidateSource.TOP_RATED) emptyList()
        else loadFromDiscover(targetMediaType, genreSelection)
    }

    private suspend fun loadTopRatedCandidates(targetMediaType: String): List<RandomMovieCandidate> {
        val seenIds = repository.getAllSeenItemIds()
            .map { "${it.id}_${it.mediaType}" }
            .toSet()

        val movies = if (targetMediaType != "tv") {
            repository.getTopRatedMovies(page = (1..8).random()).results
                .filter { "${it.id}_movie" !in seenIds }
                .map { it.toRandomCandidate() }
        } else {
            emptyList()
        }
        val tvShows = if (targetMediaType != "movie") {
            repository.getTopRatedTvShows(page = (1..8).random()).results
                .filter { "${it.id}_tv" !in seenIds }
                .map { it.toRandomCandidate() }
        } else {
            emptyList()
        }

        return (movies + tvShows).take(50)
    }

    private suspend fun loadFromDiscover(
        targetMediaType: String,
        genreSelection: GenreSelection?,
        sortBy: String = "popularity.desc"
    ): List<RandomMovieCandidate> {
        return try {
            // Random page on every load so repeated opens do not recycle page 1.
            val page = (1..20).random()
            val results = if (genreSelection == null) {
                repository.discoverByFilters(
                    mediaType = targetMediaType,
                    sortBy = sortBy,
                    page = page
                )
            } else {
                val genreQueries = when (targetMediaType) {
                    "movie" -> genreSelection.idsFor("movie").map { "movie" to it }
                    "tv" -> genreSelection.idsFor("tv").map { "tv" to it }
                    else -> genreSelection.idsFor("movie").map { "movie" to it } +
                            genreSelection.idsFor("tv").map { "tv" to it }
                }
                if (genreQueries.isEmpty()) return emptyList()

                coroutineScope {
                    genreQueries.map { (mediaType, genreId) ->
                        async {
                            try {
                                repository.discoverByFilters(
                                    mediaType = mediaType,
                                    genreIds = listOf(genreId),
                                    sortBy = sortBy,
                                    page = page
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }.awaitAll().flatten()
                }
            }
            val seenIds = repository.getAllSeenItemIds()
                .map { "${it.id}_${it.mediaType}" }
                .toSet()

            val candidates = results.mapNotNull { item ->
                when (item) {
                    is MovieResult -> if ("${item.id}_movie" !in seenIds) item.toRandomCandidate() else null
                    is TvShowResult -> if ("${item.id}_tv" !in seenIds) item.toRandomCandidate() else null
                    else -> null
                }
            }

            candidates.distinctBy(::candidateKey).take(50).shuffled()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun PlannedItem.toRandomCandidate() = RandomMovieCandidate(
        id = id,
        title = title,
        posterPath = posterPath,
        rating = null,
        mediaType = mediaType,
        releaseYear = releaseDate?.take(4),
        runtimeOrEpisodes = (runtime ?: 0).takeIf { it > 0 }?.let { "${it / 60}h ${it % 60}m" }
    )

    private fun WatchedItem.toRandomCandidate() = RandomMovieCandidate(
        id = id,
        title = title,
        posterPath = posterPath,
        rating = userRating?.toDouble() ?: voteAverage,
        mediaType = mediaType,
        releaseYear = releaseDate?.take(4),
        runtimeOrEpisodes = when {
            mediaType == "tv" && (totalEpisodes ?: 0) > 0 ->
                "$totalEpisodes ${getString(R.string.episodes)}"
            mediaType == "tv" -> getString(R.string.tv_show_short)
            (runtime ?: 0) > 0 -> {
                val minutes = runtime ?: 0
                "${minutes / 60}h ${minutes % 60}m"
            }
            else -> null
        },
        genreIds = genreIds?.split(",")?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()
    )

    private fun MovieResult.toRandomCandidate() = RandomMovieCandidate(
        id = id,
        title = title ?: getString(R.string.no_title),
        posterPath = posterPath,
        rating = voteAverage.toDouble(),
        mediaType = "movie",
        releaseYear = releaseDate?.take(4),
        runtimeOrEpisodes = runtime?.takeIf { it > 0 }?.let { "${it / 60}h ${it % 60}m" },
        genreIds = genreIds ?: genres?.map { it.id } ?: emptyList()
    )

    private fun TvShowResult.toRandomCandidate() = RandomMovieCandidate(
        id = id,
        title = name ?: getString(R.string.no_title),
        posterPath = posterPath,
        rating = voteAverage.toDouble(),
        mediaType = "tv",
        releaseYear = firstAirDate?.take(4),
        runtimeOrEpisodes = numberOfEpisodes?.takeIf { it > 0 }
            ?.let { "$it ${getString(R.string.episodes)}" },
        genreIds = genreIds ?: genres?.map { it.id } ?: emptyList()
    )

    private fun spinWheel() {
        val safeBinding = _binding ?: return
        if (isSpinning) return

        if (currentCandidates.isEmpty()) {
            loadCandidatesForCurrentFilters()
            return
        }

        isSpinning = true
        safeBinding.btnSpin.isEnabled = false
        setFilterGroupsEnabled(false)
        val spinCandidates = currentCandidates.toList()

        // Slot-machine roulette effect
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val shuffleCount = if (spinCandidates.size > 3) 5 else 2
                for (i in 0 until shuffleCount) {
                    val temp = spinCandidates.random()
                    _binding?.let { b ->
                        displayCandidate(temp, isFinal = false)
                    }
                    kotlinx.coroutines.delay(80L + (i * 30L))
                }

                val finalChoice = spinCandidates.random()
                selectedCandidate = finalChoice
                currentCandidates = currentCandidates.filterNot {
                    candidateKey(it) == candidateKey(finalChoice)
                }
                rememberPicked(finalChoice)

                _binding?.let { b ->
                    b.cardResult.animate()
                        .scaleX(0.92f)
                        .scaleY(0.92f)
                        .alpha(0.6f)
                        .setDuration(100)
                        .withEndAction {
                            val cb = _binding ?: return@withEndAction
                            displayCandidate(finalChoice, isFinal = true)
                            cb.cardResult.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .alpha(1f)
                                .setDuration(260)
                                .setInterpolator(OvershootInterpolator(2.0f))
                                .start()
                        }
                        .start()
                }
            } finally {
                isSpinning = false
                _binding?.let { currentBinding ->
                    currentBinding.btnSpin.isEnabled = true
                    setFilterGroupsEnabled(true)
                }
            }
        }
    }

    private fun setFilterGroupsEnabled(enabled: Boolean) {
        val currentBinding = _binding ?: return
        listOf(
            currentBinding.chipGroupSource,
            currentBinding.chipGroupType,
            currentBinding.chipGroupGenre
        ).forEach { group ->
            for (index in 0 until group.childCount) {
                group.getChildAt(index).isEnabled = enabled
            }
        }
    }

    private fun candidateKey(candidate: RandomMovieCandidate): String =
        RandomizerLogic.candidateKey(candidate)

    private fun avoidRecentlyPicked(candidates: List<RandomMovieCandidate>): List<RandomMovieCandidate> =
        RandomizerLogic.avoidRecentlyPicked(candidates, getRecentPickKeys())

    private fun getRecentPickKeys(): List<String> = requireContext()
        .getSharedPreferences(PREFS_RANDOMIZER, android.content.Context.MODE_PRIVATE)
        .getString(KEY_RECENT_PICKS, null)
        ?.split(',')
        ?.filter { it.isNotBlank() }
        .orEmpty()

    private fun rememberPicked(candidate: RandomMovieCandidate) {
        val recentKeys = (listOf(candidateKey(candidate)) + getRecentPickKeys())
            .distinct()
            .take(MAX_RECENT_PICKS)
        requireContext()
            .getSharedPreferences(PREFS_RANDOMIZER, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_PICKS, recentKeys.joinToString(","))
            .apply()
    }

    private fun displayCandidate(candidate: RandomMovieCandidate, isFinal: Boolean = true) {
        val safeBinding = _binding ?: return
        safeBinding.layoutPlaceholder.isVisible = false
        safeBinding.layoutMovieResult.isVisible = true
        safeBinding.btnViewDetails.isVisible = isFinal
        if (isFinal) {
            safeBinding.btnSpin.text = getString(R.string.spin_again)
        }

        safeBinding.tvTitle.text = candidate.title
        safeBinding.tvMediaTypeBadge.text = if (candidate.mediaType == "tv") {
            getString(R.string.tv_show_short)
        } else {
            getString(R.string.movie_short)
        }
        safeBinding.tvMediaTypeBadge.setBackgroundResource(
            if (candidate.mediaType == "tv") R.drawable.bg_badge_tv else R.drawable.bg_badge_movie
        )

        candidate.rating?.let { rating ->
            if (rating > 0) {
                safeBinding.layoutRatingBadge.isVisible = true
                safeBinding.tvRating.text = String.format(java.util.Locale.US, "%.1f", rating)
            } else {
                safeBinding.layoutRatingBadge.isVisible = false
            }
        } ?: run {
            safeBinding.layoutRatingBadge.isVisible = false
        }

        val subtext = listOfNotNull(candidate.releaseYear, candidate.runtimeOrEpisodes).joinToString(" • ")
        safeBinding.tvSubtitle.text = subtext
        safeBinding.tvSubtitle.isVisible = subtext.isNotBlank()

        // Tint the result card from the picked poster's palette (final pick only —
        // during the spin animation candidates cycle too fast to tint per frame).
        if (isFinal) {
            val ctx = requireContext()
            val defaultBg = androidx.core.content.ContextCompat.getColor(ctx, R.color.card_background)
            safeBinding.cardResult.setCardBackgroundColor(defaultBg)
            safeBinding.cardResult.strokeColor =
                androidx.core.content.ContextCompat.getColor(ctx, R.color.outline_variant)
        }

        safeBinding.ivPoster.load(candidate.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" }) {
            crossfade(true)
            placeholder(R.drawable.ic_placeholder)
            error(R.drawable.ic_placeholder)
            allowHardware(false)
            if (isFinal) {
                listener(
                    onSuccess = { _, result ->
                        val bitmap = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                        if (bitmap != null) {
                            androidx.palette.graphics.Palette.from(bitmap).maximumColorCount(12).generate { palette ->
                                val dominant = palette?.let { p ->
                                    com.example.movietime.util.PaletteTint.dominantFromPalette(p)
                                } ?: return@generate
                                val ctx = requireContext()
                                val base = androidx.core.content.ContextCompat.getColor(ctx, R.color.card_background)
                                val vivid = com.example.movietime.util.PaletteTint.vivid(dominant)
                                safeBinding.cardResult.setCardBackgroundColor(
                                    com.example.movietime.util.PaletteTint.blendOn(base, vivid, 0.55f)
                                )
                                safeBinding.cardResult.strokeColor =
                                    androidx.core.graphics.ColorUtils.setAlphaComponent(vivid, 220)
                            }
                        }
                    }
                )
            }
        }
    }

    override fun onDestroyView() {
        candidateLoadJob?.cancel()
        candidateLoadJob = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "RandomizerBottomSheet"
        private const val PREFS_RANDOMIZER = "randomizer_preferences"
        private const val KEY_RECENT_PICKS = "recent_picked_candidates"
        private const val MAX_RECENT_PICKS = 25
        private const val MIN_POOL_SIZE = 10

        fun newInstance() = RandomizerBottomSheet()
    }
}
