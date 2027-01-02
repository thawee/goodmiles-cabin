package io.github.seijikohara.femto.data.camp

import io.github.seijikohara.femto.testfixtures.CABIN_SPOT_ID
import io.github.seijikohara.femto.testfixtures.cabinSpot
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
class CabinSpotStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val file: File get() = File(temporaryFolder.root, "spots.json")

    @Test
    fun `pending capture survives restart and repeated reads`() {
        val store = CabinSpotStore(file)
        store.append(cabinSpot())
        assertEquals(listOf(cabinSpot()), store.state.value.spots)
        assertEquals(listOf(cabinSpot()), CabinSpotStore(file).state.value.spots)
    }

    @Test
    fun `acknowledgement removes only named captures and is idempotent`() {
        val store = CabinSpotStore(file)
        store.append(cabinSpot())
        store.append(cabinSpot(OTHER_ID))
        repeat(2) { store.acknowledge(CabinSpotsAck(listOf(CABIN_SPOT_ID))) }
        assertEquals(listOf(cabinSpot(OTHER_ID)), CabinSpotStore(file).state.value.spots)
    }

    @Test
    fun `full queue refuses new capture without dropping old captures`() {
        val store = CabinSpotStore(file)
        repeat(MAX_CABIN_SPOTS) { index ->
            store.append(cabinSpot("00000000-0000-0000-0000-${index.toString().padStart(12, '0')}"))
        }
        assertFailsWith<IllegalArgumentException> { store.append(cabinSpot()) }
        assertEquals(
            MAX_CABIN_SPOTS,
            CabinSpotStore(file)
                .state.value.spots.size,
        )
    }

    @Test
    fun `favourites survive restart and empty sync revokes favourites`() {
        val store = CabinSpotStore(file)
        val places = listOf(RoamFavourite("roam-1", "River", 18.8, 99.0))
        store.replaceFavourites(RoamFavouritesRequest(places = places))
        assertEquals(places, CabinSpotStore(file).state.value.favourites)
        store.replaceFavourites(RoamFavouritesRequest(places = emptyList()))
        assertEquals(emptyList(), CabinSpotStore(file).state.value.favourites)
    }

    @Test
    fun `invalid favourites cannot replace the current cache`() {
        val store = CabinSpotStore(file)
        val places = listOf(RoamFavourite("roam-1", "River", 18.8, 99.0))
        store.replaceFavourites(RoamFavouritesRequest(places = places))
        listOf(
            RoamFavouritesRequest(version = 2, places = emptyList()),
            RoamFavouritesRequest(places = listOf(places.single().copy(latitude = 91.0))),
            RoamFavouritesRequest(places = places + places),
            RoamFavouritesRequest(places = listOf(places.single().copy(id = "x".repeat(101)))),
            RoamFavouritesRequest(places = listOf(places.single().copy(name = "x".repeat(161)))),
        ).forEach { request ->
            assertFailsWith<IllegalArgumentException> { store.replaceFavourites(request) }
            assertEquals(places, store.state.value.favourites)
        }
    }

    @Test
    fun `invalid acknowledgement leaves captures intact`() {
        val store = CabinSpotStore(file)
        store.append(cabinSpot())
        assertFailsWith<IllegalArgumentException> { store.acknowledge(CabinSpotsAck(listOf("wrong"))) }
        assertEquals(listOf(cabinSpot()), store.state.value.spots)
    }

    companion object {
        private const val OTHER_ID = "12345678-0000-0000-0000-000000000002"
    }
}
