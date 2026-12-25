import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.myurrrjj.chronicle.core.util.GeocodeResult
import com.myurrrjj.chronicle.core.util.MediaLocationExtractor
import com.myurrrjj.chronicle.core.util.ReverseGeocodeHelper
import com.myurrrjj.chronicle.core.work.BackgroundTaskRegistry
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.core.work.runner.RunnerOutcome
import com.myurrrjj.chronicle.data.local.dao.LocationDao
import com.myurrrjj.chronicle.data.local.entity.MediaLocationEntity
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocationSyncRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository,
    private val locationDao: LocationDao,
    private val extractor: MediaLocationExtractor,
    private val geocoder: ReverseGeocodeHelper,
    private val gate: MlExecutionGate,
    private val registry: BackgroundTaskRegistry
) {
    suspend fun run(
        runAttemptCount: Int,
        onPromoteForeground: suspend (text: String, processed: Int, total: Int) -> Unit
    ): RunnerOutcome {
        try {
            if (!canReadLibrary()) {
                registry.finishLocation()
                return RunnerOutcome.SUCCESS
            }

            val geoGranted = canReadGeo()
            val refs = mediaRepository.getMediaRefs()
            if (refs.isEmpty()) {
                registry.finishLocation()
                return RunnerOutcome.SUCCESS
            }

            val eligible = refs.filter { geoGranted || it.isVideo }
            if (eligible.isEmpty()) {
                registry.finishLocation()
                return RunnerOutcome.SUCCESS
            }

            val indexed = locationDao.getIndexedMedia().associateBy { it.mediaId }

            val pending = eligible.filter { ref ->
                val row = indexed[ref.id]
                row == null || row.extractorVersion < EXTRACTOR_VERSION
            }

            val staleUris = eligible.filter { ref ->
                val row = indexed[ref.id]
                row != null && row.extractorVersion >= EXTRACTOR_VERSION && row.uriString != ref.uriString
            }

            val total = eligible.size
            var processed = total - pending.size
            registry.beginLocation(total = total, processed = processed)

            if (pending.size > FOREGROUND_THRESHOLD) {
                onPromoteForeground("Scanning photo locations…", processed, total)
            }

            for (batch in pending.chunked(BATCH_SIZE)) {
                currentCoroutineContext().ensureActive()
                gate.waitIfBusyForBackgroundWork()

                val entities = ArrayList<MediaLocationEntity>(batch.size)
                for (ref in batch) {
                    val coords = extractor.extract(ref.uriString, ref.isVideo)
                    entities += MediaLocationEntity(
                        mediaId = ref.id,
                        uriString = ref.uriString,
                        isVideo = ref.isVideo,
                        timestampSec = ref.dateAddedSec,
                        hasLocation = coords != null,
                        latitude = coords?.latitude,
                        longitude = coords?.longitude,
                        bucketKey = coords?.bucketKey,
                        extractorVersion = EXTRACTOR_VERSION
                    )
                }
                locationDao.upsertLocation(entities)
                processed += batch.size
                registry.reportLocation(processed, total)
            }

            for (ref in staleUris) {
                currentCoroutineContext().ensureActive()
                locationDao.updateUri(ref.id, ref.uriString)
            }

            if (canReadWholeLibrary()) {
                val live = refs.mapTo(HashSet(refs.size)) { it.id }
                val deleted = indexed.keys.filterNot { it in live }
                deleted.chunked(PRUNE_CHUNK).forEach { locationDao.deleteByIds(it) }
            }

            if (isOnline()) {
                val buckets =
                    locationDao.getUncachedBucketKeys(System.currentTimeMillis() - PLACE_TTL_MS)
                        .take(MAX_GEOCODES_PER_RUN)
                for (bucketKey in buckets) {
                    currentCoroutineContext().ensureActive()
                    gate.waitIfBusyForBackgroundWork()
                    val sample = locationDao.getSamplePointForBucket(bucketKey) ?: continue
                    when (val result =
                        geocoder.resolveBucket(bucketKey, sample.latitude, sample.longitude)) {
                        is GeocodeResult.Success -> locationDao.upsertPlace(result.place)
                        GeocodeResult.OfflineOrUnavailable -> break
                        GeocodeResult.NotFound -> Unit
                    }
                    delay(GEOCODE_SPACING_MS)
                }
            }

            registry.finishLocation()
            return RunnerOutcome.SUCCESS

        } catch (e: CancellationException) {
            registry.finishLocation()
            throw e
        } catch (e: SecurityException) {
            registry.failLocation("Location access was revoked.")
            return RunnerOutcome.FAILURE
        } catch (e: Exception) {
            Log.e(TAG, "Location indexing failed", e)
            return if (runAttemptCount < MAX_ATTEMPTS - 1) {
                RunnerOutcome.RETRY
            } else {
                registry.failLocation(e.message ?: "Location indexing stopped unexpectedly")
                RunnerOutcome.FAILURE
            }
        }
    }

    private fun canReadLibrary(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(
            context,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun canReadGeo(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_MEDIA_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    private fun canReadWholeLibrary(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return canReadLibrary()
        val partial = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        ) == PackageManager.PERMISSION_GRANTED
        return canReadLibrary() && !partial
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_VALIDATED
        )
    }

    companion object {
        private const val TAG = "LocationSyncRunner"
        const val EXTRACTOR_VERSION = 3
        private const val FOREGROUND_THRESHOLD = 200
        private const val BATCH_SIZE = 100
        private const val PRUNE_CHUNK = 900
        private const val MAX_GEOCODES_PER_RUN = 25
        private const val GEOCODE_SPACING_MS = 250L
        private const val MAX_ATTEMPTS = 3
        private const val PLACE_TTL_MS = 90L * 24L * 60L * 60L * 1000L
    }
}