package com.example.ui.dialogs

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.dataStore
import com.example.domain.prayer.CityLocationPreset
import com.example.domain.prayer.LocationPrayerManager
import com.example.ui.theme.AlexandriaFontFamily
import com.example.ui.theme.DisplayArabicFontFamily
import com.example.ui.theme.EmeraldPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.hawas.study.dofaati.data.CloudErrorMessages

private val LocationSheetCharcoal = Color(0xFF1E1B18)
private val LocationSheetRoyalBlue = Color(0xFF1A6FE3)
private val LocationSheetAmberGold = Color(0xFFD97706)
private val LocationSheetTealTrack = Color(0xFF0F6B75)

val LOCATION_SHEET_DISMISSED_KEY = booleanPreferencesKey("location_sheet_dismissed")

fun hasSavedCityLocation(context: Context, prefs: Preferences? = null): Boolean {
    val configuredInManager = runCatching {
        LocationPrayerManager.isLocationConfigured(context) ||
            !LocationPrayerManager.getSavedLocation(context)?.cityName.isNullOrBlank()
    }.getOrDefault(false)
    if (configuredInManager) return true
    val savedCityInDataStore = prefs?.get(UserPreferencesRepository.KEY_CITY_LOCATION)?.trim()
    return !savedCityInDataStore.isNullOrEmpty()
}

fun observeShouldShowLocationSheet(context: Context): Flow<Boolean> {
    val appCtx = context.applicationContext
    return appCtx.dataStore.data
        .catch { e ->
            if (e is CancellationException) throw e
            emit(emptyPreferences())
        }
        .map { prefs ->
            val dismissed = prefs[LOCATION_SHEET_DISMISSED_KEY] == true
            !dismissed && !hasSavedCityLocation(appCtx, prefs)
        }
}

suspend fun shouldShowFirstLaunchLocationSheet(context: Context): Boolean {
    val appCtx = context.applicationContext
    if (hasSavedCityLocation(appCtx)) return false
    return observeShouldShowLocationSheet(appCtx).first()
}

suspend fun markLocationSheetDismissed(context: Context) {
    context.applicationContext.dataStore.edit { prefs ->
        prefs[LOCATION_SHEET_DISMISSED_KEY] = true
    }
}

@Composable
fun FirstLaunchLocationSheet(
    currentCalculationMethod: String,
    onLocationConfigured: (cityDisplay: String) -> Unit,
    onDismiss: () -> Unit = { onLocationConfigured("") }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsRepo = remember(context) { UserPreferencesRepository(context) }

    var autoLockLocation by remember { mutableStateOf(true) }
    var isDetectingGps by remember { mutableStateOf(false) }
    var isDropdownExpanded by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var citySearchQuery by remember { mutableStateOf("") }
    var isClosing by remember { mutableStateOf(false) }

    fun handleDismissSheet() {
        if (isClosing) return
        isClosing = true
        scope.launch {
            runCatching { markLocationSheetDismissed(context) }
            onDismiss()
        }
    }

    fun triggerGpsCapture() {
        if (isDetectingGps) return
        scope.launch {
            isDetectingGps = true
            errorMessage = null
            val res = LocationPrayerManager.detectGpsAndSave(
                context = context,
                prefsRepo = prefsRepo,
                currentCalcMethod = currentCalculationMethod,
                autoLock = autoLockLocation
            )
            isDetectingGps = false
            if (res.isSuccess) {
                val loc = res.getOrThrow()
                runCatching { markLocationSheetDismissed(context) }
                Toast.makeText(
                    context,
                    "تم تثبيت موقعك: ${loc.cityName}، ${loc.countryName} ✅",
                    Toast.LENGTH_LONG
                ).show()
                onLocationConfigured("${loc.cityName}، ${loc.countryName}")
            } else {
                errorMessage = CloudErrorMessages.forThrowableOr(
                    res.exceptionOrNull(),
                    "تعذر التقاط الموقع تلقائيًا. اختر مدينتك من القائمة بالأسفل."
                )
                isDropdownExpanded = true
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val fineGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fineGranted || coarseGranted) {
            triggerGpsCapture()
        } else {
            errorMessage = "تم رفض إذن GPS. يمكنك اختيار مدينتك يدويًا في ضغطة واحدة أدناه:"
            isDropdownExpanded = true
        }
    }

    val filteredCities = remember(citySearchQuery) {
        val q = citySearchQuery.trim()
        if (q.isEmpty()) {
            LocationPrayerManager.presetCities
        } else {
            LocationPrayerManager.presetCities.filter {
                it.cityNameAr.contains(q, ignoreCase = true) ||
                    it.countryNameAr.contains(q, ignoreCase = true)
            }
        }
    }

    Dialog(
        onDismissRequest = { handleDismissSheet() },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LocationSheetCharcoal.copy(alpha = 0.88f))
                    .safeDrawingPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    // Main Elevated Surface Card (starts 52.dp down to let glowing pin badge overlap cleanly)
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 18.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 52.dp)
                            .testTag("first_launch_location_sheet")
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            IconButton(
                                onClick = { handleDismissSheet() },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .zIndex(2f)
                                    .padding(top = 10.dp, end = 10.dp)
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                                    .testTag("first_launch_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "إغلاق",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(top = 64.dp, start = 20.dp, end = 20.dp, bottom = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Text(
                                    text = "تحديد الموقع",
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )

                                Text(
                                    text = "لتشغيل مواقيت الصلاة والأذان التلقائي بدقة في مدينتك مرة واحدة فقط",
                                    fontFamily = DisplayArabicFontFamily,
                                    fontSize = 14.5.sp,
                                    lineHeight = 22.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )

                                // Auto-lock toggle pill matching reference UI
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "تثبيت الموقع تلقائيًا دائمًا",
                                            fontFamily = DisplayArabicFontFamily,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Switch(
                                            checked = autoLockLocation,
                                            onCheckedChange = { autoLockLocation = it },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = LocationSheetTealTrack
                                            ),
                                            modifier = Modifier.testTag("first_launch_auto_lock_switch")
                                        )
                                    }
                                }

                                if (!errorMessage.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = LocationSheetAmberGold.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, LocationSheetAmberGold.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = errorMessage ?: "",
                                            fontSize = 12.5.sp,
                                            lineHeight = 18.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }

                                // Primary CTA for GPS capture
                                Button(
                                    onClick = {
                                        val hasFine = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.ACCESS_FINE_LOCATION
                                        ) == PackageManager.PERMISSION_GRANTED
                                        val hasCoarse = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        ) == PackageManager.PERMISSION_GRANTED

                                        if (hasFine || hasCoarse) {
                                            triggerGpsCapture()
                                        } else {
                                            locationPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                )
                                            )
                                        }
                                    },
                                    enabled = !isDetectingGps,
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldPrimary,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 54.dp)
                                        .testTag("first_launch_detect_gps_button")
                                ) {
                                    if (isDetectingGps) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            color = Color.White,
                                            strokeWidth = 2.5.dp
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "جاري التقاط موقعك...",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.5.sp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.MyLocation,
                                            contentDescription = "تحديد الموقع الآن",
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "تحديد الموقع الآن",
                                            fontFamily = DisplayArabicFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 16.sp
                                        )
                                    }
                                }

                                // Searchable City Dropdown (open by default)
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { isDropdownExpanded = !isDropdownExpanded }
                                            .padding(vertical = 2.dp)
                                            .testTag("first_launch_manual_toggle"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.LocationCity,
                                            contentDescription = null,
                                            tint = LocationSheetRoyalBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "أو اختر مدينتك / محافظتك من القائمة",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            color = LocationSheetRoyalBlue,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    OutlinedTextField(
                                        value = citySearchQuery,
                                        onValueChange = {
                                            citySearchQuery = it
                                            isDropdownExpanded = true
                                        },
                                        placeholder = {
                                            Text(
                                                "ابحث أو اختر مدينتك (القاهرة، مكة، الإسكندرية...)",
                                                fontSize = 12.5.sp
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Search,
                                                contentDescription = "بحث المدينة",
                                                tint = LocationSheetRoyalBlue
                                            )
                                        },
                                        trailingIcon = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                if (citySearchQuery.isNotEmpty()) {
                                                    IconButton(
                                                        onClick = {
                                                            citySearchQuery = ""
                                                            isDropdownExpanded = true
                                                        },
                                                        modifier = Modifier.size(36.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Clear,
                                                            contentDescription = "مسح البحث",
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                                IconButton(
                                                    onClick = { isDropdownExpanded = !isDropdownExpanded },
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .testTag("first_launch_city_dropdown_arrow")
                                                ) {
                                                    Icon(
                                                        imageVector = if (isDropdownExpanded) {
                                                            Icons.Default.KeyboardArrowUp
                                                        } else {
                                                            Icons.Default.KeyboardArrowDown
                                                        },
                                                        contentDescription = if (isDropdownExpanded) {
                                                            "طي قائمة المدن"
                                                        } else {
                                                            "فتح قائمة المدن"
                                                        },
                                                        tint = LocationSheetRoyalBlue
                                                    )
                                                }
                                            }
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("first_launch_city_search_input")
                                    )

                                    AnimatedVisibility(visible = isDropdownExpanded) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                            border = BorderStroke(1.dp, LocationSheetRoyalBlue.copy(alpha = 0.28f)),
                                            shadowElevation = 2.dp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("first_launch_city_dropdown")
                                        ) {
                                            if (filteredCities.isEmpty()) {
                                                Text(
                                                    text = "لا توجد مدينة مطابقة لبحثك",
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 18.dp, horizontal = 12.dp)
                                                )
                                            } else {
                                                LazyColumn(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(max = 200.dp)
                                                ) {
                                                    itemsIndexed(
                                                        items = filteredCities,
                                                        key = { _, item -> "${item.cityNameAr}_${item.countryNameAr}" }
                                                    ) { index, preset ->
                                                        CityDropdownOptionRow(
                                                            preset = preset,
                                                            onSelect = {
                                                                if (isDetectingGps || isClosing) return@CityDropdownOptionRow
                                                                scope.launch {
                                                                    isDetectingGps = true
                                                                    LocationPrayerManager.saveManualCityAndSchedule(
                                                                        context = context,
                                                                        prefsRepo = prefsRepo,
                                                                        preset = preset,
                                                                        autoLock = autoLockLocation
                                                                    )
                                                                    runCatching { markLocationSheetDismissed(context) }
                                                                    isDetectingGps = false
                                                                    Toast.makeText(
                                                                        context,
                                                                        "تم تثبيت موقعك: ${preset.cityNameAr}، ${preset.countryNameAr} ✅",
                                                                        Toast.LENGTH_SHORT
                                                                    ).show()
                                                                    onLocationConfigured("${preset.cityNameAr}، ${preset.countryNameAr}")
                                                                }
                                                            }
                                                        )
                                                        if (index < filteredCities.lastIndex) {
                                                            HorizontalDivider(
                                                                thickness = 0.5.dp,
                                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Top Overlapping Glowing Halo Pin Emblem (matches reference screenshot)
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .shadow(14.dp, CircleShape)
                            .clip(CircleShape)
                            .background(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White,
                                        Color(0xFFEBF3FE),
                                        Color(0xFFDBEAFE)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = LocationSheetRoyalBlue.copy(alpha = 0.10f),
                                radius = size.minDimension * 0.44f,
                                center = Offset(size.width / 2f, size.height / 2f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(Color(0xFF2563EB), Color(0xFF1E3A8A))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = "موقع الصلاة",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CityDropdownOptionRow(
    preset: CityLocationPreset,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = null,
                tint = LocationSheetRoyalBlue,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = preset.cityNameAr,
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = LocationSheetRoyalBlue.copy(alpha = 0.10f)
        ) {
            Text(
                text = preset.countryNameAr,
                fontFamily = AlexandriaFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = LocationSheetRoyalBlue,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}
