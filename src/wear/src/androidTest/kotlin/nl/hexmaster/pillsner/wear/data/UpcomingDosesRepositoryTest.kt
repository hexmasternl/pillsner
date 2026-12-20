package nl.hexmaster.pillsner.wear.data

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import nl.hexmaster.pillsner.shared.wear.SyncedDose
import nl.hexmaster.pillsner.shared.wear.SyncedDoses
import nl.hexmaster.pillsner.shared.wear.WearSyncContract
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the real Data Layer: an item written on this device is what the repository reads back.
 * The phone half of the sync is not involved — what is under test is that the watch reads the
 * contract path and decodes what it finds there, both when the screen opens and while it is open.
 */
@RunWith(AndroidJUnit4::class)
class UpcomingDosesRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dataClient = Wearable.getDataClient(context)
    private val repository = UpcomingDosesRepository(dataClient)

    private val contractUri: Uri = Uri.Builder()
        .scheme(PutDataRequest.WEAR_URI_SCHEME)
        .path(WearSyncContract.PATH)
        .build()

    /**
     * The Wearable API is only present on a Wear OS device, or on a phone paired through the Wear
     * companion app. Everywhere else these two tests have nothing to talk to, and a skip says that
     * honestly rather than a pass that proved nothing.
     */
    @Before
    fun requireTheWearableApi() = runBlocking {
        val available = runCatching { dataClient.getDataItems(contractUri).await().release() }.isSuccess
        assumeTrue("The Wearable API needs a Wear OS device or a paired phone", available)
    }

    @After
    fun removeTheItem() = runBlocking {
        runCatching { dataClient.deleteDataItems(contractUri).await() }
        Unit
    }

    private suspend fun publish(vararg names: String) {
        val payload = SyncedDoses(
            languageTag = "en",
            publishedAtEpochMillis = System.currentTimeMillis(),
            doses = names.mapIndexed { index, name ->
                SyncedDose(index.toLong(), name, "400 mg", System.currentTimeMillis())
            },
        )
        val request = PutDataMapRequest.create(WearSyncContract.PATH)
            .apply { dataMap.putString(WearSyncContract.KEY_JSON, SyncedDoses.encode(payload)) }
            .asPutDataRequest()
            .setUrgent()
        dataClient.putDataItem(request).await()
    }

    @Test
    fun theStoredListIsThereWhenTheScreenOpens() = runBlocking {
        publish("Ibuprofen", "Metformin")

        val payload = withTimeout(TIMEOUT_MILLIS) {
            repository.observe().first { it?.doses?.size == 2 }
        }

        assertEquals(listOf("Ibuprofen", "Metformin"), payload?.doses?.map { it.medicationName })
    }

    @Test
    fun aNewListArrivesWhileTheScreenIsOpen() = runBlocking {
        assumeTrue(
            "This device's Data Layer doesn't deliver its own changes to listeners (issue #105)",
            localChangesAreDelivered(),
        )
        publish("Ibuprofen")

        val payload = withTimeout(UPDATE_TIMEOUT_MILLIS) {
            coroutineScope {
                var phone: Job? = null
                val arrived = repository.observe()
                    // The first value means the listener is attached, so this is the update path
                    // and not the first read. No fixed delay: a freshly booted watch can take longer.
                    .onEach { if (phone == null && it.isOnly("Ibuprofen")) phone = launch { keepPublishing("Metformin") } }
                    .first { it.isOnly("Metformin") }
                phone?.cancel()
                arrived
            }
        }

        assertEquals(listOf("Metformin"), payload?.doses?.map { it.medicationName })
    }

    /**
     * Publishes the list again until the test stops it, each time with a new timestamp so it is a
     * change. A fresh emulator's Play services still updates its own modules in the first minutes,
     * and a change made while the Wearable service restarts is never delivered; the next one is.
     */
    private suspend fun keepPublishing(name: String) {
        while (true) {
            publish(name)
            delay(REPUBLISH_MILLIS)
        }
    }

    /**
     * Whether a change this device writes reaches a listener on this device at all, asked with an
     * unfiltered listener on a path of its own, so the repository's URI filter plays no part.
     *
     * The update test above can only prove something where the answer is yes. On the Wear OS API 37
     * image CI runs (`watchApi37`), Play services never delivers a node's own changes, not even to an
     * unfiltered listener, while the same code receives them within milliseconds on the API 36 image.
     * There the update test would wait out its timeout on every run and say nothing about the app.
     */
    private suspend fun localChangesAreDelivered(): Boolean {
        val delivered = CompletableDeferred<Unit>()
        val listener = DataClient.OnDataChangedListener { events ->
            if (events.any { it.dataItem.uri.path == PROBE_PATH }) delivered.complete(Unit)
            events.release()
        }
        dataClient.addListener(listener).await()
        return try {
            val request = PutDataMapRequest.create(PROBE_PATH)
                .apply { dataMap.putLong(PROBE_KEY, System.nanoTime()) }
                .asPutDataRequest()
                .setUrgent()
            dataClient.putDataItem(request).await()
            withTimeoutOrNull(PROBE_TIMEOUT_MILLIS) { delivered.await() } != null
        } finally {
            dataClient.removeListener(listener).await()
            runCatching { dataClient.deleteDataItems(probeUri).await() }
        }
    }

    private val probeUri: Uri = Uri.Builder()
        .scheme(PutDataRequest.WEAR_URI_SCHEME)
        .path(PROBE_PATH)
        .build()

    private fun SyncedDoses?.isOnly(name: String) = this?.doses?.singleOrNull()?.medicationName == name

    private companion object {
        const val TIMEOUT_MILLIS = 20_000L
        const val UPDATE_TIMEOUT_MILLIS = 60_000L
        const val REPUBLISH_MILLIS = 3_000L
        const val PROBE_PATH = "/pillsner-test/delivery-probe"
        const val PROBE_KEY = "written"

        /** Where delivery works it takes milliseconds; this leaves room for a slow emulator. */
        const val PROBE_TIMEOUT_MILLIS = 15_000L
    }
}
