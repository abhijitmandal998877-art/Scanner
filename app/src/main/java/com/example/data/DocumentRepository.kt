package com.example.data

import kotlinx.coroutines.flow.Flow

class DocumentRepository(private val documentDao: DocumentDao) {
    val allDocuments: Flow<List<ScannedDocument>> = documentDao.getAllDocuments()

    suspend fun insert(document: ScannedDocument): Long {
        return documentDao.insertDocument(document)
    }

    suspend fun delete(document: ScannedDocument) {
        documentDao.deleteDocument(document)
    }

    suspend fun deleteById(id: Int) {
        documentDao.deleteDocumentById(id)
    }
}
