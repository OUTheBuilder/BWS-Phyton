package ph.barangaywatersystem.data
import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
@Database(entities=[ReadingEntity::class],version=2,exportSchema=false)
abstract class AppDatabase:RoomDatabase(){ abstract fun readingDao():ReadingDao
 companion object { @Volatile private var INSTANCE:AppDatabase?=null
 private val MIGRATION_1_2=object:Migration(1,2){ override fun migrate(db:SupportSQLiteDatabase){ db.execSQL("ALTER TABLE reading_outbox ADD COLUMN readerUsername TEXT NOT NULL DEFAULT ''") } }
 fun get(context:Context):AppDatabase=INSTANCE?: synchronized(this){ INSTANCE?:Room.databaseBuilder(context.applicationContext,AppDatabase::class.java,"barangay-water.db").addMigrations(MIGRATION_1_2).build().also{INSTANCE=it} }
 }
}
