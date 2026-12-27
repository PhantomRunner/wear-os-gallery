package com.pixelwatchgallery.mobile

/** Presentation only. Receipt and delivery rules remain owned by TransferRepository. */
internal data class PhoneGalleryState(
    val photos: List<TransferPhoto> = emptyList(),
    val progress: TransferProgress? = null,
    val busy: Boolean = false,
    val notice: String? = null,
    val transferId: String? = null
) {
    // Read many times per composition, so split the list once per state.
    val selected: List<TransferPhoto>
    val sent: List<TransferPhoto>
    init {
        val (confirmed, pending) = photos.partition { it.state == TransferState.CONFIRMED }
        sent = confirmed
        selected = pending
    }
    val readyCount = selected.count { it.state == TransferState.IDLE }
    val awaitingReceipt = selected.any { it.state == TransferState.QUEUED }
    val showSendBar get() = readyCount > 0 || busy || awaitingReceipt
    fun canRetry(photo: TransferPhoto) = !busy && (photo.state == TransferState.FAILED || photo.state == TransferState.QUEUED)
    fun canRemove(photo: TransferPhoto) = !busy && !photo.state.isActive && photo.state != TransferState.QUEUED
}
