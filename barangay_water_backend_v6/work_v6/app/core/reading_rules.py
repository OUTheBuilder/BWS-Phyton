def correction_requires_approval(applied_edit_count: int, reader_has_later_reading: bool) -> bool:
    """Three edits are self-service; later edits or edits after moving on need approval."""
    return reader_has_later_reading or applied_edit_count >= 3


def existing_reading_resolution(has_existing_reading: bool, incoming_is_later: bool,
                                has_issued_bill: bool) -> str:
    """Resolve competing offline inputs using the latest valid capture timestamp."""
    if not has_existing_reading:
        return "ACCEPT_NEW"
    if incoming_is_later and not has_issued_bill:
        return "PROMOTE_LATER"
    return "DUPLICATE_REVIEW"
