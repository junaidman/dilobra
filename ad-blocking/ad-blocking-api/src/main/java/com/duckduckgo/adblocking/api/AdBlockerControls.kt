package com.duckduckgo.adblocking.api

import kotlinx.coroutines.flow.Flow

/** Global setting and process-lifetime network counts. No browsing identifiers are retained. */
interface AdBlockerControls {
    val status: Flow<AdBlockerStatus>
    suspend fun setEnabled(enabled: Boolean)
}

data class AdBlockerStatus(
    val enabled: Boolean,
    val blocked: BlockedRequests,
)

data class BlockedRequests(
    val scripts: Long = 0,
    val images: Long = 0,
    val media: Long = 0,
    val other: Long = 0,
)
