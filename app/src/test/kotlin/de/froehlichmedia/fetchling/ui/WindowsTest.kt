// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.ui

import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import de.froehlichmedia.downloadbridge.IDownloadBridge
import de.froehlichmedia.fetchling.R
import de.froehlichmedia.fetchling.bridge.Client
import de.froehlichmedia.fetchling.bridge.History
import de.froehlichmedia.fetchling.bridge.Settings
import de.froehlichmedia.fetchling.bridge.TestBridge
import de.froehlichmedia.fetchling.bridge.TestCallback
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
class WindowsTest
{
    @get:Rule
    val test = TestBridge()
    
    private val callback = TestCallback()
    private val settings by lazy { Settings(test.context) }
    private val client by lazy { Client.of(test.context.packageManager, 10001)!! }
    
    @Before
    fun install() = test.install(10001, "a.client", "Client")
    
    private fun ask(path: String = "/file.zip"): ActivityController<ConfirmActivity>
    {
        test.fetch(10001, callback, path)
        val intent = ConfirmActivity.intent(test.context, test.waiting().id)
        return Robolectric.buildActivity(ConfirmActivity::class.java, intent).setup()
    }
    
    private fun ActivityController<ConfirmActivity>.text(id: Int) = get().findViewById<TextView>(id).text.toString()
    
    private fun ActivityController<ConfirmActivity>.press(id: Int) = get().findViewById<Button>(id).performClick()
    
    @Test
    fun showsWhoWantsWhatFromWhere()
    {
        val window = ask()
        assertEquals("Client", window.text(R.id.confirm_app))
        assertEquals("a.client", window.text(R.id.confirm_package))
        assertEquals("file.zip", window.text(R.id.confirm_file))
        assertEquals("localhost:${test.server.port}", window.text(R.id.confirm_host))
    }
    
    @Test
    fun pointsOutAdditionalInformationInTheAddress()
    {
        assertEquals(View.GONE, ask().get().findViewById<View>(R.id.confirm_extra).visibility)
        test.waiting().cancel()
        assertEquals(View.VISIBLE, ask("/file.zip?secret=words").get().findViewById<View>(R.id.confirm_extra).visibility)
    }
    
    @Test
    fun unfoldsTheWholeAddressAsItIsSent()
    {
        val long = "/log/" + "word/".repeat(380) + "\u202efile.zip?secret=w\u00f6rter"
        val window = ask(long)
        val address = window.get().findViewById<View>(R.id.confirm_address)
        assertEquals(View.GONE, address.visibility)
        window.press(R.id.confirm_address_toggle)
        assertEquals(View.VISIBLE, address.visibility)
        val text = window.text(R.id.confirm_address)
        assertEquals(test.waiting().url.toString(), text)
        assertTrue(text.endsWith("/%E2%80%AEfile.zip?secret=w%C3%B6rter"))
        assertTrue(text.all { it in '!'..'~' })
        window.press(R.id.confirm_address_toggle)
        assertEquals(View.GONE, address.visibility)
    }
    
    @Test
    fun leavesOutTheUnknownSizeOfOldEntries()
    {
        History(test.context).add(History.Entry(0, "Client", "file", "host.example", IDownloadBridge.STATUS_OK, -1))
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val text = main.findViewById<LinearLayout>(R.id.main_history).getChildAt(0).findViewById<TextView>(R.id.row_subtitle).text
        assertFalse("-1" in text)
        assertFalse(text.trim().endsWith(","))
    }
    
    @Test
    fun allowsOnce()
    {
        test.server.enqueue(MockResponse().setBody("a"))
        val window = ask()
        window.press(R.id.confirm_once)
        window.pause().stop()
        assertEquals(IDownloadBridge.STATUS_OK, callback.await())
        assertFalse(settings.isAllowed(client))
    }
    
    @Test
    fun allowsAlwaysAndRevokes()
    {
        test.server.enqueue(MockResponse().setBody("a"))
        ask().press(R.id.confirm_always)
        assertEquals(IDownloadBridge.STATUS_OK, callback.await())
        assertTrue(settings.isAllowed(client))
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val list = main.findViewById<LinearLayout>(R.id.main_permissions)
        assertEquals("Client", list.getChildAt(0).findViewById<TextView>(R.id.row_title).text)
        list.getChildAt(0).findViewById<Button>(R.id.row_action).performClick()
        assertEquals(0, list.childCount)
        assertEquals(View.VISIBLE, main.findViewById<View>(R.id.main_permissions_empty).visibility)
        assertFalse(settings.isAllowed(client))
    }
    
    @Test
    fun showsTheHistory()
    {
        val history = History(test.context)
        repeat(7) { history.add(History.Entry(0, "Client", "file$it", "host.example", IDownloadBridge.STATUS_OK, 1000)) }
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val list = main.findViewById<LinearLayout>(R.id.main_history)
        assertEquals(5, list.childCount)
        assertEquals("file6", list.getChildAt(0).findViewById<TextView>(R.id.row_title).text)
        main.findViewById<Button>(R.id.main_history_all).performClick()
        assertEquals(7, list.childCount)
        assertEquals(View.GONE, main.findViewById<View>(R.id.main_intro).visibility)
    }
    
    @Test
    fun switchingTheHistoryOffDeletesIt()
    {
        val history = History(test.context)
        history.add(History.Entry(0, "Client", "file", "host.example", IDownloadBridge.STATUS_OK, 1000))
        val options = Robolectric.buildActivity(OptionsActivity::class.java).setup().get()
        options.findViewById<View>(R.id.options_history).performClick()
        assertFalse(history.enabled)
        assertEquals(emptyList<History.Entry>(), history.entries())
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals(View.GONE, main.findViewById<View>(R.id.main_history_card).visibility)
    }
    
    @Test
    fun declines()
    {
        ask().press(R.id.confirm_decline)
        assertEquals(IDownloadBridge.STATUS_DECLINED, callback.await())
    }
    
    @Test
    fun leavingWithoutAnAnswerMeansNo()
    {
        ask().pause().stop()
        assertEquals(IDownloadBridge.STATUS_DECLINED, callback.await())
    }
    
    @Test
    fun turningTheScreenKeepsTheQuestion()
    {
        ask().recreate()
        assertEquals(emptyList<Int>(), callback.statuses)
    }
    
    @Test
    fun closesWhenTheClientCancels()
    {
        val window = ask()
        test.waiting().cancel()
        test.idle()
        assertTrue(window.get().isFinishing)
        assertEquals(IDownloadBridge.STATUS_CANCELLED, callback.await())
    }
}
