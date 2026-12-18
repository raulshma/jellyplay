package com.raulshma.jellyplay.core.network.config

/**
 * Typed OkHttp request tag marking a call whose read budget must floor at
 * [seconds] regardless of the network timeout preset. The preset
 * interceptor in `NetworkKoinModules.baseOkHttpClient` reads it and applies
 * `max(presetReadSec, seconds)` for that request only — every other request
 * keeps the preset. Exists for endpoints whose server-side work routinely
 * outlasts even the Very Relaxed preset (60s): today the *arr interactive
 * release search (`GET /release` fans out to every indexer), tagged by
 * `ArrV3Client.getReleases`.
 */
internal class LongReadTimeoutTag(val seconds: Int)
