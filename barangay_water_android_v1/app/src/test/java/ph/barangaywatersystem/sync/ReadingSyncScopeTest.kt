package ph.barangaywatersystem.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingSyncScopeTest {
    @Test fun matchingAssociationAndDeviceAreEligible() {
        assertTrue(ReadingSyncScope.contains("assoc-a", "device-1", "assoc-a", "device-1"))
    }

    @Test fun anotherAssociationIsNotEligible() {
        assertFalse(ReadingSyncScope.contains("assoc-b", "device-1", "assoc-a", "device-1"))
    }

    @Test fun anotherDeviceIsNotEligible() {
        assertFalse(ReadingSyncScope.contains("assoc-a", "device-2", "assoc-a", "device-1"))
    }

    @Test fun missingActiveAssociationIsNotEligible() {
        assertFalse(ReadingSyncScope.contains("assoc-a", "device-1", null, "device-1"))
    }

    @Test fun missingEnrolledDeviceIsNotEligible() {
        assertFalse(ReadingSyncScope.contains("assoc-a", "device-1", "assoc-a", null))
    }

    @Test fun missingRowDeviceIsNotEligible() {
        assertFalse(ReadingSyncScope.contains("assoc-a", null, "assoc-a", "device-1"))
    }

    @Test fun blankActiveAssociationIsNotEligible() {
        assertFalse(ReadingSyncScope.contains("assoc-a", "device-1", " ", "device-1"))
    }

    @Test fun blankActiveDeviceIsNotEligible() {
        assertFalse(ReadingSyncScope.contains("assoc-a", "device-1", "assoc-a", ""))
    }
}
