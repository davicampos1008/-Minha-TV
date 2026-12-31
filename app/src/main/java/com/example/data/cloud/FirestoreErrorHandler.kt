package com.example.data.cloud

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE,
}

/**
 * Structured Firestore error logger with auth context for permission/rule diagnostics.
 */
fun handleFirestoreError(
    error: Throwable,
    operationType: OperationType,
    path: String?,
): Nothing {
    val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
    val payload =
        JSONObject().apply {
            put("error", error.message ?: error.toString())
            put("operationType", operationType.name.lowercase())
            put("path", path ?: JSONObject.NULL)
            put(
                "authInfo",
                JSONObject().apply {
                    put("userId", currentUser?.uid ?: JSONObject.NULL)
                    put("email", currentUser?.email ?: JSONObject.NULL)
                    put("emailVerified", currentUser?.isEmailVerified ?: false)
                    put("isAnonymous", currentUser?.isAnonymous ?: false)
                    put("tenantId", currentUser?.tenantId ?: JSONObject.NULL)
                    put(
                        "providerInfo",
                        JSONArray().apply {
                            currentUser?.providerData?.forEach { info ->
                                put(
                                    JSONObject().apply {
                                        put("providerId", info.providerId)
                                        put("displayName", info.displayName ?: JSONObject.NULL)
                                        put("email", info.email ?: JSONObject.NULL)
                                        put("photoUrl", info.photoUrl?.toString() ?: JSONObject.NULL)
                                    },
                                )
                            }
                        },
                    )
                },
            )
        }
    val json = payload.toString()
    Log.e("FirestoreError", json, error)
    throw IllegalStateException("Firestore Error: $json", error)
}
