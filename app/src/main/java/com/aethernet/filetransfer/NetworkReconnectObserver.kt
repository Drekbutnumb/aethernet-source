package com.aethernet.filetransfer

import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import timber.log.Timber



/**
 * Observes network reconnection and triggers file transfer retry
 * 
 * NOTE: Uses Lazy<FileTransferService> to break circular dependency:
 * FileTransferService -> NetworkReconnectObserver -> FileTransferService
 */
@Singleton
class NetworkReconnectObserver @Inject constructor(
    private val networkEventBus: NetworkEventBus,
    private val fileTransferServiceLazy: Lazy<FileTransferService>  // ✅ FIXED: Lazy injection breaks cycle
) {
    
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val pausedTransfers = mutableSetOf<String>()
    
    // Lazily retrieve the service when needed
    private val fileTransferService: FileTransferService
        get() = fileTransferServiceLazy.get()
    
    fun startObserving() {
        scope.launch {
            networkEventBus.events.collect { event ->
                when (event) {
                    is NetworkEvent.NetworkStarted,
                    is NetworkEvent.ConnectionEstablished -> {
                        Timber.i("Network reconnected - resuming paused transfers")
                        resumeAllTransfers()
                    }
                    is NetworkEvent.ConnectionLost -> {
                        Timber.w("Network lost - pausing active transfers")
                        // Transfers will auto-pause on failure
                    }
                    else -> {}
                }
            }
        }
    }
    
    fun registerPausedTransfer(transferId: String) {
        pausedTransfers.add(transferId)
        Timber.d("Registered paused transfer: $transferId")
    }
    
    fun unregisterTransfer(transferId: String) {
        pausedTransfers.remove(transferId)
    }
    
    private suspend fun resumeAllTransfers() {
        val transfers = pausedTransfers.toList()
        Timber.i("Resuming ${transfers.size} paused transfers")
        
        transfers.forEach { transferId ->
            try {
                fileTransferService.resumeTransfer(transferId)
                pausedTransfers.remove(transferId)
            } catch (e: Exception) {
                Timber.e(e, "Failed to resume transfer $transferId")
            }
        }
    }
    
    fun stopObserving() {
        scope.cancel()
    }
}
