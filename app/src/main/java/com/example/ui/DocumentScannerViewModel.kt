package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.DocumentDatabase
import com.example.data.DocumentRepository
import com.example.data.ScannedDocument
import com.example.utils.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.UUID

enum class ScanStep {
    MAIN_HUD,
    SCANNING_SINGLE,
    SCANNING_FRONT,
    SCANNING_BACK,
    PREVIEW_COMPRESSION,
    PROCESSING
}

class DocumentScannerViewModel(application: Application) : AndroidViewModel(application) {
    
    private val repository: DocumentRepository
    val allDocuments: StateFlow<List<ScannedDocument>>

    init {
        val database = DocumentDatabase.getDatabase(application)
        repository = DocumentRepository(database.documentDao())
        allDocuments = repository.allDocuments.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
    }

    // Step Status
    private val _currentStep = MutableStateFlow(ScanStep.MAIN_HUD)
    val currentStep = _currentStep.asStateFlow()

    // Configuration
    private val _minSizeKB = MutableStateFlow(50.0)
    val minSizeKB = _minSizeKB.asStateFlow()

    private val _maxSizeKB = MutableStateFlow(200.0)
    val maxSizeKB = _maxSizeKB.asStateFlow()

    private val _documentTitle = MutableStateFlow("")
    val documentTitle = _documentTitle.asStateFlow()

    // Bitmaps captured
    var capturedSingleBitmap: Bitmap? = null
        private set
    var capturedFrontBitmap: Bitmap? = null
        private set
    var capturedBackBitmap: Bitmap? = null
        private set

    // Temporary result
    private val _tempScannedFile = MutableStateFlow<File?>(null)
    val tempScannedFile = _tempScannedFile.asStateFlow()

    private val _tempPdfFile = MutableStateFlow<File?>(null)
    val tempPdfFile = _tempPdfFile.asStateFlow()

    private val _compressedKB = MutableStateFlow(0.0)
    val compressedKB = _compressedKB.asStateFlow()

    private val _originalKB = MutableStateFlow(0.0)
    val originalKB = _originalKB.asStateFlow()

    private val _isBothSidesActive = MutableStateFlow(false)
    val isBothSidesActive = _isBothSidesActive.asStateFlow()

    fun setStep(step: ScanStep) {
        _currentStep.value = step
    }

    fun setSizeRange(min: Double, max: Double) {
        _minSizeKB.value = min.coerceAtLeast(10.0)
        _maxSizeKB.value = max.coerceAtLeast(min + 10.0)
    }

    fun setDocumentTitle(title: String) {
        _documentTitle.value = title
    }

    fun setBothSidesActive(active: Boolean) {
        _isBothSidesActive.value = active
    }

    fun handleSingleCaptured(bitmap: Bitmap) {
        capturedSingleBitmap = bitmap
        setBothSidesActive(false)
        _documentTitle.value = "Document_Scan_${System.currentTimeMillis() / 1000 % 10000}"
        
        // Calculate original size
        val sizeInBytes = bitmap.allocationByteCount
        _originalKB.value = sizeInBytes / 1024.0
        
        _currentStep.value = ScanStep.PREVIEW_COMPRESSION
    }

    fun handleFrontCaptured(bitmap: Bitmap) {
        capturedFrontBitmap = bitmap
        _currentStep.value = ScanStep.SCANNING_BACK
    }

    fun handleBackCaptured(bitmap: Bitmap) {
        capturedBackBitmap = bitmap
        _documentTitle.value = "VoterCard_Both_${System.currentTimeMillis() / 1000 % 10000}"
        _currentStep.value = ScanStep.PREVIEW_COMPRESSION
        
        // Sum sizes roughly as original size reference
        val frontSize = capturedFrontBitmap?.allocationByteCount ?: 0
        val backSize = capturedBackBitmap?.allocationByteCount ?: 0
        _originalKB.value = (frontSize + backSize) / 1024.0
    }

    /**
     * Resets current captures and goes back main
     */
    fun cancelCapture() {
        capturedSingleBitmap?.recycle()
        capturedFrontBitmap?.recycle()
        capturedBackBitmap?.recycle()
        capturedSingleBitmap = null
        capturedFrontBitmap = null
        capturedBackBitmap = null
        _tempScannedFile.value = null
        _tempPdfFile.value = null
        _compressedKB.value = 0.0
        _originalKB.value = 0.0
        _currentStep.value = ScanStep.MAIN_HUD
    }

    /**
     * Compresses the selected photo captures into their target ranges in background state
     */
    fun runCompressionAndGenerateFiles() {
        val context = getApplication<Application>()
        _currentStep.value = ScanStep.PROCESSING
        
        viewModelScope.launch(Dispatchers.Default) {
            val finalInputBitmap: Bitmap = if (_isBothSidesActive.value) {
                val front = capturedFrontBitmap
                val back = capturedBackBitmap
                if (front != null && back != null) {
                    ImageUtils.combineFrontAndBack(front, back)
                } else {
                    front ?: back ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                }
            } else {
                capturedSingleBitmap ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            }

            // Compress to target range
            val compressedBytes = ImageUtils.compressBitmapToSize(
                finalInputBitmap, 
                _minSizeKB.value, 
                _maxSizeKB.value
            )

            // Save JPEG file
            val uuid = UUID.randomUUID().toString().take(6)
            val jpegFileName = "scan_${uuid}.jpg"
            val file = ImageUtils.saveByteArrayToInternalFile(context, compressedBytes, jpegFileName)
            
            // Save PDF compilation file
            val pdfFileName = "scan_${uuid}.pdf"
            val pdfFile = ImageUtils.saveCombinedPdf(context, compressedBytes, pdfFileName)

            withContext(Dispatchers.Main) {
                _tempScannedFile.value = file
                _tempPdfFile.value = pdfFile
                _compressedKB.value = file.length() / 1024.0
                _currentStep.value = ScanStep.PREVIEW_COMPRESSION
            }
            
            // Recycle final bitmap to handle android memory gracefully
            if (finalInputBitmap != capturedSingleBitmap && 
                finalInputBitmap != capturedFrontBitmap && 
                finalInputBitmap != capturedBackBitmap) {
                finalInputBitmap.recycle()
            }
        }
    }

    /**
     * Saves the temp scanned files to the histories Room DB
     */
    fun saveScanResultToDatabase() {
        val file = _tempScannedFile.value ?: return
        val pdfFile = _tempPdfFile.value
        
        val title = _documentTitle.value.ifBlank { "Scanned Document" }
        val minKB = _minSizeKB.value
        val maxKB = _maxSizeKB.value
        
        val doc = ScannedDocument(
            title = title,
            filePath = file.absolutePath,
            pdfFilePath = pdfFile?.absolutePath,
            originalSizeKB = _originalKB.value,
            compressedSizeKB = _compressedKB.value,
            targetRange = "${minKB.toInt()}KB-${maxKB.toInt()}KB",
            isBothSides = _isBothSidesActive.value
        )
        
        viewModelScope.launch(Dispatchers.IO) {
            repository.insert(doc)
            withContext(Dispatchers.Main) {
                cancelCapture()
            }
        }
    }

    /**
     * Import an image from gallery to act as a document scan
     */
    fun importImageFromUri(context: Context, uri: Uri, isFront: Boolean = true) {
        viewModelScope.launch(Dispatchers.Default) {
            var inputStream: InputStream? = null
            try {
                inputStream = context.contentResolver.openInputStream(uri)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                if (bitmap != null) {
                    withContext(Dispatchers.Main) {
                        if (_isBothSidesActive.value) {
                            if (isFront) {
                                handleFrontCaptured(bitmap)
                            } else {
                                handleBackCaptured(bitmap)
                            }
                        } else {
                            handleSingleCaptured(bitmap)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                inputStream?.close()
            }
        }
    }

    /**
     * Delete document from history and physical files
     */
    fun deleteDocument(document: ScannedDocument) {
        viewModelScope.launch(Dispatchers.IO) {
            // Delete JPEG file
            try {
                val file = File(document.filePath)
                if (file.exists()) file.delete()
            } catch (e: Exception) {
                e.printStackTrace()
            }
            
            // Delete PDF file
            document.pdfFilePath?.let { path ->
                try {
                    val pdfFile = File(path)
                    if (pdfFile.exists()) pdfFile.delete()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            
            // Delete DB record
            repository.delete(document)
        }
    }
}

class DocumentScannerViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(DocumentScannerViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return DocumentScannerViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
