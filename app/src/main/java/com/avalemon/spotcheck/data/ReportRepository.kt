package com.avalemon.spotcheck.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

const val MAX_BUILDING = 100
const val MAX_DETAILS = 500

/** Writes "suggest a missing spot" reports; only the app owner reads them, in the Firebase Console. */
class ReportRepository(private val db: FirebaseFirestore, private val auth: FirebaseAuth) {
    suspend fun send(building: String, details: String) {
        val uid = auth.currentUser?.uid ?: error("Not signed in")
        db.collection("reports").add(
            mapOf(
                "userId" to uid,
                "building" to building.trim(),
                "details" to details.trim(),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }
}
