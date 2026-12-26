package com.ambient.launcher

import android.content.Context
import android.content.ContextWrapper
import com.ambient.launcher.data.LauncherStore
import com.ambient.launcher.data.WeatherLocation
import com.ambient.launcher.weather.WeatherRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList

class WeatherRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val timeZone = TimeZone.getDefault()
    private lateinit var store: LauncherStore
    private lateinit var repository: WeatherRepository

    private val riverside = WeatherLocation("Riverside", 33.95, -117.39)

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
        requests.clear()
        val context = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = folder.root
        }
        store = LauncherStore(context, scope)
        runBlocking {
            store.state.filterNotNull().first()
            store.update { it.copy(location = riverside, locationDefaultAttempted = true) }
        }
        repository = WeatherRepository(context, scope, store)
    }

    @After
    fun tearDown() {
        scope.cancel()
        TimeZone.setDefault(timeZone)
    }

    private fun awaitWeather(latitude: Double) = runBlocking {
        withTimeout(5_000) { repository.weather.first { it?.latitude == latitude } }
    }

    private fun setShowWeather(show: Boolean) = runBlocking {
        store.update { s -> s.updatePrefs { it.copy(appearance = it.appearance.copy(showWeather = show)) } }
        withTimeout(5_000) { store.state.first { it?.prefs?.appearance?.showWeather == show } }
    }

    @Test
    fun switchingToTheTimeZoneLocationLoadsItsWeatherAtOnce() {
        awaitWeather(riverside.latitude)
        runBlocking { store.update { it.copy(location = null, locationDefaultAttempted = false) } }
        assertNotNull(awaitWeather(PARIS_LATITUDE))
        assertEquals("Paris", store.state.value?.location?.name)
    }

    @Test
    fun removingTheLocationMakesNoRequests() {
        awaitWeather(riverside.latitude)
        requests.clear()
        runBlocking {
            store.update { it.copy(location = null, locationDefaultAttempted = true) }
            withTimeout(5_000) { repository.weather.first { it == null } }
            repository.refresh()
        }
        assertEquals(emptyList<String>(), requests)
    }

    @Test
    fun nothingIsRequestedWhileWeatherIsOff() {
        awaitWeather(riverside.latitude)
        setShowWeather(false)
        runBlocking { withTimeout(5_000) { repository.weather.first { it == null } } }
        requests.clear()
        runBlocking {
            repository.refresh()
            store.update { it.copy(location = null, locationDefaultAttempted = false) }
            delay(300)
            repository.refresh()
        }
        assertEquals(emptyList<String>(), requests)
        assertNull(repository.weather.value)
    }

    @Test
    fun turningWeatherBackOnLoadsItAtOnce() {
        awaitWeather(riverside.latitude)
        setShowWeather(false)
        runBlocking { withTimeout(5_000) { repository.weather.first { it == null } } }
        requests.clear()
        setShowWeather(true)
        assertNotNull(awaitWeather(riverside.latitude))
        assertTrue(requests.single().startsWith("https://api.open-meteo.com/"))
    }

    companion object {
        private const val PARIS_LATITUDE = 48.85
        private val requests = CopyOnWriteArrayList<String>()

        @BeforeClass
        @JvmStatic
        fun answerRequestsLocally() {
            URL.setURLStreamHandlerFactory { protocol ->
                if (protocol != "https") return@setURLStreamHandlerFactory null
                object : URLStreamHandler() {
                    override fun openConnection(url: URL): URLConnection = FakeConnection(url)
                }
            }
        }

        private class FakeConnection(url: URL) : HttpURLConnection(url) {
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun usingProxy() = false
            override fun getResponseCode(): Int {
                requests += url.toString()
                return 200
            }
            override fun getInputStream() = when (url.host) {
                "geocoding-api.open-meteo.com" ->
                    """{"results":[{"name":"Paris","latitude":$PARIS_LATITUDE,"longitude":2.35,"country":"France"}]}"""
                else -> """{"current":{"temperature_2m":21.0,"weather_code":0,"is_day":1}}"""
            }.byteInputStream()
        }
    }
}
