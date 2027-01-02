package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.camp.CabinSpot

internal const val CABIN_SPOT_ID = "12345678-0000-0000-0000-000000000001"

internal fun cabinSpot(id: String = CABIN_SPOT_ID): CabinSpot =
    CabinSpot(id, "River", 18.8, 99.0, 1_700_000_000_000, 12f)
