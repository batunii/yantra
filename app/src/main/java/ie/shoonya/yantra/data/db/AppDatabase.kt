package ie.shoonya.yantra.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        NodeEntity::class,
        PropertyDefEntity::class,
        PropertyValueEntity::class,
        FocusSessionEntity::class,
        SmartListDefEntity::class,
        InkStrokeEntity::class,
        EventEntity::class,
        LabelEntity::class,
        NodeLabelEntity::class,
        TaskOriginEntity::class,
        OriginScanEntity::class,
    ],
    version = 25,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun nodeDao(): NodeDao
    abstract fun propertyDao(): PropertyDao
    abstract fun focusDao(): FocusDao
    abstract fun smartListDao(): SmartListDao
    abstract fun inkDao(): InkDao
    abstract fun eventDao(): EventDao
    abstract fun labelDao(): LabelDao
    abstract fun originDao(): OriginDao
    abstract fun searchDao(): SearchDao

    companion object {
        /**
         * Opens the index, and if it cannot be trusted, starts it again.
         *
         * Everything in this database is read from the workspace files (WorkspaceReconciler) or
         * from their git history (task origins), and is read again on the next pass; the files,
         * and the registry of linked workspaces beside them, are the record. So a database Room
         * refuses to open — a schema left by a build that never shipped, whose identity no
         * migration knows — is not data to rescue. 0.7.0 crashed on start on exactly that: a phone
         * that had run an unreleased build had a version-25 database of some other shape. Now the
         * index is deleted and rebuilt from the files instead.
         */
        fun build(context: Context): AppDatabase {
            val db = builder(context).build()
            try {
                db.openHelper.writableDatabase
                return db
            } catch (e: IllegalStateException) {
                android.util.Log.w("YANTRA", "index could not be opened, rebuilding it from the workspace files", e)
                runCatching { db.close() }
                context.deleteDatabase(NAME)
                return builder(context).build()
            }
        }

        private const val NAME = "yantra.db"

        private fun builder(context: Context) =
            // Renamed with the package. There is no migration path and none is needed: the
            // application id changed in the same commit, so every install of the new app is a new
            // install with no file of either name to find.
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
    }
}
