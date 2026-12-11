package com.example.movietime.data.db
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WatchedItem::class,
        PlannedItem::class,
        WatchingItem::class,
        SearchHistoryItem::class,
        TvShowProgress::class,
        UserCollection::class,
        CollectionItem::class,
        RewatchEntry::class,
        FollowedPerson::class,
        YearlyStats::class,
        CinematicUniverse::class,
        FranchiseSaga::class,
        FranchiseEntry::class,
        ActivityEvent::class
    ],
    version = 17,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun watchedItemDao(): WatchedItemDao
    abstract fun plannedItemDao(): PlannedDao
    abstract fun watchingItemDao(): WatchingDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun tvShowProgressDao(): TvShowProgressDao
    
    // New DAOs for extended features
    abstract fun userCollectionDao(): UserCollectionDao
    abstract fun collectionItemDao(): CollectionItemDao
    abstract fun rewatchDao(): RewatchDao
    abstract fun followedPersonDao(): FollowedPersonDao
    abstract fun yearlyStatsDao(): YearlyStatsDao
    abstract fun universeDao(): UniverseDao
    abstract fun activityEventDao(): ActivityEventDao

    companion object {

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Create new table with composite primary key (id, mediaType)
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `watched_items_new` (`id` INTEGER NOT NULL, `title` TEXT NOT NULL, `posterPath` TEXT, `releaseDate` TEXT, `runtime` INTEGER, `mediaType` TEXT NOT NULL, PRIMARY KEY(`id`,`mediaType`))"
                )

                // Copy existing data into the new table
                database.execSQL(
                    "INSERT INTO `watched_items_new` (id, title, posterPath, releaseDate, runtime, mediaType) SELECT id, title, posterPath, releaseDate, runtime, mediaType FROM `watched_items`"
                )

                // Remove old table
                database.execSQL("DROP TABLE IF EXISTS `watched_items`")

                // Rename new table to the original name
                database.execSQL("ALTER TABLE `watched_items_new` RENAME TO `watched_items`")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Create planned items table with same structure
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `planned_items` (`id` INTEGER NOT NULL, `title` TEXT NOT NULL, `posterPath` TEXT, `releaseDate` TEXT, `runtime` INTEGER, `mediaType` TEXT NOT NULL, PRIMARY KEY(`id`,`mediaType`))"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add dateAdded column to planned_items table
                database.execSQL("ALTER TABLE `planned_items` ADD COLUMN `dateAdded` INTEGER NOT NULL DEFAULT ${System.currentTimeMillis()}")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Create watching items table
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `watching_items` (
                        `id` INTEGER NOT NULL, 
                        `title` TEXT NOT NULL, 
                        `posterPath` TEXT, 
                        `releaseDate` TEXT, 
                        `runtime` INTEGER, 
                        `mediaType` TEXT NOT NULL, 
                        `dateAdded` INTEGER NOT NULL DEFAULT ${System.currentTimeMillis()},
                        `currentEpisode` INTEGER,
                        `currentSeason` INTEGER,
                        PRIMARY KEY(`id`,`mediaType`)
                    )"""
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add overview and voteAverage columns to watched_items table
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `overview` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `voteAverage` REAL DEFAULT NULL")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add userRating column to watched_items table
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `userRating` REAL DEFAULT NULL")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add TV show specific columns to watched_items table
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `episodeRuntime` INTEGER DEFAULT NULL")
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `totalEpisodes` INTEGER DEFAULT NULL")
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `isOngoing` INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `status` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `lastUpdated` INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Create search history table
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `search_history` (
                        `id` INTEGER NOT NULL, 
                        `title` TEXT NOT NULL, 
                        `posterPath` TEXT, 
                        `mediaType` TEXT NOT NULL, 
                        `releaseDate` TEXT,
                        `voteAverage` REAL,
                        `timestamp` INTEGER NOT NULL DEFAULT ${System.currentTimeMillis()},
                        PRIMARY KEY(`id`,`mediaType`)
                    )"""
                )
            }
        }
        
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Create TV show progress table for tracking individual episodes
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `tv_show_progress` (
                        `tvShowId` INTEGER NOT NULL, 
                        `seasonNumber` INTEGER NOT NULL, 
                        `episodeNumber` INTEGER NOT NULL, 
                        `episodeName` TEXT,
                        `episodeRuntime` INTEGER,
                        `watched` INTEGER NOT NULL DEFAULT 0,
                        `watchedAt` INTEGER,
                        PRIMARY KEY(`tvShowId`, `seasonNumber`, `episodeNumber`)
                    )"""
                )
            }
        }
        
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // User Collections table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `user_collections` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT,
                        `coverImagePath` TEXT,
                        `emoji` TEXT,
                        `color` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                """)
                
                // Collection Items junction table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `collection_items` (
                        `collectionId` INTEGER NOT NULL,
                        `itemId` INTEGER NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `title` TEXT,
                        `posterPath` TEXT,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`collectionId`, `itemId`, `mediaType`),
                        FOREIGN KEY(`collectionId`) REFERENCES `user_collections`(`id`) ON DELETE CASCADE
                    )
                """)
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_items_collectionId` ON `collection_items` (`collectionId`)")
                
                // Rewatch Entries table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `rewatch_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `itemId` INTEGER NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `title` TEXT,
                        `posterPath` TEXT,
                        `watchedAt` INTEGER NOT NULL,
                        `userRating` REAL,
                        `notes` TEXT,
                        `watchTimeMinutes` INTEGER
                    )
                """)
                
                // Followed People table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `followed_people` (
                        `personId` INTEGER PRIMARY KEY NOT NULL,
                        `name` TEXT NOT NULL,
                        `profilePath` TEXT,
                        `knownForDepartment` TEXT,
                        `followedAt` INTEGER NOT NULL,
                        `notificationsEnabled` INTEGER NOT NULL DEFAULT 1
                    )
                """)
                
                // Yearly Stats table for Year in Review
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `yearly_stats` (
                        `year` INTEGER PRIMARY KEY NOT NULL,
                        `totalMovies` INTEGER NOT NULL DEFAULT 0,
                        `totalTvEpisodes` INTEGER NOT NULL DEFAULT 0,
                        `totalWatchTimeMinutes` INTEGER NOT NULL DEFAULT 0,
                        `favoriteGenreId` INTEGER,
                        `favoriteGenreName` TEXT,
                        `favoriteActorId` INTEGER,
                        `favoriteActorName` TEXT,
                        `favoriteDirectorId` INTEGER,
                        `favoriteDirectorName` TEXT,
                        `topRatedItemId` INTEGER,
                        `topRatedItemTitle` TEXT,
                        `topRatedItemRating` REAL,
                        `mostRewatchedItemId` INTEGER,
                        `mostRewatchedItemTitle` TEXT,
                        `mostRewatchedCount` INTEGER NOT NULL DEFAULT 0,
                        `longestMovieId` INTEGER,
                        `longestMovieTitle` TEXT,
                        `longestMovieRuntime` INTEGER,
                        `bingeWatchedSeriesId` INTEGER,
                        `bingeWatchedSeriesTitle` TEXT,
                        `uniqueGenresCount` INTEGER NOT NULL DEFAULT 0,
                        `uniqueActorsCount` INTEGER NOT NULL DEFAULT 0,
                        `uniqueDirectorsCount` INTEGER NOT NULL DEFAULT 0,
                        `monthlyBreakdown` TEXT,
                        `calculatedAt` INTEGER NOT NULL
                    )
                """)
            }
        }
        
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add genreIds column to watched_items table
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `genreIds` TEXT DEFAULT NULL")
            }
        }
        
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add watchCount column to watched_items table if not exists
                database.execSQL("ALTER TABLE `watched_items` ADD COLUMN `watchCount` INTEGER NOT NULL DEFAULT 1")
                // NOTE: a `watchDate` column was added here historically, but no
                // entity field ever mapped it, so it made the schema drift from
                // WatchedItem. It is no longer added; databases that already have
                // it are cleaned up by MIGRATION_16_17.
            }
        }
        
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add indexes for better query performance
                
                // WatchedItem indexes
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_watched_items_mediaType` ON `watched_items` (`mediaType`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_watched_items_lastUpdated` ON `watched_items` (`lastUpdated`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_watched_items_userRating` ON `watched_items` (`userRating`)")
                
                // PlannedItem indexes
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_items_mediaType` ON `planned_items` (`mediaType`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_items_dateAdded` ON `planned_items` (`dateAdded`)")
                
                // SearchHistoryItem indexes
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_search_history_timestamp` ON `search_history` (`timestamp`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_search_history_mediaType` ON `search_history` (`mediaType`)")
                
                // TvShowProgress indexes
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_tv_show_progress_tvShowId` ON `tv_show_progress` (`tvShowId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_tv_show_progress_watched` ON `tv_show_progress` (`watched`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_tv_show_progress_watchedAt` ON `tv_show_progress` (`watchedAt`)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `cinematic_universes` (
                        `id` INTEGER NOT NULL PRIMARY KEY,
                        `name` TEXT NOT NULL,
                        `description` TEXT,
                        `backdropPath` TEXT,
                        `posterPath` TEXT,
                        `logoEmoji` TEXT NOT NULL DEFAULT '🎬',
                        `accentColorHex` TEXT,
                        `isSeeded` INTEGER NOT NULL DEFAULT 1
                    )
                """.trimIndent())
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `franchise_sagas` (
                        `id` INTEGER NOT NULL PRIMARY KEY,
                        `universeId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT,
                        `displayOrder` INTEGER NOT NULL DEFAULT 0,
                        `yearRange` TEXT,
                        FOREIGN KEY(`universeId`) REFERENCES `cinematic_universes`(`id`) ON DELETE CASCADE
                    )
                """.trimIndent())
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_franchise_sagas_universeId` ON `franchise_sagas` (`universeId`)")
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `franchise_entries` (
                        `id` INTEGER NOT NULL PRIMARY KEY,
                        `universeId` INTEGER NOT NULL,
                        `sagaId` INTEGER,
                        `name` TEXT NOT NULL,
                        `entryType` TEXT NOT NULL,
                        `tmdbCollectionId` INTEGER,
                        `tmdbMediaId` INTEGER,
                        `mediaType` TEXT,
                        `displayOrder` INTEGER NOT NULL DEFAULT 0,
                        `relationshipType` TEXT NOT NULL DEFAULT 'CORE',
                        `movieIds` TEXT NOT NULL DEFAULT '',
                        `totalCount` INTEGER NOT NULL DEFAULT 1,
                        `note` TEXT,
                        FOREIGN KEY(`universeId`) REFERENCES `cinematic_universes`(`id`) ON DELETE CASCADE,
                        FOREIGN KEY(`sagaId`) REFERENCES `franchise_sagas`(`id`) ON DELETE SET NULL
                    )
                """.trimIndent())
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_franchise_entries_universeId` ON `franchise_entries` (`universeId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_franchise_entries_sagaId` ON `franchise_entries` (`sagaId`)")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `activity_events` (
                        `eventId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `mediaId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `posterPath` TEXT,
                        `mediaType` TEXT NOT NULL,
                        `actionType` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )""".trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_activity_events_timestamp` ON `activity_events` (`timestamp`)"
                )
                database.execSQL(
                    """INSERT INTO `activity_events` (`mediaId`, `title`, `posterPath`, `mediaType`, `actionType`, `timestamp`)
                        SELECT `mediaId`, `title`, `posterPath`, `mediaType`, `actionType`, `timestamp`
                        FROM (
                            SELECT `id` AS `mediaId`, `title`, `posterPath`, `mediaType`, 'WATCHED' AS `actionType`, COALESCE(`lastUpdated`, 0) AS `timestamp` FROM `watched_items`
                            UNION ALL
                            SELECT `id`, `title`, `posterPath`, `mediaType`, 'PLANNED', `dateAdded` FROM `planned_items`
                            UNION ALL
                            SELECT `id`, `title`, `posterPath`, `mediaType`, 'WATCHING', `dateAdded` FROM `watching_items`
                            UNION ALL
                            SELECT `id`, `title`, `posterPath`, `mediaType`, 'SEARCHED', `timestamp` FROM `search_history`
                        )
                        ORDER BY `timestamp` DESC
                        LIMIT 200""".trimIndent()
                )
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Rebuild watched_items without the stray `watchDate` column that
                // an old MIGRATION_12_13 added but WatchedItem never mapped.
                // The explicit column list works whether or not the source
                // table still has that column, and preserves all mapped data.
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `watched_items_new` (
                        `id` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `posterPath` TEXT,
                        `releaseDate` TEXT,
                        `runtime` INTEGER,
                        `mediaType` TEXT NOT NULL,
                        `overview` TEXT,
                        `voteAverage` REAL,
                        `userRating` REAL,
                        `episodeRuntime` INTEGER,
                        `totalEpisodes` INTEGER,
                        `isOngoing` INTEGER NOT NULL,
                        `status` TEXT,
                        `lastUpdated` INTEGER,
                        `genreIds` TEXT,
                        `watchCount` INTEGER NOT NULL,
                        PRIMARY KEY(`id`, `mediaType`)
                    )""".trimIndent()
                )
                database.execSQL(
                    """INSERT INTO `watched_items_new` (
                        `id`, `title`, `posterPath`, `releaseDate`, `runtime`, `mediaType`,
                        `overview`, `voteAverage`, `userRating`, `episodeRuntime`,
                        `totalEpisodes`, `isOngoing`, `status`, `lastUpdated`, `genreIds`, `watchCount`
                    ) SELECT
                        `id`, `title`, `posterPath`, `releaseDate`, `runtime`, `mediaType`,
                        `overview`, `voteAverage`, `userRating`, `episodeRuntime`,
                        `totalEpisodes`, `isOngoing`, `status`, `lastUpdated`, `genreIds`, `watchCount`
                    FROM `watched_items`""".trimIndent()
                )
                database.execSQL("DROP TABLE IF EXISTS `watched_items`")
                database.execSQL("ALTER TABLE `watched_items_new` RENAME TO `watched_items`")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_watched_items_mediaType` ON `watched_items` (`mediaType`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_watched_items_lastUpdated` ON `watched_items` (`lastUpdated`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_watched_items_userRating` ON `watched_items` (`userRating`)")
            }
        }
    }
}
