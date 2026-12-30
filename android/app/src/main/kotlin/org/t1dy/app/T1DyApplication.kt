package org.t1dy.app

import android.app.Application
import java.io.File
import org.t1dy.app.data.EncryptedDatabase
import org.t1dy.app.data.RoomObservationStore
import org.t1dy.app.data.SecretFile
import org.t1dy.app.data.ShareLogin
import org.t1dy.app.platform.AndroidPhoneClock
import org.t1dy.app.platform.Connectivity
import org.t1dy.core.ReadingMonitor
import org.t1dy.share.HttpTransport
import org.t1dy.share.ShareSource

/** Holds the parts that live as long as the app. */
class T1DyApplication : Application() {
    val login by lazy { ShareLogin(SecretFile(File(noBackupFilesDir, "share-login"))) }
    val share by lazy { ShareSource(HttpTransport(), login) }
    val connectivity by lazy { Connectivity(this) }
    val monitor by lazy {
        val database = EncryptedDatabase(this)
        ReadingMonitor(share, RoomObservationStore(database::open), AndroidPhoneClock(this), connectivity.online)
    }
}
