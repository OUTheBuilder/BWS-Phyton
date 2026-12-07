package ph.barangaywatersystem.sync

/**
 * Pure scope guard shared by the outbox worker and unit tests.
 * A reading is eligible only when both active identifiers are present
 * and exactly match the identifiers captured with the reading.
 */
internal object ReadingSyncScope {
    fun contains(
        rowAssociationId: String,
        rowDeviceId: String?,
        activeAssociationId: String?,
        activeDeviceId: String?
    ): Boolean {
        if (activeAssociationId.isNullOrBlank() || activeDeviceId.isNullOrBlank()) return false
        return rowAssociationId == activeAssociationId && rowDeviceId == activeDeviceId
    }
}
