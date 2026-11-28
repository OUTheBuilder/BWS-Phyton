package ph.barangaywatersystem.data
import android.content.Context
import androidx.room.*
@Database(entities=[ReadingEntity::class],version=1,exportSchema=false)
abstract class AppDatabase:RoomDatabase(){ abstract fun readingDao():ReadingDao
 companion object { @Volatile private var INSTANCE:AppDatabase?=null
 fun get(context:Context):AppDatabase=INSTANCE?: synchronized(this){ INSTANCE?:Room.databaseBuilder(context.applicationContext,AppDatabase::class.java,"barangay-water.db").build().also{INSTANCE=it} }
 }
}
