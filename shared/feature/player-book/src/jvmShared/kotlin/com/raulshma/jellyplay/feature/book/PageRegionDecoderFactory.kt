package com.raulshma.jellyplay.feature.book

import kotlinx.coroutines.CoroutineDispatcher

internal expect fun createPageRegionDecoder(
    source: PageSource,
    ioDispatcher: CoroutineDispatcher,
): PageRegionDecoder
