package cn.songyixia.sync

import cn.songyixia.core.*
import org.junit.Assert.*
import org.junit.Test

class ContractValidationTest {
    private fun accepts(index: Int, key: String, value: String): Boolean {
        val event = Demo.steps[index].event!!
        val input = Envelope("test", event.copy(payload = event.payload + (key to value)), 1, 2)
        return runCatching { Contract.decode(Contract.encode(input)) }.isSuccess
    }

    @Test fun returnCannotNameAnInventedLandmark() {
        assertFalse(accepts(3, "point", "unlisted"))
        assertTrue(accepts(3, "point", "unknown"))
        assertTrue(accepts(3, "point", "shade"))
    }

    @Test fun homeNeedsRouteIdentity() {
        assertFalse(accepts(4, "routeVersion", " "))
    }

    @Test fun rejectLenientJsonAtWireBoundary() {
        val valid = Contract.encode(Envelope("test", Demo.steps.first().event!!, 1, 2))
        assertTrue(runCatching { Contract.decode(valid.replace("\"schema\"", "schema")) }.isFailure)
        assertTrue(runCatching { Contract.batch("{events:[$valid]}") }.isFailure)
    }
}
