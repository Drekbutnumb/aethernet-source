package com.aethernet.network.transport

/**
 * Backward compatibility alias for migration period.
 * Will be removed in future version.
 * 
 * MIGRATION NOTE: Replace all usages of TransportLayerState with TransportState.
 */
@Deprecated(
    message = "Use TransportState directly - TransportLayerState is deprecated",
    replaceWith = ReplaceWith("TransportState", "com.aethernet.network.transport.TransportState"),
    level = DeprecationLevel.WARNING
)
typealias TransportLayerState = TransportState
