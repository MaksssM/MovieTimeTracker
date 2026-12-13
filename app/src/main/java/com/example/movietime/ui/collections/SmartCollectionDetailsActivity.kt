package com.example.movietime.ui.collections

import kotlinx.coroutines.CancellationException

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.movietime.data.repository.AppRepository
import com.example.movietime.databinding.ActivitySmartCollectionBinding
import com.example.movietime.ui.base.BaseActivity
import com.example.movietime.ui.details.DetailsActivity
import com.example.movietime.ui.details.TvDetailsActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Details screen for one smart (auto-computed) collection. */
@AndroidEntryPoint
class SmartCollectionDetailsActivity : BaseActivity() {

    private lateinit var binding: ActivitySmartCollectionBinding
    private lateinit var adapter: SmartItemsAdapter

    @Inject
    lateinit var appRepository: AppRepository

    companion object {
        private const val EXTRA_SMART_ID = "EXTRA_SMART_ID"

        fun start(context: Context, smartId: String) {
            context.startActivity(
                Intent(context, SmartCollectionDetailsActivity::class.java).apply {
                    putExtra(EXTRA_SMART_ID, smartId)
                }
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySmartCollectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = SmartItemsAdapter { item ->
            val intent = if (item.mediaType == "tv") {
                Intent(this, TvDetailsActivity::class.java)
            } else {
                Intent(this, DetailsActivity::class.java)
            }.apply {
                putExtra("ITEM_ID", item.id)
                putExtra("MEDIA_TYPE", item.mediaType)
            }
            startActivity(intent)
        }
        binding.rvItems.apply {
            layoutManager = LinearLayoutManager(this@SmartCollectionDetailsActivity)
            adapter = this@SmartCollectionDetailsActivity.adapter
        }

        binding.tvEmpty.apply {
            layoutEmptyIcon.isVisible = false
            tvEmptyTitle.isVisible = false
            tvEmptyMessage.apply {
                text = getString(com.example.movietime.R.string.smart_empty)
                isVisible = true
            }
            btnEmptyAction.isVisible = false
        }

        val smartId = intent.getStringExtra(EXTRA_SMART_ID)
        lifecycleScope.launch {
            try {
                val smart = SmartCollections.build(
                    appRepository.getPlannedItemsForBackup(),
                    appRepository.getWatchingItemsForBackup(),
                    appRepository.getWatchedItemsForBackup()
                ).firstOrNull { it.id == smartId }

                if (smart == null) {
                    binding.tvEmpty.root.visibility = View.VISIBLE
                    binding.rvItems.visibility = View.GONE
                    return@launch
                }
                supportActionBar?.title = getString(smart.titleRes)
                binding.tvSubtitle.text = getString(smart.descRes)
                adapter.submitList(smart.items)
                applyPosterTint(smart.items.firstOrNull()?.posterPath)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                binding.tvEmpty.root.visibility = View.VISIBLE
                binding.rvItems.visibility = View.GONE
            }
        }
    }

    /** Subtle ambient wash on the screen background from the first poster's palette. */
    private fun applyPosterTint(posterPath: String?) {
        if (posterPath.isNullOrEmpty()) return
        val url = "https://image.tmdb.org/t/p/w342$posterPath"
        lifecycleScope.launch {
            val dominant = com.example.movietime.util.PaletteTint.dominantFromUrl(this@SmartCollectionDetailsActivity, url)
                ?: return@launch
            val base = androidx.core.content.ContextCompat.getColor(
                this@SmartCollectionDetailsActivity, com.example.movietime.R.color.background
            )
            val vivid = com.example.movietime.util.PaletteTint.vivid(dominant)
            binding.rootLayout.background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    com.example.movietime.util.PaletteTint.blendOn(base, vivid, 0.40f),
                    com.example.movietime.util.PaletteTint.blendOn(base, vivid, 0.15f)
                )
            )
        }
    }
}
