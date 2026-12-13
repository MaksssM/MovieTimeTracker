package com.example.movietime.ui.statistics

import kotlinx.coroutines.CancellationException

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import android.view.LayoutInflater
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.viewModels
import com.example.movietime.ui.base.BaseActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import coil.imageLoader
import coil.request.ImageRequest
import com.example.movietime.R
import com.example.movietime.data.model.DetailedStatistics
import com.example.movietime.data.repository.AppRepository
import com.example.movietime.data.model.TopRatedItem
import com.example.movietime.databinding.ActivityStatisticsBinding
import com.example.movietime.ui.details.DetailsActivity
import com.example.movietime.ui.details.TvDetailsActivity
import com.example.movietime.ui.person.PersonDetailsActivity
import com.example.movietime.util.LocaleHelper
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormatSymbols
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class StatisticsActivity : BaseActivity() {

    private lateinit var binding: ActivityStatisticsBinding
    private val viewModel: StatisticsViewModel by viewModels()

    @Inject
    lateinit var appRepository: AppRepository

    private var currentStats: DetailedStatistics? = null

    private lateinit var genreAdapter: GenreStatAdapter
    private lateinit var directorAdapter: DirectorStatAdapter
    private lateinit var actorAdapter: ActorStatAdapter
    private lateinit var topRatedAdapter: TopRatedAdapter


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStatisticsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupEmptyStates()
        setupAdapters()
        setupClickListeners()
        observeViewModel()
        prepareAnimations()
    }

    private fun setupEmptyStates() {
        // Shared component in text-only variant (icon/title/button hidden)
        binding.tvNoGenres.apply {
            layoutEmptyIcon.isVisible = false
            tvEmptyTitle.isVisible = false
            tvEmptyMessage.apply {
                text = getString(R.string.no_genre_data)
                isVisible = true
            }
            btnEmptyAction.isVisible = false
        }
        binding.tvNoDirectors.apply {
            layoutEmptyIcon.isVisible = false
            tvEmptyTitle.isVisible = false
            tvEmptyMessage.apply {
                text = getString(R.string.no_director_data)
                isVisible = true
            }
            btnEmptyAction.isVisible = false
        }
        binding.tvNoActors.apply {
            layoutEmptyIcon.isVisible = false
            tvEmptyTitle.isVisible = false
            tvEmptyMessage.apply {
                text = getString(R.string.no_actor_data)
                isVisible = true
            }
            btnEmptyAction.isVisible = false
        }
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener {
            finish()
        }
    }

    private fun setupClickListeners() {
        binding.btnOpenWrapped.setOnClickListener {
            startActivity(Intent(this, YearInReviewActivity::class.java))
        }
        binding.btnShareStats.setOnClickListener {
            shareStatsImage()
        }
    }

    private fun prepareAnimations() {
        val cards = listOf(
            binding.cardWrappedBanner,
            binding.cardWatchTime,
            binding.cardMonthlyChart,
            binding.cardTopRated,
            binding.cardDecades,
            binding.cardLongestMovie,
            binding.cardMostRewatched,
            binding.cardTrends,
            binding.cardExtended,
            binding.cardWatchTimeBreakdown,
            binding.cardHighestRated,
            binding.cardActors
        )

        cards.forEach { card ->
            card.alpha = 0f
            card.translationY = 50f
        }
    }

    private fun animateStatsAppearance() {
        val cards = listOf(
            binding.cardWrappedBanner,
            binding.cardWatchTime,
            binding.cardMonthlyChart,
            binding.cardTopRated,
            binding.cardDecades,
            binding.cardLongestMovie,
            binding.cardMostRewatched,
            binding.cardTrends,
            binding.cardExtended,
            binding.cardWatchTimeBreakdown,
            binding.cardHighestRated,
            binding.cardActors
        )

        cards.forEachIndexed { index, card ->
            if (card.isVisible) {
                card.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay((index * 50).toLong())
                    .setDuration(400)
                    .setInterpolator(OvershootInterpolator(0.8f))
                    .start()
            }
        }
    }

    private fun animateCounterValue(textView: TextView, value: String) {
        // Set the value FIRST so it is always visible, then pulse.
        // (Previously the text was set only in withEndAction and could stay blank.)
        textView.text = value
        textView.animate()
            .scaleX(1.1f)
            .scaleY(1.1f)
            .setDuration(150)
            .withEndAction {
                textView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(200)
                    .setInterpolator(OvershootInterpolator(1.2f))
                    .start()
            }
            .start()
    }

    private fun setupAdapters() {
        genreAdapter = GenreStatAdapter()
        binding.rvGenres.apply {
            adapter = genreAdapter
            layoutManager = LinearLayoutManager(this@StatisticsActivity, LinearLayoutManager.HORIZONTAL, false)
            setHasFixedSize(true)
        }

        directorAdapter = DirectorStatAdapter { director ->
            val intent = Intent(this, PersonDetailsActivity::class.java).apply {
                putExtra("PERSON_ID", director.directorId)
                putExtra("PERSON_NAME", director.directorName)
            }
            startActivity(intent)
        }
        binding.rvDirectors.apply {
            adapter = directorAdapter
            layoutManager = LinearLayoutManager(this@StatisticsActivity, LinearLayoutManager.HORIZONTAL, false)
            setHasFixedSize(true)
        }

        actorAdapter = ActorStatAdapter { actor ->
            val intent = Intent(this, PersonDetailsActivity::class.java).apply {
                putExtra("PERSON_ID", actor.actorId)
                putExtra("PERSON_NAME", actor.actorName)
            }
            startActivity(intent)
        }
        binding.rvActors.apply {
            adapter = actorAdapter
            layoutManager = LinearLayoutManager(this@StatisticsActivity, LinearLayoutManager.HORIZONTAL, false)
            setHasFixedSize(true)
        }

        topRatedAdapter = TopRatedAdapter { item ->
            if (item.mediaType == "movie") {
                val intent = Intent(this, DetailsActivity::class.java).apply {
                    putExtra("ITEM_ID", item.id)
                    putExtra("MEDIA_TYPE", "movie")
                }
                startActivity(intent)
            } else {
                val intent = Intent(this, TvDetailsActivity::class.java).apply {
                    putExtra("ITEM_ID", item.id)
                    putExtra("MEDIA_TYPE", "tv")
                }
                startActivity(intent)
            }
        }
        binding.rvTopRated.apply {
            adapter = topRatedAdapter
            layoutManager = LinearLayoutManager(this@StatisticsActivity, LinearLayoutManager.HORIZONTAL, false)
            setHasFixedSize(true)
        }
    }

    /**
     * Builds the shareable stats card (totals + top-rated poster collage),
     * saves a copy to Pictures/MovieTime and opens the system share sheet.
     */
    private fun shareStatsImage() {
        val stats = currentStats ?: return
        lifecycleScope.launch {
            Toast.makeText(this@StatisticsActivity, R.string.loading, Toast.LENGTH_SHORT).show()
            try {
                val posters = withContext(Dispatchers.IO) {
                    appRepository.getWatchedItemsForBackup()
                        .filter { !it.posterPath.isNullOrBlank() }
                        .sortedByDescending { it.userRating?.toDouble() ?: it.voteAverage ?: 0.0 }
                        .take(6)
                        .map { item ->
                            val request = ImageRequest.Builder(this@StatisticsActivity)
                                .data("https://image.tmdb.org/t/p/w342${item.posterPath}")
                                .size(360, 540)
                                .allowHardware(false)
                                .build()
                            (imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
                        }
                }
                val bitmap = withContext(Dispatchers.Default) {
                    StatsShareImage.build(
                        context = this@StatisticsActivity,
                        totalTimeText = viewModel.formatWatchTime(stats.totalWatchTimeMinutes),
                        movies = stats.totalMovies,
                        tvShows = stats.totalTvShows,
                        episodes = stats.totalTvEpisodes,
                        posterBitmaps = posters
                    )
                }
                val file = File(cacheDir, "movietime_stats.png")
                withContext(Dispatchers.IO) {
                    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                saveStatsToGallery(bitmap)
                val uri = FileProvider.getUriForFile(
                    this@StatisticsActivity, "$packageName.fileprovider", file
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(shareIntent, getString(R.string.share_stats_title)))
                Toast.makeText(this@StatisticsActivity, R.string.share_stats_saved, Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(this@StatisticsActivity, R.string.loading, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveStatsToGallery(bitmap: Bitmap) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        try {
            val values = ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    "movietime_stats_${System.currentTimeMillis()}.png"
                )
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/MovieTime"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return
            contentResolver.openOutputStream(uri)?.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            contentResolver.update(uri, done, null, null)
        } catch (e: Exception) {
            // Gallery copy is best-effort; sharing via cache file still works.
        }
    }

    private fun observeViewModel() {
        viewModel.statistics.observe(this) { stats ->
            updateUI(stats)
        }

        viewModel.isLoading.observe(this) { isLoading ->
            binding.loadingOverlay.isVisible = isLoading
        }

        viewModel.directorsLoading.observe(this) { isLoading ->
            binding.progressDirectors.isVisible = isLoading
        }

        viewModel.actorsLoading.observe(this) { isLoading ->
            binding.progressActors.isVisible = isLoading
        }

        viewModel.error.observe(this) { error ->
            // Handle error UI if needed
        }
    }

    private fun updateUI(stats: DetailedStatistics) {
        currentStats = stats
        animateStatsAppearance()

        // Total watch time
        binding.tvTotalWatchTime.text = viewModel.formatWatchTime(stats.totalWatchTimeMinutes)

        val days = stats.totalWatchTimeMinutes / 1440.0
        binding.tvWatchTimeEquivalent.text = if (days >= 1) {
            getString(R.string.watch_time_equivalent_days, days)
        } else {
            val hours = stats.totalWatchTimeMinutes / 60.0
            getString(R.string.watch_time_equivalent_hours, hours)
        }

        // Content counts with animation
        animateCounterValue(binding.tvTotalMovies, stats.totalMovies.toString())
        animateCounterValue(binding.tvTotalTvShows, stats.totalTvShows.toString())
        animateCounterValue(binding.tvTotalEpisodes, stats.totalTvEpisodes.toString())

        // Average ratings
        binding.tvAvgMovieRating.text = String.format(Locale.US, "%.1f", stats.averageMovieRating)
        binding.tvAvgTvRating.text = String.format(Locale.US, "%.1f", stats.averageTvRating)

        // Monthly Activity Chart
        updateMonthlyChart(stats.watchedByMonth)

        // Top Rated items horizontal carousel
        val allTopRated = (stats.topRatedMovies + stats.topRatedTvShows)
            .sortedByDescending { it.userRating }
            .take(10)

        if (allTopRated.isNotEmpty()) {
            binding.cardTopRated.isVisible = true
            topRatedAdapter.submitList(allTopRated)
        } else {
            binding.cardTopRated.isVisible = false
        }

        // Decades distribution
        updateDecadesUI(stats.decadeDistribution)

        // Favorite genres
        if (stats.favoriteGenres.isNotEmpty()) {
            binding.rvGenres.isVisible = true
            binding.tvNoGenres.root.isVisible = false
            genreAdapter.submitList(stats.favoriteGenres)
        } else {
            binding.rvGenres.isVisible = false
            binding.tvNoGenres.root.isVisible = true
        }

        // Favorite directors
        if (stats.favoriteDirectors.isNotEmpty()) {
            binding.rvDirectors.isVisible = true
            binding.tvNoDirectors.root.isVisible = false
            directorAdapter.submitList(stats.favoriteDirectors)
        } else {
            binding.rvDirectors.isVisible = false
            binding.tvNoDirectors.root.isVisible = true
        }

        // Favorite actors
        if (stats.favoriteActors.isNotEmpty()) {
            binding.rvActors.isVisible = true
            binding.tvNoActors.root.isVisible = false
            actorAdapter.submitList(stats.favoriteActors)
        } else {
            binding.rvActors.isVisible = false
            binding.tvNoActors.root.isVisible = true
        }

        // Runtime records card
        val hasRuntimeData = stats.longestMovieWatched != null ||
                stats.shortestMovie != null || stats.longestTvShow != null
        binding.cardLongestMovie.isVisible = hasRuntimeData

        stats.longestMovieWatched?.let { movie ->
            binding.tvLongestMovieTitle.isVisible = true
            binding.tvLongestMovieRuntime.isVisible = true
            binding.tvLongestMovieTitle.text = movie.title
            binding.tvLongestMovieRuntime.text = getString(R.string.runtime_minutes, movie.runtimeMinutes)
        } ?: run {
            binding.tvLongestMovieTitle.isVisible = false
            binding.tvLongestMovieRuntime.isVisible = false
        }

        stats.shortestMovie?.let { movie ->
            binding.tvShortestMovieTitle.isVisible = true
            binding.tvShortestMovieRuntime.isVisible = true
            binding.tvShortestMovieTitle.text = movie.title
            binding.tvShortestMovieRuntime.text = getString(R.string.runtime_minutes, movie.runtimeMinutes)
        } ?: run {
            binding.tvShortestMovieTitle.isVisible = false
            binding.tvShortestMovieRuntime.isVisible = false
        }

        stats.longestTvShow?.let { tv ->
            binding.tvLongestTvTitle.isVisible = true
            binding.tvLongestTvRuntime.isVisible = true
            binding.tvLongestTvTitle.text = tv.title
            val tvHours = tv.runtimeMinutes / 60
            val tvMins = tv.runtimeMinutes % 60
            binding.tvLongestTvRuntime.text = if (tvHours > 0) "${tvHours}h ${tvMins}m" else "${tvMins}m"
        } ?: run {
            binding.tvLongestTvTitle.isVisible = false
            binding.tvLongestTvRuntime.isVisible = false
        }

        // Most rewatched
        stats.mostRewatchedItem?.let { item ->
            binding.cardMostRewatched.isVisible = true
            binding.tvMostRewatchedTitle.text = item.title
            binding.tvRewatchCount.text = "${item.rewatchCount}×"
        } ?: run {
            binding.cardMostRewatched.isVisible = false
        }

        // Content ratio
        val moviePercent = (stats.movieVsTvRatio * 100).toInt()
        val tvPercent = 100 - moviePercent
        binding.progressRatio.progress = moviePercent
        binding.tvMoviePercent.text = "🎬 $moviePercent% ${getString(R.string.movies)}"
        binding.tvTvPercent.text = "📺 $tvPercent% ${getString(R.string.tv_shows)}"

        // This month stats
        binding.tvThisMonthMovies.text = stats.thisMonthMovies.toString()
        binding.tvThisMonthEpisodes.text = stats.thisMonthEpisodes.toString()
        val thisMonthHours = stats.thisMonthMinutes / 60
        binding.tvThisMonthTime.text = "${thisMonthHours}h"

        // Achievements / Milestones
        binding.tvCurrentStreak.text = stats.currentStreak.toString()

        // Best month
        if (stats.bestMonth != null) {
            binding.tvBestMonth.text = stats.bestMonth.monthName
            binding.tvBestMonthCount.text = resources.getQuantityString(
                R.plurals.movies_count, stats.bestMonth.count, stats.bestMonth.count
            )
        } else {
            binding.tvBestMonth.text = "—"
            binding.tvBestMonthCount.text = ""
        }

        // Enhanced stats - viewing trends
        binding.tvAvgDailyTime.text = viewModel.formatWatchTimeShort(stats.avgDailyWatchMinutes)
        binding.tvUniqueGenres.text = stats.totalUniqueGenres.toString()
        binding.tvCompletedShows.text = stats.completedTvShows.toString()

        // First watch date
        stats.firstWatchDate?.let { timestamp ->
            binding.layoutFirstWatch.isVisible = true
            val dateFormat = java.text.SimpleDateFormat("d MMMM yyyy", Locale.getDefault())
            binding.tvFirstWatchDate.text = dateFormat.format(java.util.Date(timestamp))
        } ?: run {
            binding.layoutFirstWatch.isVisible = false
        }

        // Extended statistics
        binding.tvTotalRewatches.text = stats.totalRewatches.toString()
        binding.tvAvgMovieRuntime.text = getString(R.string.runtime_minutes, stats.avgMovieRuntime)
        binding.tvAvgMoviesPerMonth.text = String.format(Locale.US, "%.1f", stats.avgMoviesPerMonth)
        binding.tvAvgContentPerMonth.text = String.format(Locale.US, "%.1f", stats.avgContentPerMonth)

        // Most popular genre
        if (stats.mostPopularGenre.isNotEmpty()) {
            binding.layoutMostPopularGenre.isVisible = true
            binding.tvMostPopularGenre.text = stats.mostPopularGenre
        } else {
            binding.layoutMostPopularGenre.isVisible = false
        }

        // Watch time breakdown
        binding.tvMovieWatchTime.text = viewModel.formatWatchTimeShort(stats.totalWatchTimeMovies)
        binding.tvTvWatchTime.text = viewModel.formatWatchTimeShort(stats.totalWatchTimeTvShows)

        // Highest rated item
        val highestRated = stats.highestRatedMovie ?: stats.highestRatedTvShow
        highestRated?.let { item ->
            binding.cardHighestRated.isVisible = true
            binding.tvHighestRatedTitle.text = item.title
            binding.tvHighestRatedScore.text = String.format(Locale.US, "%.1f ⭐", item.userRating)
        } ?: run {
            binding.cardHighestRated.isVisible = false
        }
    }

    private fun updateMonthlyChart(watchedByMonth: Map<Int, Int>) {
        val chart = binding.monthlyBarChart
        val monthNames = DateFormatSymbols.getInstance(Locale.getDefault()).shortMonths.take(12)
        val entries = ArrayList<BarEntry>()

        for (i in 0 until 12) {
            val count = watchedByMonth[i] ?: 0
            entries.add(BarEntry(i.toFloat(), count.toFloat()))
        }

        val primaryColor = ContextCompat.getColor(this, R.color.primary)
        val onSurfaceColor = ContextCompat.getColor(this, R.color.text_primary)
        val chartGridColor = ContextCompat.getColor(this, R.color.divider)
        val chartAxisColor = ContextCompat.getColor(this, R.color.text_hint)

        val dataSet = BarDataSet(entries, getString(R.string.total_time)).apply {
            color = primaryColor
            valueTextColor = onSurfaceColor
            valueTextSize = 10f
            setDrawValues(false)
        }

        val barData = BarData(dataSet).apply {
            barWidth = 0.55f
        }

        chart.apply {
            data = barData
            description.isEnabled = false
            legend.isEnabled = false
            setDrawGridBackground(false)
            axisRight.isEnabled = false

            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                setDrawGridLines(false)
                textColor = onSurfaceColor
                valueFormatter = IndexAxisValueFormatter(monthNames)
                granularity = 1f
            }

            axisLeft.apply {
                textColor = onSurfaceColor
                setDrawGridLines(true)
                gridColor = chartGridColor
                axisLineColor = chartAxisColor
                axisMinimum = 0f
                granularity = 1f
            }

            animateY(800)
            invalidate()
        }
    }

    private fun updateDecadesUI(decadeMap: Map<String, Int>) {
        val container = binding.containerDecades
        container.removeAllViews()

        if (decadeMap.isEmpty()) {
            binding.cardDecades.isVisible = false
            return
        }

        binding.cardDecades.isVisible = true
        val maxCount = decadeMap.values.maxOrNull()?.coerceAtLeast(1) ?: 1

        val sortedDecades = decadeMap.entries.sortedByDescending { it.key }

        sortedDecades.forEach { (decade, count) ->
            val itemView = LayoutInflater.from(this).inflate(
                R.layout.item_genre_stat, container, false
            )

            val tvRank = itemView.findViewById<TextView>(R.id.tvRank)
            val tvGenreName = itemView.findViewById<TextView>(R.id.tvGenreName)
            val tvCount = itemView.findViewById<TextView>(R.id.tvCount)
            val progressGenre = itemView.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.progressGenre)
            val tvWatchTime = itemView.findViewById<TextView>(R.id.tvWatchTime)
            val tvAvgRating = itemView.findViewById<TextView>(R.id.tvAvgRating)

            tvRank.text = "📜"
            tvGenreName.text = decade
            tvCount.text = resources.getQuantityString(R.plurals.movies_count, count, count)
            progressGenre.progress = ((count.toFloat() / maxCount) * 100).toInt()
            tvWatchTime.text = ""
            tvAvgRating.text = ""

            container.addView(itemView)
        }
    }
}
