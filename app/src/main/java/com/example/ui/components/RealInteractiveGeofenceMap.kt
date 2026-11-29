package com.example.ui.components

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel
import kotlin.math.cos
import kotlin.math.sin

private enum class GeofenceMapMode(val id: String, val label: String) {
    HYBRID("hybrid", "واقعي هجين"),
    STREETS("streets", "خريطة الشوارع"),
    SATELLITE("satellite", "قمر صناعي"),
    RADAR("radar", "رادار ذكي")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RealInteractiveGeofenceMap(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val branchLat by viewModel.branchLat.collectAsState()
    val branchLng by viewModel.branchLng.collectAsState()
    val deviceLat by viewModel.deviceLat.collectAsState()
    val deviceLng by viewModel.deviceLng.collectAsState()
    val geofenceRadius by viewModel.geofenceRadiusMeters.collectAsState()
    val distanceMeters by viewModel.simulatedDistanceMeters.collectAsState()
    val branchName by viewModel.joinedBranchName.collectAsState()

    val isInside = distanceMeters <= geofenceRadius
    var selectedMapMode by remember { mutableStateOf(GeofenceMapMode.HYBRID) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isPageLoaded by remember { mutableStateOf(false) }

    // Radar Sweep Animation (used when RADAR mode is active)
    val infiniteTransition = rememberInfiniteTransition(label = "radar")
    val radarAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "angle"
    )

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val safeTitle = branchName.ifBlank { "المقر الرئيسي المعتمد" }
        .replace("'", "")
        .replace("\"", "")
        .replace("\n", " ")

    // Push live coordinate/layer updates to WebView whenever state changes
    LaunchedEffect(
        branchLat,
        branchLng,
        deviceLat,
        deviceLng,
        geofenceRadius,
        isInside,
        selectedMapMode,
        safeTitle,
        isPageLoaded
    ) {
        if (selectedMapMode != GeofenceMapMode.RADAR && isPageLoaded) {
            val jsCall = "if(window.updatePrismMap){window.updatePrismMap($branchLat,$branchLng,$deviceLat,$deviceLng,$geofenceRadius,$isInside,'${selectedMapMode.id}','$safeTitle',$distanceMeters);}"
            webViewRef?.evaluateJavascript(jsCall, null)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSurface)
            .border(
                1.dp,
                if (isInside) EmeraldGreen.copy(alpha = 0.5f) else AmberWarning.copy(alpha = 0.5f),
                RoundedCornerShape(16.dp)
            )
            .padding(14.dp)
    ) {
        // Map Top Bar Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = null, tint = NeonCyan)
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = branchName.ifBlank { "المقر الرئيسي المعتمد" },
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "النطاق المسموح من الإدارة: $geofenceRadius متر",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            StatusBadge(
                text = if (isInside) "داخل النطاق (${distanceMeters}م)" else "خارج النطاق (${distanceMeters}م)",
                color = if (isInside) EmeraldGreen else CrimsonError,
                containerColor = if (isInside) EmeraldGreenContainer else CrimsonErrorContainer
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Map Mode Switcher Bar (matching HR Dashboard: واقعي هجين | خريطة الشوارع | قمر صناعي | رادار ذكي)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GeofenceMapMode.entries.forEach { mode ->
                val isSelected = selectedMapMode == mode
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) NeonCyan.copy(alpha = 0.18f) else DarkBg)
                        .border(
                            1.dp,
                            if (isSelected) NeonCyan else DarkSurfaceBorder,
                            RoundedCornerShape(8.dp)
                        )
                        .clickable { selectedMapMode = mode }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = mode.label,
                        color = if (isSelected) NeonCyan else TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Map Viewport (Real Satellite/Hybrid/Street Map OR Smart Radar)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF070F1B))
                .border(1.dp, DarkSurfaceBorder, RoundedCornerShape(12.dp))
        ) {
            if (selectedMapMode != GeofenceMapMode.RADAR) {
                val initialHtml = remember {
                    buildRealLeafletMapHtml(
                        initBranchLat = branchLat,
                        initBranchLng = branchLng,
                        initDeviceLat = deviceLat,
                        initDeviceLng = deviceLng,
                        initRadius = geofenceRadius,
                        initInside = isInside,
                        initMode = selectedMapMode.id,
                        initTitle = safeTitle,
                        initDistance = distanceMeters
                    )
                }

                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#070F1B"))
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadsImagesAutomatically = true
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    isPageLoaded = true
                                    val js = "if(window.updatePrismMap){window.updatePrismMap($branchLat,$branchLng,$deviceLat,$deviceLng,$geofenceRadius,$isInside,'${selectedMapMode.id}','$safeTitle',$distanceMeters);}"
                                    view?.evaluateJavascript(js, null)
                                }
                            }
                            loadDataWithBaseURL(
                                "https://unpkg.com/",
                                initialHtml,
                                "text/html",
                                "UTF-8",
                                null
                            )
                            webViewRef = this
                        }
                    },
                    update = { view ->
                        webViewRef = view
                    }
                )
            } else {
                // Tactical Smart Radar Canvas
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures {
                                viewModel.fetchRealLocation()
                            }
                        }
                ) {
                    val canvasW = size.width
                    val canvasH = size.height
                    val centerX = canvasW / 2f
                    val centerY = canvasH / 2f

                    val safeRadius = geofenceRadius.coerceAtLeast(50).toFloat()
                    val pixelsPerMeter = (minOf(canvasW, canvasH) * 0.34f) / safeRadius

                    // 1. Grid Lines
                    val gridSpacing = 40.dp.toPx()
                    var x = 0f
                    while (x < canvasW) {
                        drawLine(
                            color = Color(0xFF1E293B),
                            start = Offset(x, 0f),
                            end = Offset(x, canvasH),
                            strokeWidth = 1f
                        )
                        x += gridSpacing
                    }
                    var y = 0f
                    while (y < canvasH) {
                        drawLine(
                            color = Color(0xFF1E293B),
                            start = Offset(0f, y),
                            end = Offset(canvasW, y),
                            strokeWidth = 1f
                        )
                        y += gridSpacing
                    }

                    // 2. Concentric Range Rings
                    listOf(0.5f, 1.0f, 1.4f).forEach { factor ->
                        val ringPx = safeRadius * factor * pixelsPerMeter
                        drawCircle(
                            color = if (factor == 1.0f) NeonCyan.copy(alpha = 0.6f) else Color(0xFF334155),
                            radius = ringPx,
                            center = Offset(centerX, centerY),
                            style = Stroke(
                                width = if (factor == 1.0f) 2f else 1f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                            )
                        )
                    }

                    // 3. Geofence Boundary Circle Glow
                    val geofenceRadiusPx = safeRadius * pixelsPerMeter
                    drawCircle(
                        color = if (isInside) EmeraldGreen.copy(alpha = 0.15f) else AmberWarning.copy(alpha = 0.15f),
                        radius = geofenceRadiusPx,
                        center = Offset(centerX, centerY)
                    )
                    drawCircle(
                        color = if (isInside) EmeraldGreen else CrimsonError,
                        radius = geofenceRadiusPx,
                        center = Offset(centerX, centerY),
                        style = Stroke(width = 2.5f)
                    )

                    // 4. Rotating Radar Line
                    val sweepRad = Math.toRadians(radarAngle.toDouble())
                    val sweepX = centerX + (canvasW * cos(sweepRad)).toFloat()
                    val sweepY = centerY + (canvasW * sin(sweepRad)).toFloat()

                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(NeonCyan.copy(alpha = 0.8f), Color.Transparent),
                            start = Offset(centerX, centerY),
                            end = Offset(sweepX, sweepY)
                        ),
                        start = Offset(centerX, centerY),
                        end = Offset(sweepX, sweepY),
                        strokeWidth = 2f
                    )

                    // 5. Compute User Device Screen Position relative to Branch Center
                    val dLat = deviceLat - branchLat
                    val dLng = deviceLng - branchLng
                    val devMetersY = dLat * 111000.0
                    val devMetersX = dLng * (111000.0 * cos(Math.toRadians(branchLat)))

                    val rawPxX = centerX + (devMetersX * pixelsPerMeter).toFloat()
                    val rawPxY = centerY - (devMetersY * pixelsPerMeter).toFloat()

                    val paddingPx = 22.dp.toPx()
                    val devPxX = rawPxX.coerceIn(paddingPx, canvasW - paddingPx)
                    val devPxY = rawPxY.coerceIn(paddingPx, canvasH - paddingPx)

                    val devOffset = Offset(devPxX, devPxY)

                    // 6. Connecting Dashed Line between Branch and Device
                    drawLine(
                        color = if (isInside) EmeraldGreen else CrimsonError,
                        start = Offset(centerX, centerY),
                        end = devOffset,
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    )

                    // 7. Branch Pin (Center)
                    drawCircle(
                        color = NeonCyan.copy(alpha = 0.3f),
                        radius = 18f * pulseScale,
                        center = Offset(centerX, centerY)
                    )
                    drawCircle(
                        color = NeonCyan,
                        radius = 10f,
                        center = Offset(centerX, centerY)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 4f,
                        center = Offset(centerX, centerY)
                    )

                    // 8. Device Position Pin
                    val devColor = if (isInside) EmeraldGreen else CrimsonError
                    drawCircle(
                        color = devColor.copy(alpha = 0.35f),
                        radius = 22f * pulseScale,
                        center = devOffset
                    )
                    drawCircle(
                        color = devColor,
                        radius = 9f,
                        center = devOffset
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 3.5f,
                        center = devOffset
                    )
                }
            }

            // Overlay Coordinates Badge
            Box(
                modifier = Modifier
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(DarkBg.copy(alpha = 0.85f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .align(Alignment.TopStart)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(NeonCyan))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "المقر: ${branchLat.toString().take(7)}° N, ${branchLng.toString().take(7)}° E",
                        color = TextSecondary,
                        fontSize = 9.sp
                    )
                }
            }

            // Refresh GPS Button Overlay
            Box(
                modifier = Modifier
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(DarkBg.copy(alpha = 0.88f))
                    .clickable { viewModel.fetchRealLocation() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .align(Alignment.BottomEnd)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "تحديث GPS",
                        tint = EmeraldGreen,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "تحديث موقعي (GPS)",
                        color = EmeraldGreen,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun buildRealLeafletMapHtml(
    initBranchLat: Double,
    initBranchLng: Double,
    initDeviceLat: Double,
    initDeviceLng: Double,
    initRadius: Int,
    initInside: Boolean,
    initMode: String,
    initTitle: String,
    initDistance: Int
): String {
    return """
<!DOCTYPE html>
<html dir="rtl" lang="ar">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>
  html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; background: #070F1B; font-family: sans-serif; }
  .leaflet-control-attribution { display: none !important; }
  .org-label {
    background: rgba(15, 23, 42, 0.92);
    color: #F8FAFC;
    border: 1px solid #38BDF8;
    border-radius: 6px;
    padding: 2px 6px;
    font-size: 11px;
    font-weight: bold;
    white-space: nowrap;
  }
</style>
</head>
<body>
<div id="map"></div>
<script>
  var map = L.map('map', { zoomControl: false, attributionControl: false }).setView([$initBranchLat, $initBranchLng], 17);

  var layers = {
    hybrid: L.tileLayer('https://mt1.google.com/vt/lyrs=y&x={x}&y={y}&z={z}&hl=ar', { maxZoom: 20 }),
    streets: L.tileLayer('https://mt1.google.com/vt/lyrs=m&x={x}&y={y}&z={z}&hl=ar', { maxZoom: 20 }),
    satellite: L.tileLayer('https://mt1.google.com/vt/lyrs=s&x={x}&y={y}&z={z}&hl=ar', { maxZoom: 20 })
  };

  var currentLayerKey = '$initMode';
  if (layers[currentLayerKey]) {
    layers[currentLayerKey].addTo(map);
  } else {
    layers.hybrid.addTo(map);
  }

  var geofenceCircle = L.circle([$initBranchLat, $initBranchLng], {
    radius: $initRadius,
    color: ${if (initInside) "'#10B981'" else "'#EF4444'"},
    fillColor: ${if (initInside) "'#10B981'" else "'#EF4444'"},
    fillOpacity: 0.18,
    weight: 2.5
  }).addTo(map);

  var branchMarker = L.marker([$initBranchLat, $initBranchLng]).addTo(map);
  branchMarker.bindTooltip('$initTitle', { permanent: true, direction: 'top', className: 'org-label', offset: [0, -12] });

  var empMarker = L.circleMarker([$initDeviceLat, $initDeviceLng], {
    radius: 8,
    color: '#FFFFFF',
    weight: 2,
    fillColor: ${if (initInside) "'#10B981'" else "'#EF4444'"},
    fillOpacity: 1.0
  }).addTo(map);

  var connectLine = L.polyline([[$initBranchLat, $initBranchLng], [$initDeviceLat, $initDeviceLng]], {
    color: ${if (initInside) "'#10B981'" else "'#EF4444'"},
    weight: 2,
    dashArray: '6, 6'
  }).addTo(map);

  var lastBranchLat = $initBranchLat;
  var lastBranchLng = $initBranchLng;

  window.updatePrismMap = function(bLat, bLng, dLat, dLng, radius, inside, mode, title, dist) {
    if (mode && layers[mode] && mode !== currentLayerKey) {
      if (layers[currentLayerKey]) map.removeLayer(layers[currentLayerKey]);
      layers[mode].addTo(map);
      currentLayerKey = mode;
    }

    var strokeColor = inside ? '#10B981' : '#EF4444';
    geofenceCircle.setLatLng([bLat, bLng]);
    geofenceCircle.setRadius(radius);
    geofenceCircle.setStyle({ color: strokeColor, fillColor: strokeColor });

    branchMarker.setLatLng([bLat, bLng]);
    branchMarker.setTooltipContent(title + ' (' + radius + 'م)');

    empMarker.setLatLng([dLat, dLng]);
    empMarker.setStyle({ fillColor: strokeColor });

    connectLine.setLatLngs([[bLat, bLng], [dLat, dLng]]);
    connectLine.setStyle({ color: strokeColor });

    if (Math.abs(bLat - lastBranchLat) > 0.0001 || Math.abs(bLng - lastBranchLng) > 0.0001) {
      lastBranchLat = bLat;
      lastBranchLng = bLng;
      map.setView([bLat, bLng], 17);
    }
  };
</script>
</body>
</html>
    """.trimIndent()
}
