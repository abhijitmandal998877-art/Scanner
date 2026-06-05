package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.example.ui.CameraCaptureScreen
import com.example.ui.DocumentScannerViewModel
import com.example.ui.DocumentScannerViewModelFactory
import com.example.ui.MainScannerScreen
import com.example.ui.PreviewCompressionScreen
import com.example.ui.ScanStep
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DocumentScannerViewModel by viewModels {
        DocumentScannerViewModelFactory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        AppNavigation(viewModel)
                    }
                }
            }
        }
    }
}

@Composable
fun AppNavigation(viewModel: DocumentScannerViewModel) {
    val currentStep by viewModel.currentStep.collectAsState()

    when (currentStep) {
        ScanStep.MAIN_HUD -> {
            MainScannerScreen(
                viewModel = viewModel,
                onStartScan = { isBothSides ->
                    viewModel.setBothSidesActive(isBothSides)
                    viewModel.setStep(if (isBothSides) ScanStep.SCANNING_FRONT else ScanStep.SCANNING_SINGLE)
                }
            )
        }
        ScanStep.SCANNING_SINGLE, ScanStep.SCANNING_FRONT, ScanStep.SCANNING_BACK -> {
            CameraCaptureScreen(
                step = currentStep,
                onImageCaptured = { bitmap ->
                    when (currentStep) {
                        ScanStep.SCANNING_SINGLE -> viewModel.handleSingleCaptured(bitmap)
                        ScanStep.SCANNING_FRONT -> viewModel.handleFrontCaptured(bitmap)
                        ScanStep.SCANNING_BACK -> viewModel.handleBackCaptured(bitmap)
                        else -> {}
                    }
                },
                onGalleryImport = { uri ->
                    // Correcting flag based on current scanner state
                    viewModel.importImageFromUri(
                        context = viewModel.getApplication(),
                        uri = uri,
                        isFront = currentStep == ScanStep.SCANNING_FRONT
                    )
                },
                onBack = {
                    viewModel.cancelCapture()
                }
            )
        }
        ScanStep.PREVIEW_COMPRESSION, ScanStep.PROCESSING -> {
            PreviewCompressionScreen(
                viewModel = viewModel,
                onCancel = {
                    viewModel.cancelCapture()
                },
                onSave = {
                    viewModel.saveScanResultToDatabase()
                }
            )
        }
    }
}
