package com.nuvio.tv.data.trailer

import io.mockk.mockk

internal fun relaxedImdbResolver(): ImdbTrailerResolver = mockk(relaxed = true)
