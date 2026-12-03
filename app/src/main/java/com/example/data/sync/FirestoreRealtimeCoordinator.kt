package com.example.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Coordinates Android network connectivity callbacks and Firestore real-time
 * collection snapshot listeners for multi-device synchronization.
 */
internal class FirestoreRealtimeCoordinator(
    context: Context
) {
    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val registrations = CopyOnWriteArrayList<ListenerRegistration>()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    var activeUid: String? = null
        private set

    fun isDeviceOnline(): Boolean {
        val cm = connectivityManager ?: return true
        return runCatching {
            val activeNetwork = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        }.getOrDefault(true)
    }

    fun startNetworkMonitoring(
        onOnline: () -> Unit,
        onOffline: () -> Unit
    ) {
        stopNetworkMonitoring()
        val cm = connectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onOnline()
            }

            override fun onLost(network: Network) {
                if (!isDeviceOnline()) {
                    onOffline()
                }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                if (!hasInternet && !isDeviceOnline()) {
                    onOffline()
                }
            }
        }
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        }.onFailure { err ->
            Log.w("CloudSync", "Network callback unavailable: ${err.message}")
        }
    }

    fun stopNetworkMonitoring() {
        val cb = networkCallback ?: return
        networkCallback = null
        runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
    }

    fun startListeners(
        uid: String,
        userRoot: DocumentReference,
        onRemoteMutation: () -> Unit,
        onRemoteDocumentRemoved: (collection: String, docId: String) -> Unit,
        onPendingWriteStateChanged: (hasPendingWrites: Boolean, fromCache: Boolean) -> Unit,
        onListenerError: (Throwable) -> Unit
    ) {
        if (activeUid == uid && registrations.isNotEmpty()) return
        stopListeners()
        activeUid = uid

        val collections = listOf(
            "projects",
            "expenses",
            "materials",
            "material_transactions",
            "workers",
            "worker_attendance",
            "worker_payments",
            "custom_categories",
            "custom_currencies",
            "reminders",
            "notifications",
            "notification_settings"
        )

        for (collectionName in collections) {
            var initialized = false
            val reg = userRoot.collection(collectionName)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        onListenerError(error)
                        return@addSnapshotListener
                    }
                    if (snapshot == null) return@addSnapshotListener

                    val hasPending = snapshot.metadata.hasPendingWrites()
                    val fromCache = snapshot.metadata.isFromCache
                    onPendingWriteStateChanged(hasPending, fromCache)

                    if (!initialized) {
                        initialized = true
                        return@addSnapshotListener
                    }

                    var hasRemoteUpsert = false
                    for (change in snapshot.documentChanges) {
                        when (change.type) {
                            DocumentChange.Type.ADDED,
                            DocumentChange.Type.MODIFIED -> {
                                if (!hasPending) {
                                    hasRemoteUpsert = true
                                }
                            }
                            DocumentChange.Type.REMOVED -> {
                                if (!hasPending) {
                                    onRemoteDocumentRemoved(collectionName, change.document.id)
                                }
                            }
                        }
                    }
                    if (hasRemoteUpsert) {
                        onRemoteMutation()
                    }
                }
            registrations.add(reg)
        }
    }

    fun stopListeners() {
        activeUid = null
        for (reg in registrations) {
            runCatching { reg.remove() }
        }
        registrations.clear()
    }

    fun stopAll() {
        stopListeners()
        stopNetworkMonitoring()
    }
}
