package com.example

import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.BlockedNumberEntity
import com.example.data.local.QuickReplyEntity
import com.example.telephony.CallNotificationManager
import com.example.telephony.PhoneNumberHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DialerUnitTests {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `t9 digits match contact name and phone number`() {
        assertEquals("5646", PhoneNumberHelper.t9DigitsFor("John"))
        assertTrue(
            PhoneNumberHelper.matchesDialQuery(
                displayName = "Alice Cooper",
                phoneNumbers = listOf("+15551234567"),
                queryDigitsOrText = "25423"
            )
        )
        assertTrue(
            PhoneNumberHelper.matchesDialQuery(
                displayName = "Alice Cooper",
                phoneNumbers = listOf("+1 555-123-4567"),
                queryDigitsOrText = "1234567"
            )
        )
        assertFalse(
            PhoneNumberHelper.matchesDialQuery(
                displayName = "Alice Cooper",
                phoneNumbers = listOf("+15551234567"),
                queryDigitsOrText = "99999"
            )
        )
    }

    @Test
    fun `short codes and ussd sequences preserve asterisks and hashes`() {
        assertEquals("*#06#", PhoneNumberHelper.formatForDisplay("*#06#", "US"))
        assertEquals("*123#", PhoneNumberHelper.formatForDisplay("*123#", "US"))
    }

    @Test
    fun `room quick replies and blocked numbers dao persist accurately`() = runTest {
        val quickDao = db.quickReplyDao()
        val blockedDao = db.blockedNumberDao()

        quickDao.insert(QuickReplyEntity(message = "Calling you right back", sortOrder = 0))
        val replies = quickDao.observeAll().first()
        assertEquals(1, replies.size)
        assertEquals("Calling you right back", replies.first().message)

        blockedDao.insert(
            BlockedNumberEntity(
                rawNumber = "+15550001111",
                normalizedNumber = "+15550001111",
                label = "Spam"
            )
        )
        assertTrue(blockedDao.isBlocked("+15550001111"))
        blockedDao.deleteByNormalizedNumber("+15550001111")
        assertFalse(blockedDao.isBlocked("+15550001111"))

        val speedDialRepo = com.example.data.local.SpeedDialRepository(db.speedDialDao())
        speedDialRepo.assignCustomNumber(digit = 1, label = "Invalid", phoneNumber = "+15551112222")
        assertEquals(null, speedDialRepo.getForDigit(1))

        speedDialRepo.assignCustomNumber(digit = 5, label = "Mom", phoneNumber = "+15559876543")
        val slot5 = speedDialRepo.getForDigit(5)
        assertNotNull(slot5)
        assertEquals("Mom", slot5?.contactName)
        assertEquals("+15559876543", slot5?.phoneNumber)

        speedDialRepo.clearDigit(5)
        assertEquals(null, speedDialRepo.getForDigit(5))
    }

    @Test
    fun `notification channels are registered on startup`() {
        val mgr = CallNotificationManager(context)
        mgr.ensureChannelsCreated()
        val nm = context.getSystemService(NotificationManager::class.java)
        assertNotNull(nm.getNotificationChannel(CallNotificationManager.CHANNEL_INCOMING_CALLS))
        assertNotNull(nm.getNotificationChannel(CallNotificationManager.CHANNEL_ONGOING_CALLS))
        assertNotNull(nm.getNotificationChannel(CallNotificationManager.CHANNEL_MISSED_CALLS))
    }

    @Test
    fun `oled dark mode and custom accent color build expected color schemes`() {
        val teal = androidx.compose.ui.graphics.Color(0xFF0D9488)
        val oledScheme = com.example.ui.theme.buildDarkColorScheme(accentColor = teal, oledDark = true)
        assertEquals(androidx.compose.ui.graphics.Color.Black, oledScheme.background)
        assertEquals(androidx.compose.ui.graphics.Color.Black, oledScheme.surface)

        val standardDarkScheme = com.example.ui.theme.buildDarkColorScheme(accentColor = teal, oledDark = false)
        assertEquals(com.example.ui.theme.DarkBackground, standardDarkScheme.background)

        val crimson = androidx.compose.ui.graphics.Color(0xFFE11D48)
        val lightScheme = com.example.ui.theme.buildLightColorScheme(accentColor = crimson)
        assertEquals(crimson, lightScheme.primary)
        assertTrue(com.example.ui.theme.ACCENT_COLOR_PRESETS.isNotEmpty())
    }

    @Test
    fun `fastMatchKey matches international and formatted local variants`() {
        val intl = PhoneNumberHelper.fastMatchKey("+1 (555) 123-4567")
        val local = PhoneNumberHelper.fastMatchKey("555-123-4567")
        val plain = PhoneNumberHelper.fastMatchKey("15551234567")
        assertEquals(intl, local)
        assertEquals(local, plain)
        assertEquals("", PhoneNumberHelper.fastMatchKey("   "))
    }

    @Test
    fun `typography uses standard readable sans-serif font family`() {
        assertEquals(androidx.compose.ui.text.font.FontFamily.SansSerif, com.example.ui.theme.DisplayFontFamily)
        assertEquals(androidx.compose.ui.text.font.FontFamily.SansSerif, com.example.ui.theme.BodyFontFamily)
        assertEquals(androidx.compose.ui.text.font.FontFamily.SansSerif, com.example.ui.theme.MonoFontFamily)
    }
}

