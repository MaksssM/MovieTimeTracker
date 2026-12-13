package com.example.movietime.ui.main

import kotlinx.coroutines.CancellationException

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Build
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import com.example.movietime.ui.base.BaseActivity
import androidx.core.view.GravityCompat
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.NavigationUI
import androidx.navigation.ui.setupWithNavController
import com.example.movietime.R
import com.example.movietime.databinding.DrawerlayoutBinding
import com.example.movietime.service.TvShowUpdateService
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.util.Log
import com.example.movietime.data.db.WatchedItemDao
import com.example.movietime.data.migration.TvShowRuntimeFixer
import com.example.movietime.ui.today.TodayActivity
import com.example.movietime.ui.details.DetailsActivity
import com.example.movietime.ui.details.TvDetailsActivity
import com.example.movietime.ui.person.PersonDetailsActivity
import com.example.movietime.ui.search.EnhancedSearchActivity
import com.google.android.material.snackbar.Snackbar

@AndroidEntryPoint
class MainActivity : BaseActivity() {

    private lateinit var binding: DrawerlayoutBinding
    private lateinit var appBarConfiguration: AppBarConfiguration

    @Inject
    lateinit var tvShowUpdateService: TvShowUpdateService

    @Inject
    lateinit var watchedItemDao: WatchedItemDao

    @Inject
    lateinit var appRepository: com.example.movietime.data.repository.AppRepository

    companion object {
        private const val TAG = "MainActivity"
        private var toolbarClickCount = 0
        private var lastClickTime = 0L
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Увімкнення blur background для Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes.blurBehindRadius = 40
        }
        
        // Увімкнення shared element transitions
        window.requestFeature(android.view.Window.FEATURE_ACTIVITY_TRANSITIONS)
        
        binding = DrawerlayoutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)

        val navHostFragment = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController

        // Визначаємо top-level destinations - на них буде іконка меню замість стрілки назад
        appBarConfiguration = AppBarConfiguration(
            setOf(
                R.id.enhancedMainFragment,
                R.id.watchedFragment,
                R.id.plannedFragment,
                R.id.watchingFragment,
                R.id.trendingFragment,
                R.id.settingsFragment,
                R.id.calendarFragment,
                R.id.topsFragment,
                R.id.collectionsFragment
            ), binding.drawerLayout
        )

        // Налаштовуємо toolbar з навігацією
        NavigationUI.setupActionBarWithNavController(this, navController, appBarConfiguration)

        // CollectionDetail has its own hero CollapsingToolbar with the only back
        // arrow on that screen — hide the shared toolbar there only (Phase 3.2).
        navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.toolbar.visibility =
                if (destination.id == R.id.collectionDetailFragment) View.GONE else View.VISIBLE
            // The custom item-selected listener below replaces NavigationUI's own,
            // so keep the drawer's checked item in sync with the destination —
            // including programmatic navigation (e.g. Home tile -> Collections).
            syncCheckedDrawerItem(binding.navView.menu, destination.id)
        }

        // Налаштовуємо NavigationView з навігацією
        binding.navView.setupWithNavController(navController)

        // Додаємо обробник для меню
        binding.navView.setNavigationItemSelectedListener { menuItem ->
            Log.d(TAG, "Menu item clicked: ${menuItem.itemId}, title: ${menuItem.title}")
            when (menuItem.itemId) {
                R.id.nav_today -> {
                    Log.d(TAG, "Opening TodayActivity")
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                    startActivity(android.content.Intent(this, TodayActivity::class.java))
                    true
                }
                R.id.enhancedMainFragment -> {
                    Log.d(TAG, "Navigating to Main Menu (Explicit)")
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                    // Clear back stack back to home or navigate if not present
                    if (!navController.popBackStack(R.id.enhancedMainFragment, false)) {
                        navController.navigate(R.id.enhancedMainFragment)
                    }
                    true
                }
                else -> {
                    // Для Fragment навігації
                    Log.d(TAG, "Navigating to fragment: ${menuItem.itemId}")
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                    val navigated = NavigationUI.onNavDestinationSelected(menuItem, navController)
                    Log.d(TAG, "Navigation result: $navigated")
                    navigated
                }
            }
        }

        // Запускаємо оновлення серіалів у фоновому режимі
        startTvShowUpdates()

        // Прогріваємо кеш популярного для пошуку, щоб перше відкриття було миттєвим
        lifecycleScope.launch {
            try {
                appRepository.getPopularDiscoverContent()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            }
        }
        
        // Handle back button for drawer
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        handleDeepLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    private fun openTmdbItem(kind: String, tmdbId: Int) {
        val intent = when (kind) {
            "movie" -> Intent(this, DetailsActivity::class.java).apply {
                putExtra("ITEM_ID", tmdbId)
                putExtra("MEDIA_TYPE", "movie")
            }
            "tv" -> Intent(this, TvDetailsActivity::class.java).apply {
                putExtra("ITEM_ID", tmdbId)
                putExtra("MEDIA_TYPE", "tv")
            }
            "person" -> Intent(this, PersonDetailsActivity::class.java).apply {
                putExtra("PERSON_ID", tmdbId)
            }
            else -> return
        }
        startActivity(intent)
    }

    /**
     * Opens shared TMDB links (VIEW) directly on the title/person page.
     * Shared plain text containing a TMDB link does the same; any other
     * text becomes a search query in EnhancedSearchActivity.
     */
    private fun handleDeepLink(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                DeepLinkUtils.parseViewPath(intent.data?.pathSegments.orEmpty())
                    ?.let { openTmdbItem(it.kind, it.id) }
            }
            Intent.ACTION_SEND -> {
                when (val action = DeepLinkUtils.parseSharedText(
                    intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                )) {
                    is DeepLinkUtils.SharedAction.Open -> openTmdbItem(action.ref.kind, action.ref.id)
                    is DeepLinkUtils.SharedAction.Search -> startActivity(
                        Intent(this, EnhancedSearchActivity::class.java).apply {
                            putExtra(EnhancedSearchActivity.EXTRA_QUERY, action.query)
                        }
                    )
                    DeepLinkUtils.SharedAction.None -> Unit
                }
            }
        }
    }

    private fun startTvShowUpdates() {
        lifecycleScope.launch {
            try {
                Log.d(TAG, "Starting TV show updates check")
                val result = tvShowUpdateService.updateOngoingTvShows()

                if (result.hasUpdates) {
                    Log.d(TAG, "Updated ${result.updatedCount} TV shows")
                    // Можна показати Toast або Snackbar про оновлення
                    // Snackbar.make(binding.root, "Оновлено ${result.updatedCount} серіалів", Snackbar.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update TV shows: ${e.message}")
            }
        }
    }

    /**
     * Додає тестові дані для демонстрації (видалено - більше не доступно)
     */
    /* Function removed */

    /**
     * Виправляє runtime для всіх серіалів
     * Викликається через подвійний довгий клік на тулбар
     */
    /* Function removed */

    private fun syncCheckedDrawerItem(menu: Menu, destinationId: Int) {
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            if (item.hasSubMenu()) {
                item.subMenu?.let { syncCheckedDrawerItem(it, destinationId) }
            } else {
                item.isChecked = item.itemId == destinationId
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        val navHostFragment = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController
        return NavigationUI.navigateUp(navController, appBarConfiguration) || super.onSupportNavigateUp()
    }
}