package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** Server-ops projections (Wave 4.4): branding, live sessions, What's New, usage counters. */

@Immutable
@Serializable
data class Branding(
    val enabled: Boolean = false,
    val logoUrl: String? = null,
    val splashUrl: String? = null,
    val bannerUrl: String? = null,
    val serverName: String? = null,
)

@Immutable
@Serializable
data class LiveSession(
    val userId: String? = null,
    val userName: String? = null,
    val deviceName: String? = null,
    val clientName: String? = null,
    val itemId: String? = null,
    val itemName: String? = null,
    val mediaType: String? = null,
    val playMethod: String? = null,
    val transcodeReasons: List<String> = emptyList(),
    val progressPercent: Int? = null,
    val isPaused: Boolean = false,
    val remoteEndPoint: String? = null,
)

@Immutable
@Serializable
data class AdminWhatsNewEntry(
    val id: String,
    val title: String,
    val settingKey: String? = null,
    val routeKind: String,
    val version: String,
)

@Immutable
@Serializable
data class UsageCounter(
    val eventName: String,
    val day: String,
    val count: Long = 0,
)

@Immutable
@Serializable
data class UsagePreview(
    val events: List<UsageCounter> = emptyList(),
    val generatedAt: Long = 0,
    val payloadJson: String = "",
)
