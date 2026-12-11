package com.example.movietime.ui.collections

import kotlinx.coroutines.CancellationException

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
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

        val smartId = intent.getStringExtra(EXTRA_SMART_ID)
        lifecycleScope.launch {
            try {
                val smart = SmartCollections.build(
                    appRepository.getPlannedItemsForBackup(),
                    appRepository.getWatchingItemsForBackup(),
                    appRepository.getWatchedItemsForBackup()
                ).firstOrNull { it.id == smartId }

                if (smart == null) {
                    binding.tvEmpty.visibility = View.VISIBLE
                    binding.rvItems.visibility = View.GONE
                    return@launch
                }
                supportActionBar?.title = getString(smart.titleRes)
                binding.tvSubtitle.text = getString(smart.descRes)
                adapter.submitList(smart.items)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.rvItems.visibility = View.GONE
            }
        }
    }
}
