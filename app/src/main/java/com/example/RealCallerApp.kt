package com.example

import android.app.Application
import com.example.data.blocked.BlockedNumbersRepository
import com.example.data.calllog.CallLogRepository
import com.example.data.contacts.ContactsRepository
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.QuickReplyEntity
import com.example.telephony.CallManager
import com.example.telephony.CallNotificationManager
import com.example.telephony.DualSimRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.getInstance(application)
    val preferencesRepository = PreferencesRepository(application)
    val contactsRepository = ContactsRepository(application)
    val callLogRepository = CallLogRepository(application)
    val dualSimRepository = DualSimRepository(application)
    val blockedNumbersRepository = BlockedNumbersRepository(application, database.blockedNumberDao())
    val speedDialRepository = com.example.data.local.SpeedDialRepository(database.speedDialDao())
    val callNotificationManager = CallNotificationManager(application)
    val callManager = CallManager(
        context = application,
        contactsRepository = contactsRepository,
        dualSimRepository = dualSimRepository,
        notificationManager = callNotificationManager
    )
}

class RealCallerApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        appScope.launch {
            runCatching { container.callNotificationManager.ensureChannelsCreated() }
            runCatching {
                val dao = container.database.quickReplyDao()
                if (dao.count() == 0) {
                    dao.insertAll(
                        listOf(
                            QuickReplyEntity(message = "Can't talk right now. What's up?", sortOrder = 0),
                            QuickReplyEntity(message = "I'll call you back in a few minutes.", sortOrder = 1),
                            QuickReplyEntity(message = "On my way — talk soon!", sortOrder = 2),
                            QuickReplyEntity(message = "In a meeting. Please send a text.", sortOrder = 3)
                        )
                    )
                }
            }
        }
    }
}
