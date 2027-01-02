package io.github.seijikohara.femto.data.camp

import android.content.Context
import android.util.AtomicFile
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.common.ProcessSingleton
import io.github.seijikohara.femto.data.location.PlatformCurrentFixSource
import io.github.seijikohara.femto.data.location.isRealCoordinate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.util.UUID

internal const val MAX_CABIN_SPOTS = 256
internal const val MAX_ROAM_FAVOURITES = 500

@Serializable
internal data class CabinSpot(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val capturedAtMs: Long,
    val accuracyM: Float,
)

@Serializable
internal data class CabinSpotsReply(
    val version: Int = 1,
    val spots: List<CabinSpot> = emptyList(),
)

@Serializable
internal data class CabinSpotsAck(
    val ids: List<String>,
)

@Serializable
internal data class RoamFavourite(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
)

@Serializable
internal data class RoamFavouritesRequest(
    val version: Int = 1,
    val places: List<RoamFavourite>,
)

@Serializable
internal data class CabinSpotsState(
    val spots: List<CabinSpot> = emptyList(),
    val favourites: List<RoamFavourite> = emptyList(),
)

/** Atomic private outbox; reads never acknowledge a capture before the phone has durably imported it. */
internal class CabinSpotStore(
    file: File,
) {
    private val file = AtomicFile(file)
    private val mutableState = MutableStateFlow(read())
    val state = mutableState.asStateFlow()

    @Synchronized
    fun append(spot: CabinSpot) {
        require(spot.id == UUID.fromString(spot.id).toString())
        require(spot.name.isNotBlank() && spot.name.length <= 160)
        require(isRealCoordinate(spot.latitude, spot.longitude))
        require(spot.capturedAtMs > 0 && spot.accuracyM.isFinite() && spot.accuracyM in 0f..100f)
        val current = mutableState.value
        require(current.spots.size < MAX_CABIN_SPOTS) { "Spot queue is full; connect Roam before saving more" }
        require(current.spots.none { it.id == spot.id })
        write(current.copy(spots = current.spots + spot))
    }

    @Synchronized
    fun acknowledge(request: CabinSpotsAck) {
        require(request.ids.size <= MAX_CABIN_SPOTS)
        require(request.ids.all { it == UUID.fromString(it).toString() })
        val ids = request.ids.toSet()
        write(mutableState.value.copy(spots = mutableState.value.spots.filterNot { it.id in ids }))
    }

    @Synchronized
    fun replaceFavourites(request: RoamFavouritesRequest) {
        require(request.version == 1 && request.places.size <= MAX_ROAM_FAVOURITES)
        require(
            request.places
                .map { it.id }
                .distinct()
                .size == request.places.size,
        )
        require(
            request.places.all {
                it.id.isNotBlank() && it.id.length <= 100 && it.name.isNotBlank() && it.name.length <= 160 &&
                    isRealCoordinate(it.latitude, it.longitude)
            },
        )
        write(mutableState.value.copy(favourites = request.places))
    }

    private fun read(): CabinSpotsState =
        if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) {
            file.openRead().bufferedReader().use { LenientJson.decodeFromString<CabinSpotsState>(it.readText()) }
        } else {
            CabinSpotsState()
        }

    private fun write(next: CabinSpotsState) {
        val stream = file.startWrite()
        try {
            stream.write(LenientJson.encodeToString(next).toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
        mutableState.value = next
    }

    companion object {
        private val holder = ProcessSingleton { context ->
            CabinSpotStore(File(context.noBackupFilesDir, "cabin-spots.json"))
        }

        fun get(context: Context): CabinSpotStore = holder.get(context)
    }
}

internal suspend fun captureCurrentCabinSpot(context: Context): Int {
    val fix = PlatformCurrentFixSource(context, requireFreshGps = true).currentFixOrNull()
        ?: return R.string.cabin_spot_no_gps
    return withContext(Dispatchers.IO) {
        try {
            CabinSpotStore.get(context).append(
                CabinSpot(
                    id = UUID.randomUUID().toString(),
                    name = context.getString(R.string.cabin_spot_default_name),
                    latitude = fix.latitude,
                    longitude = fix.longitude,
                    capturedAtMs = System.currentTimeMillis(),
                    accuracyM = requireNotNull(fix.accuracyM),
                ),
            )
            R.string.cabin_spot_saved
        } catch (_: java.io.IOException) {
            R.string.cabin_spot_save_failed
        } catch (_: IllegalArgumentException) {
            R.string.cabin_spot_save_failed
        }
    }
}
