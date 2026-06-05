package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@Composable
fun CameraCaptureScreen(
    step: ScanStep,
    onImageCaptured: (Bitmap) -> Unit,
    onGalleryImport: (Uri) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    val imageCapture = remember { ImageCapture.Builder().build() }
    var hasCameraPermission by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var flashEnabled by remember { mutableStateOf(false) }

    // Launcher for gallery selection
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            onGalleryImport(uri)
        }
    }

    // Camera permission request
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(android.Manifest.permission.CAMERA)
    }

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(lifecycleOwner) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCameraPermission) {
            // Camera preview
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    cameraProviderFuture.addListener({
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = androidx.camera.core.Preview.Builder().build().apply {
                                setSurfaceProvider(previewView.surfaceProvider)
                            }
                            
                            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                            cameraProvider.unbindAll()
                            
                            val camera = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                cameraSelector,
                                preview,
                                imageCapture
                            )
                            
                            // Initialize Flash state
                            camera.cameraControl.enableTorch(flashEnabled)
                        } catch (e: Exception) {
                            Log.e("CameraCaptureScreen", "Camera binding failed", e)
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                },
                modifier = Modifier.fillMaxSize()
            )

            // Transparent mask overlay with a clear center cutout frame for scanning
            Canvas(modifier = Modifier.fillMaxSize()) {
                val canvasWidth = size.width
                val canvasHeight = size.height

                // Transparent card aspect ratio rectangle
                // Voter Card/ID dimension ratio is CR80: width/height is ~1.58.
                // We'll calculate width as 85% of screen width, height conforms to 1.58 aspect.
                val docWidth = canvasWidth * 0.85f
                val docHeight = if (step == ScanStep.SCANNING_SINGLE) {
                    canvasHeight * 0.60f // Document frame (taller)
                } else {
                    docWidth / 1.58f // Voter Card frame (wider)
                }

                val docLeft = (canvasWidth - docWidth) / 2f
                val docTop = (canvasHeight - docHeight) / 2.5f

                // 1. Draw solid dark overlay translucent blocking background
                drawRect(
                    color = Color.Black.copy(alpha = 0.7f),
                    size = size
                )

                // 2. Cutout path using DestinationOut BlendMode (transparency)
                val cornerRadius = CornerRadius(24f, 24f)
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(docLeft, docTop),
                    size = Size(docWidth, docHeight),
                    cornerRadius = cornerRadius,
                    blendMode = BlendMode.DstOut
                )

                // 3. Draw dotted boundary outlining the document scanner camera bounds
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(docLeft, docTop),
                    size = Size(docWidth, docHeight),
                    cornerRadius = cornerRadius,
                    style = Stroke(
                        width = 4f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(20f, 10f), 0f)
                    )
                )

                // Green corners on top to indicate scanning region focus
                val markSize = 40f
                val strokeW = 8f
                // Top-Left corner marker
                drawPath(
                    path = Path().apply {
                        moveTo(docLeft + markSize, docTop)
                        lineTo(docLeft, docTop)
                        lineTo(docLeft, docTop + markSize)
                    },
                    color = Color.Green,
                    style = Stroke(width = strokeW)
                )
                // Top-Right corner marker
                drawPath(
                    path = Path().apply {
                        moveTo(docLeft + docWidth - markSize, docTop)
                        lineTo(docLeft + docWidth, docTop)
                        lineTo(docLeft + docWidth, docTop + markSize)
                    },
                    color = Color.Green,
                    style = Stroke(width = strokeW)
                )
                // Bottom-Left corner marker
                drawPath(
                    path = Path().apply {
                        moveTo(docLeft, docTop + docHeight - markSize)
                        lineTo(docLeft, docTop + docHeight)
                        lineTo(docLeft + markSize, docTop + docHeight)
                    },
                    color = Color.Green,
                    style = Stroke(width = strokeW)
                )
                // Bottom-Right corner marker
                drawPath(
                    path = Path().apply {
                        moveTo(docLeft + docWidth - markSize, docTop + docHeight)
                        lineTo(docLeft + docWidth, docTop + docHeight)
                        lineTo(docLeft + docWidth, docTop + docHeight - markSize)
                    },
                    color = Color.Green,
                    style = Stroke(width = strokeW)
                )
            }
        } else {
            // Informational state when camera permission is pending
            Box(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        "Requesting camera access permissions...",
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Top UI Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(top = 40.dp, start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .testTag("camera_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                val hintMessage = when (step) {
                    ScanStep.SCANNING_SINGLE -> "Single Document"
                    ScanStep.SCANNING_FRONT -> "FRONT SIDE: ID card front"
                    ScanStep.SCANNING_BACK -> "BACK SIDE: ID card back"
                    else -> "Align document inside margins"
                }
                Text(
                    text = hintMessage,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }

            // Light/Flash Toggle
            IconButton(
                onClick = {
                    flashEnabled = !flashEnabled
                    imageCapture.flashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                },
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(
                    imageVector = if (flashEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDescription = "Toggle Flash",
                    tint = if (flashEnabled) Color.Yellow else Color.White
                )
            }
        }

        // Mid Alignment Visual Prompts
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val visualGuidance = when (step) {
                ScanStep.SCANNING_SINGLE -> "Align full document page inside the boundaries"
                ScanStep.SCANNING_FRONT -> "Place Voter / ID Card Front Side squarely inside"
                ScanStep.SCANNING_BACK -> "Place Voter / ID Card Back Side squarely inside"
                else -> ""
            }
            Text(
                text = visualGuidance,
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                    .padding(8.dp)
            )
        }

        // Bottom UI Capture Area control bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.8f))
                .padding(bottom = 32.dp, top = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery Importer
                IconButton(
                    onClick = { galleryLauncher.launch("image/*") },
                    modifier = Modifier
                        .background(Color.DarkGray.copy(alpha = 0.7f), CircleShape)
                        .size(54.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = "Import Gallery",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Primary Shutter Take Picture Button
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isCapturing) Color.Gray else Color.Red)
                        .clickable(enabled = hasCameraPermission && !isCapturing) {
                            if (imageCapture != null) {
                                isCapturing = true
                                imageCapture.takePicture(
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageCapturedCallback() {
                                        override fun onCaptureSuccess(imageProxy: ImageProxy) {
                                            val buffer = imageProxy.planes[0].buffer
                                            val bytes = ByteArray(buffer.remaining())
                                            buffer.get(bytes)

                                            val rotation = imageProxy.imageInfo.rotationDegrees
                                            var bitmap = BitmapFactory.decodeByteArray(
                                                bytes,
                                                0,
                                                bytes.size
                                            )
                                            if (rotation != 0) {
                                                val matrix = android.graphics.Matrix().apply {
                                                    postRotate(rotation.toFloat())
                                                }
                                                bitmap = Bitmap.createBitmap(
                                                    bitmap,
                                                    0,
                                                    0,
                                                    bitmap.width,
                                                    bitmap.height,
                                                    matrix,
                                                    true
                                                )
                                            }
                                            imageProxy.close()
                                            isCapturing = false
                                            onImageCaptured(bitmap)
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            Log.e("CameraCaptureScreen", "Capture failed", exception)
                                            isCapturing = false
                                        }
                                    }
                                )
                            }
                        }
                        .testTag("shutter_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Helper guidelines placeholder spacing matching geometry
                Spacer(modifier = Modifier.size(54.dp))
            }
        }
    }
}
