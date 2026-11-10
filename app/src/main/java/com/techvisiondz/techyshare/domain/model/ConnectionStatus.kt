package com.techvisiondz.techyshare.domain.model

sealed interface ConnectionStatus {
    object Disconnected : ConnectionStatus
    object Discovering : ConnectionStatus
    data class Connecting(val deviceName: String) : ConnectionStatus
    data class Connected(
        val peer: PeerDevice,
        val transport: ConnectionType,
        val isGroupOwner: Boolean = false,
        val groupOwnerAddress: String = ""
    ) : ConnectionStatus
    data class Error(
        val message: String,
        /**
         * Optional localized string resource. When set, the UI shows the
         * translated version; [message] remains as a plain-text fallback for
         * logs and non-UI consumers.
         */
        val messageRes: Int? = null
    ) : ConnectionStatus
}
