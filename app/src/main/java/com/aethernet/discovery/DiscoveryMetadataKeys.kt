package com.aethernet.discovery

/**
 * Standardized keys for discovery metadata.
 * All discovery producers and consumers must use these keys to ensure consistency.
 */
object DiscoveryMetadataKeys {

    object Core {
        const val DEVICE_TYPE = "core_device_type"
        const val DEVICE_OS = "core_device_os"
        const val SOURCE = "core_discovery_source"
        const val DISTANCE_HINT = "core_distance_hint"
    }

    object Timestamps {
        const val FIRST_SEEN = "ts_first_seen"
        const val LAST_UPDATE = "ts_last_update"
    }

    object WifiDirect {
        const val CHANNEL = "wifi_direct_channel"
        const val IS_GROUP_OWNER = "wifi_direct_is_group_owner"
        const val DEVICE_TYPE = "wifi_direct_device_type"
    }

    object Bluetooth {
        const val TX_POWER = "bluetooth_tx_power"
        const val MANUFACTURER = "bluetooth_manufacturer"
        const val SERVICE_UUIDS = "bluetooth_service_uuids"
    }

    object BluetoothLe {
        const val ADV_INTERVAL = "ble_adv_interval"
        const val SCAN_MODE = "ble_scan_mode"
    }

    object WifiAware {
        const val CLUSTER_ID = "wifi_aware_cluster_id"
        const val SERVICE_NAME = "wifi_aware_service_name"
    }

    object Hotspot {
        const val IS_GATEWAY = "hotspot_is_gateway"
        const val CLIENT_COUNT = "hotspot_client_count"
    }

    object Nearby {
        const val ENDPOINT_NAME = "nearby_endpoint_name"
        const val BANDWIDTH_HINT = "nearby_bandwidth_hint"
    }

    object Beacon {
        const val EPHEMERAL_ID = "beacon_eid"
        const val BEACON_VERSION = "beacon_version"
        const val SIGNAL_SAMPLES = "beacon_signal_samples"
        const val DISPLAY_NAME = "beacon_display_name"
        const val CAPABILITIES = "beacon_capabilities"
        const val PROTOCOLS = "beacon_protocols"
    }

    object Policy {
        const val TRUST_SCORE = "policy_trust_score"
        const val LAST_POLICY_STATE = "policy_last_state"
    }

    object AI {
        const val LINK_QUALITY_HINT = "ai_link_quality_hint"
        const val DEVICE_BEHAVIOR_CLASS = "ai_device_behavior_class"
    }

    object UiHints {
        const val SSID = "ui_ssid"
        const val MANUFACTURER = "ui_manufacturer"
        const val MODEL = "ui_model"
    }
}
