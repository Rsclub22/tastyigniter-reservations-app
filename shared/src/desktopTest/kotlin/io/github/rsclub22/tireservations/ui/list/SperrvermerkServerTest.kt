package io.github.rsclub22.tireservations.ui.list

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.rsclub22.tireservations.data.LokalBackend
import io.github.rsclub22.tireservations.data.ReservationRepository
import io.github.rsclub22.tireservations.data.SettingsStore
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * /api/reservations kennzeichnet Sperrvermerke nicht; die Tagesliste erkennt sie nur
 * an der Hausgroesse aus /intern/offen. Scheiterte dieser eine Abruf beim Start - der
 * Tresenrechner ist schneller oben als sein Netz -, stand der Vermerk als Buchung
 * ueber 999 Gaeste da, bis jemand von Hand aktualisierte.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SperrvermerkServerTest {

    @get:Rule
    val ordner = TemporaryFolder()

    private lateinit var server: MockWebServer
    private val bereich = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Volatile
    private var offenKaputt = true

    /** Faellt, sobald der Server den ersten Abruf abgewiesen hat - vorher darf er nicht genesen. */
    private val abgewiesen = CountDownLatch(1)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = antwort(request.requestUrl!!.encodedPath)
            }
            start()
        }
    }

    @After
    fun tearDown() {
        server.shutdown()
        bereich.cancel()
        Dispatchers.resetMain()
    }

    private fun antwort(pfad: String): MockResponse = when (pfad) {
        "/api/reservations" -> MockResponse().setBody(
            """{"data":[${vermerk(161, LocalDate.now())},${vermerk(162, LocalDate.now().plusDays(1))}],""" +
                """"meta":{"pagination":{"current_page":1,"total_pages":1}}}""",
        )
        "/api/locations", "/api/status" ->
            MockResponse().setBody("""{"data":[],"meta":{"pagination":{"current_page":1,"total_pages":1}}}""")
        "/api/intern/offen" ->
            if (offenKaputt) {
                abgewiesen.countDown()
                MockResponse().setResponseCode(503)
            } else {
                MockResponse().setBody(
                    """{"seit":0,"hoechste_id":161,"anzahl":0,"offen_gesamt":0,"hausgroesse":578,"reservierungen":[]}""",
                )
            }
        else -> MockResponse().setResponseCode(404)
    }

    private fun vermerk(id: Int, tag: LocalDate) =
        """{"type":"reservations","id":"$id","attributes":{"reservation_id":$id,"guest_num":999,""" +
            """"last_name":"Sperrvermerk","reserve_date":"$tag","reserve_time":"10:00:00"}}"""

    private fun repository(): Pair<ReservationRepository, SettingsStore> {
        val speicher = PreferenceDataStoreFactory.createWithPath(scope = bereich) {
            ordner.root.resolve("einstellungen.preferences_pb").absolutePath.toPath()
        }
        val einstellungen = SettingsStore(speicher)
        runBlocking {
            einstellungen.saveLogin(server.url("/api").toString().trimEnd('/'), "a@b.de", true, "tok", null)
        }
        val lokal = LokalBackend(ordner.root.resolve("lokal.json"))
        return ReservationRepository(einstellungen, OkHttpClient(), lokal) to einstellungen
    }

    private fun ReservationListViewModel.warte(bis: (ListState) -> Boolean): ListState =
        runBlocking { withTimeout(5_000) { state.first(bis) } }

    /** Gestartet, waehrend /intern/offen noch nicht antwortet. */
    private fun startOhneHausgroesse(repo: ReservationRepository, einst: SettingsStore): ReservationListViewModel {
        val vm = ReservationListViewModel(repo, einst)
        val s = vm.warte { !it.loading && it.reservations.isNotEmpty() }
        assertFalse(s.istVermerk(s.reservations.single()))
        assertTrue(abgewiesen.await(5, TimeUnit.SECONDS))
        return vm
    }

    @Test
    fun `nach gescheitertem Start holt der Tageswechsel die Hausgroesse nach`() {
        val (repo, einst) = repository()
        val vm = startOhneHausgroesse(repo, einst)

        offenKaputt = false
        vm.shiftDate(1)

        assertEquals(0, vm.warte { s -> s.reservations.any(s::istVermerk) }.anzahl)
    }

    @Test
    fun `der Blick des Wachdienstes genuegt der offenen Liste`() {
        val (repo, einst) = repository()
        val vm = startOhneHausgroesse(repo, einst)

        offenKaputt = false
        runBlocking { repo.internOffen(161) }

        assertEquals(0, vm.warte { s -> s.reservations.any(s::istVermerk) }.anzahl)
    }
}
