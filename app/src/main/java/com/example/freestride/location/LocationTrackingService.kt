package com.example.freestride.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.example.freestride.FreeStrideApp
import com.example.freestride.MainActivity
import com.example.freestride.R
import com.example.freestride.data.model.LiveTrackingState
import com.example.freestride.data.model.RecordedPoint
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.util.AudioCueManager
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.RouteNavigator
import com.example.freestride.util.RoutePlanning
import com.example.freestride.util.WorkoutMetricsCalculator
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LocationTrackingService : LifecycleService(), SensorEventListener {

    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var stateHolder: TrackingStateHolder
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioCueManager: AudioCueManager
    private var sensorManager: SensorManager? = null
    private var barometerSensor: Sensor? = null

    private val skiLiftDetector = SkiLiftDetector()
    private val autoPauseController = AutoPauseController()
    private val routeNavigator = RouteNavigator()

    private var timerJob: Job? = null
    private var locationProcessorJob: Job? = null
    private val locationChannel = Channel<Location>(
        capacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private var locationUpdatesActive = false
    private var lowPowerMode = false
    @Volatile private var useMiles = false
    @Volatile private var autoPauseEnabled = true
    @Volatile private var audioCuesEnabled = false
    @Volatile private var latestBarometerAltitude: Double? = null

    private var accumulatedElapsedMillis = 0L
    private var activeSegmentStartRealtime = 0L
    private var lastAcceptedLocation: Location? = null
    private val elevationTracker = ElevationTracker()
    private var minElevationSeen: Double? = null
    private var maxElevationSeen: Double? = null
    private val recentSpeedSamples = ArrayDeque<Double>(MAX_SPEED_SAMPLE_WINDOW)
    private var trackPointLog = TrackPointLog()
    private val paceWindow = ArrayDeque<Pair<Long, Double>>()
    private var cumulativeDistanceMeters = 0.0
    private var runningMaxFilteredSpeedMps = 0.0

    // False in a fresh service instance: the workout then lives only in the state holder
    private var sessionLoaded = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            for (location in result.locations) {
                locationChannel.trySend(location)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as FreeStrideApp
        stateHolder = app.container.trackingStateHolder
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        audioCueManager = AudioCueManager(this).also { it.initialize() }
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        barometerSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE)
        createNotificationChannel()

        lifecycleScope.launch {
            app.container.userPreferencesRepository.preferences.collect { prefs ->
                useMiles = prefs.useMiles
                val wasAutoPauseEnabled = autoPauseEnabled
                autoPauseEnabled = prefs.autoPauseEnabled
                audioCuesEnabled = prefs.audioCuesEnabled
                if (wasAutoPauseEnabled && !prefs.autoPauseEnabled) {
                    val state = stateHolder.state.value
                    if (state.status == TrackingStatus.AUTO_PAUSED && !state.manualPauseOverride) {
                        if (autoPauseController.onAutoPauseDisabled() == AutoPauseTransition.AUTO_RESUME) {
                            resumeTracking()
                        }
                    } else {
                        autoPauseController.onAutoPauseDisabled()
                    }
                }
            }
        }

        locationProcessorJob = lifecycleScope.launch(Dispatchers.Default) {
            for (location in locationChannel) {
                runCatching {
                    val resolvedMsl = MslAltitudeResolver.resolveMslAltitudeMeters(
                        context = this@LocationTrackingService,
                        location = location,
                        barometerFallback = latestBarometerAltitude
                    )
                    handleLocationUpdate(location, resolvedMsl)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val currentStatus = stateHolder.state.value.status
        when (intent?.action) {
            ACTION_START -> {
                if (currentStatus == TrackingStatus.IDLE) {
                    val sportName = intent.getStringExtra(EXTRA_SPORT_TYPE)
                    val sport = sportName?.let { SportType.fromString(it) } ?: stateHolder.state.value.sportType
                    startTracking(sport)
                } else if (!sessionLoaded) {
                    stopWithoutTracking()
                }
            }
            ACTION_PAUSE -> {
                if (currentStatus == TrackingStatus.IDLE) {
                    stopSelf()
                } else {
                    pauseTracking(manual = true)
                }
            }
            ACTION_RESUME -> {
                if (currentStatus == TrackingStatus.IDLE) {
                    stopWithoutTracking()
                } else {
                    resumeTracking()
                }
            }
            ACTION_STOP -> {
                if (currentStatus == TrackingStatus.IDLE) {
                    stopSelf()
                } else {
                    stopForReview()
                }
            }
            ACTION_DISCARD -> discardAndStop()
            ACTION_SET_SPORT -> {
                val sportName = intent.getStringExtra(EXTRA_SPORT_TYPE)
                if (sportName != null) {
                    val sport = SportType.fromString(sportName)
                    if (currentStatus == TrackingStatus.IDLE) {
                        stateHolder.update { it.copy(sportType = sport) }
                        stopSelf()
                    } else {
                        skiLiftDetector.reset(stateHolder.state.value.runsCount)
                        recentSpeedSamples.clear()
                        paceWindow.clear()
                        runningMaxFilteredSpeedMps = 0.0
                        autoPauseController.reconcileStatus(currentStatus, stateHolder.state.value.manualPauseOverride)
                        stateHolder.update { it.copy(sportType = sport) }
                        if (currentStatus == TrackingStatus.ON_LIFT) resumeTracking()
                        updateNotification()
                    }
                } else if (currentStatus == TrackingStatus.IDLE) {
                    stopSelf()
                }
            }
            else -> {
                if (currentStatus == TrackingStatus.IDLE) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_PRESSURE) {
            val pressureHpa = event.values.firstOrNull() ?: return
            val alt = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, pressureHpa).toDouble()
            latestBarometerAltitude = if (latestBarometerAltitude == null) alt else (latestBarometerAltitude!! * 0.8 + alt * 0.2)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun hasLocationPermission(): Boolean = hasLocationPermission(this)

    /** startForegroundService() must be answered with startForeground(), even with nothing to track. */
    private fun stopWithoutTracking() {
        runCatching { startForegroundWithType() }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startTracking(sport: SportType) {
        if (!hasLocationPermission()) {
            stopSelf()
            return
        }

        accumulatedElapsedMillis = 0L
        activeSegmentStartRealtime = SystemClock.elapsedRealtime()
        lastAcceptedLocation = null
        elevationTracker.reset()
        minElevationSeen = null
        maxElevationSeen = null
        recentSpeedSamples.clear()
        trackPointLog = TrackPointLog()
        paceWindow.clear()
        cumulativeDistanceMeters = 0.0
        runningMaxFilteredSpeedMps = 0.0
        skiLiftDetector.reset()
        autoPauseController.reset()
        routeNavigator.reset()
        latestBarometerAltitude = null
        sessionLoaded = true

        val now = System.currentTimeMillis()
        stateHolder.update {
            it.copy(
                status = TrackingStatus.RECORDING,
                sportType = sport,
                elapsedMillis = 0L,
                movingMillis = 0L,
                distanceMeters = 0.0,
                elevationGainMeters = 0.0,
                elevationLossMeters = 0.0,
                minElevationMeters = 0.0,
                maxElevationMeters = 0.0,
                maxSpeedMps = 0.0,
                runsCount = 0,
                downhillDistanceMeters = 0.0,
                downhillDurationMillis = 0L,
                verticalDropMeters = 0.0,
                maxDownhillSpeedMps = 0.0,
                currentPaceSecondsPerKm = 0.0,
                avgPaceSecondsPerKm = 0.0,
                trackPoints = emptyList(),
                startTimeMillis = now,
                manualPauseOverride = false,
                offCourseMeters = null,
                isOffCourse = false
            )
        }

        lifecycleScope.launch {
            val prefs = (application as FreeStrideApp).container.userPreferencesRepository.preferences.first()
            useMiles = prefs.useMiles
            autoPauseEnabled = prefs.autoPauseEnabled
            audioCuesEnabled = prefs.audioCuesEnabled
        }

        startBarometer()
        startForegroundWithType()
        startLocationUpdates(lowPower = false)
        startTimerLoop()
    }

    private fun startBarometer() {
        barometerSensor?.let {
            runCatching { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        }
    }

    /** Finishing stops the service; resuming from the save sheet must continue the same workout. */
    private fun restoreSession(state: LiveTrackingState) {
        accumulatedElapsedMillis = state.elapsedMillis
        trackPointLog = TrackPointLog(state.trackPoints)
        cumulativeDistanceMeters = state.distanceMeters
        runningMaxFilteredSpeedMps = state.maxSpeedMps
        val hasAltitude = state.trackPoints.any { it.altitude.isFinite() }
        minElevationSeen = state.minElevationMeters.takeIf { hasAltitude }
        maxElevationSeen = state.maxElevationMeters.takeIf { hasAltitude }
        elevationTracker.reset()
        skiLiftDetector.reset(state.runsCount)
        startBarometer()
        sessionLoaded = true
    }

    private fun pauseTracking(manual: Boolean) {
        val current = stateHolder.state.value
        if (current.status == TrackingStatus.IDLE || current.status == TrackingStatus.PAUSED) return

        if (current.status == TrackingStatus.RECORDING) {
            accumulatedElapsedMillis += SystemClock.elapsedRealtime() - activeSegmentStartRealtime
        }
        stopTimerLoop()
        if (manual) {
            autoPauseController.onManualPause()
            stopLocationUpdates()
            lastAcceptedLocation = null
        } else {
            startLocationUpdates(lowPower = true)
        }

        stateHolder.update {
            it.copy(
                status = if (manual) TrackingStatus.PAUSED else TrackingStatus.AUTO_PAUSED,
                elapsedMillis = accumulatedElapsedMillis,
                currentPaceSecondsPerKm = 0.0,
                manualPauseOverride = manual
            )
        }
        updateNotification()
    }

    private fun resumeTracking() {
        val current = stateHolder.state.value
        if (current.status == TrackingStatus.IDLE || current.status == TrackingStatus.RECORDING) return
        if (!hasLocationPermission()) return
        if (!sessionLoaded) restoreSession(current)

        // Pausing on a lift and resuming before the top continues the lift, not a downhill run
        val onLift = current.sportType.isWinterSport && skiLiftDetector.isOnLift
        autoPauseController.onManualResume()
        activeSegmentStartRealtime = SystemClock.elapsedRealtime()
        stateHolder.update {
            it.copy(
                status = if (onLift) TrackingStatus.ON_LIFT else TrackingStatus.RECORDING,
                manualPauseOverride = false
            )
        }
        startForegroundWithType()
        startLocationUpdates(lowPower = onLift)
        if (!onLift) startTimerLoop()
        updateNotification()
    }

    private fun stopForReview() {
        val wasRecording = stateHolder.state.value.status == TrackingStatus.RECORDING
        if (wasRecording) {
            accumulatedElapsedMillis += SystemClock.elapsedRealtime() - activeSegmentStartRealtime
        }
        stopTimerLoop()
        stopLocationUpdates()
        runCatching { sensorManager?.unregisterListener(this) }
        lastAcceptedLocation = null
        sessionLoaded = false

        stateHolder.update {
            it.copy(
                status = TrackingStatus.PAUSED,
                elapsedMillis = if (wasRecording) accumulatedElapsedMillis else it.elapsedMillis,
                currentPaceSecondsPerKm = 0.0
            )
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun discardAndStop() {
        stopTimerLoop()
        stopLocationUpdates()
        runCatching { sensorManager?.unregisterListener(this) }
        accumulatedElapsedMillis = 0L
        lastAcceptedLocation = null
        elevationTracker.reset()
        minElevationSeen = null
        maxElevationSeen = null
        recentSpeedSamples.clear()
        trackPointLog = TrackPointLog()
        paceWindow.clear()
        cumulativeDistanceMeters = 0.0
        runningMaxFilteredSpeedMps = 0.0
        skiLiftDetector.reset()
        autoPauseController.reset()
        routeNavigator.reset()
        sessionLoaded = false
        stateHolder.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundWithType() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates(lowPower: Boolean) {
        if (!hasLocationPermission()) return
        if (locationUpdatesActive && lowPowerMode == lowPower) return
        if (locationUpdatesActive) {
            runCatching { fusedClient.removeLocationUpdates(locationCallback) }
            locationUpdatesActive = false
        }
        lowPowerMode = lowPower
        val request = if (lowPower) {
            // Saves power by asking less often. Balanced priority has ~100 m accuracy, which
            // MAX_ACCURACY_METERS rejects, so a lift or auto-pause would never end.
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 7000L)
                .setMinUpdateIntervalMillis(4000L)
                .build()
        } else {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
                .setMinUpdateIntervalMillis(1000L)
                .setMinUpdateDistanceMeters(2f)
                .build()
        }
        runCatching {
            fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
            locationUpdatesActive = true
        }
    }

    private fun stopLocationUpdates() {
        if (!locationUpdatesActive) return
        runCatching { fusedClient.removeLocationUpdates(locationCallback) }
        locationUpdatesActive = false
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = lifecycleScope.launch {
            while (isActive) {
                val elapsed = accumulatedElapsedMillis + (SystemClock.elapsedRealtime() - activeSegmentStartRealtime)
                stateHolder.update { current ->
                    val avgPace = if (current.distanceMeters >= 10.0) {
                        (elapsed / 1000.0) / (current.distanceMeters / 1000.0)
                    } else 0.0
                    current.copy(elapsedMillis = elapsed, avgPaceSecondsPerKm = avgPace)
                }
                if (stateHolder.state.value.status != TrackingStatus.IDLE) {
                    updateNotification()
                }
                delay(1000L)
            }
        }
    }

    private fun stopTimerLoop() {
        timerJob?.cancel()
        timerJob = null
    }

    /** Applies a GPS-driven change unless the user paused, finished or discarded in the meantime. */
    private fun updateWhileTracking(transform: (LiveTrackingState) -> LiveTrackingState) {
        stateHolder.update {
            if (it.status == TrackingStatus.IDLE || it.status == TrackingStatus.PAUSED) it else transform(it)
        }
    }

    private suspend fun handleLocationUpdate(location: Location, resolvedMslAltitude: Double?) {
        var current = stateHolder.state.value
        if (current.status == TrackingStatus.IDLE || current.status == TrackingStatus.PAUSED) return
        if (!location.hasAccuracy() || location.accuracy > MAX_ACCURACY_METERS) {
            updateWhileTracking { it.copy(lastAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null) }
            return
        }

        val sampleTime = if (location.time > 0L) location.time else System.currentTimeMillis()
        val monotonicMillis = if (location.elapsedRealtimeNanos > 0L) {
            location.elapsedRealtimeNanos / 1_000_000L
        } else {
            SystemClock.elapsedRealtime()
        }
        val resolvedAltitude: Double? = (resolvedMslAltitude ?: latestBarometerAltitude)?.takeIf { it.isFinite() }
        val hasValidAltitude = resolvedAltitude != null

        val prev = lastAcceptedLocation
        val deltaMeters = if (prev != null) prev.distanceTo(location).toDouble() else 0.0
        val dtFromPrevMillis = if (prev != null) (sampleTime - prev.time) else 0L
        val computedSpeedMps = resolveEffectiveSpeedMps(
            reportedSpeedMps = if (location.hasSpeed()) location.speed else null,
            deltaMeters = deltaMeters,
            dtMillis = dtFromPrevMillis,
            sportType = current.sportType
        )

        // Auto-Pause / Auto-Resume (never overrides manual pause)
        if (current.status == TrackingStatus.AUTO_PAUSED && !current.manualPauseOverride) {
            val transition = autoPauseController.onSpeedSample(computedSpeedMps, current.sportType, autoPauseEnabled)
            if (transition == AutoPauseTransition.AUTO_RESUME) {
                withContext(Dispatchers.Main) { autoResume() }
                current = stateHolder.state.value
                // Fall through so the resuming location point is recorded normally.
            } else {
                lastAcceptedLocation = location
                updateWhileTracking {
                    it.copy(
                        lastAccuracyMeters = location.accuracy,
                        currentLatitude = location.latitude,
                        currentLongitude = location.longitude,
                        currentAltitudeMeters = resolvedAltitude ?: it.currentAltitudeMeters
                    )
                }
                return
            }
        }

        if (!current.manualPauseOverride && current.status != TrackingStatus.ON_LIFT) {
            when (autoPauseController.onSpeedSample(computedSpeedMps, current.sportType, autoPauseEnabled)) {
                AutoPauseTransition.AUTO_PAUSE -> {
                    withContext(Dispatchers.Main) { pauseTracking(manual = false) }
                    lastAcceptedLocation = location
                    return
                }
                AutoPauseTransition.AUTO_RESUME -> {
                    withContext(Dispatchers.Main) { autoResume() }
                    current = stateHolder.state.value
                }
                AutoPauseTransition.NONE -> Unit
            }
        }

        // Ski / Snowboard lift detection
        var isOnLiftNow = current.status == TrackingStatus.ON_LIFT
        if (current.sportType.isWinterSport && !current.manualPauseOverride && hasValidAltitude) {
            val derivedBearing = when {
                location.hasBearing() -> location.bearing
                prev != null && deltaMeters >= 2.0 -> ((prev.bearingTo(location) + 360f) % 360f)
                else -> null
            }
            val liftEvent = skiLiftDetector.onSample(
                MotionSample(
                    timestampMillis = sampleTime,
                    speedMps = computedSpeedMps,
                    altitudeMeters = resolvedAltitude!!,
                    bearingDegrees = derivedBearing,
                    monotonicMillis = monotonicMillis
                )
            )
            when (liftEvent) {
                LiftEvent.ENTERED_LIFT -> {
                    isOnLiftNow = true
                    withContext(Dispatchers.Main) {
                        if (stateHolder.state.value.status != TrackingStatus.RECORDING) return@withContext
                        accumulatedElapsedMillis += SystemClock.elapsedRealtime() - activeSegmentStartRealtime
                        stopTimerLoop()
                        startLocationUpdates(lowPower = true)
                        stateHolder.update {
                            it.copy(
                                status = TrackingStatus.ON_LIFT,
                                elapsedMillis = accumulatedElapsedMillis,
                                currentPaceSecondsPerKm = 0.0
                            )
                        }
                        updateNotification()
                    }
                }
                LiftEvent.EXITED_LIFT_NEW_RUN -> {
                    isOnLiftNow = false
                    elevationTracker.reset() // the lift's climb is not the athlete's
                    val runCount = skiLiftDetector.runsCount
                    withContext(Dispatchers.Main) {
                        if (stateHolder.state.value.status != TrackingStatus.ON_LIFT) return@withContext
                        activeSegmentStartRealtime = SystemClock.elapsedRealtime()
                        stateHolder.update { it.copy(status = TrackingStatus.RECORDING, runsCount = runCount) }
                        startLocationUpdates(lowPower = false)
                        startTimerLoop()
                    }
                    if (audioCuesEnabled) {
                        val vertText = FormatUtils.formatElevation(stateHolder.state.value.verticalDropMeters, useMiles)
                        val cue = getString(R.string.tts_ski_run_cue, runCount, vertText)
                        withContext(Dispatchers.Main) { audioCueManager.speak(cue) }
                    }
                    withContext(Dispatchers.Main) { updateNotification() }
                }
                LiftEvent.NONE -> Unit
            }
        }

        // Breadcrumb off-course navigation check (if target route loaded)
        val app = application as FreeStrideApp
        val targetRoute = RoutePlanning.joinLegs(app.container.targetBreadcrumbRoute.value)
        if (targetRoute.size >= 2) {
            val nav = routeNavigator.evaluate(location.latitude, location.longitude, targetRoute, sampleTime)
            updateWhileTracking { it.copy(offCourseMeters = nav.crossTrackMeters, isOffCourse = nav.isOffCourse) }
            if (nav.shouldAlert) vibrateGentle()
        }

        if (prev != null) {
            val dtMillis = (sampleTime - prev.time).coerceAtLeast(1L)
            if (deltaMeters > 100.0 && dtMillis < 2000L) return
            if (deltaMeters < 1.5 && !isOnLiftNow) {
                updateWhileTracking {
                    it.copy(
                        lastAccuracyMeters = location.accuracy,
                        currentLatitude = location.latitude,
                        currentLongitude = location.longitude,
                        currentAltitudeMeters = resolvedAltitude ?: it.currentAltitudeMeters
                    )
                }
                return
            }
        }

        lastAcceptedLocation = location
        val capMps = WorkoutMetricsCalculator.maxPlausibleSpeedMps(current.sportType)
        val filteredSpeed = if (computedSpeedMps.isFinite() && computedSpeedMps in 0f..capMps.toFloat()) {
            computedSpeedMps
        } else 0f

        val point = RecordedPoint(
            latitude = location.latitude,
            longitude = location.longitude,
            altitude = resolvedAltitude ?: Double.NaN, // unknown; filled in when the workout is saved
            timestampMillis = sampleTime,
            speedMps = filteredSpeed,
            accuracyMeters = location.accuracy,
            isLiftSegment = isOnLiftNow
        )
        val pointsSnapshot = trackPointLog.add(point)

        // Do NOT count lift distance/time/vertical/max-speed into ski downhill stats
        if (isOnLiftNow) {
            updateWhileTracking {
                it.copy(
                    currentLatitude = location.latitude,
                    currentLongitude = location.longitude,
                    currentAltitudeMeters = resolvedAltitude ?: it.currentAltitudeMeters,
                    lastAccuracyMeters = location.accuracy,
                    trackPoints = pointsSnapshot
                )
            }
            return
        }

        if (resolvedAltitude != null) {
            minElevationSeen = minOf(minElevationSeen ?: resolvedAltitude, resolvedAltitude)
            maxElevationSeen = maxOf(maxElevationSeen ?: resolvedAltitude, resolvedAltitude)
        }
        val elevation = elevationTracker.onSample(resolvedAltitude, deltaMeters)

        if (recentSpeedSamples.size >= MAX_SPEED_SAMPLE_WINDOW) {
            recentSpeedSamples.removeFirst()
        }
        recentSpeedSamples.addLast(filteredSpeed.toDouble())
        val windowMaxSpeed = WorkoutMetricsCalculator.calculateFilteredMaxSpeedMps(recentSpeedSamples, current.sportType)
        runningMaxFilteredSpeedMps = maxOf(runningMaxFilteredSpeedMps, windowMaxSpeed)

        val dtMillis = if (prev != null) (sampleTime - prev.time).coerceAtLeast(0L) else 0L
        val movingDelta = if (dtMillis in 1..WorkoutMetricsCalculator.MAX_MOVING_SEGMENT_GAP_MILLIS &&
            filteredSpeed >= WorkoutMetricsCalculator.DEFAULT_MIN_MOVING_SPEED_MPS
        ) dtMillis else 0L

        cumulativeDistanceMeters += deltaMeters
        paceWindow.addLast(sampleTime to cumulativeDistanceMeters)
        val cutoffTime = sampleTime - 15_000L
        while (paceWindow.size > 2 && paceWindow.first().first < cutoffTime) {
            paceWindow.removeFirst()
        }
        val currentPace = computeRollingPace(location)

        val newDistance = current.distanceMeters + deltaMeters
        val elapsed = accumulatedElapsedMillis + (SystemClock.elapsedRealtime() - activeSegmentStartRealtime)
        val avgPace = if (newDistance >= 10.0) (elapsed / 1000.0) / (newDistance / 1000.0) else 0.0
        val isWinter = current.sportType.isWinterSport
        val splitLen = if (useMiles) FormatUtils.METERS_PER_MILE else FormatUtils.METERS_PER_KM
        val completedSplits = (newDistance / splitLen).toInt()
        val pendingSplitCue: String? = if (audioCuesEnabled && completedSplits > (current.distanceMeters / splitLen).toInt()) {
            val distLabel = "$completedSplits ${FormatUtils.distanceUnit(useMiles)}"
            val paceLabel = FormatUtils.formatPace(avgPace, useMiles, false)
            getString(R.string.tts_split_cue, distLabel, paceLabel)
        } else {
            null
        }

        updateWhileTracking { state ->
            val newDownhillDist = if (isWinter) state.downhillDistanceMeters + elevation.downhillDistanceMeters else state.downhillDistanceMeters
            val newDownhillDur = if (isWinter && !isOnLiftNow) state.downhillDurationMillis + movingDelta else state.downhillDurationMillis
            val newVertDrop = if (isWinter && !isOnLiftNow) state.verticalDropMeters + elevation.lossMeters else state.verticalDropMeters
            val newMaxDownhill = if (isWinter && !isOnLiftNow) maxOf(state.maxDownhillSpeedMps, runningMaxFilteredSpeedMps) else state.maxDownhillSpeedMps
            val syncedRuns = if (isWinter) skiLiftDetector.runsCount else state.runsCount

            state.copy(
                distanceMeters = newDistance,
                elevationGainMeters = state.elevationGainMeters + elevation.gainMeters,
                elevationLossMeters = state.elevationLossMeters + elevation.lossMeters,
                minElevationMeters = minElevationSeen ?: state.minElevationMeters,
                maxElevationMeters = maxElevationSeen ?: state.maxElevationMeters,
                maxSpeedMps = maxOf(state.maxSpeedMps, runningMaxFilteredSpeedMps),
                runsCount = syncedRuns,
                downhillDistanceMeters = newDownhillDist,
                downhillDurationMillis = newDownhillDur,
                verticalDropMeters = newVertDrop,
                maxDownhillSpeedMps = newMaxDownhill,
                movingMillis = state.movingMillis + movingDelta,
                elapsedMillis = elapsed,
                avgPaceSecondsPerKm = avgPace,
                currentPaceSecondsPerKm = currentPace,
                lastAccuracyMeters = location.accuracy,
                currentLatitude = location.latitude,
                currentLongitude = location.longitude,
                currentAltitudeMeters = resolvedAltitude ?: state.currentAltitudeMeters,
                trackPoints = pointsSnapshot
            )
        }

        if (pendingSplitCue != null) {
            withContext(Dispatchers.Main) {
                audioCueManager.speak(pendingSplitCue)
            }
        }
    }

    private fun autoResume() {
        if (stateHolder.state.value.status == TrackingStatus.AUTO_PAUSED) resumeTracking()
    }

    private fun vibrateGentle() {
        runCatching {
            val effect = VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(effect)
            }
        }
    }

    private fun computeRollingPace(latest: Location): Double {
        if (paceWindow.size >= 2) {
            val first = paceWindow.first()
            val last = paceWindow.last()
            val windowDist = last.second - first.second
            val dtSec = (last.first - first.first) / 1000.0
            if (windowDist >= 10.0 && dtSec >= 3.0) {
                val speedMps = windowDist / dtSec
                if (speedMps > 0.4) return 1000.0 / speedMps
            }
        }
        return if (latest.hasSpeed() && latest.speed > 0.4f) 1000.0 / latest.speed.toDouble() else 0.0
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val state = stateHolder.state.value
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val distanceText = FormatUtils.formatDistance(state.distanceMeters, useMiles)
        val timeText = FormatUtils.formatDuration(state.elapsedMillis)
        val localizedSport = getString(sportNameRes(state.sportType))
        val statusLabel = when (state.status) {
            TrackingStatus.PAUSED -> getString(R.string.notif_status_paused)
            TrackingStatus.AUTO_PAUSED -> getString(R.string.notif_status_auto_paused)
            TrackingStatus.ON_LIFT -> getString(R.string.notif_status_on_lift)
            else -> getString(R.string.notif_status_recording, localizedSport)
        }

        val isPausedLike = state.status == TrackingStatus.PAUSED ||
            state.status == TrackingStatus.AUTO_PAUSED
        val toggleAction = if (isPausedLike) {
            val resumeIntent = Intent(this, LocationTrackingService::class.java).apply { action = ACTION_RESUME }
            val pi = PendingIntent.getForegroundService(
                this,
                1,
                resumeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            NotificationCompat.Action.Builder(android.R.drawable.ic_media_play, getString(R.string.action_resume), pi).build()
        } else {
            val pauseIntent = Intent(this, LocationTrackingService::class.java).apply { action = ACTION_PAUSE }
            val pi = PendingIntent.getService(this, 2, pauseIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            NotificationCompat.Action.Builder(android.R.drawable.ic_media_pause, getString(R.string.action_pause), pi).build()
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_freestride)
            .setContentTitle(getString(R.string.notif_format_pair, getString(R.string.app_name), statusLabel))
            .setContentText(getString(R.string.notif_format_pair, distanceText, timeText))
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(toggleAction)
            .build()
    }

    private fun updateNotification() {
        runCatching { notificationManager.notify(NOTIFICATION_ID, buildNotification()) }
    }

    override fun onDestroy() {
        stopTimerLoop()
        locationProcessorJob?.cancel()
        locationChannel.close()
        stopLocationUpdates()
        runCatching { sensorManager?.unregisterListener(this) }
        recentSpeedSamples.clear()
        paceWindow.clear()
        val status = stateHolder.state.value.status
        if (status != TrackingStatus.IDLE && status != TrackingStatus.PAUSED) {
            stateHolder.update { it.copy(status = TrackingStatus.PAUSED, currentPaceSecondsPerKm = 0.0) }
        }
        audioCueManager.shutdown()
        super.onDestroy()
    }

    private fun sportNameRes(sport: SportType): Int = when (sport) {
        SportType.RUN -> R.string.sport_run
        SportType.RIDE -> R.string.sport_ride
        SportType.WALK -> R.string.sport_walk
        SportType.HIKE -> R.string.sport_hike
        SportType.SKI -> R.string.sport_ski
        SportType.SNOWBOARD -> R.string.sport_snowboard
    }

    companion object {
        const val CHANNEL_ID = "freestride_tracking_channel"
        const val NOTIFICATION_ID = 1001
        const val MAX_ACCURACY_METERS = 20f
        const val ELEVATION_HYSTERESIS_METERS = 2.0
        private const val MAX_SPEED_SAMPLE_WINDOW = 120

        const val ACTION_START = "com.example.freestride.action.START"
        const val ACTION_PAUSE = "com.example.freestride.action.PAUSE"
        const val ACTION_RESUME = "com.example.freestride.action.RESUME"
        const val ACTION_STOP = "com.example.freestride.action.STOP"
        const val ACTION_DISCARD = "com.example.freestride.action.DISCARD"
        const val ACTION_SET_SPORT = "com.example.freestride.action.SET_SPORT"
        const val EXTRA_SPORT_TYPE = "extra_sport_type"

        private fun hasLocationPermission(context: Context): Boolean =
            listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }

        fun sendAction(context: Context, action: String, sportType: SportType? = null) {
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                this.action = action
                if (sportType != null) putExtra(EXTRA_SPORT_TYPE, sportType.name)
            }
            if ((action == ACTION_START || action == ACTION_RESUME) && hasLocationPermission(context)) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                runCatching { context.startService(intent) }
            }
        }
    }
}
