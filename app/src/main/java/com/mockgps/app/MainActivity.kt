package com.mockgps.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.ImageButton
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mockgps.app.adapter.FavoritesAdapter
import com.google.android.material.navigation.NavigationView
import android.widget.ImageView
import android.widget.TextView
import android.view.Gravity
import androidx.core.view.GravityCompat
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.mockgps.app.service.MockLocationService
import com.mockgps.app.viewmodel.MapViewModel
import com.mockgps.app.config.AppConfig
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.io.IOException
import java.util.Locale

/**
 * Main activity with full-screen map, search bar, and Start/Stop button.
 * Designed to be extremely simple for beginners.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var viewModel: MapViewModel
    private lateinit var mapView: MapView
    private lateinit var btnStartStop: MaterialButton
    private lateinit var searchInput: AutoCompleteTextView
    private lateinit var txtCoordinates: TextView
    private lateinit var txtStatus: TextView
    private lateinit var txtRealLocation: TextView
    private lateinit var btnMyLocation: ImageButton
    private lateinit var btnFavorites: ImageButton
    private lateinit var btnSaveFavorite: ImageButton
    private lateinit var statusCard: MaterialCardView
    private lateinit var bottomPanel: MaterialCardView
    private lateinit var latInput: EditText
    private lateinit var lngInput: EditText
    private lateinit var btnApplyCoords: MaterialButton
    private lateinit var manualInputCard: MaterialCardView
    private lateinit var btnToggleManual: ImageButton
    private lateinit var searchCard: MaterialCardView
    private lateinit var btnSearch: ImageView
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var favoritesRecyclerView: RecyclerView
    private lateinit var favoritesAdapter: FavoritesAdapter
    private lateinit var appConfig: AppConfig

    private lateinit var btnLogout: MaterialButton

    private var currentMarker: Marker? = null
    private var realLocationMarker: Marker? = null
    private var isManualInputVisible = false
    private var isInitialLocationSet = false
    private var searchJob: Job? = null
    private lateinit var autocompleteAdapter: ArrayAdapter<String>
    private val suggestionList = mutableListOf<String>()
    private val suggestionPoints = mutableListOf<GeoPoint>()

    // Broadcast receiver to listen for service state changes
    private val mockStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val isRunning = intent?.getBooleanExtra("is_running", false) ?: false
            val setupFailed = intent?.getBooleanExtra("setup_failed", false) ?: false

            viewModel.setMockingState(isRunning)

            if (setupFailed) {
                showMockLocationSetupDialog()
            }
        }
    }

    // Permission request launcher
    private val locationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
        if (fineGranted || coarseGranted) {
            Toast.makeText(this, "Location permission granted ✓", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Location permission is required!", Toast.LENGTH_LONG).show()
        }
    }

    private val notificationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* not critical */ }

    private lateinit var bottomSheetBehavior: BottomSheetBehavior<MaterialCardView>
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure OSMDroid — load() first, then override userAgentValue
        Configuration.getInstance().apply {
            load(this@MainActivity, getSharedPreferences("osmdroid", MODE_PRIVATE))
            userAgentValue = packageName
        }

        setContentView(R.layout.activity_main)

        viewModel = ViewModelProvider(this)[MapViewModel::class.java]
        appConfig = AppConfig(this)

        initViews()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        setupLocationCallback()
        bottomSheetBehavior = BottomSheetBehavior.from(bottomPanel)
        applyStatusBarInsets()
        setupMap()
        setupListeners()
        observeViewModel()
        requestPermissions()
    }

    private fun initViews() {
        mapView = findViewById(R.id.mapView)
        btnStartStop = findViewById(R.id.btnStartStop)
        searchInput = findViewById(R.id.searchInput)
        txtCoordinates = findViewById(R.id.txtCoordinates)
        txtStatus = findViewById(R.id.txtStatus)
        btnMyLocation = findViewById(R.id.btnMyLocation)
        btnFavorites = findViewById(R.id.btnFavorites)
        btnSaveFavorite = findViewById(R.id.btnSaveFavorite)
        statusCard = findViewById(R.id.statusCard)
        bottomPanel = findViewById(R.id.bottomPanel)
        txtRealLocation = findViewById(R.id.txtRealLocation)
        latInput = findViewById(R.id.latInput)
        lngInput = findViewById(R.id.lngInput)
        btnApplyCoords = findViewById(R.id.btnApplyCoords)
        manualInputCard = findViewById(R.id.manualInputCard)
        btnToggleManual = findViewById(R.id.btnToggleManual)
        searchCard = findViewById(R.id.searchCard)
        btnSearch = findViewById(R.id.btnSearch)
        drawerLayout = findViewById(R.id.drawerLayout)
        favoritesRecyclerView = findViewById(R.id.favoritesRecyclerView)
        btnLogout = findViewById(R.id.btnLogout)

        setupDrawerHeader()
        setupAutocomplete()
        setupFavoritesList()
    }

    private fun setupDrawerHeader() {
        val txtUserName = findViewById<TextView>(R.id.txtUserName)
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val isLoggedIn = prefs.getBoolean("is_logged_in", false)
        
        if (isLoggedIn) {
            txtUserName.text = appConfig.fullName
            btnLogout.visibility = View.VISIBLE
        } else {
            txtUserName.text = "Guest User"
            btnLogout.visibility = View.GONE
        }
    }

    private fun setupFavoritesList() {
        favoritesAdapter = FavoritesAdapter(
            favorites = emptyList(),
            onFavoriteClick = { favorite ->
                isInitialLocationSet = true
                viewModel.setSelectedLocation(favorite.latitude, favorite.longitude)
                placeMarker(favorite.latitude, favorite.longitude)
                mapView.controller.animateTo(GeoPoint(favorite.latitude, favorite.longitude))
                mapView.controller.setZoom(16.0)
                drawerLayout.closeDrawer(GravityCompat.START)
            },
            onFavoriteDelete = { favorite ->
                viewModel.removeFavorite(favorite.id)
            }
        )
        favoritesRecyclerView.layoutManager = LinearLayoutManager(this)
        favoritesRecyclerView.adapter = favoritesAdapter
    }

    private fun setupAutocomplete() {
        autocompleteAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, suggestionList)
        searchInput.setAdapter(autocompleteAdapter)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchJob?.cancel()
                val query = s?.toString()?.trim() ?: ""
                
                // Change star icon color if there's text to save
                if (query.isNotEmpty()) {
                    btnSaveFavorite.imageTintList = ColorStateList.valueOf(
                        ContextCompat.getColor(this@MainActivity, R.color.favorite_gold)
                    )
                } else {
                    btnSaveFavorite.imageTintList = ColorStateList.valueOf(
                        ContextCompat.getColor(this@MainActivity, android.R.color.white)
                    )
                }

                if (query.length > 2) {
                    searchJob = lifecycleScope.launch {
                        delay(600) // Debounce
                        fetchSuggestions(query)
                    }
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        searchInput.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
            if (position < suggestionPoints.size) {
                val point = suggestionPoints[position]
                isInitialLocationSet = true
                viewModel.setSelectedLocation(point.latitude, point.longitude)
                placeMarker(point.latitude, point.longitude)
                mapView.controller.animateTo(point)
                mapView.controller.setZoom(16.0)
                
                // Hide keyboard
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
            }
        }
    }

    private suspend fun fetchSuggestions(query: String) {
        withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(this@MainActivity, Locale.getDefault())
                val addresses = geocoder.getFromLocationName(query, 5)
                
                withContext(Dispatchers.Main) {
                    suggestionList.clear()
                    suggestionPoints.clear()
                    addresses?.forEach { addr ->
                        suggestionList.add(addr.getAddressLine(0))
                        suggestionPoints.add(GeoPoint(addr.latitude, addr.longitude))
                    }
                    autocompleteAdapter.notifyDataSetChanged()
                    if (suggestionList.isNotEmpty() && searchInput.hasFocus()) {
                        searchInput.showDropDown()
                    }
                }
            } catch (e: Exception) {
                // Silently fail or log
            }
        }
    }

    private fun setupLocationCallback() {
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                for (location in locationResult.locations) {
                    val lat = location.latitude
                    val lng = location.longitude

                    // Filter mock locations to keep "Real Location" UI accurate
                    val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        location.isMock
                    } else {
                        @Suppress("DEPRECATION")
                        location.isFromMockProvider
                    }

                    if (isMock) continue
                    
                    if (!isInitialLocationSet) {
                        viewModel.setSelectedLocation(lat, lng)
                        placeMarker(lat, lng)
                        mapView.controller.animateTo(GeoPoint(lat, lng))
                        mapView.controller.setZoom(17.0)
                        isInitialLocationSet = true
                    }

                    val address = getAddressFromLocation(lat, lng)
                    txtRealLocation.text = if (address != null) {
                        "$address\n(%.6f, %.6f)".format(lat, lng)
                    } else {
                        "%.6f, %.6f".format(lat, lng)
                    }

                    updateRealLocationMarker(lat, lng)
                }
            }
        }
    }

    private fun updateRealLocationMarker(lat: Double, lng: Double) {
        if (realLocationMarker == null) {
            realLocationMarker = Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "Real Location"
                val d = ContextCompat.getDrawable(this@MainActivity, org.osmdroid.library.R.drawable.marker_default)?.mutate()
                d?.setTint(ContextCompat.getColor(this@MainActivity, android.R.color.holo_green_dark))
                icon = d
                isDraggable = true
                
                setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                    override fun onMarkerDrag(marker: Marker?) {}
                    override fun onMarkerDragStart(marker: Marker?) { marker?.closeInfoWindow() }
                    override fun onMarkerDragEnd(marker: Marker?) {
                        marker?.position?.let {
                            val addr = getAddressFromLocation(it.latitude, it.longitude)
                            txtRealLocation.text = if (addr != null) {
                                "$addr\n(%.6f, %.6f)".format(it.latitude, it.longitude)
                            } else {
                                "%.6f, %.6f".format(it.latitude, it.longitude)
                            }
                            marker.snippet = "%.6f, %.6f".format(it.latitude, it.longitude)
                            marker.showInfoWindow()
                            checkMarkerOverlap()
                        }
                    }
                })
            }
            mapView.overlays.add(realLocationMarker)
        }
        realLocationMarker?.apply {
            position = GeoPoint(lat, lng)
            snippet = "%.6f, %.6f".format(lat, lng)
        }
        checkMarkerOverlap()
    }

    private fun checkMarkerOverlap() {
        val spoofedPos = currentMarker?.position ?: return
        val realPos = realLocationMarker?.position

        if (realPos == null) {
            mapView.invalidate()
            return
        }

        val isSame = Math.abs(spoofedPos.latitude - realPos.latitude) < 0.00005 &&
                     Math.abs(spoofedPos.longitude - realPos.longitude) < 0.00005

        val d = currentMarker?.icon?.mutate()
        if (isSame) {
            d?.setTint(ContextCompat.getColor(this, android.R.color.holo_green_dark))
            currentMarker?.title = "Location (Real & Spoofed)"
        } else {
            d?.setTint(ContextCompat.getColor(this, android.R.color.holo_red_dark))
            currentMarker?.title = "Spoofed Location"
        }
        currentMarker?.setIcon(d)
        mapView.invalidate()
    }

    private fun getAddressFromLocation(lat: Double, lng: Double): String? {
        return try {
            val geocoder = Geocoder(this, Locale.getDefault())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // For modern Android, Geocoder is asynchronous, but we need a simple result for UI.
                // For simplicity in this mock app, we'll use the deprecated one for immediate UI feedback 
                // OR we can wrap it. To keep the app "extremely simple for beginners" as per class docs:
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(lat, lng, 1)
                addresses?.firstOrNull()?.getAddressLine(0)
            } else {
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(lat, lng, 1)
                addresses?.firstOrNull()?.getAddressLine(0)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
        ) {
            val locationRequest = LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY, 5000
            ).build()
            fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, android.os.Looper.getMainLooper())
        }
    }

    private fun stopLocationUpdates() {
        fusedLocationClient.removeLocationUpdates(locationCallback)
    }

    /**
     * Adjust search card top margin to avoid status bar overlap
     * when using translucent status bar.
     */
    private fun applyStatusBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(searchCard) { view, insets ->
            val statusBarHeight = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val params = view.layoutParams as android.view.ViewGroup.MarginLayoutParams
            params.topMargin = statusBarHeight + 8
            view.layoutParams = params
            insets
        }
    }

    private fun setupMap() {
        mapView.apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(15.0)

            // Set initial position
            val lat = viewModel.selectedLat.value ?: 28.6139
            val lng = viewModel.selectedLng.value ?: 77.2090
            controller.setCenter(GeoPoint(lat, lng))
        }

        // Add map tap listener
        val mapEventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                if (viewModel.isMocking.value == true) {
                    Toast.makeText(this@MainActivity,
                        "Stop spoofing first to change location", Toast.LENGTH_SHORT).show()
                    return true
                }
                isInitialLocationSet = true
                viewModel.setSelectedLocation(p.latitude, p.longitude)
                placeMarker(p.latitude, p.longitude)
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean = false
        })
        mapView.overlays.add(0, mapEventsOverlay)
    }

    private fun setupListeners() {
        // Start/Stop button
        btnStartStop.setOnClickListener {
            val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("is_logged_in", false)) {
                startActivity(Intent(this, LoginActivity::class.java))
                return@setOnClickListener
            }

            if (viewModel.isMocking.value == true) {
                stopMocking()
            } else {
                startMocking()
            }
        }

        // Search on keyboard "done"
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                performSearch()
                true
            } else false
        }

        // Search button click
        btnSearch.setOnClickListener {
            performSearch()
        }

        // Favorites button
        btnFavorites.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        // Save favorite button
        btnSaveFavorite.setOnClickListener {
            val address = searchInput.text.toString().trim()
            if (address.isNotEmpty()) {
                viewModel.saveFavorite(address)
                Toast.makeText(this, "Added to favorites list", Toast.LENGTH_SHORT).show()
                btnSaveFavorite.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this, android.R.color.white))
                searchInput.setText("")
                searchInput.clearFocus()
            } else {
                showSaveFavoriteDialog()
            }
        }

        // My location button - centers map on selected marker
        btnMyLocation.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
            ) {
                fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                    if (location != null) {
                        val lat = location.latitude
                        val lng = location.longitude
                        
                        // Populate real location UI whenever button is clicked
                        val address = getAddressFromLocation(lat, lng)
                        txtRealLocation.text = if (address != null) {
                            "$address\n(%.6f, %.6f)".format(lat, lng)
                        } else {
                            "%.6f, %.6f".format(lat, lng)
                        }
                        updateRealLocationMarker(lat, lng)

                        isInitialLocationSet = true
                        viewModel.setSelectedLocation(lat, lng)
                        placeMarker(lat, lng)
                        mapView.controller.animateTo(GeoPoint(lat, lng))
                        mapView.controller.setZoom(17.0)
                    } else {
                        Toast.makeText(this, "Wait for GPS fix...", Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                requestPermissions()
            }
        }

        // Toggle manual coordinate input
        btnToggleManual.setOnClickListener {
            isManualInputVisible = !isManualInputVisible
            manualInputCard.visibility = if (isManualInputVisible) View.VISIBLE else View.GONE
        }

        // Apply manual coordinates
        btnApplyCoords.setOnClickListener {
            applyManualCoordinates()
            Toast.makeText(this, "Location set to coordinates", Toast.LENGTH_SHORT).show()
        }

        // Logout button
        btnLogout.setOnClickListener {
            val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            prefs.edit().putBoolean("is_logged_in", false).apply()
            
            // Stop mocking if active
            if (viewModel.isMocking.value == true) {
                stopMocking()
            }
            
            drawerLayout.closeDrawer(GravityCompat.START)
            Toast.makeText(this, "Logged out successfully", Toast.LENGTH_SHORT).show()
            
            // Refresh UI
            setupDrawerHeader()
            updateUI(false)
        }
    }

    private fun observeViewModel() {
        // Observe combined location changes — avoids double-update from separate lat/lng observers
        viewModel.selectedLat.observe(this) { updateCoordinateDisplay() }
        viewModel.selectedLng.observe(this) { updateCoordinateDisplay() }

        viewModel.isMocking.observe(this) { isMocking ->
            updateUI(isMocking)
        }

        viewModel.favorites.observe(this) { favorites ->
            favoritesAdapter.updateData(favorites)
        }

        viewModel.statusMessage.observe(this) { message ->
            if (!message.isNullOrEmpty()) {
                Snackbar.make(mapView, message, Snackbar.LENGTH_SHORT).show()
                viewModel.setStatus("") // Clear after consumption to prevent re-fire on rotation
            }
        }
    }

    private fun updateCoordinateDisplay() {
        val lat = viewModel.selectedLat.value ?: 0.0
        val lng = viewModel.selectedLng.value ?: 0.0
        
        val address = getAddressFromLocation(lat, lng)
        txtCoordinates.text = if (address != null) {
            "$address\n(%.6f, %.6f)".format(lat, lng)
        } else {
            "%.6f, %.6f".format(lat, lng)
        }

        latInput.setText("%.6f".format(lat))
        lngInput.setText("%.6f".format(lng))
    }

    private fun updateUI(isMocking: Boolean) {
        if (isMocking) {
            btnStartStop.text = "STOP SPOOFING"
            btnStartStop.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.stop_red)
            )
            txtStatus.text = "SPOOFING ACTIVE"
            txtStatus.setTextColor(ContextCompat.getColor(this, R.color.active_green))
            statusCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.active_green))
        } else {
            btnStartStop.text = "START SPOOFING"
            btnStartStop.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.start_green)
            )
            txtStatus.text = "INACTIVE"
            txtStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            statusCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.inactive_gray))
        }
    }

    private fun startMocking() {
        val lat = viewModel.selectedLat.value ?: run {
            Toast.makeText(this, "Tap on the map to select a location first!", Toast.LENGTH_LONG).show()
            return
        }
        val lng = viewModel.selectedLng.value ?: return

        // Start the foreground service
        try {
            val intent = Intent(this, MockLocationService::class.java).apply {
                action = MockLocationService.ACTION_START
                putExtra(MockLocationService.EXTRA_LATITUDE, lat)
                putExtra(MockLocationService.EXTRA_LONGITUDE, lng)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (e: Exception) {
            showMockLocationSetupDialog()
        }
    }

    private fun showMockLocationSetupDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("⚠️ Setup Required")
            .setMessage(
                "To use this app, you need to:\n\n" +
                "1. Go to Settings → About Phone\n" +
                "2. Tap 'Build Number' 7 times to enable Developer Options\n" +
                "3. Go to Settings → Developer Options\n" +
                "4. Find 'Select mock location app'\n" +
                "5. Select 'MockGPS'\n\n" +
                "Then try again!"
            )
            .setPositiveButton("Open Settings") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                } catch (e: Exception) {
                    Toast.makeText(this, "Please open Developer Options manually in Settings", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("OK", null)
            .show()
    }

    private fun stopMocking() {
        val intent = Intent(this, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_STOP
        }
        startService(intent)
    }

    private fun performSearch() {
        val query = searchInput.text?.toString()?.trim() ?: return
        if (query.isEmpty()) return

        // Hide keyboard
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
        
        // Reset search bar
        searchInput.setText("")
        searchInput.clearFocus()

        // Try to parse as coordinates first (lat,lng format)
        val coordsRegex = """^(-?\d+\.?\d*)\s*,\s*(-?\d+\.?\d*)$""".toRegex()
        val matchResult = coordsRegex.find(query)
        if (matchResult != null) {
            val lat = matchResult.groupValues[1].toDoubleOrNull()
            val lng = matchResult.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                isInitialLocationSet = true
                viewModel.setSelectedLocation(lat, lng)
                placeMarker(lat, lng)
                mapView.controller.animateTo(GeoPoint(lat, lng))
                return
            }
        }

        // Use Geocoder for address search
        try {
            val geocoder = Geocoder(this, Locale.getDefault())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocoder.getFromLocationName(query, 5) { addresses ->
                    if (isFinishing || isDestroyed) return@getFromLocationName
                    runOnUiThread {
                        if (addresses.isNotEmpty()) {
                            val addr = addresses[0]
                            isInitialLocationSet = true
                            viewModel.setSelectedLocation(addr.latitude, addr.longitude)
                            placeMarker(addr.latitude, addr.longitude)
                            mapView.controller.animateTo(GeoPoint(addr.latitude, addr.longitude))
                            mapView.controller.setZoom(16.0)
                        } else {
                            Toast.makeText(this, "Location not found", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocationName(query, 5)
                if (!addresses.isNullOrEmpty()) {
                    val addr = addresses[0]
                    isInitialLocationSet = true
                    viewModel.setSelectedLocation(addr.latitude, addr.longitude)
                    placeMarker(addr.latitude, addr.longitude)
                    mapView.controller.animateTo(GeoPoint(addr.latitude, addr.longitude))
                    mapView.controller.setZoom(16.0)
                } else {
                    Toast.makeText(this, "Location not found", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: IOException) {
            Toast.makeText(this, "Search failed. Check your internet connection.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun placeMarker(lat: Double, lng: Double) {
        currentMarker?.let { mapView.overlays.remove(it) }

        currentMarker = Marker(mapView).apply {
            position = GeoPoint(lat, lng)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "Spoofed Location"
            snippet = "%.6f, %.6f".format(lat, lng)
            isDraggable = true
            
            val d = ContextCompat.getDrawable(this@MainActivity, org.osmdroid.library.R.drawable.marker_default)?.mutate()
            d?.setTint(ContextCompat.getColor(this@MainActivity, android.R.color.holo_red_dark))
            icon = d
            
            setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                override fun onMarkerDrag(marker: Marker?) {
                    marker?.position?.let {
                        viewModel.setSelectedLocation(it.latitude, it.longitude)
                    }
                }

                override fun onMarkerDragEnd(marker: Marker?) {
                    marker?.position?.let {
                        viewModel.setSelectedLocation(it.latitude, it.longitude)
                        marker.snippet = "%.6f, %.6f".format(it.latitude, it.longitude)
                        marker.showInfoWindow()
                        checkMarkerOverlap()
                    }
                }

                override fun onMarkerDragStart(marker: Marker?) {
                    marker?.closeInfoWindow()
                }
            })
        }
        mapView.overlays.add(currentMarker)
        checkMarkerOverlap()
    }

    private fun applyManualCoordinates() {
        val lat = latInput.text.toString().toDoubleOrNull()
        val lng = lngInput.text.toString().toDoubleOrNull()

        if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            Toast.makeText(this, "Invalid coordinates! Lat: -90 to 90, Lng: -180 to 180", Toast.LENGTH_LONG).show()
            return
        }

        isInitialLocationSet = true
        viewModel.setSelectedLocation(lat, lng)
        placeMarker(lat, lng)
        mapView.controller.animateTo(GeoPoint(lat, lng))

        // Hide keyboard
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(latInput.windowToken, 0)
    }

    private fun showSaveFavoriteDialog() {
        val currentText = searchInput.text.toString().trim()
        
        val input = EditText(this).apply {
            hint = "Location name (e.g., Home, Office)"
            if (currentText.isNotEmpty()) {
                setText(currentText)
            }
            setPadding(60, 40, 60, 40)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("⭐ Save Favorite")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    viewModel.saveFavorite(name)
                } else {
                    Toast.makeText(this, "Please enter a name", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFavoritesDialog() {
        val favorites = viewModel.favorites.value ?: emptyList()
        if (favorites.isEmpty()) {
            Toast.makeText(this, "No saved favorites yet. Use the ⭐ button to save!", Toast.LENGTH_LONG).show()
            return
        }

        val names = favorites.map { "${it.name}\n  📍 %.4f, %.4f".format(it.latitude, it.longitude) }
            .toTypedArray()

        MaterialAlertDialogBuilder(this)
            .setTitle("⭐ Favorites")
            .setItems(names) { _, which ->
                val fav = favorites[which]
                isInitialLocationSet = true
                viewModel.setSelectedLocation(fav.latitude, fav.longitude)
                placeMarker(fav.latitude, fav.longitude)
                mapView.controller.animateTo(GeoPoint(fav.latitude, fav.longitude))
                mapView.controller.setZoom(16.0)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun requestPermissions() {
        // Location permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            locationPermissionRequest.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        // Notification permission (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        startLocationUpdates()
        setupDrawerHeader() // Refresh drawer state (Login/Logout)
        val filter = IntentFilter("com.mockgps.app.MOCK_STATE_CHANGED")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mockStateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(mockStateReceiver, filter)
        }
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
        stopLocationUpdates()
        try {
            unregisterReceiver(mockStateReceiver)
        } catch (e: Exception) { /* already unregistered */ }
    }
}
